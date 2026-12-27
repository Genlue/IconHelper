package com.iconhelper.app.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Local persistent store for the icon workspace:
 * - `files/icon_workspace/<packageName>.png`: active 1024px master PNGs
 * - `files/workspace_store.json`: config, lock flags, manual badge overrides, custom aliases, transforms, metadata
 */
class IconRepository(private val context: Context) {

    val workspaceDir: File = File(context.filesDir, "icon_workspace").apply { mkdirs() }
    val darkWorkspaceDir: File = File(context.filesDir, "icon_workspace_dark").apply { mkdirs() }
    private val storeFile: File = File(context.filesDir, "workspace_store.json")
    private val mutex = Mutex()

    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var cache: WorkspaceStore? = null

    suspend fun loadStore(): WorkspaceStore = withContext(Dispatchers.IO) {
        mutex.withLock {
            cache?.let { return@withLock it }
            val loaded = if (storeFile.exists()) {
                runCatching {
                    json.decodeFromString<WorkspaceStore>(storeFile.readText(Charsets.UTF_8))
                }.getOrElse { WorkspaceStore() }
            } else {
                WorkspaceStore()
            }
            cache = loaded
            loaded
        }
    }

    suspend fun updateStore(transform: (WorkspaceStore) -> WorkspaceStore): WorkspaceStore =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val current = cache ?: if (storeFile.exists()) {
                    runCatching {
                        json.decodeFromString<WorkspaceStore>(storeFile.readText(Charsets.UTF_8))
                    }.getOrElse { WorkspaceStore() }
                } else {
                    WorkspaceStore()
                }
                val updated = transform(current)
                cache = updated
                persistLocked(updated)
                updated
            }
        }

    /** Applies a batch of record mutations with only ONE disk serialization write. */
    suspend fun batchUpdateRecords(updates: Map<String, (IconMetaRecord?) -> IconMetaRecord>): WorkspaceStore =
        withContext(Dispatchers.IO) {
            if (updates.isEmpty()) return@withContext loadStore()
            mutex.withLock {
                val current = cache ?: WorkspaceStore()
                val newMap = current.records.toMutableMap()
                for ((pkg, fn) in updates) {
                    newMap[pkg] = fn(newMap[pkg])
                }
                val updated = current.copy(records = newMap)
                cache = updated
                persistLocked(updated)
                updated
            }
        }

    private fun persistLocked(store: WorkspaceStore) {
        val tmp = File(context.filesDir, "workspace_store.json.tmp")
        tmp.writeText(json.encodeToString(WorkspaceStore.serializer(), store), Charsets.UTF_8)
        if (!tmp.renameTo(storeFile)) {
            storeFile.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmp.delete()
        }
    }

    fun iconFileFor(packageName: String): File = File(workspaceDir, "$packageName.png")

    fun darkIconFileFor(packageName: String): File = File(darkWorkspaceDir, "$packageName.png")

    fun existingIconPath(packageName: String): String? {
        val f = iconFileFor(packageName)
        return if (f.exists() && f.length() > 0L) f.absolutePath else null
    }

    suspend fun saveIconBytesAndAnalyze(
        packageName: String,
        pngBytes: ByteArray,
        sensitivity: Int,
        clearDarkVariant: Boolean = true,
    ): BadgeAnalysis = withContext(Dispatchers.IO) {
        val target = iconFileFor(packageName)
        ImageProcessor.savePngFile(target, pngBytes)
        if (clearDarkVariant) {
            deleteDarkIconFile(packageName)
        }
        BadgeDetector.analyzeFile(target, sensitivity)
    }

    suspend fun saveBuiltinIcon(
        packageName: String,
        lightPngBytes: ByteArray,
        sensitivity: Int,
    ): BadgeAnalysis = withContext(Dispatchers.IO) {
        val target = iconFileFor(packageName)
        ImageProcessor.savePngFile(target, lightPngBytes)
        // Always single light-mode: remove any legacy dark variant left by earlier versions
        deleteDarkIconFile(packageName)
        BadgeDetector.analyzeFile(target, sensitivity)
    }

    suspend fun clearLegacyDarkVariants() = withContext(Dispatchers.IO) {
        darkWorkspaceDir.listFiles()?.forEach { f ->
            if (f.isFile) f.delete()
        }
    }

    /**
     * Deletes all adapted icon files and clears all per-app adaptation records
     * (locks, manual picks, disputed states, badge overrides, aliases, MTZ leftovers)
     * while preserving global app configuration (search source, gloss settings, theme metadata, appearance).
     */
    suspend fun clearAllAdaptationData(): WorkspaceStore = withContext(Dispatchers.IO) {
        mutex.withLock {
            workspaceDir.listFiles()?.forEach { f ->
                if (f.isFile) f.delete()
            }
            darkWorkspaceDir.listFiles()?.forEach { f ->
                if (f.isFile) f.delete()
            }
            val current = cache ?: if (storeFile.exists()) {
                runCatching {
                    json.decodeFromString<WorkspaceStore>(storeFile.readText(Charsets.UTF_8))
                }.getOrElse { WorkspaceStore() }
            } else {
                WorkspaceStore()
            }
            val cleanedConfig = current.config.copy(
                lastMtzName = "",
                lastMtzCount = 0,
            )
            val updated = WorkspaceStore(config = cleanedConfig, records = emptyMap())
            cache = updated
            persistLocked(updated)
            updated
        }
    }

    suspend fun saveLocalImageUri(
        packageName: String,
        uri: Uri,
        transform: LocalIconTransform,
        sensitivity: Int,
    ): BadgeAnalysis = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("无法读取所选图片")
        val decoded = android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.size)
            ?: throw IllegalStateException("无法解码图片，请选择 PNG/JPG/WebP 格式")
        val rendered = try {
            ImageProcessor.renderBitmapWithTransform(decoded, transform, ImageProcessor.TARGET_SIZE)
        } finally {
            decoded.recycle()
        }
        val png = try {
            ImageProcessor.encodePng(rendered)
        } finally {
            rendered.recycle()
        }
        saveIconBytesAndAnalyze(packageName, png, sensitivity)
    }

    suspend fun generateStyledFromInstalledApp(
        packageName: String,
        transform: LocalIconTransform,
        sensitivity: Int,
    ): BadgeAnalysis = withContext(Dispatchers.IO) {
        val png = ImageProcessor.renderInstalledAppAsIosPng1024(context, packageName, transform)
            ?: throw IllegalStateException("无法提取本机应用图标")
        saveIconBytesAndAnalyze(packageName, png, sensitivity)
    }

    suspend fun saveDynamicPreview(
        packageName: String,
        kind: DynamicIconKind,
        cfg: DynamicIconConfig,
    ) = withContext(Dispatchers.IO) {
        val png = DynamicIconEngine.renderPreviewPng1024(context, kind, cfg, darkMode = false)
            ?: return@withContext
        ImageProcessor.savePngFile(iconFileFor(packageName), png)
    }

    fun deleteIconFile(packageName: String) {
        val f = iconFileFor(packageName)
        if (f.exists()) f.delete()
        deleteDarkIconFile(packageName)
    }

    fun deleteDarkIconFile(packageName: String) {
        val df = darkIconFileFor(packageName)
        if (df.exists()) df.delete()
    }

    fun listWorkspaceIconFiles(): Map<String, File> {
        val files = workspaceDir.listFiles { f -> f.isFile && f.extension.equals("png", ignoreCase = true) }
            ?: return emptyMap()
        return files.associateBy { it.nameWithoutExtension }
    }

    fun listDarkIconFiles(): Map<String, File> {
        val files = darkWorkspaceDir.listFiles { f -> f.isFile && f.extension.equals("png", ignoreCase = true) }
            ?: return emptyMap()
        return files.associateBy { it.nameWithoutExtension }
    }
}
