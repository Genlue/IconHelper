package com.iconhelper.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iconhelper.app.ui.LibraryFilter
import com.iconhelper.app.ui.MainUiState
import com.iconhelper.app.ui.components.AppPalette
import com.iconhelper.app.ui.components.InstalledAppIcon
import com.iconhelper.app.ui.components.SettingsIconBadge
import com.iconhelper.app.ui.components.StatMetricCard
import com.iconhelper.app.ui.components.StatusTag
import com.iconhelper.app.ui.components.SymbolIcon
import com.iconhelper.app.ui.components.WorkspaceIconPreview
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Error2
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.MagicClone
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Tags
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun DashboardScreen(
    state: MainUiState,
    contentPadding: PaddingValues,
    onScanApps: () -> Unit,
    onBatchMissing: () -> Unit,
    onBatchUpdateAll: () -> Unit,
    onBatchStyleLocal: () -> Unit,
    onDetectBadges: () -> Unit,
    onCancelBatch: () -> Unit,
    onImportMtz: () -> Unit,
    onExportMtz: () -> Unit,
    onNavigateLibrary: (LibraryFilter) -> Unit,
    onNavigateDisputed: (Int) -> Unit,
    onOpenEditor: (String) -> Unit,
    onOpenDynamicStudio: () -> Unit,
) {
    val ratio = if (state.totalCount > 0) state.withIconCount.toFloat() / state.totalCount else 0f
    val percent = (ratio * 100).toInt()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 14.dp,
            end = 14.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 12.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Luminous Hero Card with inner glass highlight
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF2875FF),
                                Color(0xFF4F46F5),
                                Color(0xFF7B3FF6),
                            ),
                        ),
                    )
                    .border(
                        width = 0.8.dp,
                        color = Color.White.copy(alpha = 0.30f),
                        shape = RoundedCornerShape(22.dp),
                    )
                    .padding(18.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.config.themeMetadata.title.ifBlank { "iOS 图标精选" },
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "1024px 官方圆角 PNG · CN 优先",
                                fontSize = 11.5.sp,
                                color = Color.White.copy(alpha = 0.84f),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.22f))
                                .border(0.6.dp, Color.White.copy(alpha = 0.34f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = "$percent%",
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = ratio,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "已就绪 ${state.withIconCount} / ${state.totalCount}",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.94f),
                        )
                        Text(
                            text = "锁定 ${state.lockedCount} · 优化 ${state.styledCount}",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.86f),
                        )
                    }
                }
            }
        }

        // Live batch progress
        if (state.batch.running) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = state.batch.taskLabel,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            TextButton(
                                text = "取消",
                                onClick = onCancelBatch,
                                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                colors = ButtonDefaults.textButtonColors(textColor = AppPalette.AccentRed),
                            )
                        }
                        LinearProgressIndicator(
                            progress = state.batch.fraction,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "${state.batch.current}/${state.batch.total}  ${state.batch.currentAppName.ifBlank { "准备中..." }}  (成功 ${state.batch.succeeded} · 锁定跳过 ${state.batch.skippedLocked} · 争议 ${state.batch.disputed})",
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }

        // 2x2 Glass metric cards
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatMetricCard(
                        title = "已就绪图标",
                        value = "${state.withIconCount}",
                        subtitle = "查看图标库 →",
                        symbol = MiuixIcons.Symbol.GridView,
                        accent = AppPalette.AccentEmerald,
                        onClick = { onNavigateLibrary(LibraryFilter.HAS_ICON) },
                        modifier = Modifier.weight(1f),
                    )
                    StatMetricCard(
                        title = "缺失待补齐",
                        value = "${state.missingCount}",
                        subtitle = "立即筛选 →",
                        symbol = MiuixIcons.Symbol.Download,
                        accent = AppPalette.AccentBlue,
                        onClick = { onNavigateLibrary(LibraryFilter.MISSING) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatMetricCard(
                        title = "牛皮藓图标",
                        value = "${state.badgeCount}",
                        subtitle = "本地识别+手动 →",
                        symbol = MiuixIcons.Symbol.Tags,
                        accent = AppPalette.AccentRed,
                        onClick = { onNavigateDisputed(1) },
                        modifier = Modifier.weight(1f),
                    )
                    StatMetricCard(
                        title = "争议软件",
                        value = "${state.disputedCount}",
                        subtitle = "查看推荐选项 →",
                        symbol = MiuixIcons.Symbol.Error2,
                        accent = AppPalette.AccentAmber,
                        onClick = { onNavigateDisputed(0) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Quick MTZ import/export row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onImportMtz,
                    modifier = Modifier.weight(1f),
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 13.dp),
                ) {
                    SymbolIcon(MiuixIcons.Symbol.Import, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("导入 MTZ", fontSize = 13.sp, maxLines = 1)
                }
                Button(
                    onClick = onExportMtz,
                    modifier = Modifier.weight(1f),
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 13.dp),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    SymbolIcon(MiuixIcons.Symbol.Download, null, modifier = Modifier.size(16.dp), tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text("导出 MTZ", fontSize = 13.sp, color = Color.White, maxLines = 1)
                }
            }
        }

        // HyperOS-styled workflow GlassCard
        item {
            SmallTitle(text = "一键工作流")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                ArrowPreference(
                    title = "扫描本机应用",
                    summary = "已识别桌面应用 ${state.items.count { it.isInstalled }} 个（含系统应用）",
                    startAction = {
                        SettingsIconBadge(MiuixIcons.Symbol.Refresh, AppPalette.AccentBlue)
                    },
                    onClick = onScanApps,
                )
                ArrowPreference(
                    title = "补齐缺失图标",
                    summary = "iOS · CN 优先，自动跳过已锁定项",
                    startAction = {
                        SettingsIconBadge(MiuixIcons.Symbol.Search, AppPalette.AccentEmerald)
                    },
                    onClick = onBatchMissing,
                )
                ArrowPreference(
                    title = "更新全部图标",
                    summary = "保留锁定(不动)项，其余重新获取",
                    startAction = {
                        SettingsIconBadge(MiuixIcons.Symbol.Download, AppPalette.AccentCyan)
                    },
                    onClick = onBatchUpdateAll,
                )
                ArrowPreference(
                    title = "本机高光圆角兜底",
                    summary = "缺失应用直接用原图加高光和 iOS 圆角",
                    startAction = {
                        SettingsIconBadge(MiuixIcons.Symbol.MagicClone, AppPalette.AccentIndigo)
                    },
                    onClick = onBatchStyleLocal,
                )
                ArrowPreference(
                    title = "检测牛皮藓",
                    summary = "本地像素分析角标与横幅，保留手动记录",
                    startAction = {
                        SettingsIconBadge(MiuixIcons.Symbol.Tags, AppPalette.AccentRed)
                    },
                    onClick = onDetectBadges,
                )
                ArrowPreference(
                    title = "特殊系统图标（4 项）",
                    summary = "日历/时钟动态适配 + 应用商店/设置预置图标",
                    startAction = {
                        SettingsIconBadge(MiuixIcons.Symbol.GridView, AppPalette.AccentViolet)
                    },
                    onClick = onOpenDynamicStudio,
                )
            }
        }

        // Preview attention items
        val attentionItems = state.items.filter { it.hasBadge || it.meta.isDisputed }.take(5)
        if (attentionItems.isNotEmpty()) {
            item {
                SmallTitle(text = "待处理提醒")
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        attentionItems.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenEditor(item.packageName) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (item.hasIcon) {
                                    WorkspaceIconPreview(item.iconFilePath, item.meta.iconUpdatedAt, size = 42.dp)
                                } else {
                                    InstalledAppIcon(item.packageName, size = 42.dp)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.appName,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = when {
                                            item.hasBadge -> item.meta.badgeNote.ifBlank {
                                                item.meta.badgeAnalysis.tags.joinToString(" · ").ifBlank { "手动标注牛皮藓" }
                                            }
                                            else -> item.meta.disputeReason.ifBlank { "未匹配到 iOS 对应图标" }
                                        },
                                        fontSize = 11.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                if (item.hasBadge) {
                                    StatusTag("牛皮藓", AppPalette.AccentRed)
                                } else {
                                    StatusTag("争议", AppPalette.AccentAmber)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
