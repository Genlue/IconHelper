package com.iconhelper.app.data

import android.content.Context
import android.net.Uri
import com.iconhelper.app.util.SquirclePath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/**
 * Reads & writes HyperOS / MIUI `.mtz` icon theme packages strictly matching the reference theme
 * (`遇见ios27Genlue自改10.9.mtz`):
 * - Outer `.mtz` ZIP (ZIP 2.0 via [SimpleZipWriter], NO data descriptor flag `0x0008`):
 *   - `description.xml` (UTF-8 no BOM, `<theme>`, `uiVersion`, `miuiAdapterVersion`, `zh_CN` nodes)
 *   - `plugin_config.xml`
 *   - `icons` (inner ZIP 2.0 archive):
 *     - `transform_config.xml` (iOS squircle ConfigIconMask + PointsMapping)
 *     - `res/` & `res/drawable-xxhdpi/<package_name>.png` (default 312×312 matching reference, or 512/1024)
 *     - `fancy_icons/` & `fancy_icons/<package_name>/` (manifest.xml + dual-mode assets)
 *   - `preview/` & `preview/preview_icons_0.jpg` (1080×2400) & `preview/preview_icons_small_0.jpg` (997×857)
 */
object MtzManager {

    private val validPkgRegex = Regex("^[A-Za-z0-9_.-]+$")

    data class ImportResult(
        val importedCount: Int,
        val skippedLockedCount: Int,
        val parsedTitle: String?,
        val parsedAuthor: String?,
        val parsedVersion: String?,
        val importedPackages: List<String>,
    )

    data class ExportResult(
        val iconCount: Int,
        val aliasEntryCount: Int,
        val sizeBytes: Long,
        val exportIconSize: Int,
    )

    suspend fun importMtz(
        context: Context,
        uri: Uri,
        workspaceDir: File,
        lockedPackages: Set<String>,
    ): ImportResult = withContext(Dispatchers.IO) {
        workspaceDir.mkdirs()
        var title: String? = null
        var author: String? = null
        var version: String? = null
        val tempIconsFile = File.createTempFile("import_icons_", ".zip", context.cacheDir)
        var hasIcons = false

        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("无法读取所选 MTZ 文件")

            // Stream outer MTZ entries so large packs (e.g. 172 MB `icons`) NEVER OOM the heap
            input.use { stream ->
                ZipInputStream(stream).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        val name = entry.name.replace('\\', '/').trimStart('/')
                        when {
                            name == "description.xml" -> {
                                val xml = zip.readBytes().toString(Charsets.UTF_8)
                                title = extractXmlTag(xml, "title")
                                author = extractXmlTag(xml, "author")
                                version = extractXmlTag(xml, "version")
                            }
                            name == "icons" -> {
                                FileOutputStream(tempIconsFile).use { fos ->
                                    zip.copyTo(fos, bufferSize = 64 * 1024)
                                }
                                hasIcons = tempIconsFile.length() > 0L
                            }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            }

            if (!hasIcons) {
                throw IllegalStateException("该 MTZ 中未找到 icons 图标模块")
            }

            var imported = 0
            var skippedLocked = 0
            val importedPackages = mutableListOf<String>()

            ZipFile(tempIconsFile).use { innerZip ->
                val toExtract = mutableListOf<Pair<String, String>>() // entryName to pkg
                val seenPkgs = hashSetOf<String>()
                val entries = innerZip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val name = entry.name.replace('\\', '/').trimStart('/')
                    if (name.startsWith("res/drawable") &&
                        (name.endsWith(".png", ignoreCase = true) || name.endsWith(".webp", ignoreCase = true)) &&
                        !name.endsWith(".9.png", ignoreCase = true)
                    ) {
                        val fileName = name.substringAfterLast('/')
                        val pkg = fileName.substringBeforeLast('.')
                        if (pkg.isNotBlank() && validPkgRegex.matches(pkg) && seenPkgs.add(pkg)) {
                            toExtract += name to pkg
                        }
                    }
                }

                // Parallelize file writing from ZipFile entries via thread-safe read into workspace
                val workers = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
                val sem = Semaphore(workers)
                val results = coroutineScope {
                    toExtract.map { (entryName, pkg) ->
                        async(Dispatchers.IO) {
                            if (lockedPackages.contains(pkg)) {
                                "LOCKED" to pkg
                            } else {
                                sem.withPermit {
                                    val entry = innerZip.getEntry(entryName) ?: return@withPermit "SKIP" to pkg
                                    val raw = innerZip.getInputStream(entry).use { it.readBytes() }
                                    if (raw.isNotEmpty()) {
                                        val outFile = File(workspaceDir, "$pkg.png")
                                        FileOutputStream(outFile).use { it.write(raw) }
                                        "OK" to pkg
                                    } else {
                                        "SKIP" to pkg
                                    }
                                }
                            }
                        }
                    }.awaitAll()
                }
                for ((status, pkg) in results) {
                    when (status) {
                        "OK" -> {
                            imported++
                            importedPackages += pkg
                        }
                        "LOCKED" -> skippedLocked++
                    }
                }
            }

            ImportResult(
                importedCount = imported,
                skippedLockedCount = skippedLocked,
                parsedTitle = title,
                parsedAuthor = author,
                parsedVersion = version,
                importedPackages = importedPackages,
            )
        } finally {
            tempIconsFile.delete()
        }
    }

    suspend fun exportMtz(
        context: Context,
        outputUri: Uri,
        metadata: ThemeMetadata,
        iconEntries: Map<String, File>,
        darkIconEntries: Map<String, File> = emptyMap(),
        packageAliases: Map<String, List<String>>,
        dynamicConfig: DynamicIconConfig = DynamicIconConfig(),
        exportIconSize: Int = 312,
    ): ExportResult = withContext(Dispatchers.IO) {
        val targetSize = exportIconSize.coerceIn(192, 1024)
        val validEntries = iconEntries
            .filter { (pkg, file) -> validPkgRegex.matches(pkg) && file.exists() && file.length() > 0L }
            .entries
            .sortedBy { it.key }

        val anySpecialEnabled = DynamicIconKind.entries.any { DynamicIconEngine.isKindEnabled(it, dynamicConfig) }
        if (validEntries.isEmpty() && !anySpecialEnabled) {
            throw IllegalStateException("当前没有可导出的图标，请先获取或替换图标")
        }

        val tempIconsZip = File.createTempFile("icons_pack_", ".zip", context.cacheDir)
        var aliasEntryCount = 0
        var writtenIconCount = 0

        try {
            // Prepare downscaled PNG bytes in parallel across CPU cores for fast export
            val cpuWorkers = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
            val sem = Semaphore(cpuWorkers)
            val preparedPngs: List<Pair<String, ByteArray>> = coroutineScope {
                validEntries.map { (pkg, file) ->
                    async(Dispatchers.Default) {
                        sem.withPermit {
                            val bytes = ImageProcessor.resizePngForExport(file, targetSize)
                            pkg to bytes
                        }
                    }
                }.awaitAll()
            }

            BufferedOutputStream(FileOutputStream(tempIconsZip), 64 * 1024).use { bos ->
                SimpleZipWriter(bos).use { izip ->
                    // Exact directory structure matching reference `icons` archive
                    izip.addDirectory("res/drawable-xxhdpi")
                    izip.addDirectory("fancy_icons")

                    // transform_config.xml (matches reference)
                    izip.addBytes(
                        "transform_config.xml",
                        buildTransformConfigXml().toByteArray(Charsets.UTF_8),
                        compress = true,
                    )

                    val writtenNames = hashSetOf<String>()
                    val lightBytesByPkg = HashMap<String, ByteArray>(preparedPngs.size)
                    // Write static icons + automatic default aliases (e.g. Dialer -> incallui/phone/telecom)
                    for ((pkg, pngBytes) in preparedPngs) {
                        if (pngBytes.isEmpty()) continue
                        lightBytesByPkg[pkg] = pngBytes
                        val primaryName = "res/drawable-xxhdpi/$pkg.png"
                        if (writtenNames.add(primaryName)) {
                            izip.addBytes(primaryName, pngBytes, compress = false)
                            writtenIconCount++
                        }
                        val aliases = (packageAliases[pkg].orEmpty() + SystemAppAliases.defaultExportAliases[pkg].orEmpty())
                            .map { it.trim().removeSuffix(".png") }
                            .filter { it.isNotEmpty() && validPkgRegex.matches(it) }
                            .distinct()
                        for (aliasPkg in aliases) {
                            val aliasEntry = "res/drawable-xxhdpi/$aliasPkg.png"
                            if (writtenNames.add(aliasEntry)) {
                                izip.addBytes(aliasEntry, pngBytes, compress = false)
                                aliasEntryCount++
                            }
                        }
                    }

                    // Write dual-mode fancy_icons/<pkg>/{1.png, 2.png, manifest.xml} for icons
                    // replaced from the built-in reference source (unless overridden by DynamicIconKind)
                    val dynamicPkgs = DynamicIconKind.entries
                        .filter { DynamicIconEngine.isKindEnabled(it, dynamicConfig) }
                        .flatMap { listOf(it.primaryPackage) + it.aliasPackages }
                        .toSet()

                    val validDarkEntries = darkIconEntries
                        .filter { (pkg, file) ->
                            validPkgRegex.matches(pkg) &&
                                !dynamicPkgs.contains(pkg) &&
                                lightBytesByPkg.containsKey(pkg) &&
                                file.exists() &&
                                file.length() > 0L
                        }
                    if (validDarkEntries.isNotEmpty()) {
                        val darkPrepared = coroutineScope {
                            validDarkEntries.entries.map { (pkg, file) ->
                                async(Dispatchers.Default) {
                                    sem.withPermit { pkg to ImageProcessor.resizePngForExport(file, targetSize) }
                                }
                            }.awaitAll()
                        }
                        val dualManifest = """<?xml version="1.0" encoding="UTF-8" standalone="no"?>
<Icon version="1" frameRate="0" width="$targetSize" height="$targetSize" screenWidth="1080">
    <Image x="0" y="0" w="$targetSize" h="$targetSize" src="1.png" visibility="#__darkmode==0"/>
    <Image x="0" y="0" w="$targetSize" h="$targetSize" src="2.png" visibility="#__darkmode==1"/>
</Icon>
""".toByteArray(Charsets.UTF_8)
                        for ((pkg, darkBytes) in darkPrepared) {
                            val lightBytes = lightBytesByPkg[pkg] ?: continue
                            if (darkBytes.isEmpty()) continue
                            izip.addDirectory("fancy_icons/$pkg")
                            val mName = "fancy_icons/$pkg/manifest.xml"
                            if (writtenNames.add(mName)) {
                                izip.addBytes(mName, dualManifest, compress = true)
                            }
                            val lName = "fancy_icons/$pkg/1.png"
                            if (writtenNames.add(lName)) {
                                izip.addBytes(lName, lightBytes, compress = false)
                            }
                            val dName = "fancy_icons/$pkg/2.png"
                            if (writtenNames.add(dName)) {
                                izip.addBytes(dName, darkBytes, compress = false)
                            }
                        }
                    }

                    // Write all enabled special system icons (`fancy_icons/<pkg>/` + static fallback)
                    for (kind in DynamicIconKind.entries) {
                        if (!DynamicIconEngine.isKindEnabled(kind, dynamicConfig)) continue
                        val files = DynamicIconEngine.buildFancyFiles(context, kind, dynamicConfig)
                        val pkgs = (listOf(kind.primaryPackage) +
                            kind.aliasPackages +
                            packageAliases[kind.primaryPackage].orEmpty())
                            .map { it.trim().removeSuffix(".png") }
                            .filter { it.isNotEmpty() && validPkgRegex.matches(it) }
                            .distinct()

                        for (pkg in pkgs) {
                            izip.addDirectory("fancy_icons/$pkg")
                            for ((rel, bytes) in files) {
                                val entryName = "fancy_icons/$pkg/$rel"
                                if (writtenNames.add(entryName)) {
                                    val isXml = rel.endsWith(".xml", ignoreCase = true)
                                    izip.addBytes(entryName, bytes, compress = isXml)
                                }
                            }
                        }

                        val fbRaw = DynamicIconEngine.renderPreviewPng1024(context, kind, dynamicConfig, darkMode = false)
                        if (fbRaw != null) {
                            val fbBytes = ImageProcessor.resizePngBytesForExport(fbRaw, targetSize)
                            for (pkg in pkgs) {
                                val fbName = "res/drawable-xxhdpi/$pkg.png"
                                if (writtenNames.add(fbName)) {
                                    izip.addBytes(fbName, fbBytes, compress = false)
                                    writtenIconCount++
                                }
                            }
                        }
                    }
                }
            }

            // Generate clean Miuix-neutral HyperOS preview images matching reference dimensions
            val previewFiles = validEntries.map { it.value }
            val preview0 = ImageProcessor.generatePreviewCollage(previewFiles, 1080, 2400, 4, 7)
            val previewSmall = ImageProcessor.generatePreviewCollage(
                previewFiles.drop(16).ifEmpty { previewFiles },
                997,
                857,
                4,
                3,
            )

            // Use "wt" to guarantee full truncation when overwriting an existing file
            val outputStream = context.contentResolver.openOutputStream(outputUri, "wt")
                ?: throw IllegalStateException("无法写入目标 MTZ 文件")

            var totalBytes = 0L
            outputStream.use { rawOut ->
                BufferedOutputStream(rawOut, 64 * 1024).use { bos ->
                    SimpleZipWriter(bos).use { ozip ->
                        ozip.addDirectory("preview")
                        ozip.addBytes(
                            "description.xml",
                            buildDescriptionXml(metadata).toByteArray(Charsets.UTF_8),
                            compress = true,
                        )
                        ozip.addBytes(
                            "plugin_config.xml",
                            buildPluginConfigXml().toByteArray(Charsets.UTF_8),
                            compress = true,
                        )
                        // Store inner `icons` ZIP directly (zero double-compression, zero data descriptor!)
                        ozip.addFileStored("icons", tempIconsZip)
                        ozip.addBytes("preview/preview_icons_0.jpg", preview0, compress = false)
                        ozip.addBytes("preview/preview_icons_small_0.jpg", previewSmall, compress = false)
                        ozip.close()
                        totalBytes = ozip.bytesWritten
                    }
                }
            }

            ExportResult(
                iconCount = writtenIconCount,
                aliasEntryCount = aliasEntryCount,
                sizeBytes = totalBytes,
                exportIconSize = targetSize,
            )
        } finally {
            tempIconsZip.delete()
        }
    }

    internal fun buildDescriptionXml(meta: ThemeMetadata): String {
        val safeTitle = cdata(meta.title.ifBlank { "iOS 图标精选" })
        val safeAuthor = cdata(meta.author.ifBlank { "IconHelper" })
        val safeDesigner = cdata(meta.designer.ifBlank { meta.author.ifBlank { "IconHelper" } })
        val safeVersion = cdata(meta.version.ifBlank { "1.0" })
        val safeDesc = cdata(meta.description)
        return """<?xml version="1.0" encoding="UTF-8" standalone="no"?>
<theme>
<version>$safeVersion</version>
<uiVersion>${meta.uiVersion}</uiVersion>
<author>$safeAuthor</author>
<designer>$safeDesigner</designer>
<title>$safeTitle</title>
<description>$safeDesc</description>
<authors>
<author locale="zh_CN">$safeAuthor</author>
</authors>
<designers>
<designer locale="zh_CN">$safeDesigner</designer>
</designers>
<titles>
<title locale="zh_CN">$safeTitle</title>
</titles>
<descriptions>
<description locale="zh_CN">$safeDesc</description>
</descriptions>
<miuiAdapterVersion>${meta.miuiAdapterVersion.trim().ifBlank { "18.0" }}</miuiAdapterVersion>
</theme>"""
    }

    internal fun buildPluginConfigXml(): String = """<?xml version="1.0" encoding="utf-8"?>

<PluginConfig>
  <iconCalendar/>
  <iconClock/>
  <iconWeather/>
  <lockscreen></lockscreen>
  <desktopClock/>
  <desktopWallpaper/>
</PluginConfig>
"""

    internal fun buildTransformConfigXml(): String =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\r\n" +
            "<IconTransform>\r\n" +
            "    <Config name=\"SupportLayerIcon\" value=\"false\" />\r\n" +
            "    <Config name=\"UseDynamicIcon\" value=\"false\" />\r\n" +
            "    <Config name=\"ConfigIconMask\" value=\"${SquirclePath.HYPEROS_TRANSFORM_MASK}\" />\r\n" +
            "    <PointsMapping>\r\n" +
            "        <Point fromX=\"0\" fromY=\"0\" toX=\"-4\" toY=\"-4\"/>\r\n" +
            "        <Point fromX=\"0\" fromY=\"90\" toX=\"-4\" toY=\"94\"/>\r\n" +
            "        <Point fromX=\"90\" fromY=\"90\" toX=\"94\" toY=\"94\"/>\r\n" +
            "        <Point fromX=\"90\" fromY=\"0\" toX=\"94\" toY=\"-4\"/>\r\n" +
            "    </PointsMapping>\r\n" +
            "</IconTransform>\r\n"

    private fun cdata(value: String): String = "<![CDATA[${value.replace("]]>", "]]]]><![CDATA[>")}]]>"

    private fun extractXmlTag(xml: String, tag: String): String? {
        val pattern = Regex("<$tag>(?:<!\\[CDATA\\[(.*?)]]>|(.*?))</$tag>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val match = pattern.find(xml) ?: return null
        return (match.groupValues[1].ifEmpty { match.groupValues[2] }).trim().ifEmpty { null }
    }
}
