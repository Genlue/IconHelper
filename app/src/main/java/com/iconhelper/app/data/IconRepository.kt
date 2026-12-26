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
 * - `files/icon_workspace/<packageName>.png`: active 1024px official rounded PNGs
 * - `files/workspace_store.json`: config, lock flags ("不动"), manual badge overrides, custom aliases, theme metadata
 */
class IconRepository(private val context: Context) {

    val workspaceDir: File = File(context.filesDir, "icon_workspace").apply { mkdirs() }
    private val storeFile: File = File(context.filesDir, "workspace_store.json")
    private val mutex = Mutex()

    private val json = Json {
        prettyPrint = true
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
                val tmp = File(context.filesDir, "workspace_store.json.tmp")
                tmp.writeText(json.encodeToString(WorkspaceStore.serializer(), updated), Charsets.UTF_8)
                if (!tmp.renameTo(storeFile)) {
                    storeFile.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                    tmp.delete()
                }
                updated
            }
        }

    fun iconFileFor(packageName: String): File = File(workspaceDir, "$packageName.png")

    fun existingIconPath(packageName: String): String? {
        val f = iconFileFor(packageName)
        return if (f.exists() && f.length() > 0L) f.absolutePath else null
    }

    suspend fun saveIconBytesAndAnalyze(
        packageName: String,
        pngBytes: ByteArray,
        sensitivity: Int,
    ): BadgeAnalysis = withContext(Dispatchers.IO) {
        val target = iconFileFor(packageName)
        ImageProcessor.savePngFile(target, pngBytes)
        BadgeDetector.analyzeFile(target, sensitivity)
    }

    suspend fun saveLocalImageUri(
        packageName: String,
        uri: Uri,
        applySquircleMask: Boolean,
        sensitivity: Int,
    ): BadgeAnalysis = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("无法读取所选图片")
        val png = ImageProcessor.decodeBytesToPng1024(
            bytes = raw,
            applySquircleMaskIfOpaque = applySquircleMask,
            applyIosHighlight = false,
        ) ?: throw IllegalStateException("无法解码图片，请选择 PNG/JPG/WebP 格式")
        saveIconBytesAndAnalyze(packageName, png, sensitivity)
    }

    suspend fun generateStyledFromInstalledApp(
        packageName: String,
        sensitivity: Int,
    ): BadgeAnalysis = withContext(Dispatchers.IO) {
        val png = ImageProcessor.renderInstalledAppAsIosPng1024(context, packageName)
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
    }

    fun listWorkspaceIconFiles(): Map<String, File> {
        val files = workspaceDir.listFiles { f -> f.isFile && f.extension.equals("png", ignoreCase = true) }
            ?: return emptyMap()
        return files.associateBy { it.nameWithoutExtension }
    }
}
