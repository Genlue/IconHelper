package com.iconhelper.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
 * Note: Uses system proxy by default (unlike iTunes icon search) because GitHub API
 * often benefits from the user's proxy in Mainland China.
 */
object AppUpdater {

    private const val TAG = "AppUpdater"
    private const val REPO = "Genlue/IconHelper"
    private const val LATEST_API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val LIST_API = "https://api.github.com/repos/$REPO/releases?per_page=1"
    const val RELEASES_PAGE = "https://github.com/$REPO/releases"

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

    suspend fun checkLatestRelease(): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val errors = mutableListOf<String>()
            val latest = fetchRelease(LATEST_API, isList = false, errors)
                ?: fetchRelease(LIST_API, isList = true, errors)
                ?: throw IllegalStateException(
                    errors.lastOrNull()?.let { "无法连接 GitHub（$it）" }
                        ?: "未获取到版本信息，请检查网络",
                )

            val apkAsset = latest.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true) && it.downloadUrl.isNotBlank()
            }
            val cleanVer = latest.tagName.trim().removePrefix("v").removePrefix("V")
            ReleaseInfo(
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
    }

    private fun fetchRelease(url: String, isList: Boolean, errors: MutableList<String>): GhRelease? {
        for ((idx, http) in listOf(client, directClient).withIndex()) {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "IconHelper/${BuildConfig.VERSION_NAME}")
                .build()
            try {
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val msg = "HTTP ${resp.code}"
                        Log.w(TAG, "$url [mode=$idx] -> $msg")
                        errors += msg
                        if (resp.code == 403 || resp.code == 404) return null
                        return@use
                    }
                    val body = resp.body?.string().orEmpty()
                    return if (isList) {
                        json.decodeFromString<List<GhRelease>>(body).firstOrNull { !it.draft }
                    } else {
                        json.decodeFromString<GhRelease>(body)
                    }
                }
            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                Log.w(TAG, "$url [mode=$idx] failed: $msg", e)
                errors += msg
            }
        }
        return null
    }

    suspend fun downloadApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val url = release.apkDownloadUrl
                ?: throw IllegalStateException("该版本未附带 APK 安装包")
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Remove stale APKs
            dir.listFiles()?.forEach { f -> if (f.isFile) f.delete() }

            val safeName = (release.apkName ?: "IconHelper-${release.versionName}.apk")
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
            val finalFile = File(dir, safeName)
            val tmpFile = File(dir, "$safeName.part")

            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "IconHelper/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(req).execute().use { resp ->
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
