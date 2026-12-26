package com.iconhelper.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

/**
 * Queries Apple's iTunes Search/Lookup API and mzstatic CDN using the exact same mechanism
 * as https://icon.yukonga.top/ (HQ-ICON):
 * - Platform: iOS (entity=software, kind=="software")
 * - Region: STRICTLY CN-first (with retry on 403/429 & CN storefront path fallback so it never silently drops to HK!)
 * - Proxy: Bypasses system HTTP/SOCKS proxy by default ([bypassSystemProxy] = true) so proxy rules
 *   cannot cause 403/timeout/region-hijack on `itunes.apple.com` and `mzstatic.com`.
 * - Ranking: Parenthesis-aware exact text scoring + local perceptual visual icon similarity (`IconSimilarity`)
 * - Output: 1024px official rounded PNG (`1024x1024ia-100.png`)
 */
class ItunesIconClient {

    @Volatile
    var bypassSystemProxy: Boolean = true

    private val sharedDispatcher = Dispatcher().apply {
        maxRequests = 32
        maxRequestsPerHost = 14
    }
    private val sharedPool = ConnectionPool(16, 2, TimeUnit.MINUTES)

    /** Forces direct TCP/TLS connection, completely ignoring Android system HTTP/SOCKS proxies. */
    private val directClient: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(sharedDispatcher)
        .connectionPool(sharedPool)
        .proxy(Proxy.NO_PROXY)
        .proxySelector(DirectProxySelector)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(16, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /** Standard OkHttp client following system proxy settings (used only when user disables bypass). */
    private val systemClient: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(sharedDispatcher)
        .connectionPool(sharedPool)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(16, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private fun activeClient(): OkHttpClient = if (bypassSystemProxy) directClient else systemClient

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Serializable
    private data class ItunesResponse(
        val resultCount: Int = 0,
        val results: List<ItunesResult> = emptyList(),
    )

    @Serializable
    private data class ItunesResult(
        val trackId: Long = 0L,
        val trackName: String = "",
        val artistName: String = "",
        val bundleId: String = "",
        val primaryGenreName: String = "",
        val kind: String = "",
        val artworkUrl512: String? = null,
        @SerialName("artworkUrl100")
        val artworkUrl100: String? = null,
    )

    data class ParsedInput(
        val id: String,
        val country: String?,
    )

    fun parseAppStoreInput(input: String): ParsedInput? {
        val value = input.trim()
        if (Regex("^(?:id)?\\d{6,}$", RegexOption.IGNORE_CASE).matches(value)) {
            return ParsedInput(id = value.replace(Regex("^id", RegexOption.IGNORE_CASE), ""), country = null)
        }
        val match = Regex("https?://apps\\.apple\\.com/(?:([a-z]{2})/)?.*?(?:^|/)id(\\d+)(?:/|\\?|$)", RegexOption.IGNORE_CASE)
            .find(value) ?: return null
        val country = match.groupValues[1].lowercase().ifBlank { null }
        val id = match.groupValues[2].ifBlank { return null }
        return ParsedInput(id = id, country = country)
    }

    suspend fun searchByKeywordOrUrl(
        query: String,
        country: String = "cn",
        limit: Int = 16,
        compareName: String = query,
        context: Context? = null,
        installedPackageName: String = "",
    ): List<CandidateIcon> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()

        val parsed = parseAppStoreInput(trimmed)
        if (parsed != null) {
            val targetCountry = parsed.country ?: country
            val lookedUp = lookupById(parsed.id, targetCountry)
            if (lookedUp.isNotEmpty()) return@withContext lookedUp
            if (targetCountry != "us") return@withContext lookupById(parsed.id, "us")
            return@withContext emptyList()
        }

        val raw = fetchSearchWithRetry(trimmed, country, limit)
        val base = raw.map { result ->
            val artwork = result.artworkUrl512 ?: result.artworkUrl100.orEmpty()
            CandidateIcon(
                trackId = result.trackId,
                trackName = result.trackName,
                artistName = result.artistName,
                bundleId = result.bundleId,
                genre = result.primaryGenreName,
                country = country.uppercase(),
                artworkUrl512 = artwork,
                matchScore = max(
                    computeMatchScore(trimmed, result.trackName),
                    computeMatchScore(compareName, result.trackName),
                ),
            )
        }
        rerankWithVisualSimilarity(base, context, installedPackageName, preferCnBonus = false)
    }

    /**
     * Strictly CN-first multi-region search with local visual icon similarity reranking.
     */
    suspend fun searchForApp(
        appName: String,
        packageName: String,
        customAlias: String,
        preferCnFirst: Boolean = true,
        fallbackRegions: List<String> = listOf("us", "hk", "tw", "jp"),
        source: IconSearchSource = IconSearchSource.JIEJINGKU,
        context: Context? = null,
    ): MatchSearchResult = withContext(Dispatchers.IO) {
        val rule = SystemAppAliases.ruleFor(packageName, appName)
        val primaryTerm = customAlias.ifBlank { rule?.searchTerm ?: appName }.trim()
        val compareTargets = listOfNotNull(
            customAlias.ifBlank { null },
            appName.ifBlank { null },
            rule?.searchTerm,
            rule?.fallbackTerm,
        ).distinct()

        val allowedFallback = if (source == IconSearchSource.JIEJINGKU) {
            listOf("us", "jp")
        } else {
            fallbackRegions
        }

        // Direct verified trackId shortcut for official Apple system apps & top CN apps
        if (customAlias.isBlank() && rule?.preferredTrackId != null) {
            val lookupCountry = if (source == IconSearchSource.JIEJINGKU && rule.preferredCountry.lowercase() !in JIEJINGKU_REGIONS) {
                "cn"
            } else {
                rule.preferredCountry
            }
            val direct = lookupById(rule.preferredTrackId.toString(), lookupCountry)
            if (direct.isNotEmpty()) {
                return@withContext MatchSearchResult(
                    best = direct.first().copy(matchScore = 100),
                    candidates = direct,
                    isDisputed = false,
                    disputeReason = "",
                )
            }
        }

        val regions = buildList {
            if (rule != null && customAlias.isBlank()) {
                val pref = rule.preferredCountry.lowercase()
                if (source != IconSearchSource.JIEJINGKU || pref in JIEJINGKU_REGIONS) {
                    add(pref)
                } else if (preferCnFirst) {
                    add("cn")
                }
            } else if (preferCnFirst) {
                add("cn")
            }
            addAll(allowedFallback)
            if (preferCnFirst) add("cn")
        }.map { it.lowercase() }.distinct()

        val collected = linkedMapOf<Long, CandidateIcon>()
        val terms = buildList {
            add(primaryTerm)
            if (customAlias.isBlank()) {
                rule?.fallbackTerm?.let { add(it) }
                if (rule == null && appName.contains("-")) {
                    add(appName.substringBefore("-").trim())
                }
            }
        }.filter { it.isNotBlank() }.distinct()

        var foundStrongPrimaryRegion = false
        val primaryRegion = regions.firstOrNull() ?: "cn"

        for (region in regions) {
            val isCn = region == "cn"
            val limit = if (isCn) 16 else 8
            for (term in terms) {
                val results = fetchSearchWithRetry(term, region, limit)
                for (item in results) {
                    val artwork = item.artworkUrl512 ?: continue
                    val score = compareTargets.maxOf { computeMatchScore(it, item.trackName) }
                    val candidate = CandidateIcon(
                        trackId = item.trackId,
                        trackName = item.trackName,
                        artistName = item.artistName,
                        bundleId = item.bundleId,
                        genre = item.primaryGenreName,
                        country = region.uppercase(),
                        artworkUrl512 = artwork,
                        matchScore = score,
                    )
                    val existing = collected[candidate.trackId]
                    if (existing == null ||
                        candidate.matchScore > existing.matchScore ||
                        (isCn && existing.country != "CN" && candidate.matchScore >= existing.matchScore - 5)
                    ) {
                        collected[candidate.trackId] = candidate
                    }
                }
                // Stop immediately ONLY if CN (or rule's preferred region) has both strong text match
                // AND passes visual similarity (so a colliding-name CN app never blocks finding the real US/HK/TW/JP app!)
                val regionCandidates = collected.values
                    .filter { it.country.equals(region, ignoreCase = true) }
                    .sortedByDescending { it.matchScore }
                val bestInRegion = regionCandidates.firstOrNull()?.matchScore ?: 0
                if (bestInRegion >= 82 && (region == primaryRegion || isCn) && (rule?.disputedHint == null || customAlias.isNotBlank())) {
                    val visuallyChecked = if (context != null && packageName.isNotBlank()) {
                        rerankWithVisualSimilarity(regionCandidates.take(4), context, packageName, preferCnBonus = false)
                    } else {
                        regionCandidates
                    }
                    // Store freshly computed visual scores into collected so we don't download them twice
                    for (c in visuallyChecked) {
                        if (c.visualScore != null) collected[c.trackId] = c
                    }
                    val topChecked = visuallyChecked.firstOrNull()
                    val visualOk = topChecked?.visualScore == null ||
                        topChecked.visualScore >= VISUAL_MISMATCH_BORDERLINE ||
                        hasBundleIdAffinity(packageName, topChecked.bundleId)
                    if (visualOk) {
                        foundStrongPrimaryRegion = true
                        break
                    }
                }
            }
            if (foundStrongPrimaryRegion) break
        }

        // If known disputed app with suggested alternative terms, collect extra options too
        if (rule != null && rule.suggestedTerms.isNotEmpty() && collected.size < 6) {
            for (alt in rule.suggestedTerms.take(3)) {
                val altRes = fetchSearchWithRetry(alt, rule.preferredCountry, 2)
                for (item in altRes) {
                    val artwork = item.artworkUrl512 ?: continue
                    collected.putIfAbsent(
                        item.trackId,
                        CandidateIcon(
                            trackId = item.trackId,
                            trackName = item.trackName,
                            artistName = item.artistName,
                            bundleId = item.bundleId,
                            genre = item.primaryGenreName,
                            country = rule.preferredCountry.uppercase(),
                            artworkUrl512 = artwork,
                            matchScore = 60,
                        ),
                    )
                }
            }
        }

        val preRanked = collected.values
            .sortedByDescending { candidateRankBase(it, packageName, preferCnFirst) }
            .take(12)

        // Rerank top candidates using local visual icon similarity against the installed Android app!
        val finalRanked = rerankWithVisualSimilarity(
            candidates = preRanked,
            context = context,
            packageName = packageName,
            preferCnBonus = preferCnFirst,
        )

        val top = finalRanked.firstOrNull()
        val disputedHint = if (customAlias.isBlank()) rule?.disputedHint else null
        val topBundleMatch = top != null && hasBundleIdAffinity(packageName, top.bundleId)
        val effectiveConfidence = top?.let {
            if (it.visualScore != null) ((it.matchScore * 0.55f) + (it.visualScore * 0.45f)).toInt()
            else it.matchScore
        } ?: 0
        val isShortQuery = normalize(stripParentheticals(primaryTerm)).length <= 2

        val visualHardMismatch = top?.visualScore != null && top.visualScore < VISUAL_MISMATCH_HARD
        val visualBorderlineMismatch = top?.visualScore != null &&
            top.visualScore < VISUAL_MISMATCH_BORDERLINE &&
            top.matchScore < 95 &&
            !topBundleMatch
        val shortQueryMismatch = isShortQuery &&
            top?.visualScore != null &&
            top.visualScore < VISUAL_MISMATCH_SHORT_QUERY &&
            !topBundleMatch

        val isDisputed = when {
            disputedHint != null -> true
            top == null -> true
            top.matchScore < 68 -> true
            visualHardMismatch -> true
            visualBorderlineMismatch -> true
            shortQueryMismatch -> true
            top.visualScore != null && effectiveConfidence < 64 -> true
            else -> false
        }
        val reason = when {
            disputedHint != null -> disputedHint
            top == null -> "App Store 各地区均未找到匹配结果"
            visualHardMismatch -> "名称接近「${top.trackName}」(${top.country})，但图标差异较大（文本 ${top.matchScore}% · 图标 ${top.visualScore}%），疑似重名/不同应用，请人工确认"
            visualBorderlineMismatch || shortQueryMismatch -> "「${top.trackName}」(${top.country}) 图标相似度偏低（文本 ${top.matchScore}% · 图标 ${top.visualScore}%），请人工确认"
            isDisputed -> "最佳匹配「${top.trackName}」(${top.country}) 置信度较低（文本 ${top.matchScore}%${top.visualScore?.let { " · 图标 $it%" }.orEmpty()}），请人工确认"
            else -> ""
        }

        MatchSearchResult(
            best = top,
            candidates = finalRanked,
            isDisputed = isDisputed,
            disputeReason = reason,
        )
    }

    /**
     * Compares top candidates visually against the installed Android icon (if available).
     * Always runs even when only 1 candidate is returned so single colliding-name matches
     * cannot bypass similarity checks!
     */
    private suspend fun rerankWithVisualSimilarity(
        candidates: List<CandidateIcon>,
        context: Context?,
        packageName: String,
        preferCnBonus: Boolean,
    ): List<CandidateIcon> {
        if (candidates.isEmpty() || context == null || packageName.isBlank()) {
            return candidates.sortedByDescending {
                candidateRankBase(it, packageName, preferCnBonus)
            }
        }

        val targetSig = withContext(Dispatchers.Default) {
            IconSimilarity.extractFromInstalledApp(context, packageName)
        } ?: return candidates.sortedByDescending {
            candidateRankBase(it, packageName, preferCnBonus)
        }

        // Visually inspect up to top 8 candidates in parallel (reuse cached visualScore if already fetched)
        val toInspect = candidates.take(8)
        val rest = candidates.drop(8)

        val scoredTop = coroutineScope {
            toInspect.map { cand ->
                if (cand.visualScore != null) {
                    async(Dispatchers.Default) { cand }
                } else {
                    async(Dispatchers.IO) {
                        val bytes = downloadBytes(cand.smallThumbUrl()) ?: return@async cand
                        val candSig = IconSimilarity.extractFromBytes(bytes) ?: return@async cand
                        val vScore = IconSimilarity.compare(targetSig, candSig)
                        cand.copy(visualScore = vScore)
                    }
                }
            }.awaitAll()
        }

        return (scoredTop + rest).sortedByDescending { cand ->
            candidateRankScore(cand, packageName, preferCnBonus)
        }
    }

    suspend fun downloadIconPng1024(
        candidate: CandidateIcon,
        source: IconSearchSource,
        applyGlossOnJiejingku: Boolean = true,
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (source == IconSearchSource.JIEJINGKU) {
            for (url in candidate.jiejingkuDownloadCandidates()) {
                val bytes = downloadBytes(url) ?: continue
                if (bytes.isEmpty()) continue
                val normalized = ImageProcessor.decodeBytesToPng1024(
                    bytes = bytes,
                    applySquircleMaskIfOpaque = true,
                    applyIosHighlight = applyGlossOnJiejingku,
                )
                if (normalized != null) return@withContext normalized
            }
            return@withContext null
        }
        downloadOfficialRoundedPng1024(candidate)
    }

    suspend fun downloadOfficialRoundedPng1024(candidate: CandidateIcon): ByteArray? = withContext(Dispatchers.IO) {
        for (url in candidate.downloadCandidates()) {
            val bytes = downloadBytes(url) ?: continue
            if (bytes.isEmpty()) continue
            val isDirectIaPng = url.contains("1024x1024ia-100.png")
            val normalized = ImageProcessor.decodeBytesToPng1024(
                bytes = bytes,
                applySquircleMaskIfOpaque = !isDirectIaPng,
                applyIosHighlight = false,
            )
            if (normalized != null) return@withContext normalized
        }
        null
    }

    private fun downloadBytes(url: String): ByteArray? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15")
            .build()
        return runCatching {
            activeClient().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.bytes()
            }
        }.getOrNull()
    }

    private fun lookupById(id: String, country: String): List<CandidateIcon> {
        val c = country.lowercase()
        val url = "https://itunes.apple.com/lookup?id=$id&country=$c"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15")
            .header("Accept-Language", if (c == "cn") "zh-CN,zh;q=0.9" else "en-US,en;q=0.9")
            .build()
        return runCatching {
            activeClient().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                val parsed = json.decodeFromString<ItunesResponse>(body)
                parsed.results
                    .filter { it.artworkUrl512 != null && it.kind == "software" }
                    .map {
                        CandidateIcon(
                            trackId = it.trackId,
                            trackName = it.trackName,
                            artistName = it.artistName,
                            bundleId = it.bundleId,
                            genre = it.primaryGenreName,
                            country = country.uppercase(),
                            artworkUrl512 = it.artworkUrl512.orEmpty(),
                            matchScore = 100,
                        )
                    }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Fetches App Store search results with retry + alternate CN storefront endpoint
     * so temporary HTTP 403/429 never causes a silent fallback to HK!
     */
    private suspend fun fetchSearchWithRetry(term: String, country: String, limit: Int): List<ItunesResult> {
        val c = country.lowercase()
        val encoded = URLEncoder.encode(term, "UTF-8")
        val clampedLimit = limit.coerceIn(1, 200)
        val endpoints = listOf(
            "https://itunes.apple.com/$c/search?term=$encoded&entity=software&limit=$clampedLimit",
            "https://itunes.apple.com/search?term=$encoded&country=$c&entity=software&limit=$clampedLimit",
        )
        val acceptLang = when (c) {
            "cn" -> "zh-CN,zh;q=0.9"
            "hk", "tw" -> "zh-Hant,zh;q=0.9"
            "jp" -> "ja-JP,ja;q=0.9"
            "kr" -> "ko-KR,ko;q=0.9"
            else -> "en-US,en;q=0.9"
        }

        var lastException: Exception? = null
        var anySuccess = false
        for ((idx, url) in endpoints.withIndex()) {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1")
                .header("Accept", "application/json")
                .header("Accept-Language", acceptLang)
                .build()

            val res = try {
                activeClient().newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        anySuccess = true
                        val body = resp.body?.string().orEmpty()
                        val parsed = json.decodeFromString<ItunesResponse>(body)
                        parsed.results.filter { it.artworkUrl512 != null && it.kind == "software" }
                    } else if (resp.code == 403 || resp.code == 429) {
                        lastException = IOException("HTTP ${resp.code}")
                        null // trigger retry on alternate endpoint
                    } else {
                        lastException = IOException("HTTP ${resp.code}")
                        emptyList()
                    }
                }
            } catch (e: Exception) {
                lastException = e
                null
            }

            if (res != null && (res.isNotEmpty() || idx == endpoints.lastIndex)) {
                return res
            }
            if (idx < endpoints.lastIndex) {
                delay(280L)
            }
        }
        if (!anySuccess && lastException != null) {
            throw lastException
        }
        return emptyList()
    }

    data class MatchSearchResult(
        val best: CandidateIcon?,
        val candidates: List<CandidateIcon>,
        val isDisputed: Boolean,
        val disputeReason: String,
    )

    companion object {
        val JIEJINGKU_REGIONS = setOf("cn", "us", "jp")
        const val VISUAL_MISMATCH_HARD = 42
        const val VISUAL_MISMATCH_BORDERLINE = 52
        const val VISUAL_MISMATCH_SHORT_QUERY = 56

        private val genericPackageTokens = setOf(
            "com", "cn", "net", "org", "io", "me", "tv", "cc", "co", "app", "apps",
            "android", "ios", "iphone", "ipad", "mobile", "client", "phone", "lite",
            "pro", "hd", "plus", "mini", "global", "international", "official", "main",
            "ui", "view", "chat", "music", "video", "news", "shop", "mall", "store",
            "market", "reader", "browser", "player", "map", "maps", "tool", "tools",
            "soft", "software", "tech", "studio", "team", "lab", "labs", "cloud",
        )

        /**
         * Detects reverse-DNS developer/product affinity between an Android packageName and an
         * iOS bundleId (e.g. `com.zhihu.android` <-> `com.zhihu.ios`, `com.spotify.music`).
         * Never penalizes non-matching IDs since many CN apps use distinct IDs per platform.
         */
        fun hasBundleIdAffinity(packageName: String, bundleId: String): Boolean {
            if (packageName.isBlank() || bundleId.isBlank()) return false
            val pNorm = packageName.lowercase()
            val bNorm = bundleId.lowercase()
            if (pNorm == bNorm) return true
            val pTokens = pNorm.split('.', '-', '_').filter { it.length >= 4 && it !in genericPackageTokens }.toSet()
            val bTokens = bNorm.split('.', '-', '_').filter { it.length >= 4 && it !in genericPackageTokens }.toSet()
            return pTokens.intersect(bTokens).isNotEmpty()
        }

        private fun candidateRankBase(cand: CandidateIcon, packageName: String, preferCnBonus: Boolean): Float {
            val cnBonus = if (preferCnBonus && cand.country == "CN") 6f else 0f
            val bundleBonus = if (hasBundleIdAffinity(packageName, cand.bundleId)) 8f else 0f
            return cand.matchScore + cnBonus + bundleBonus
        }

        private fun candidateRankScore(cand: CandidateIcon, packageName: String, preferCnBonus: Boolean): Float {
            val cnBonus = if (preferCnBonus && cand.country == "CN") 6f else 0f
            val bundleBonus = if (hasBundleIdAffinity(packageName, cand.bundleId)) 8f else 0f
            val vs = cand.visualScore
            val base = if (vs != null) cand.matchScore * 0.55f + vs * 0.45f else cand.matchScore.toFloat()
            val mismatchPenalty = if (vs != null && vs < VISUAL_MISMATCH_HARD) 18f else 0f
            return base + cnBonus + bundleBonus - mismatchPenalty
        }

        /** Always bypasses system HTTP/SOCKS proxies. */
        val DirectProxySelector: ProxySelector = object : ProxySelector() {
            override fun select(uri: URI?): List<Proxy> = listOf(Proxy.NO_PROXY)
            override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {}
        }

        /**
         * Creates a Coil-compatible OkHttpClient that bypasses the system proxy specifically for
         * Apple (`apple.com` / `mzstatic.com`) icon hosts when [shouldBypass] returns true.
         */
        fun createCoilClient(shouldBypass: () -> Boolean): OkHttpClient {
            val defaultSelector = ProxySelector.getDefault()
            return OkHttpClient.Builder()
                .proxySelector(
                    object : ProxySelector() {
                        override fun select(uri: URI?): List<Proxy> {
                            val host = uri?.host?.lowercase().orEmpty()
                            val isAppleHost = host.endsWith("mzstatic.com") || host.endsWith("apple.com")
                            if (shouldBypass() && isAppleHost) {
                                return listOf(Proxy.NO_PROXY)
                            }
                            return defaultSelector?.select(uri) ?: listOf(Proxy.NO_PROXY)
                        }

                        override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
                            defaultSelector?.connectFailed(uri, sa, ioe)
                        }
                    },
                )
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(16, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }
        private val suffixPenaltyWords = listOf(
            "云盘", "网盘", "极速版", "精简版", "企业版", "专业版", "商户版", "商家版",
            "车主版", "司机端", "平板版", "pad", "hd", "lite", "pro", "mini", "plus",
            "校园", "儿童", "青少年", "营业厅助手", "宽带", "和彩云", "国际版",
        )

        /**
         * Parenthesis-aware exact/prefix scoring:
         * - `"中国移动"` vs `"中国移动（手机营业厅）"` -> primary `"中国移动"` == `"中国移动"` => **100**!
         * - `"中国移动"` vs `"中国移动云盘-全民不限速"` -> primary `"中国移动云盘"` has extra attached suffix `"云盘"` => **72**!
         */
        fun computeMatchScore(queryRaw: String, titleRaw: String): Int {
            val q = normalize(stripParentheticals(queryRaw))
            val tFull = normalize(titleRaw)
            val tPrimaryRaw = extractPrimaryTitle(titleRaw)
            val tPrimary = normalize(tPrimaryRaw)
            if (q.isEmpty() || tFull.isEmpty()) return 0

            if (q == tPrimary) return 100
            if (q == tFull) return 100

            // Check if candidate appends a distinct product-line word directly after query
            if (tPrimary.startsWith(q) && tPrimary.length > q.length) {
                val remainder = tPrimary.removePrefix(q)
                val qContainsRem = normalize(queryRaw).contains(remainder)
                val isSubProduct = !qContainsRem && suffixPenaltyWords.any { remainder.contains(it, ignoreCase = true) }
                if (isSubProduct) {
                    return 68
                }
                val ratio = q.length.toFloat() / tPrimary.length
                return (74 + (ratio * 18)).toInt().coerceIn(72, 92)
            }

            if (q.startsWith(tPrimary) && tPrimary.length >= 2) {
                val ratio = tPrimary.length.toFloat() / q.length
                return (70 + (ratio * 18)).toInt().coerceIn(68, 88)
            }

            if (tFull.startsWith(q)) {
                return 82
            }
            if (tFull.contains(q)) {
                val ratio = q.length.toFloat() / tFull.length.coerceAtLeast(1)
                return (58 + (ratio * 22)).toInt().coerceIn(55, 78)
            }

            val dist = levenshtein(q, tPrimary.ifEmpty { tFull })
            val maxLen = max(q.length, tPrimary.ifEmpty { tFull }.length)
            val levScore = ((1f - dist.toFloat() / maxLen) * 80f).toInt()
            val qSet = q.toSet()
            val tSet = tFull.toSet()
            val overlap = qSet.intersect(tSet).size.toFloat() / qSet.size.coerceAtLeast(1)
            val overlapScore = (overlap * 60f).toInt()
            return max(levScore, overlapScore).coerceIn(0, 82)
        }

        private fun stripParentheticals(s: String): String {
            return s.replace(Regex("[（(\\[【][^）)\\]】]*[）)\\]】]"), " ").trim()
        }

        private fun extractPrimaryTitle(raw: String): String {
            val noParen = stripParentheticals(raw)
            return noParen
                .substringBefore("-")
                .substringBefore("–")
                .substringBefore("—")
                .substringBefore("：")
                .substringBefore(":")
                .substringBefore("·")
                .substringBefore("|")
                .substringBefore("｜")
                .trim()
        }

        private fun normalize(s: String): String {
            return s.lowercase()
                .replace(Regex("[\\s\\-_·•()（）\\[\\]【】!！?？.,，。:：/|｜]"), "")
                .trim()
        }

        private fun levenshtein(a: String, b: String): Int {
            val m = a.length
            val n = b.length
            if (m == 0) return n
            if (n == 0) return m
            val dp = IntArray(n + 1) { it }
            for (i in 1..m) {
                var prev = dp[0]
                dp[0] = i
                for (j in 1..n) {
                    val temp = dp[j]
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prev + cost)
                    prev = temp
                }
            }
            return dp[n]
        }
    }
}
