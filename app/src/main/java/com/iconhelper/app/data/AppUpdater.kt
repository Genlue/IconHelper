package com.iconhelper.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.Html
import android.util.Log
import androidx.core.content.FileProvider
import com.iconhelper.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.Proxy
import java.util.concurrent.TimeUnit

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val body: String,
    val publishedAt: String,
    val htmlUrl: String,
    val apkName: String?,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long,
) {
    val isNewer: Boolean
        get() = AppUpdater.compareVersions(versionName, BuildConfig.VERSION_NAME) > 0
}

/**
 * In-app updater powered by GitHub Releases (`Genlue/IconHelper`).
 *
 * Completely independent from the "直连搜索图标（排除系统代理）" switch, which only affects
 * Apple `apple.com` / `mzstatic.com` requests.
 *
 * Strategy to avoid unauthenticated GitHub API HTTP 403 rate limits (60 req/hr per IP, common on
 * shared proxy/NAT egress IPs):
 * 1. Try `api.github.com` (system proxy -> direct, never skipping direct on 403).
 * 2. If API returns 403 rate-limit or fails, fall back seamlessly to rate-limit-free GitHub web
 *    endpoints (`releases/latest` 302 redirect + `releases.atom` + `releases/expanded_assets/<tag>`).
 */
object AppUpdater {

    private const val TAG = "AppUpdater"
    private const val REPO = "Genlue/IconHelper"
    private const val LATEST_API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val LIST_API = "https://api.github.com/repos/$REPO/releases?per_page=1"
    private const val LATEST_WEB = "https://github.com/$REPO/releases/latest"
    private const val ATOM_FEED = "https://github.com/$REPO/releases.atom"
    private const val EXPANDED_ASSETS_PREFIX = "https://github.com/$REPO/releases/expanded_assets/"
    const val RELEASES_PAGE = "https://github.com/$REPO/releases"

    private const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val directClient = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .proxySelector(ItunesIconClient.DirectProxySelector)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val noRedirectClient = client.newBuilder()
        .followRedirects(false)
        .build()

    private val noRedirectDirectClient = directClient.newBuilder()
        .followRedirects(false)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Serializable
    private data class GhRelease(
        @SerialName("tag_name") val tagName: String = "",
        val name: String? = null,
        val body: String? = null,
        @SerialName("published_at") val publishedAt: String? = null,
        @SerialName("html_url") val htmlUrl: String? = null,
        val draft: Boolean = false,
        val prerelease: Boolean = false,
        val assets: List<GhAsset> = emptyList(),
    )

    @Serializable
    private data class GhAsset(
        val name: String = "",
        val size: Long = 0L,
        @SerialName("browser_download_url") val downloadUrl: String = "",
    )

    private data class ApiFetchResult(
        val release: GhRelease? = null,
        val rateLimited: Boolean = false,
        val notFound: Boolean = false,
    )

    suspend fun checkLatestRelease(): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val errors = mutableListOf<String>()

            // 1. Primary: GitHub REST API (gives exact byte size & markdown body)
            val latestRes = fetchReleaseApi(LATEST_API, isList = false, errors)
            val apiRelease = latestRes.release ?: if (latestRes.notFound && !latestRes.rateLimited) {
                fetchReleaseApi(LIST_API, isList = true, errors).release
            } else {
                null
            }
            if (apiRelease != null) {
                return@runCatching toReleaseInfo(apiRelease)
            }

            // 2. Fallback: Rate-limit-free GitHub web endpoints (redirect + Atom + expanded_assets)
            val webRelease = fetchReleaseViaWeb(errors)
            if (webRelease != null) {
                return@runCatching webRelease
            }

            val reason = errors.distinct().takeLast(2).joinToString("；")
            throw IllegalStateException(
                if (reason.isNotBlank()) "检查更新失败（$reason）" else "未获取到版本信息，请检查网络或代理",
            )
        }
    }

    private fun toReleaseInfo(latest: GhRelease): ReleaseInfo {
        val apkAsset = latest.assets.firstOrNull {
            it.name.endsWith(".apk", ignoreCase = true) && it.downloadUrl.isNotBlank()
        }
        val cleanVer = cleanVersion(latest.tagName)
        return ReleaseInfo(
            tagName = latest.tagName,
            versionName = cleanVer.ifBlank { latest.name.orEmpty() },
            title = latest.name?.ifBlank { null } ?: latest.tagName,
            body = latest.body.orEmpty().trim(),
            publishedAt = latest.publishedAt.orEmpty().take(10),
            htmlUrl = latest.htmlUrl?.ifBlank { null } ?: RELEASES_PAGE,
            apkName = apkAsset?.name,
            apkDownloadUrl = apkAsset?.downloadUrl,
            apkSizeBytes = apkAsset?.size ?: 0L,
        )
    }

    private fun fetchReleaseApi(url: String, isList: Boolean, errors: MutableList<String>): ApiFetchResult {
        var sawRateLimit = false
        var sawNotFound = false

        val modes = listOf("proxy" to client, "direct" to directClient)
        for ((mode, http) in modes) {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "IconHelper/${BuildConfig.VERSION_NAME}")
                .build()
            try {
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val remaining = resp.header("X-RateLimit-Remaining")
                        val errBody = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                        val isRateLimit = resp.code == 403 && (
                            remaining == "0" || errBody.contains("rate limit", ignoreCase = true)
                            )
                        val msg = when {
                            isRateLimit -> "API 限流 HTTP 403"
                            resp.code == 404 -> "HTTP 404"
                            else -> "HTTP ${resp.code}"
                        }
                        Log.w(TAG, "$url [$mode] -> $msg")
                        errors += msg
                        if (isRateLimit) sawRateLimit = true
                        if (resp.code == 404) {
                            sawNotFound = true
                            // 404 on valid GitHub response won't differ between proxy/direct
                            return ApiFetchResult(rateLimited = sawRateLimit, notFound = true)
                        }
                        // Continue loop so if proxy IP hit 403 rate limit, direct IP is still tried!
                        return@use
                    }
                    val body = resp.body?.string().orEmpty()
                    val parsed = if (isList) {
                        json.decodeFromString<List<GhRelease>>(body).firstOrNull { !it.draft }
                    } else {
                        json.decodeFromString<GhRelease>(body)
                    }
                    if (parsed != null) {
                        return ApiFetchResult(release = parsed)
                    }
                }
            } catch (e: Exception) {
                val msg = e.message?.take(60) ?: e.javaClass.simpleName
                Log.w(TAG, "$url [$mode] failed: $msg", e)
                errors += "API 连接异常($mode)"
            }
        }
        return ApiFetchResult(rateLimited = sawRateLimit, notFound = sawNotFound)
    }

    /**
     * Fetches the latest release without hitting `api.github.com` rate limits:
     * 1) Resolve tag from `/releases/latest` 302 redirect (fast, zero HTML parsing).
     * 2) Load title / date / release notes from `/releases.atom`.
     * 3) Load exact APK download URL & size from `/releases/expanded_assets/<tag>`.
     */
    private fun fetchReleaseViaWeb(errors: MutableList<String>): ReleaseInfo? {
        var tag = fetchLatestTagFromRedirect(errors)

        var atomTitle = ""
        var atomDate = ""
        var atomBody = ""
        var atomHtmlUrl = ""

        val atomXml = fetchTextWithFallback(ATOM_FEED, accept = "application/atom+xml, application/xml, */*", errors)
        if (!atomXml.isNullOrBlank()) {
            val firstEntry = Regex("<entry>([\\s\\S]*?)</entry>").find(atomXml)?.groupValues?.get(1)
            if (firstEntry != null) {
                val linkTag = Regex("""/releases/tag/([^"'/?#\s]+)""").find(firstEntry)?.groupValues?.get(1)
                if (tag.isNullOrBlank() && !linkTag.isNullOrBlank()) {
                    tag = linkTag
                }
                atomTitle = extractXmlTag(firstEntry, "title")?.let(::decodeHtmlPlain).orEmpty()
                atomDate = extractXmlTag(firstEntry, "updated").orEmpty().take(10)
                atomBody = extractXmlTag(firstEntry, "content")?.let { raw ->
                    // Unescape XML entities first so Html.fromHtml sees real tags, then convert to clean text
                    val unescaped = decodeXmlEntities(raw)
                    decodeHtmlPlain(unescaped)
                }.orEmpty()
                atomHtmlUrl = Regex("""<link[^>]+href="([^"]+)"""").find(firstEntry)?.groupValues?.get(1).orEmpty()
            }
        }

        val resolvedTag = tag?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val (apkName, apkUrl, apkSize) = fetchApkAssetFromExpandedHtml(resolvedTag, errors)

        val cleanVer = cleanVersion(resolvedTag)
        val htmlUrl = atomHtmlUrl.ifBlank { "https://github.com/$REPO/releases/tag/$resolvedTag" }
        return ReleaseInfo(
            tagName = resolvedTag,
            versionName = cleanVer.ifBlank { atomTitle },
            title = atomTitle.ifBlank { resolvedTag },
            body = atomBody.trim(),
            publishedAt = atomDate,
            htmlUrl = htmlUrl,
            apkName = apkName,
            apkDownloadUrl = apkUrl ?: "https://github.com/$REPO/releases/download/$resolvedTag/IconHelper-$cleanVer.apk",
            apkSizeBytes = apkSize,
        )
    }

    private fun fetchLatestTagFromRedirect(errors: MutableList<String>): String? {
        val modes = listOf("proxy" to noRedirectClient, "direct" to noRedirectDirectClient)
        for ((mode, http) in modes) {
            val req = Request.Builder()
                .url(LATEST_WEB)
                .header("User-Agent", BROWSER_UA)
                .header("Accept", "text/html,application/xhtml+xml,*/*")
                .build()
            try {
                http.newCall(req).execute().use { resp ->
                    val location = resp.header("Location").orEmpty()
                    val matched = Regex("""/releases/tag/([^/?#\s]+)""").find(location)?.groupValues?.get(1)
                    if (!matched.isNullOrBlank()) {
                        return Uri.decode(matched)
                    }
                    if (!resp.isSuccessful && resp.code !in 301..308) {
                        errors += "Web HTTP ${resp.code}($mode)"
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "$LATEST_WEB [$mode] failed: ${e.message}")
                errors += "Web 连接异常($mode)"
            }
        }
        return null
    }

    private fun fetchApkAssetFromExpandedHtml(tag: String, errors: MutableList<String>): Triple<String?, String?, Long> {
        val url = EXPANDED_ASSETS_PREFIX + Uri.encode(tag)
        val html = fetchTextWithFallback(url, accept = "text/html, */*", errors) ?: return Triple(null, null, 0L)
        val match = Regex("""href="(/${Regex.escape(REPO)}/releases/download/[^"]+?\.apk)"""").find(html)
            ?: return Triple(null, null, 0L)
        val relPath = match.groupValues[1]
        val fullUrl = "https://github.com$relPath"
        val fileName = Uri.decode(relPath.substringAfterLast('/'))

        // Try to parse approximate human size shown shortly after the anchor (e.g. "63 MB")
        val after = html.substring(match.range.last, (match.range.last + 1200).coerceAtMost(html.length))
        val sizeMatch = Regex("""(\d+(?:\.\d+)?)\s*(GB|MB|KB|Bytes|B)\b""", RegexOption.IGNORE_CASE).find(after)
        val sizeBytes = sizeMatch?.let { m ->
            val value = m.groupValues[1].toDoubleOrNull() ?: return@let 0L
            when (m.groupValues[2].uppercase()) {
                "GB" -> (value * 1024 * 1024 * 1024).toLong()
                "MB" -> (value * 1024 * 1024).toLong()
                "KB" -> (value * 1024).toLong()
                else -> value.toLong()
            }
        } ?: 0L

        return Triple(fileName, fullUrl, sizeBytes)
    }

    private fun fetchTextWithFallback(url: String, accept: String, errors: MutableList<String>): String? {
        val modes = listOf("proxy" to client, "direct" to directClient)
        for ((mode, http) in modes) {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", BROWSER_UA)
                .header("Accept", accept)
                .build()
            try {
                http.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        return resp.body?.string()
                    }
                    Log.w(TAG, "$url [$mode] -> HTTP ${resp.code}")
                    errors += "HTTP ${resp.code}($mode)"
                }
            } catch (e: Exception) {
                Log.w(TAG, "$url [$mode] failed: ${e.message}")
            }
        }
        return null
    }

    private fun extractXmlTag(xml: String, tag: String): String? {
        return Regex("""<$tag(?:\s[^>]*)?>([\s\S]*?)</$tag>""").find(xml)?.groupValues?.get(1)
    }

    private fun decodeXmlEntities(s: String): String {
        return s
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
    }

    private fun decodeHtmlPlain(html: String): String {
        return runCatching {
            Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString()
                .replace(Regex("\n{3,}"), "\n\n")
                .trim()
        }.getOrElse { html.replace(Regex("<[^>]+>"), " ").trim() }
    }

    private fun cleanVersion(tag: String): String =
        tag.trim().removePrefix("v").removePrefix("V")

    suspend fun downloadApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val url = release.apkDownloadUrl
                ?: throw IllegalStateException("该版本未附带 APK 安装包")
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { f -> if (f.isFile) f.delete() }

            val safeName = (release.apkName ?: "IconHelper-${release.versionName}.apk")
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
            val finalFile = File(dir, safeName)
            val tmpFile = File(dir, "$safeName.part")

            var lastError: Exception? = null
            val modes = listOf("proxy" to client, "direct" to directClient)
            var downloadedOk = false

            for ((mode, http) in modes) {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", BROWSER_UA)
                    .header("Accept", "application/octet-stream, */*")
                    .build()
                try {
                    tmpFile.delete()
                    http.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw IllegalStateException("下载失败（HTTP ${resp.code}）")
                        }
                        val body = resp.body ?: throw IllegalStateException("下载响应为空")
                        val total = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                        var downloaded = 0L
                        var lastReport = 0L

                        body.byteStream().use { input ->
                            FileOutputStream(tmpFile).use { output ->
                                val buf = ByteArray(16 * 1024)
                                while (true) {
                                    val read = input.read(buf)
                                    if (read <= 0) break
                                    output.write(buf, 0, read)
                                    downloaded += read
                                    val now = System.currentTimeMillis()
                                    if (now - lastReport >= 120L || (total > 0L && downloaded >= total)) {
                                        lastReport = now
                                        onProgress(downloaded, total)
                                    }
                                }
                            }
                        }
                        if (downloaded <= 0L) {
                            throw IllegalStateException("下载内容为空")
                        }
                        downloadedOk = true
                    }
                    if (downloadedOk) break
                } catch (e: Exception) {
                    Log.w(TAG, "APK download [$mode] failed: ${e.message}")
                    lastError = e
                    tmpFile.delete()
                }
            }

            if (!downloadedOk) {
                throw lastError ?: IllegalStateException("下载失败，请检查网络或尝试浏览器下载")
            }

            if (!tmpFile.renameTo(finalFile)) {
                tmpFile.copyTo(finalFile, overwrite = true)
                tmpFile.delete()
            }
            finalFile
        }
    }

    /**
     * Launches the Android package installer for a downloaded APK.
     * Returns `false` if the user must first grant "Install unknown apps" permission.
     */
    fun installApk(context: Context, apkFile: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return false
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }

    fun openReleasePage(context: Context, url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    /** Compares semantic version strings like "1.3.0" vs "1.2.0". Returns >0 if a > b. */
    fun compareVersions(a: String, b: String): Int {
        val pa = a.trim().removePrefix("v").removePrefix("V").split('.', '-', '_')
            .mapNotNull { it.takeWhile { c -> c.isDigit() }.toIntOrNull() }
        val pb = b.trim().removePrefix("v").removePrefix("V").split('.', '-', '_')
            .mapNotNull { it.takeWhile { c -> c.isDigit() }.toIntOrNull() }
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
