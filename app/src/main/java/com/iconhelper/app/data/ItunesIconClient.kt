package com.iconhelper.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

/**
 * Queries Apple's iTunes Search/Lookup API and mzstatic CDN using the exact same mechanism
 * as https://icon.yukonga.top/ (HQ-ICON):
 * - Platform: iOS (entity=software, kind=="software")
 * - Region: CN-first with automatic fallback to other regions
 * - Output: 1024px, official rounded corners (`1024x1024ia-100.png`), lossless PNG
 */
class ItunesIconClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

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

    /** Matches HQ-ICON `parseAppStoreInput`. */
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
        limit: Int = 12,
        compareName: String = query,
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

        val raw = fetchSearch(trimmed, country, limit)
        raw.map { result ->
            val artwork = result.artworkUrl512 ?: result.artworkUrl100.orEmpty()
            CandidateIcon(
                trackId = result.trackId,
                trackName = result.trackName,
                artistName = result.artistName,
                bundleId = result.bundleId,
                genre = result.primaryGenreName,
                country = country.uppercase(),
                artworkUrl512 = artwork,
                matchScore = computeMatchScore(compareName, result.trackName),
            )
        }.sortedByDescending { it.matchScore }
    }

    /**
     * CN-first multi-region search tailored for an Android app.
     */
    suspend fun searchForApp(
        appName: String,
        packageName: String,
        customAlias: String,
        preferCnFirst: Boolean = true,
        fallbackRegions: List<String> = listOf("us", "hk", "tw", "jp"),
    ): MatchSearchResult = withContext(Dispatchers.IO) {
        val rule = SystemAppAliases.ruleFor(packageName, appName)
        val primaryTerm = customAlias.ifBlank { rule?.searchTerm ?: appName }.trim()
        val compareTargets = listOfNotNull(
            customAlias.ifBlank { null },
            appName.ifBlank { null },
            rule?.searchTerm,
            rule?.fallbackTerm,
        ).distinct()

        // Direct preferred trackId shortcut for super-common CN apps (e.g. WeChat, Alipay, Bilibili)
        if (customAlias.isBlank() && rule?.preferredTrackId != null) {
            val direct = lookupById(rule.preferredTrackId.toString(), rule.preferredCountry)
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
                add(rule.preferredCountry)
            } else if (preferCnFirst) {
                add("cn")
            }
            addAll(fallbackRegions)
            add("cn")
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

        var bestSoFar: CandidateIcon? = null

        for (region in regions) {
            for (term in terms) {
                val results = runCatching { fetchSearch(term, region, 8) }.getOrDefault(emptyList())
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
                    if (existing == null || candidate.matchScore > existing.matchScore) {
                        collected[candidate.trackId] = candidate
                    }
                    if (bestSoFar == null || candidate.matchScore > bestSoFar.matchScore) {
                        bestSoFar = candidate
                    }
                }
                if ((bestSoFar?.matchScore ?: 0) >= 88 && (rule?.disputedHint == null || customAlias.isNotBlank())) {
                    break
                }
            }
            if ((bestSoFar?.matchScore ?: 0) >= 88 && (rule?.disputedHint == null || customAlias.isNotBlank())) {
                break
            }
        }

        // If known disputed app with suggested alternative terms, collect extra options too
        if (rule != null && rule.suggestedTerms.isNotEmpty() && collected.size < 6) {
            for (alt in rule.suggestedTerms.take(3)) {
                val altRes = runCatching { fetchSearch(alt, rule.preferredCountry, 2) }.getOrDefault(emptyList())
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

        val sorted = collected.values.sortedByDescending { it.matchScore }.take(12)
        val top = sorted.firstOrNull()

        val disputedHint = if (customAlias.isBlank()) rule?.disputedHint else null
        val isDisputed = when {
            disputedHint != null -> true
            top == null -> true
            top.matchScore < 68 -> true
            else -> false
        }
        val reason = when {
            disputedHint != null -> disputedHint
            top == null -> "App Store 各地区均未找到匹配结果"
            top.matchScore < 68 -> "最佳匹配「${top.trackName}」置信度较低（${top.matchScore}%），请人工确认"
            else -> ""
        }

        MatchSearchResult(
            best = top,
            candidates = sorted,
            isDisputed = isDisputed,
            disputeReason = reason,
        )
    }

    /**
     * Downloads the official 1024x1024 rounded PNG icon from Apple's CDN.
     * Prefers `1024x1024ia-100.png` (direct official rounded PNG), falls back to
     * `1024x1024ia-100.webp` (converted to PNG) and `1024x1024bb-100.png` (masked with HQ-ICON iOS squircle).
     */
    suspend fun downloadOfficialRoundedPng1024(candidate: CandidateIcon): ByteArray? = withContext(Dispatchers.IO) {
        for (url in candidate.downloadCandidates()) {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 16) IconHelper/1.0")
                .build()
            val bytes = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) null else resp.body?.bytes()
                }
            }.getOrNull() ?: continue

            if (bytes.isEmpty()) continue
            val isDirectIaPng = url.contains("1024x1024ia-100.png")
            val normalized = ImageProcessor.decodeBytesToPng1024(
                bytes = bytes,
                applySquircleMaskIfOpaque = !isDirectIaPng,
            )
            if (normalized != null) return@withContext normalized
        }
        null
    }

    private fun lookupById(id: String, country: String): List<CandidateIcon> {
        val url = "https://itunes.apple.com/lookup?id=$id&country=${country.lowercase()}"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 IconHelper/1.0")
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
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

    private fun fetchSearch(term: String, country: String, limit: Int): List<ItunesResult> {
        val encoded = URLEncoder.encode(term, "UTF-8")
        val url = "https://itunes.apple.com/search?term=$encoded&country=${country.lowercase()}&entity=software&limit=${limit.coerceIn(1, 200)}"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 IconHelper/1.0")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            val parsed = json.decodeFromString<ItunesResponse>(body)
            return parsed.results.filter { it.artworkUrl512 != null && it.kind == "software" }
        }
    }

    data class MatchSearchResult(
        val best: CandidateIcon?,
        val candidates: List<CandidateIcon>,
        val isDisputed: Boolean,
        val disputeReason: String,
    )

    companion object {
        fun computeMatchScore(queryRaw: String, titleRaw: String): Int {
            val q = normalize(queryRaw)
            val t = normalize(titleRaw)
            if (q.isEmpty() || t.isEmpty()) return 0
            if (q == t) return 100

            val tPrimary = normalize(titleRaw.substringBefore("-").substringBefore("–").substringBefore("—").substringBefore("：").substringBefore(":").substringBefore("·"))
            if (tPrimary.isNotEmpty() && q == tPrimary) return 96

            if (tPrimary.isNotEmpty() && (tPrimary.startsWith(q) || q.startsWith(tPrimary))) {
                val ratio = min(q.length, tPrimary.length).toFloat() / max(q.length, tPrimary.length)
                return (74 + (ratio * 20)).toInt().coerceIn(72, 94)
            }
            if (t.startsWith(q)) {
                return 86
            }
            if (t.contains(q)) {
                val ratio = q.length.toFloat() / t.length.coerceAtLeast(1)
                return (62 + (ratio * 24)).toInt().coerceIn(60, 84)
            }
            if (q.contains(tPrimary) && tPrimary.length >= 2) {
                return 70
            }

            // Character-level Jaccard / Dice overlap for Chinese & mixed names
            val dist = levenshtein(q, tPrimary.ifEmpty { t })
            val maxLen = max(q.length, tPrimary.ifEmpty { t }.length)
            val levScore = ((1f - dist.toFloat() / maxLen) * 85f).toInt()
            val qSet = q.toSet()
            val tSet = t.toSet()
            val overlap = qSet.intersect(tSet).size.toFloat() / qSet.size.coerceAtLeast(1)
            val overlapScore = (overlap * 65f).toInt()
            return max(levScore, overlapScore).coerceIn(0, 90)
        }

        private fun normalize(s: String): String {
            return s.lowercase()
                .replace(Regex("[\\s\\-_·•()（）\\[\\]【】!！?？.,，。:：/]"), "")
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
