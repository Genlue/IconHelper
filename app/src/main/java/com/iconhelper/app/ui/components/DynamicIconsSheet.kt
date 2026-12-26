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
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun DynamicIconsSheet(
    show: Boolean,
    initialConfig: DynamicIconConfig,
    onDismiss: () -> Unit,
    onSave: (DynamicIconConfig) -> Unit,
) {
    var cfg by remember(show, initialConfig) { mutableStateOf(initialConfig) }

    OverlayBottomSheet(
        show = show,
        title = "特殊系统图标（4 项）",
        backgroundColor = MiuixTheme.colorScheme.surface,
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Dynamic Calendar
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpecialCardHeader(
                        title = "日历（动态）",
                        subtitle = "com.android.calendar / com.miui.calendar",
                        enabled = cfg.calendarEnabled,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        DynamicPreviewTile(DynamicIconKind.CALENDAR, cfg, darkMode = false, label = "浅色")
                        DynamicPreviewTile(DynamicIconKind.CALENDAR, cfg, darkMode = true, label = "深色")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("星期强调色", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)
                        ColorSwatchRow(
                            options = listOf("#FF3A2E", "#3482FF", "#1A9E65", "#D9820B"),
                            selectedHex = cfg.calendarAccentHex,
                            onSelect = { cfg = cfg.copy(calendarAccentHex = it) },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = "启用动态日历",
                        checked = cfg.calendarEnabled,
                        onCheckedChange = { cfg = cfg.copy(calendarEnabled = it) },
                    )
                    SwitchPreference(
                        title = "跟随深浅色切换",
                        checked = cfg.calendarAutoDark,
                        onCheckedChange = { cfg = cfg.copy(calendarAutoDark = it) },
                    )
                    SwitchPreference(
                        title = "返回桌面回弹动画",
                        checked = cfg.calendarBackHomeAnim,
                        onCheckedChange = { cfg = cfg.copy(calendarBackHomeAnim = it) },
                    )
                }
            }

            // 2. Dynamic Clock
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpecialCardHeader(
                        title = "时钟（动态）",
                        subtitle = "com.android.deskclock / com.miui.clock",
                        enabled = cfg.clockEnabled,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        DynamicPreviewTile(DynamicIconKind.CLOCK, cfg, darkMode = false, label = "浅色")
                        DynamicPreviewTile(DynamicIconKind.CLOCK, cfg, darkMode = true, label = "深色")
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = "启用动态时钟",
                        checked = cfg.clockEnabled,
                        onCheckedChange = { cfg = cfg.copy(clockEnabled = it) },
                    )
                    SwitchPreference(
                        title = "显示扫描秒针",
                        checked = cfg.clockShowSecondHand,
                        onCheckedChange = { cfg = cfg.copy(clockShowSecondHand = it) },
                    )
                    SwitchPreference(
                        title = "跟随深浅色切换",
                        checked = cfg.clockAutoDark,
                        onCheckedChange = { cfg = cfg.copy(clockAutoDark = it) },
                    )
                }
            }

            // 3. App Store
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpecialCardHeader(
                        title = "应用商店（预置）",
                        subtitle = "com.xiaomi.market",
                        enabled = cfg.marketEnabled,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        DynamicPreviewTile(DynamicIconKind.APP_STORE, cfg, darkMode = false, label = "浅色")
                        DynamicPreviewTile(DynamicIconKind.APP_STORE, cfg, darkMode = true, label = "深色")
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = "启用预置图标",
                        checked = cfg.marketEnabled,
                        onCheckedChange = { cfg = cfg.copy(marketEnabled = it) },
                    )
                    SwitchPreference(
                        title = "跟随深浅色切换",
                        checked = cfg.marketAutoDark,
                        onCheckedChange = { cfg = cfg.copy(marketAutoDark = it) },
                    )
                }
            }

            // 4. Settings
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpecialCardHeader(
                        title = "设置（预置）",
                        subtitle = "com.android.settings / com.xiaomi.misettings",
                        enabled = cfg.settingsEnabled,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        DynamicPreviewTile(DynamicIconKind.SETTINGS, cfg, darkMode = false, label = "浅色")
                        DynamicPreviewTile(DynamicIconKind.SETTINGS, cfg, darkMode = true, label = "深色")
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = "启用预置图标",
                        checked = cfg.settingsEnabled,
                        onCheckedChange = { cfg = cfg.copy(settingsEnabled = it) },
                    )
                    SwitchPreference(
                        title = "跟随深浅色切换",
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
                Text("保存并更新", fontSize = 15.sp, color = MiuixTheme.colorScheme.onPrimary, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun SpecialCardHeader(
    title: String,
    subtitle: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.onSurface)
            Text(subtitle, fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        Spacer(Modifier.width(8.dp))
        StatusTag(
            if (enabled) "已启用" else "已停用",
            if (enabled) AppPalette.Success else MiuixTheme.colorScheme.onSurfaceVariantSummary,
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
                .size(84.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(if (darkMode) Color(0xFF1A1A1E) else Color(0xFFECEEF2))
                .padding(10.dp),
            contentAlignment = Alignment.Center,
        ) {
            val img = bmp
            if (img != null) {
                Image(
                    bitmap = img,
                    contentDescription = label,
                    modifier = Modifier.size(64.dp),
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
                runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color(0xFF3482FF))
            }
            val selected = hex.equals(selectedHex, ignoreCase = true)
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(col)
                    .border(
                        width = if (selected) 2.5.dp else 0.5.dp,
                        color = if (selected) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.outline.copy(alpha = 0.4f),
                        shape = CircleShape,
                    )
                    .clickable { onSelect(hex) },
            )
        }
    }
}
