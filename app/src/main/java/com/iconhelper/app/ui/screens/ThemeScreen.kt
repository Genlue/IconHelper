package com.iconhelper.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iconhelper.app.BuildConfig
import com.iconhelper.app.data.AppConfig
import com.iconhelper.app.data.DynamicIconEngine
import com.iconhelper.app.data.EdgeGlossConfig
import com.iconhelper.app.data.IconSearchSource
import com.iconhelper.app.data.SystemAppAliases
import com.iconhelper.app.data.ThemeMetadata
import com.iconhelper.app.data.ThemeModeOption
import com.iconhelper.app.ui.MainUiState
import com.iconhelper.app.ui.components.AppPalette
import com.iconhelper.app.ui.components.EdgeGlossEditorSheet
import com.iconhelper.app.ui.components.FilterChipPill
import com.iconhelper.app.ui.components.StatusTag
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ThemeScreen(
    state: MainUiState,
    contentPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    onImportMtz: () -> Unit,
    onExportMtz: () -> Unit,
    onSaveMetadata: (ThemeMetadata) -> Unit,
    onUpdateConfig: ((AppConfig) -> AppConfig) -> Unit,
    onSetThemeMode: (ThemeModeOption) -> Unit,
    onOpenDynamicStudio: () -> Unit,
    onBatchFillBuiltin: () -> Unit,
    onSaveEdgeGloss: (EdgeGlossConfig) -> Unit,
    onClearAdaptationData: () -> Unit,
    onCheckUpdate: () -> Unit,
) {
    val meta = state.config.themeMetadata
    var title by remember(meta.title) { mutableStateOf(meta.title) }
    var author by remember(meta.author) { mutableStateOf(meta.author) }
    var designer by remember(meta.designer) { mutableStateOf(meta.designer) }
    var version by remember(meta.version) { mutableStateOf(meta.version) }
    var description by remember(meta.description) { mutableStateOf(meta.description) }
    var showAliasSheet by remember { mutableStateOf(false) }
    var showGlossSheet by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val compactMargin = DpSize(14.dp, 11.dp)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = contentPadding.calculateTopPadding() + 4.dp,
            bottom = contentPadding.calculateBottomPadding() + 18.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Export / Import card
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "MTZ 主题包",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (state.config.lastMtzName.isNotBlank())
                                    "最近导入：${state.config.lastMtzName}"
                                else
                                    "ZIP 2.0 兼容打包 · uiVersion ${meta.uiVersion} / ${meta.miuiAdapterVersion}",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        StatusTag("${state.withIconCount} 图标", MiuixTheme.colorScheme.primary)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onImportMtz,
                            enabled = !state.batch.running,
                            modifier = Modifier.weight(1f),
                            insideMargin = PaddingValues(vertical = 11.dp),
                        ) {
                            Text("导入 MTZ", fontSize = 13.sp, maxLines = 1)
                        }
                        Button(
                            onClick = onExportMtz,
                            enabled = !state.batch.running,
                            modifier = Modifier.weight(1f),
                            insideMargin = PaddingValues(vertical = 11.dp),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text(
                                text = "导出 MTZ",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }

                    HorizontalDivider()

                    // Export icon resolution selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "导出图标尺寸",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                312 to "312px (推荐)",
                                512 to "512px",
                                1024 to "1024px",
                            ).forEach { (px, label) ->
                                FilterChipPill(
                                    label = label,
                                    selected = state.config.exportIconSize == px,
                                    onClick = { onUpdateConfig { it.copy(exportIconSize = px) } },
                                )
                            }
                        }
                    }

                    // HyperOS / MIUI adapter version presets
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "系统兼容版本（description.xml）",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val presets = listOf(
                                Triple(120, "18.0", "参考包 120/18.0"),
                                Triple(17, "3.2", "HyperOS 3"),
                                Triple(16, "4.0", "HyperOS 2"),
                                Triple(15, "3.0", "HyperOS 1"),
                            )
                            items(presets) { (uiVer, adapterVer, label) ->
                                val selected = meta.uiVersion == uiVer && meta.miuiAdapterVersion == adapterVer
                                FilterChipPill(
                                    label = label,
                                    selected = selected,
                                    onClick = {
                                        onSaveMetadata(
                                            meta.copy(
                                                uiVersion = uiVer,
                                                miuiAdapterVersion = adapterVer,
                                            ),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Special icons & built-in source entry
        item {
            SmallTitle(text = "系统特殊图标与内置源")
            Card(modifier = Modifier.fillMaxWidth()) {
                ArrowPreference(
                    title = "日历 / 时钟 / 拨号 / 应用商店 / 设置",
                    summary = "已启用 ${DynamicIconEngine.activeDynamicCount(state.config.dynamicConfig)}/5 项（含动态图标包）",
                    onClick = onOpenDynamicStudio,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "从内置主题源补齐缺失图标",
                    summary = "已收录 ${state.builtinTotalCount} 个参考主题浅色图标（含拨号拆分）",
                    enabled = !state.batch.running,
                    onClick = onBatchFillBuiltin,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = "内置源图标叠加高光",
                    summary = "默认开启，取用或批量补齐内置源图标时自动添加边缘高光",
                    checked = state.config.applyGlossOnBuiltin,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(applyGlossOnBuiltin = v) } },
                )
            }
        }

        // Theme metadata editor
        item {
            SmallTitle(text = "主题信息")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("主题名称", fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    TextField(
                        value = title,
                        onValueChange = { title = it },
                        label = "主题名称",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        insideMargin = compactMargin,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("作者", fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            TextField(
                                value = author,
                                onValueChange = { author = it },
                                label = "作者",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                insideMargin = compactMargin,
                            )
                        }
                        Column(modifier = Modifier.weight(0.6f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("版本", fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            TextField(
                                value = version,
                                onValueChange = { version = it },
                                label = "版本",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                insideMargin = compactMargin,
                            )
                        }
                    }
                    Text("设计师", fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    TextField(
                        value = designer,
                        onValueChange = { designer = it },
                        label = "设计师",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        insideMargin = compactMargin,
                    )
                    Text("主题说明", fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    TextField(
                        value = description,
                        onValueChange = { description = it },
                        label = "主题说明",
                        useLabelAsPlaceholder = true,
                        singleLine = false,
                        maxLines = 3,
                        insideMargin = compactMargin,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Button(
                            onClick = {
                                onSaveMetadata(
                                    meta.copy(
                                        title = title.trim(),
                                        author = author.trim(),
                                        designer = designer.trim().ifBlank { author.trim() },
                                        version = version.trim(),
                                        description = description.trim(),
                                    ),
                                )
                            },
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text("保存信息", fontSize = 13.sp, color = MiuixTheme.colorScheme.onPrimary)
                        }
                    }
                }
            }
        }

        // Strategy & Performance
        item {
            SmallTitle(text = "图标搜索源与并行性能")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "默认搜索源（优先 iOS · 1024px）",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconSearchSource.entries.forEach { src ->
                            FilterChipPill(
                                label = if (src == IconSearchSource.JIEJINGKU) "捷径库 (推荐)" else src.shortLabel,
                                selected = state.config.iconSearchSource == src,
                                onClick = { onUpdateConfig { it.copy(iconSearchSource = src) } },
                            )
                        }
                    }
                    Text(
                        text = if (state.config.iconSearchSource == IconSearchSource.JIEJINGKU)
                            "jiejingku.net：CN / US / JP 三源，优先 CN 与 1024px iOS 原图（不含 mac 小尺寸版）"
                        else
                            "icon.yukonga.top：CN / US / HK / TW / JP / KR，优先官方 1024px 圆角 PNG",
                        fontSize = 11.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = "捷径库图标叠加高光",
                    summary = "默认开启，捷径库原图通常无自带高光，自动叠加双层光学高光",
                    checked = state.config.applyGlossOnJiejingku,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(applyGlossOnJiejingku = v) } },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                val gloss = state.config.edgeGlossConfig
                ArrowPreference(
                    title = "自定义高光与压黑参数",
                    summary = "${gloss.blend.shortLabel} · 上${(gloss.topStrength * 100).roundToInt()}% / 下${(gloss.bottomStrength * 100).roundToInt()}% / 压黑${(gloss.sideShadow * 100).roundToInt()}%",
                    onClick = { showGlossSheet = true },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SliderPreference(
                    title = "并行抓取线程数（${state.config.parallelWorkers}）",
                    value = state.config.parallelWorkers.toFloat(),
                    onValueChange = { v -> onUpdateConfig { it.copy(parallelWorkers = v.toInt().coerceIn(2, 10)) } },
                    valueRange = 2f..10f,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = "直连搜索图标（排除系统代理）",
                    summary = "仅绕过代理请求 Apple 接口与缩略图，不影响 GitHub 检查更新",
                    checked = state.config.bypassProxyForSearch,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(bypassProxyForSearch = v) } },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = "优先搜索 CN 国区",
                    summary = if (state.config.iconSearchSource == IconSearchSource.JIEJINGKU)
                        "无匹配时自动回退 US / JP"
                    else
                        "无匹配时自动回退 US / HK / TW / JP",
                    checked = state.config.preferCnFirst,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(preferCnFirst = v) } },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = "包含系统桌面应用",
                    summary = "自动识别设置、相机、相册、日历、时钟等",
                    checked = state.config.includeSystemApps,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(includeSystemApps = v) } },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = "裁切 / 选图后自动锁定",
                    summary = "本机裁切或主动选择本地图片后自动锁定，防止批量匹配覆盖",
                    checked = state.config.autoLockManualIcons,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(autoLockManualIcons = v) } },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = "扫描后自动开始匹配",
                    summary = "默认关闭，建议在「应用」页手动点击补齐或重新匹配",
                    checked = state.config.autoMatchAfterScan,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(autoMatchAfterScan = v) } },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SliderPreference(
                    title = "角标检测灵敏度（${state.config.badgeSensitivity}）",
                    value = state.config.badgeSensitivity.toFloat(),
                    onValueChange = { v -> onUpdateConfig { it.copy(badgeSensitivity = v.toInt()) } },
                    valueRange = 20f..90f,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "内置别名映射字典",
                    summary = "共 ${SystemAppAliases.allBuiltInEntries().size} 条规则",
                    onClick = { showAliasSheet = true },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "清除全部适配数据",
                    summary = "清空图标、锁定、待确认、角标标注与别名（保留设置与高光参数）",
                    enabled = !state.batch.running,
                    onClick = { showClearConfirm = true },
                )
            }
        }

        // Appearance
        item {
            SmallTitle(text = "外观")
            Card(modifier = Modifier.fillMaxWidth()) {
                LazyRow(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val modes = listOf(
                        ThemeModeOption.SYSTEM to "跟随系统",
                        ThemeModeOption.LIGHT to "浅色",
                        ThemeModeOption.DARK to "深色",
                        ThemeModeOption.MONET_SYSTEM to "Monet",
                    )
                    items(modes) { (mode, label) ->
                        FilterChipPill(
                            label = label,
                            selected = state.config.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                        )
                    }
                }
            }
        }

        // About & Update system
        item {
            SmallTitle(text = "关于与更新")
            Card(modifier = Modifier.fillMaxWidth()) {
                val rel = state.availableRelease
                val updateSummary = when {
                    state.updateChecking -> "正在检查 GitHub 最新版本..."
                    rel != null && rel.isNewer -> "发现新版本 v${rel.versionName}，点击查看"
                    else -> "当前版本 v${BuildConfig.VERSION_NAME}（点击检查更新）"
                }
                ArrowPreference(
                    title = "检查更新",
                    summary = updateSummary,
                    enabled = !state.updateChecking,
                    onClick = onCheckUpdate,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = "启动时自动检查更新",
                    summary = "静默检测 GitHub Releases 新版本",
                    checked = state.config.autoCheckUpdate,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(autoCheckUpdate = v) } },
                )
            }
        }
    }

    EdgeGlossEditorSheet(
        show = showGlossSheet,
        initialConfig = state.config.edgeGlossConfig,
        onDismiss = { showGlossSheet = false },
        onSave = onSaveEdgeGloss,
    )

    OverlayDialog(
        show = showClearConfirm,
        title = "清除全部适配数据？",
        summary = "将删除所有已下载/裁切/导入的图标、锁定状态、待确认、角标标注、自定义别名与 MTZ 残留记录，并重新扫描应用列表。\n\n搜索源、高光参数、主题元信息与外观设置会被保留。",
        onDismissRequest = { showClearConfirm = false },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TextButton(
                text = "取消",
                onClick = { showClearConfirm = false },
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    showClearConfirm = false
                    onClearAdaptationData()
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(
                    text = "确认清除",
                    fontSize = 13.5.sp,
                    color = MiuixTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }

    OverlayBottomSheet(
        show = showAliasSheet,
        title = "内置映射字典（${SystemAppAliases.allBuiltInEntries().size}）",
        backgroundColor = MiuixTheme.colorScheme.surface,
        onDismissRequest = { showAliasSheet = false },
    ) {
        val entries = remember { SystemAppAliases.allBuiltInEntries() }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp),
            contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(entries, key = { it.first }) { (pkg, rule) ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pkg,
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "→ ${rule.searchTerm}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            StatusTag(rule.preferredCountry.uppercase(), MiuixTheme.colorScheme.primary)
                            if (rule.disputedHint != null) {
                                StatusTag("争议", AppPalette.Warning)
                            }
                        }
                    }
                }
            }
        }
    }
}
