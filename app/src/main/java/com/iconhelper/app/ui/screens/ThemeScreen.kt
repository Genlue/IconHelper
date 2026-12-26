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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iconhelper.app.data.AppConfig
import com.iconhelper.app.data.DynamicIconConfig
import com.iconhelper.app.data.DynamicIconEngine
import com.iconhelper.app.data.SystemAppAliases
import com.iconhelper.app.data.ThemeMetadata
import com.iconhelper.app.data.ThemeModeOption
import com.iconhelper.app.ui.MainUiState
import com.iconhelper.app.ui.components.AppPalette
import com.iconhelper.app.ui.components.FilterChipPill
import com.iconhelper.app.ui.components.SettingsIconBadge
import com.iconhelper.app.ui.components.StatusTag
import com.iconhelper.app.ui.components.SymbolIcon
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Tags
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ThemeScreen(
    state: MainUiState,
    backdrop: Backdrop,
    contentPadding: PaddingValues,
    onImportMtz: () -> Unit,
    onExportMtz: () -> Unit,
    onSaveMetadata: (ThemeMetadata) -> Unit,
    onUpdateConfig: ((AppConfig) -> AppConfig) -> Unit,
    onSetThemeMode: (ThemeModeOption) -> Unit,
    onOpenDynamicStudio: () -> Unit,
) {
    val meta = state.config.themeMetadata
    var title by remember(meta.title) { mutableStateOf(meta.title) }
    var author by remember(meta.author) { mutableStateOf(meta.author) }
    var designer by remember(meta.designer) { mutableStateOf(meta.designer) }
    var version by remember(meta.version) { mutableStateOf(meta.version) }
    var description by remember(meta.description) { mutableStateOf(meta.description) }
    var showAliasSheet by remember { mutableStateOf(false) }

    val compactMargin = DpSize(14.dp, 11.dp)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 14.dp,
            end = 14.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 18.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Active MTZ summary card
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "HyperOS 4 MTZ 主题包",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (state.config.lastMtzName.isNotBlank())
                                    "最近导入：${state.config.lastMtzName}"
                                else
                                    "uiVersion 120 · adapter 18.0 · 纯图标结构",
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusTag("${state.withIconCount} PNG", AppPalette.AccentBlue)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onImportMtz,
                            modifier = Modifier.weight(1f),
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        ) {
                            SymbolIcon(MiuixIcons.Symbol.Import, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("导入 MTZ", fontSize = 13.sp, maxLines = 1)
                        }
                        Button(
                            onClick = onExportMtz,
                            modifier = Modifier.weight(1f),
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            SymbolIcon(MiuixIcons.Symbol.Download, null, modifier = Modifier.size(16.dp), tint = Color.White)
                            Spacer(Modifier.width(6.dp))
                            Text("导出 MTZ", fontSize = 13.sp, color = Color.White, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Metadata editor
        item {
            SmallTitle(text = "主题元数据（description.xml）")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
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
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                        maxLines = 4,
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
                            insideMargin = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text("保存主题信息", fontSize = 12.sp, color = Color.White)
                        }
                    }
                }
            }
        }

        // Dynamic / Special System Icons Studio Entry
        item {
            SmallTitle(text = "特殊系统图标适配")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                ArrowPreference(
                    title = "日历 / 时钟 / 应用商店 / 设置",
                    summary = "已启用 ${DynamicIconEngine.activeDynamicCount(state.config.dynamicConfig)}/4 项 · 含动态 fancy_icons 与参考主题预置",
                    startAction = {
                        SettingsIconBadge(MiuixIcons.Symbol.Tags, AppPalette.AccentViolet)
                    },
                    onClick = onOpenDynamicStudio,
                )
            }
        }

        // Preferences
        item {
            SmallTitle(text = "抓取与识别策略")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SwitchPreference(
                    title = "扫描后自动补齐明显匹配",
                    summary = "高置信度 / 系统映射自动拉取 1024px 图标，不明显的自动归入争议",
                    checked = state.config.autoMatchAfterScan,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(autoMatchAfterScan = v) } },
                )
                SwitchPreference(
                    title = "优先搜索 CN 国区 App Store",
                    summary = "国区无匹配或争议软件自动回退 US/HK/TW/JP",
                    checked = state.config.preferCnFirst,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(preferCnFirst = v) } },
                )
                SwitchPreference(
                    title = "扫描常见桌面系统应用",
                    summary = "自动映射设置、相机、相册、日历、时钟等 Apple 图标",
                    checked = state.config.includeSystemApps,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(includeSystemApps = v) } },
                )
                SwitchPreference(
                    title = "本地图片自动应用 iOS 圆角",
                    summary = "正方形图片自动按官方 squircle 裁切为 1024px PNG",
                    checked = state.config.applySquircleOnLocalImport,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(applySquircleOnLocalImport = v) } },
                )
                SliderPreference(
                    title = "牛皮藓检测灵敏度（${state.config.badgeSensitivity}）",
                    value = state.config.badgeSensitivity.toFloat(),
                    onValueChange = { v -> onUpdateConfig { it.copy(badgeSensitivity = v.toInt()) } },
                    valueRange = 20f..90f,
                )
                ArrowPreference(
                    title = "内置别名映射字典",
                    summary = "共 ${SystemAppAliases.allBuiltInEntries().size} 条 HyperOS / 常用应用映射规则",
                    startAction = {
                        SettingsIconBadge(MiuixIcons.Symbol.Tags, AppPalette.AccentBlue)
                    },
                    onClick = { showAliasSheet = true },
                )
            }
        }

        // Appearance
        item {
            SmallTitle(text = "界面外观（Miuix Glass）")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChipPill(
                            label = "跟随系统",
                            selected = state.config.themeMode == ThemeModeOption.SYSTEM,
                            onClick = { onSetThemeMode(ThemeModeOption.SYSTEM) },
                        )
                        FilterChipPill(
                            label = "浅色",
                            selected = state.config.themeMode == ThemeModeOption.LIGHT,
                            onClick = { onSetThemeMode(ThemeModeOption.LIGHT) },
                        )
                        FilterChipPill(
                            label = "深色",
                            selected = state.config.themeMode == ThemeModeOption.DARK,
                            onClick = { onSetThemeMode(ThemeModeOption.DARK) },
                        )
                        FilterChipPill(
                            label = "Monet",
                            selected = state.config.themeMode == ThemeModeOption.MONET_SYSTEM,
                            onClick = { onSetThemeMode(ThemeModeOption.MONET_SYSTEM) },
                        )
                    }
                }
            }
        }

        // About
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingsIconBadge(MiuixIcons.Symbol.Info, AppPalette.AccentIndigo)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("IconHelper 1.1.0", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Miuix Liquid Glass · HQ-ICON 圆角 · IconForge macOS27 高光 · HyperOS 4",
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }

    GlassBottomSheet(
        show = showAliasSheet,
        backdrop = backdrop,
        title = "内置映射字典（${SystemAppAliases.allBuiltInEntries().size}）",
        onDismissRequest = { showAliasSheet = false },
    ) { sheetPadding ->
        val entries = remember { SystemAppAliases.allBuiltInEntries() }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = sheetPadding.calculateTopPadding() + 4.dp,
                bottom = sheetPadding.calculateBottomPadding() + 20.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(entries, key = { it.first }) { (pkg, rule) ->
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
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
                        Spacer(Modifier.width(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            StatusTag(rule.preferredCountry.uppercase(), AppPalette.AccentBlue)
                            if (rule.disputedHint != null) {
                                StatusTag("争议", AppPalette.AccentAmber)
                            }
                        }
                    }
                }
            }
        }
    }
}
