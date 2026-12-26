package com.iconhelper.app.data

import kotlinx.serialization.Serializable

@Serializable
enum class IconSource {
    NONE,
    ITUNES,
    LOCAL_IMAGE,
    APP_STYLED,
    DYNAMIC,
    MTZ_IMPORT,
    BUILTIN,
}

@Serializable
enum class IconSearchSource(val label: String, val shortLabel: String) {
    JIEJINGKU("捷径库 (jiejingku)", "捷径库"),
    HQ_ICON("HQ-ICON (yukonga)", "HQ-ICON"),
}

@Serializable
enum class BadgeOverride {
    AUTO,
    MANUAL_CLEAN,
    MANUAL_AD_BADGE,
}

@Serializable
enum class ThemeModeOption {
    SYSTEM,
    LIGHT,
    DARK,
    MONET_SYSTEM,
}

@Serializable
enum class LocalFillMode(val label: String) {
    AUTO_COVER("智能铺满"),
    ADAPTIVE_FULL("分层缩放"),
    ORIGINAL_FIT("原图完整"),
    SOLID_BG("纯色底"),
}

@Serializable
data class LocalIconTransform(
    val scale: Float = 1.0f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val fillMode: LocalFillMode = LocalFillMode.AUTO_COVER,
    val bgColorHex: String = "#FFFFFF",
    val applySquircle: Boolean = true,
    val applyEdgeGloss: Boolean = true,
)

@Serializable
data class BadgeAnalysis(
    val score: Int = 0,
    val isSuspected: Boolean = false,
    val tags: List<String> = emptyList(),
    val analyzedAt: Long = 0L,
)

@Serializable
data class CandidateIcon(
    val trackId: Long,
    val trackName: String,
    val artistName: String,
    val bundleId: String = "",
    val genre: String = "",
    val country: String,
    val artworkUrl512: String,
    val matchScore: Int = 0,
    val visualScore: Int? = null,
) {
    fun smallThumbUrl(): String = artworkUrl512
        .replace("/512x512bb.jpg", "/100x100bb.jpg")
        .replace("/512x512bb.png", "/100x100bb.png")

    fun thumbnailUrl(): String = artworkUrl512
        .replace("/512x512bb.jpg", "/256x256ia-100.png")
        .replace("/512x512bb.png", "/256x256ia-100.png")

    fun downloadCandidates(): List<String> {
        val urls = mutableListOf<String>()
        if (artworkUrl512.contains("/512x512bb.")) {
            urls += artworkUrl512
                .replace("/512x512bb.jpg", "/1024x1024ia-100.png")
                .replace("/512x512bb.png", "/1024x1024ia-100.png")
            urls += artworkUrl512
                .replace("/512x512bb.jpg", "/1024x1024ia-100.webp")
                .replace("/512x512bb.png", "/1024x1024ia-100.webp")
            urls += artworkUrl512
                .replace("/512x512bb.jpg", "/1024x1024bb-100.png")
                .replace("/512x512bb.png", "/1024x1024bb-100.png")
            urls += artworkUrl512
                .replace("/512x512bb.jpg", "/512x512ia-100.png")
                .replace("/512x512bb.png", "/512x512ia-100.png")
        }
        urls += artworkUrl512
        return urls.distinct()
    }

    /**
     * Exact jiejingku.net/icon download URLs: strictly prefers 1024px flat iOS `bb` asset,
     * falling back to 512px `bb`. Always clipped with our official iOS SquirclePath.
     */
    fun jiejingkuDownloadCandidates(): List<String> = buildList {
        if (artworkUrl512.contains("512x512")) {
            add(artworkUrl512.replace("512x512", "1024x1024"))
        }
        add(artworkUrl512)
    }.distinct()
}

/**
 * Persisted state for each package managed inside the workspace / MTZ.
 */
@Serializable
data class IconMetaRecord(
    val packageName: String,
    val appName: String = "",
    val customAlias: String = "",
    val locked: Boolean = false,
    val source: IconSource = IconSource.NONE,
    val matchedTrackId: Long? = null,
    val matchedTrackName: String = "",
    val matchedArtist: String = "",
    val matchedCountry: String = "",
    val matchScore: Int = 0,
    val visualScore: Int? = null,
    val isDisputed: Boolean = false,
    val disputeReason: String = "",
    val suggestions: List<CandidateIcon> = emptyList(),
    val badgeAnalysis: BadgeAnalysis = BadgeAnalysis(),
    val badgeOverride: BadgeOverride = BadgeOverride.AUTO,
    val badgeNote: String = "",
    val iconUpdatedAt: Long = 0L,
    val extraOnlyInMtz: Boolean = false,
    val packageAliases: List<String> = emptyList(),
    val localTransform: LocalIconTransform = LocalIconTransform(),
    val hasDarkVariant: Boolean = false,
)

@Serializable
data class ThemeMetadata(
    val title: String = "iOS 图标精选",
    val author: String = "IconHelper",
    val designer: String = "IconHelper",
    val version: String = "1.0",
    val description: String = "由 IconHelper 生成的 HyperOS 图标主题包。",
    val uiVersion: Int = 120,
    val miuiAdapterVersion: String = "18.0",
)

@Serializable
data class DynamicIconConfig(
    val calendarEnabled: Boolean = true,
    val calendarAccentHex: String = "#FF3A2E",
    val calendarAutoDark: Boolean = false,
    val calendarBackHomeAnim: Boolean = true,
    val calendarBoldWeekday: Boolean = true,
    val clockEnabled: Boolean = true,
    val clockSecondHandHex: String = "#FF9500",
    val clockShowSecondHand: Boolean = true,
    val clockShowTicks: Boolean = true,
    val clockDarkBezelInLight: Boolean = true,
    val clockAutoDark: Boolean = false,
    val marketEnabled: Boolean = true,
    val marketAutoDark: Boolean = false,
    val settingsEnabled: Boolean = true,
    val settingsAutoDark: Boolean = false,
    val dialerEnabled: Boolean = true,
)

@Serializable
data class AppConfig(
    val themeMode: ThemeModeOption = ThemeModeOption.SYSTEM,
    val iconSearchSource: IconSearchSource = IconSearchSource.JIEJINGKU,
    val applyGlossOnJiejingku: Boolean = true,
    val preferCnFirst: Boolean = true,
    val fallbackRegions: List<String> = listOf("us", "hk", "tw", "jp"),
    val includeSystemApps: Boolean = true,
    val applySquircleOnLocalImport: Boolean = true,
    val applyGlossOnBuiltin: Boolean = true,
    val autoLockManualIcons: Boolean = true,
    val autoMatchAfterScan: Boolean = false,
    val bypassProxyForSearch: Boolean = true,
    val autoCheckUpdate: Boolean = true,
    val parallelWorkers: Int = 6,
    val exportIconSize: Int = 312,
    val badgeSensitivity: Int = 55,
    val lastMtzName: String = "",
    val lastMtzCount: Int = 0,
    val lastScanAt: Long = 0L,
    val themeMetadata: ThemeMetadata = ThemeMetadata(),
    val dynamicConfig: DynamicIconConfig = DynamicIconConfig(),
)

@Serializable
data class WorkspaceStore(
    val config: AppConfig = AppConfig(),
    val records: Map<String, IconMetaRecord> = emptyMap(),
)

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
)

/**
 * Combined UI model for displaying an app / MTZ icon entry.
 */
data class AppIconItem(
    val packageName: String,
    val appName: String,
    val isInstalled: Boolean,
    val isSystemApp: Boolean,
    val iconFilePath: String?,
    val meta: IconMetaRecord,
) {
    val effectiveSearchName: String
        get() = meta.customAlias.ifBlank { SystemAppAliases.resolveSearchTerm(packageName, appName) }

    val hasIcon: Boolean
        get() = !iconFilePath.isNullOrBlank()

    val hasBadge: Boolean
        get() = when (meta.badgeOverride) {
            BadgeOverride.MANUAL_AD_BADGE -> true
            BadgeOverride.MANUAL_CLEAN -> false
            BadgeOverride.AUTO -> meta.badgeAnalysis.isSuspected
        }

    val isManualBadge: Boolean
        get() = meta.badgeOverride != BadgeOverride.AUTO

    val displayAlias: String
        get() = meta.customAlias.ifBlank { SystemAppAliases.presetAliasFor(packageName, appName) ?: "" }
}

data class BatchProgress(
    val running: Boolean = false,
    val taskLabel: String = "",
    val current: Int = 0,
    val total: Int = 0,
    val currentAppName: String = "",
    val succeeded: Int = 0,
    val skippedLocked: Int = 0,
    val disputed: Int = 0,
    val failed: Int = 0,
    val workers: Int = 1,
) {
    val fraction: Float
        get() = if (total > 0) (current.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
}
