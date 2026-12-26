package com.iconhelper.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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
    val isExactMatch: Boolean = false,
)

/**
 * Offline built-in icon pack built directly from the user's reference theme source
 * (`遇见ios27Genlue自改10.9/icons`):
 * - 2,114 unique package & activity keys (including split Dialer `com.android.contacts.activities.TwelveKeyDialer`)
 * - Light-mode single-icon only (dual-mode / dark variants intentionally disabled)
 * - Stored deduplicated as lossless-alpha WebP q=90 inside `assets/builtin_icons/pack.zip` (28 MB)
 *   and lazily extracted once to `filesDir/builtin_pack_v1.zip` for <1ms random access via [ZipFile].
 */
object BuiltinIconSource {

    private const val TAG = "BuiltinIconSource"
    private const val INDEX_ASSET = "builtin_icons/index.json"
    private const val PACK_ASSET = "builtin_icons/pack.zip"
    private const val PACK_CACHE_NAME = "builtin_pack_v1.zip"

    private val indexMutex = Mutex()
    private val packMutex = Mutex()
    private val previewCache = object : LruCache<String, Bitmap>(96) {}

    @Volatile
    private var indexCache: Map<String, String>? = null

    @Volatile
    private var packZipFile: ZipFile? = null

    suspend fun warmUp(context: Context) {
        val appCtx = context.applicationContext
        ensureIndex(appCtx)
        ensurePackFile(appCtx)
    }

    private suspend fun ensureIndex(context: Context): Map<String, String> =
        indexCache?.takeIf { it.isNotEmpty() } ?: indexMutex.withLock {
            indexCache?.takeIf { it.isNotEmpty() }?.let { return@withLock it }
            withContext(Dispatchers.IO + NonCancellable) {
                val appCtx = context.applicationContext
                val raw = runCatching {
                    appCtx.assets.open(INDEX_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
                }.onFailure {
                    Log.e(TAG, "Failed to read $INDEX_ASSET", it)
                }.getOrNull() ?: return@withContext emptyMap()
                val map = LinkedHashMap<String, String>(2400)
                runCatching {
                    val obj = Json.parseToJsonElement(raw).jsonObject
                    for ((key, value) in obj) {
                        val arr = value.jsonArray
                        val light = arr.getOrNull(0)?.jsonPrimitive?.content.orEmpty()
                        if (light.isNotBlank()) {
                            map[key] = light
                        }
                    }
                }.onFailure {
                    Log.e(TAG, "Failed to parse $INDEX_ASSET", it)
                }
                if (map.isNotEmpty()) {
                    indexCache = map
                }
                map
            }
        }

    private suspend fun ensurePackFile(context: Context): ZipFile? =
        packZipFile ?: packMutex.withLock {
            packZipFile?.let { return@withLock it }
            // Run extraction non-cancellably so closing the sheet or switching tabs mid-copy
            // never aborts initialization or leaves the pack unextracted.
            withContext(Dispatchers.IO + NonCancellable) {
                val appCtx = context.applicationContext
                val target = File(appCtx.filesDir, PACK_CACHE_NAME)
                val expectedLen = runCatching {
                    appCtx.assets.openFd(PACK_ASSET).use { it.length }
                }.getOrDefault(-1L)

                repeat(2) { attempt ->
                    val needsCopy = attempt > 0 || !target.exists() || target.length() == 0L ||
                        (expectedLen > 0L && target.length() != expectedLen)
                    if (needsCopy) {
                        appCtx.filesDir.listFiles { f ->
                            f.isFile && f.name.startsWith("builtin_pack_") && f.name != PACK_CACHE_NAME
                        }?.forEach { it.delete() }
                        if (attempt > 0 && target.exists()) {
                            target.delete()
                        }
                        val tmp = File(appCtx.filesDir, "$PACK_CACHE_NAME.tmp")
                        val copied = runCatching {
                            appCtx.assets.open(PACK_ASSET).use { input ->
                                FileOutputStream(tmp).use { output ->
                                    input.copyTo(output, bufferSize = 64 * 1024)
                                    output.flush()
                                }
                            }
                            if (!tmp.renameTo(target)) {
                                tmp.copyTo(target, overwrite = true)
                                tmp.delete()
                            }
                            true
                        }.onFailure {
                            Log.e(TAG, "Failed to extract $PACK_ASSET (attempt ${attempt + 1})", it)
                            tmp.delete()
                        }.getOrDefault(false)
                        if (!copied) return@repeat
                    }
                    val zf = runCatching {
                        ZipFile(target).also {
                            if (it.size() <= 0) {
                                it.close()
                                error("Empty builtin pack zip")
                            }
                        }
                    }.onFailure {
                        Log.e(TAG, "Failed to open $PACK_CACHE_NAME (attempt ${attempt + 1})", it)
                    }.getOrNull()
                    if (zf != null) {
                        packZipFile = zf
                        return@withContext zf
                    }
                }
                null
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
                lightBlobId = direct,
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
                lightBlobId = hit,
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
        for ((key, lightBlobId) in index) {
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
                    lightBlobId = lightBlobId,
                    isExactMatch = isExact,
                )
            }
        }

        scored.sortWith(
            compareByDescending<Pair<Int, BuiltinIconEntry>> { it.first }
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

    suspend fun loadLightPngBytes(
        context: Context,
        entry: BuiltinIconEntry,
        applyEdgeGloss: Boolean = true,
    ): ByteArray? = loadBlobAsPng(context, entry.lightBlobId, applyEdgeGloss)

    private suspend fun loadBlobAsPng(
        context: Context,
        blobId: String,
        applyEdgeGloss: Boolean,
    ): ByteArray? =
        withContext(Dispatchers.IO) {
            val raw = readBlobBytes(context, blobId) ?: return@withContext null
            val opts = BitmapFactory.Options().apply {
                inMutable = applyEdgeGloss
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size, opts) ?: return@withContext null
            var work = bmp
            try {
                if (applyEdgeGloss) {
                    if (!work.isMutable) {
                        work = bmp.copy(Bitmap.Config.ARGB_8888, true)
                    }
                    ImageProcessor.applyEdgeGlossInPlace(work)
                }
                ImageProcessor.encodePng(work)
            } finally {
                if (work !== bmp) work.recycle()
                bmp.recycle()
            }
        }

    private suspend fun readBlobBytes(context: Context, blobId: String): ByteArray? {
        repeat(2) { attempt ->
            val zf = ensurePackFile(context) ?: return null
            val bytes = runCatching {
                synchronized(zf) {
                    val entry = zf.getEntry("b/$blobId.webp") ?: return@synchronized null
                    zf.getInputStream(entry).use { it.readBytes() }
                }
            }.onFailure {
                Log.w(TAG, "Read blob $blobId failed (attempt ${attempt + 1}), reopening pack", it)
                packZipFile = null
            }.getOrNull()
            if (bytes != null) return bytes
        }
        return null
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
