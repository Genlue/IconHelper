package com.iconhelper.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

data class BuiltinIconEntry(
    val key: String,
    val label: String,
    val lightBlobId: String,
    val darkBlobId: String?,
    val isExactMatch: Boolean = false,
) {
    val hasDark: Boolean get() = !darkBlobId.isNullOrBlank()
}

/**
 * Offline built-in icon pack built directly from the user's reference theme source
 * (`遇见ios27Genlue自改10.9/icons`):
 * - 2,114 unique package & activity keys (including split Dialer `com.android.contacts.activities.TwelveKeyDialer`)
 * - 1,541 keys include BOTH light (`1.png`) and dark (`2.png`) full-resolution variants
 * - Stored deduplicated as lossless-alpha WebP q=90 inside `assets/builtin_icons/pack.zip` (28 MB)
 *   and lazily extracted once to `filesDir/builtin_pack_v1.zip` for <1ms random access via [ZipFile].
 */
object BuiltinIconSource {

    private const val INDEX_ASSET = "builtin_icons/index.json"
    private const val PACK_ASSET = "builtin_icons/pack.zip"
    private const val PACK_CACHE_NAME = "builtin_pack_v1.zip"

    private val mutex = Mutex()
    private val previewCache = object : LruCache<String, Bitmap>(96) {}

    @Volatile
    private var indexCache: Map<String, Pair<String, String?>>? = null

    @Volatile
    private var packZipFile: ZipFile? = null

    private suspend fun ensureIndex(context: Context): Map<String, Pair<String, String?>> =
        indexCache ?: mutex.withLock {
            indexCache?.let { return@withLock it }
            withContext(Dispatchers.IO) {
                val raw = runCatching {
                    context.assets.open(INDEX_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
                }.getOrElse { "{}" }
                val map = LinkedHashMap<String, Pair<String, String?>>(2400)
                runCatching {
                    val obj = Json.parseToJsonElement(raw).jsonObject
                    for ((key, value) in obj) {
                        val arr = value.jsonArray
                        val light = arr.getOrNull(0)?.jsonPrimitive?.content.orEmpty()
                        val dark = arr.getOrNull(1)?.jsonPrimitive?.content?.ifBlank { null }
                        if (light.isNotBlank()) {
                            map[key] = light to dark
                        }
                    }
                }
                indexCache = map
                map
            }
        }

    private suspend fun ensurePackFile(context: Context): ZipFile? = withContext(Dispatchers.IO) {
        packZipFile?.let { return@withContext it }
        mutex.withLock {
            packZipFile?.let { return@withLock it }
            val target = File(context.filesDir, PACK_CACHE_NAME)
            val expectedLen = runCatching {
                context.assets.openFd(PACK_ASSET).use { it.length }
            }.getOrDefault(-1L)
            val needsCopy = !target.exists() || target.length() == 0L ||
                (expectedLen > 0L && target.length() != expectedLen)
            if (needsCopy) {
                // Clean any older versioned builtin pack caches
                context.filesDir.listFiles { f ->
                    f.isFile && f.name.startsWith("builtin_pack_") && f.name != PACK_CACHE_NAME
                }?.forEach { it.delete() }
                val tmp = File(context.filesDir, "$PACK_CACHE_NAME.tmp")
                runCatching {
                    context.assets.open(PACK_ASSET).use { input ->
                        FileOutputStream(tmp).use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                        }
                    }
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                }.onFailure {
                    tmp.delete()
                    return@withLock null
                }
            }
            val zf = runCatching { ZipFile(target) }.getOrNull() ?: return@withLock null
            packZipFile = zf
            zf
        }
    }

    suspend fun totalCount(context: Context): Int = ensureIndex(context).size

    suspend fun findExact(
        context: Context,
        key: String,
        displayLabel: String = "",
    ): BuiltinIconEntry? {
        val index = ensureIndex(context)
        val direct = index[key]
        if (direct != null) {
            return BuiltinIconEntry(
                key = key,
                label = displayLabel.ifBlank { friendlyLabel(key) },
                lightBlobId = direct.first,
                darkBlobId = direct.second,
                isExactMatch = true,
            )
        }
        // Check known alias keys (e.g. Dialer <-> Phone / incallui / telecom)
        val fallbacks = SystemAppAliases.builtinFallbackKeysFor(key)
        for (alt in fallbacks) {
            val hit = index[alt] ?: continue
            return BuiltinIconEntry(
                key = alt,
                label = displayLabel.ifBlank { friendlyLabel(alt) },
                lightBlobId = hit.first,
                darkBlobId = hit.second,
                isExactMatch = true,
            )
        }
        return null
    }

    suspend fun search(
        context: Context,
        query: String,
        preferredKey: String = "",
        installedLabels: Map<String, String> = emptyMap(),
        limit: Int = 40,
    ): List<BuiltinIconEntry> = withContext(Dispatchers.Default) {
        val index = ensureIndex(context)
        val q = query.trim().lowercase()
        val exactKeys = buildSet {
            if (preferredKey.isNotBlank()) {
                add(preferredKey)
                addAll(SystemAppAliases.builtinFallbackKeysFor(preferredKey))
            }
        }

        val scored = mutableListOf<Pair<Int, BuiltinIconEntry>>()
        for ((key, pair) in index) {
            val label = installedLabels[key] ?: friendlyLabel(key)
            val isExact = exactKeys.contains(key)
            val keyLower = key.lowercase()
            val labelLower = label.lowercase()

            val score = when {
                isExact -> 1000
                q.isEmpty() -> 0
                keyLower == q -> 950
                labelLower == q -> 900
                labelLower.startsWith(q) -> 760
                keyLower.startsWith(q) -> 720
                labelLower.contains(q) -> 600
                keyLower.contains(q) -> 500
                else -> -1
            }
            if (score >= 0) {
                scored += score to BuiltinIconEntry(
                    key = key,
                    label = label,
                    lightBlobId = pair.first,
                    darkBlobId = pair.second,
                    isExactMatch = isExact,
                )
            }
        }

        scored.sortWith(
            compareByDescending<Pair<Int, BuiltinIconEntry>> { it.first }
                .thenByDescending { it.second.hasDark }
                .thenBy { it.second.key },
        )
        scored.take(limit).map { it.second }
    }

    suspend fun loadPreviewBitmap(
        context: Context,
        blobId: String,
        maxSize: Int = 160,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val cacheKey = "$blobId@$maxSize"
        previewCache.get(cacheKey)?.let { if (!it.isRecycled) return@withContext it }
        val bytes = readBlobBytes(context, blobId) ?: return@withContext null
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
        val out = if (bmp.width > maxSize || bmp.height > maxSize) {
            Bitmap.createScaledBitmap(bmp, maxSize, maxSize, true).also {
                if (it !== bmp) bmp.recycle()
            }
        } else {
            bmp
        }
        previewCache.put(cacheKey, out)
        out
    }

    suspend fun loadLightPngBytes(context: Context, entry: BuiltinIconEntry): ByteArray? =
        loadBlobAsPng(context, entry.lightBlobId)

    suspend fun loadDarkPngBytes(context: Context, entry: BuiltinIconEntry): ByteArray? =
        entry.darkBlobId?.let { loadBlobAsPng(context, it) }

    private suspend fun loadBlobAsPng(context: Context, blobId: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val raw = readBlobBytes(context, blobId) ?: return@withContext null
            val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return@withContext null
            try {
                ImageProcessor.encodePng(bmp)
            } finally {
                bmp.recycle()
            }
        }

    private suspend fun readBlobBytes(context: Context, blobId: String): ByteArray? {
        val zf = ensurePackFile(context) ?: return null
        return runCatching {
            val entry = zf.getEntry("b/$blobId.webp") ?: return null
            zf.getInputStream(entry).use { it.readBytes() }
        }.getOrNull()
    }

    private fun friendlyLabel(key: String): String {
        SystemAppAliases.friendlyLabelFor(key)?.let { return it }
        val tail = key.substringAfterLast('.')
        return if (tail.equals("MainActivity", ignoreCase = true) || tail.equals("SplashActivity", ignoreCase = true)) {
            key.substringBeforeLast('.')
        } else {
            tail
        }
    }
}
