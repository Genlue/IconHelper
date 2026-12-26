package com.iconhelper.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iconhelper.app.data.DynamicIconConfig
import com.iconhelper.app.data.DynamicIconEngine
import com.iconhelper.app.data.DynamicIconKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun DynamicIconsSheet(
    show: Boolean,
    backdrop: Backdrop,
    initialConfig: DynamicIconConfig,
    onDismiss: () -> Unit,
    onSave: (DynamicIconConfig) -> Unit,
) {
    var cfg by remember(show, initialConfig) { mutableStateOf(initialConfig) }

    GlassBottomSheet(
        show = show,
        backdrop = backdrop,
        title = "特殊系统图标适配（4 项）",
        onDismissRequest = onDismiss,
    ) { sheetPadding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = sheetPadding.calculateTopPadding() + 4.dp,
                    bottom = sheetPadding.calculateBottomPadding() + 24.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Dynamic Calendar
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SpecialCardHeader(
                        title = "1. 日历（动态 fancy_icons）",
                        subtitle = "实时星期 + 日期 · com.android.calendar / com.miui.calendar",
                        enabled = cfg.calendarEnabled,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        DynamicPreviewTile(DynamicIconKind.CALENDAR, cfg, darkMode = false, label = "浅色模式")
                        DynamicPreviewTile(DynamicIconKind.CALENDAR, cfg, darkMode = true, label = "深色模式")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("星期强调色", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        ColorSwatchRow(
                            options = listOf("#FF3A2E", "#007AFE", "#14B87A", "#FF9500"),
                            selectedHex = cfg.calendarAccentHex,
                            onSelect = { cfg = cfg.copy(calendarAccentHex = it) },
                        )
                    }
                    SwitchPreference(
                        title = "启用动态日历适配",
                        summary = "含 manifest 与 0-9 动态数字",
                        checked = cfg.calendarEnabled,
                        onCheckedChange = { cfg = cfg.copy(calendarEnabled = it) },
                    )
                    SwitchPreference(
                        title = "跟随系统深浅色切换",
                        checked = cfg.calendarAutoDark,
                        onCheckedChange = { cfg = cfg.copy(calendarAutoDark = it) },
                    )
                    SwitchPreference(
                        title = "返回桌面回弹动画",
                        summary = "BackEaseOut 弹性进场",
                        checked = cfg.calendarBackHomeAnim,
                        onCheckedChange = { cfg = cfg.copy(calendarBackHomeAnim = it) },
                    )
                }
            }

            // 2. Dynamic Clock (exact reference theme pack assets!)
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SpecialCardHeader(
                        title = "2. 时钟（参考主题动态包）",
                        subtitle = "实时时/分/秒针 · com.android.deskclock / com.miui.clock",
                        enabled = cfg.clockEnabled,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        DynamicPreviewTile(DynamicIconKind.CLOCK, cfg, darkMode = false, label = "浅色模式")
                        DynamicPreviewTile(DynamicIconKind.CLOCK, cfg, darkMode = true, label = "深色模式")
                    }
                    SwitchPreference(
                        title = "启用参考主题动态时钟",
                        summary = "原版表盘与独立指针层",
                        checked = cfg.clockEnabled,
                        onCheckedChange = { cfg = cfg.copy(clockEnabled = it) },
                    )
                    SwitchPreference(
                        title = "显示扫描秒针（60fps）",
                        checked = cfg.clockShowSecondHand,
                        onCheckedChange = { cfg = cfg.copy(clockShowSecondHand = it) },
                    )
                    SwitchPreference(
                        title = "跟随系统深浅色切换",
                        checked = cfg.clockAutoDark,
                        onCheckedChange = { cfg = cfg.copy(clockAutoDark = it) },
                    )
                }
            }

            // 3. App Store (bundled from reference theme pack)
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SpecialCardHeader(
                        title = "3. 应用商店（参考主题预置）",
                        subtitle = "App Store 官方图标 · com.xiaomi.market",
                        enabled = cfg.marketEnabled,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        DynamicPreviewTile(DynamicIconKind.APP_STORE, cfg, darkMode = false, label = "浅色模式")
                        DynamicPreviewTile(DynamicIconKind.APP_STORE, cfg, darkMode = true, label = "深色模式")
                    }
                    SwitchPreference(
                        title = "使用预置 App Store 图标",
                        summary = "同步适配 market 与 DefaultLauncherIcon",
                        checked = cfg.marketEnabled,
                        onCheckedChange = { cfg = cfg.copy(marketEnabled = it) },
                    )
                    SwitchPreference(
                        title = "跟随系统深浅色切换",
                        checked = cfg.marketAutoDark,
                        onCheckedChange = { cfg = cfg.copy(marketAutoDark = it) },
                    )
                }
            }

            // 4. Settings (bundled from reference theme pack)
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SpecialCardHeader(
                        title = "4. 设置（参考主题预置）",
                        subtitle = "iOS 齿轮图标 · com.android.settings / com.xiaomi.misettings",
                        enabled = cfg.settingsEnabled,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        DynamicPreviewTile(DynamicIconKind.SETTINGS, cfg, darkMode = false, label = "浅色模式")
                        DynamicPreviewTile(DynamicIconKind.SETTINGS, cfg, darkMode = true, label = "深色模式")
                    }
                    SwitchPreference(
                        title = "使用预置设置图标",
                        summary = "同步适配 settings 与 misettings",
                        checked = cfg.settingsEnabled,
                        onCheckedChange = { cfg = cfg.copy(settingsEnabled = it) },
                    )
                    SwitchPreference(
                        title = "跟随系统深浅色切换",
                        checked = cfg.settingsAutoDark,
                        onCheckedChange = { cfg = cfg.copy(settingsAutoDark = it) },
                    )
                }
            }

            Button(
                onClick = {
                    onSave(cfg)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(vertical = 13.dp),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text("保存并更新全部 4 项特殊图标", fontSize = 14.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SpecialCardHeader(title: String, subtitle: String, enabled: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        Spacer(Modifier.width(8.dp))
        StatusTag(
            if (enabled) "已启用" else "已停用",
            if (enabled) AppPalette.AccentEmerald else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun DynamicPreviewTile(
    kind: DynamicIconKind,
    cfg: DynamicIconConfig,
    darkMode: Boolean,
    label: String,
) {
    val context = LocalContext.current
    var bmp by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(kind, cfg, darkMode) {
        val rendered = withContext(Dispatchers.Default) {
            DynamicIconEngine.renderPreviewBitmap(context, kind, cfg, darkMode, 256)?.asImageBitmap()
        }
        bmp = rendered
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(92.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(if (darkMode) Color(0xFF141720) else Color(0xFFE7ECF5))
                .padding(10.dp),
            contentAlignment = Alignment.Center,
        ) {
            val img = bmp
            if (img != null) {
                Image(
                    bitmap = img,
                    contentDescription = label,
                    modifier = Modifier.size(72.dp),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun ColorSwatchRow(
    options: List<String>,
    selectedHex: String,
    onSelect: (String) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { hex ->
            val col = remember(hex) {
                runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(AppPalette.AccentBlue)
            }
            val selected = hex.equals(selectedHex, ignoreCase = true)
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(col)
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) MiuixTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.5f),
                        shape = CircleShape,
                    )
                    .clickable { onSelect(hex) },
            )
        }
    }
}
