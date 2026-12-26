package com.iconhelper.app.data

import android.content.Context
import android.net.Uri
import com.iconhelper.app.util.SquirclePath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Reads & writes HyperOS 4 `.mtz` icon theme packages matching the reference structure:
 * - Outer `.mtz` ZIP:
 *   - `description.xml` (uiVersion=120, miuiAdapterVersion=18.0, localizedzh_CN nodes)
 *   - `plugin_config.xml`
 *   - `icons` (inner ZIP archive):
 *     - `transform_config.xml` (iOS squircle ConfigIconMask + PointsMapping)
 *     - `res/drawable-xxhdpi/<package_name>.png` (1024px official rounded PNG)
 *   - `preview/preview_icons_0.jpg`, `preview/preview_icons_small_0.jpg`
 */
object MtzManager {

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
    )

    suspend fun importMtz(
        context: Context,
        uri: Uri,
        workspaceDir: File,
        lockedPackages: Set<String>,
    ): ImportResult = withContext(Dispatchers.IO) {
        workspaceDir.mkdirs()
        var imported = 0
        var skippedLocked = 0
        var title: String? = null
        var author: String? = null
        var version: String? = null
        val importedPackages = mutableListOf<String>()
        var iconsBytes: ByteArray? = null

        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("无法读取所选 MTZ 文件")

        input.use { stream ->
            ZipInputStream(stream).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name.trimStart('/')
                    when {
                        name == "description.xml" -> {
                            val xml = zip.readBytes().toString(Charsets.UTF_8)
                            title = extractXmlTag(xml, "title")
                            author = extractXmlTag(xml, "author")
                            version = extractXmlTag(xml, "version")
                        }
                        name == "icons" -> {
                            iconsBytes = zip.readBytes()
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }

        val inner = iconsBytes ?: throw IllegalStateException("该 MTZ 中未找到 icons 图标模块")
        ZipInputStream(ByteArrayInputStream(inner)).use { izip ->
            var entry = izip.nextEntry
            while (entry != null) {
                val name = entry.name.replace('\\', '/').trimStart('/')
                if (!entry.isDirectory && name.startsWith("res/drawable") && name.endsWith(".png", ignoreCase = true)) {
                    val fileName = name.substringAfterLast('/')
                    val pkg = fileName.removeSuffix(".png")
                    if (pkg.isNotBlank() && !pkg.contains('/') && !pkg.startsWith(".")) {
                        if (lockedPackages.contains(pkg)) {
                            skippedLocked++
                        } else {
                            val outFile = File(workspaceDir, "$pkg.png")
                            val raw = izip.readBytes()
                            if (raw.isNotEmpty()) {
                                FileOutputStream(outFile).use { it.write(raw) }
                                imported++
                                importedPackages += pkg
                            }
                        }
                    }
                }
                izip.closeEntry()
                entry = izip.nextEntry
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
    }

    suspend fun exportMtz(
        context: Context,
        outputUri: Uri,
        metadata: ThemeMetadata,
        iconEntries: Map<String, File>,
        packageAliases: Map<String, List<String>>,
        dynamicConfig: DynamicIconConfig = DynamicIconConfig(),
    ): ExportResult = withContext(Dispatchers.IO) {
        val validEntries = iconEntries.filterValues { it.exists() && it.length() > 0L }
        if (validEntries.isEmpty() && !dynamicConfig.calendarEnabled && !dynamicConfig.clockEnabled) {
            throw IllegalStateException("当前没有可导出的图标，请先获取或替换图标")
        }

        // Build inner `icons` ZIP into temp file to keep RAM usage low on large packs
        val tempIconsZip = File.createTempFile("icons_pack_", ".zip", context.cacheDir)
        var aliasEntryCount = 0
        try {
            ZipOutputStream(FileOutputStream(tempIconsZip)).use { izos ->
                // transform_config.xml (matching HyperOS 4 reference)
                izos.putNextEntry(ZipEntry("transform_config.xml"))
                izos.write(buildTransformConfigXml().toByteArray(Charsets.UTF_8))
                izos.closeEntry()

                // Write every primary <packageName>.png
                val writtenNames = hashSetOf<String>()
                for ((pkg, file) in validEntries.entries.sortedBy { it.key }) {
                    val primaryName = "res/drawable-xxhdpi/$pkg.png"
                    if (writtenNames.add(primaryName)) {
                        izos.putNextEntry(ZipEntry(primaryName))
                        file.inputStream().use { it.copyTo(izos) }
                        izos.closeEntry()
                    }
                    // Also duplicate icon bytes for any user-defined package aliases
                    val aliases = packageAliases[pkg].orEmpty()
                    for (aliasPkg in aliases) {
                        val cleaned = aliasPkg.trim().removeSuffix(".png")
                        if (cleaned.isNotEmpty() && !cleaned.contains('/')) {
                            val aliasEntry = "res/drawable-xxhdpi/$cleaned.png"
                            if (writtenNames.add(aliasEntry)) {
                                izos.putNextEntry(ZipEntry(aliasEntry))
                                file.inputStream().use { it.copyTo(izos) }
                                izos.closeEntry()
                                aliasEntryCount++
                            }
                        }
                    }
                }

                // Write all 4 special system icons from reference theme pack (`fancy_icons/<pkg>/` + static fallback)
                for (kind in DynamicIconKind.entries) {
                    if (!DynamicIconEngine.isKindEnabled(kind, dynamicConfig)) continue
                    val files = DynamicIconEngine.buildFancyFiles(context, kind, dynamicConfig)
                    val pkgs = (listOf(kind.primaryPackage) +
                        kind.aliasPackages +
                        packageAliases[kind.primaryPackage].orEmpty()).distinct()
                    for (pkg in pkgs) {
                        for ((rel, bytes) in files) {
                            val entryName = "fancy_icons/$pkg/$rel"
                            if (writtenNames.add(entryName)) {
                                izos.putNextEntry(ZipEntry(entryName))
                                izos.write(bytes)
                                izos.closeEntry()
                            }
                        }
                    }
                    val fbBytes = DynamicIconEngine.renderPreviewPng1024(context, kind, dynamicConfig, darkMode = false)
                    if (fbBytes != null) {
                        for (pkg in pkgs) {
                            val fbName = "res/drawable-xxhdpi/$pkg.png"
                            if (writtenNames.add(fbName)) {
                                izos.putNextEntry(ZipEntry(fbName))
                                izos.write(fbBytes)
                                izos.closeEntry()
                            }
                        }
                    }
                }
            }

            // Generate crisp HyperOS Theme Manager preview collages from packed icons
            val previewFiles = validEntries.values.toList()
            val preview0 = ImageProcessor.generatePreviewCollage(previewFiles, 1080, 1920, 4, 6)
            val previewSmall = ImageProcessor.generatePreviewCollage(previewFiles.drop(24).ifEmpty { previewFiles }, 1080, 1920, 4, 6)

            val outputStream = context.contentResolver.openOutputStream(outputUri)
                ?: throw IllegalStateException("无法写入目标 MTZ 文件")

            var totalBytes = 0L
            outputStream.use { rawOut ->
                val countingOut = CountingOutputStream(rawOut)
                ZipOutputStream(countingOut).use { ozos ->
                    // description.xml
                    ozos.putNextEntry(ZipEntry("description.xml"))
                    ozos.write(buildDescriptionXml(metadata).toByteArray(Charsets.UTF_8))
                    ozos.closeEntry()

                    // plugin_config.xml
                    ozos.putNextEntry(ZipEntry("plugin_config.xml"))
                    ozos.write(buildPluginConfigXml().toByteArray(Charsets.UTF_8))
                    ozos.closeEntry()

                    // icons (inner ZIP)
                    ozos.putNextEntry(ZipEntry("icons"))
                    tempIconsZip.inputStream().use { it.copyTo(ozos) }
                    ozos.closeEntry()

                    // preview/
                    ozos.putNextEntry(ZipEntry("preview/preview_icons_0.jpg"))
                    ozos.write(preview0)
                    ozos.closeEntry()

                    ozos.putNextEntry(ZipEntry("preview/preview_icons_small_0.jpg"))
                    ozos.write(previewSmall)
                    ozos.closeEntry()
                }
                totalBytes = countingOut.count
            }

            ExportResult(
                iconCount = validEntries.size,
                aliasEntryCount = aliasEntryCount,
                sizeBytes = totalBytes,
            )
        } finally {
            tempIconsZip.delete()
        }
    }

    private fun buildDescriptionXml(meta: ThemeMetadata): String {
        val safeTitle = cdata(meta.title.ifBlank { "iOS 图标精选" })
        val safeAuthor = cdata(meta.author.ifBlank { "IconHelper" })
        val safeDesigner = cdata(meta.designer.ifBlank { meta.author.ifBlank { "IconHelper" } })
        val safeVersion = cdata(meta.version.ifBlank { "1.0.0" })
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
<miuiAdapterVersion>${meta.miuiAdapterVersion}</miuiAdapterVersion>
</theme>
"""
    }

    private fun buildPluginConfigXml(): String = """<?xml version="1.0" encoding="utf-8"?>
<PluginConfig>
  <iconCalendar/>
  <iconClock/>
  <iconWeather/>
  <lockscreen></lockscreen>
  <desktopClock/>
  <desktopWallpaper/>
</PluginConfig>
"""

    private fun buildTransformConfigXml(): String = """<?xml version="1.0" encoding="UTF-8"?>
<IconTransform>
    <Config name="SupportLayerIcon" value="false" />
    <Config name="UseDynamicIcon" value="false" />
    <Config name="ConfigIconMask" value="${SquirclePath.HYPEROS_TRANSFORM_MASK}" />
    <PointsMapping>
        <Point fromX="0" fromY="0" toX="-4" toY="-4"/>
        <Point fromX="0" fromY="90" toX="-4" toY="94"/>
        <Point fromX="90" fromY="90" toX="94" toY="94"/>
        <Point fromX="90" fromY="0" toX="94" toY="-4"/>
    </PointsMapping>
</IconTransform>
"""

    private fun cdata(value: String): String = "<![CDATA[${value.replace("]]>", "]]]]><![CDATA[>")}]]>"

    private fun extractXmlTag(xml: String, tag: String): String? {
        val pattern = Regex("<$tag>(?:<!\\[CDATA\\[(.*?)]]>|(.*?))</$tag>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val match = pattern.find(xml) ?: return null
        return (match.groupValues[1].ifEmpty { match.groupValues[2] }).trim().ifEmpty { null }
    }

    private class CountingOutputStream(private val target: java.io.OutputStream) : java.io.OutputStream() {
        var count = 0L
        override fun write(b: Int) {
            target.write(b)
            count++
        }
        override fun write(b: ByteArray, off: Int, len: Int) {
            target.write(b, off, len)
            count += len
        }
        override fun flush() = target.flush()
        override fun close() = target.close()
    }
}
