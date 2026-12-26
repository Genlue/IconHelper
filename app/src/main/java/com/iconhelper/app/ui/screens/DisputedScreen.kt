package com.iconhelper.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.iconhelper.app.data.AppIconItem
import com.iconhelper.app.data.BadgeOverride
import com.iconhelper.app.data.CandidateIcon
import com.iconhelper.app.ui.MainUiState
import com.iconhelper.app.ui.components.AppPalette
import com.iconhelper.app.ui.components.InstalledAppIcon
import com.iconhelper.app.ui.components.SettingsIconBadge
import com.iconhelper.app.ui.components.StatusTag
import com.iconhelper.app.ui.components.SymbolIcon
import com.iconhelper.app.ui.components.WorkspaceIconPreview
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.MagicClone
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Tags
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun DisputedScreen(
    state: MainUiState,
    selectedSubTab: Int,
    contentPadding: PaddingValues,
    onOpenEditor: (String) -> Unit,
    onApplyCandidate: (String, CandidateIcon) -> Unit,
    onStyleInstalledIcon: (String) -> Unit,
    onBatchStyleMissing: () -> Unit,
    onSetBadgeOverride: (String, BadgeOverride) -> Unit,
    onDetectBadges: () -> Unit,
) {
    val disputedItems = state.items.filter { it.meta.isDisputed }
    val badgeItems = state.items.filter { it.hasBadge || it.meta.badgeOverride == BadgeOverride.MANUAL_AD_BADGE }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 14.dp,
            end = 14.dp,
            top = contentPadding.calculateTopPadding() + 4.dp,
            bottom = contentPadding.calculateBottomPadding() + 12.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (selectedSubTab == 0) {
            if (state.missingCount > 0) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SettingsIconBadge(MiuixIcons.Symbol.MagicClone, AppPalette.AccentIndigo)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "未匹配到 iOS 图标？",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "将 ${state.missingCount} 个缺失应用生成高光圆角 PNG",
                                    fontSize = 11.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = onBatchStyleMissing,
                                insideMargin = PaddingValues(horizontal = 13.dp, vertical = 8.dp),
                                colors = ButtonDefaults.buttonColorsPrimary(),
                            ) {
                                Text("批量兜底", fontSize = 12.sp, color = Color.White, maxLines = 1)
                            }
                        }
                    }
                }
            }

            items(disputedItems, key = { it.packageName }) { item ->
                DisputedItemCard(
                    item = item,
                    onOpenEditor = { onOpenEditor(item.packageName) },
                    onApplyCandidate = { cand -> onApplyCandidate(item.packageName, cand) },
                    onStyleInstalled = { onStyleInstalledIcon(item.packageName) },
                )
            }

            if (disputedItems.isEmpty()) {
                item {
                    EmptyGlassHintCard(
                        title = "暂无争议软件",
                        body = "执行扫描或批量获取后，安卓独有或低置信度的应用会自动汇集于此，并提供替代候选与本机高光圆角一键兜底。",
                    )
                }
            }
        } else {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SettingsIconBadge(MiuixIcons.Symbol.Tags, AppPalette.AccentRed)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("本地像素级牛皮藓识别", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            Text("离线检测角标/横幅，手动标注永久记录", fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = onDetectBadges,
                            insideMargin = PaddingValues(horizontal = 13.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text("重新检测", fontSize = 12.sp, color = Color.White, maxLines = 1)
                        }
                    }
                }
            }

            items(badgeItems, key = { it.packageName }) { item ->
                BadgeItemCard(
                    item = item,
                    onOpenEditor = { onOpenEditor(item.packageName) },
                    onMarkClean = { onSetBadgeOverride(item.packageName, BadgeOverride.MANUAL_CLEAN) },
                    onStyleInstalled = { onStyleInstalledIcon(item.packageName) },
                )
            }

            if (badgeItems.isEmpty()) {
                item {
                    EmptyGlassHintCard(
                        title = "暂无疑似牛皮藓图标",
                        body = "已抓回的图标经本地检测均为干净状态；你也可以随时在「图标库」点击任意图标手动标注。",
                    )
                }
            }
        }
    }
}

@Composable
private fun DisputedItemCard(
    item: AppIconItem,
    onOpenEditor: () -> Unit,
    onApplyCandidate: (CandidateIcon) -> Unit,
    onStyleInstalled: () -> Unit,
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InstalledAppIcon(item.packageName, size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.appName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.packageName,
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(6.dp))
                StatusTag("争议", AppPalette.AccentAmber)
            }

            if (item.meta.disputeReason.isNotBlank()) {
                Text(
                    text = item.meta.disputeReason,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }

            if (item.meta.suggestions.isNotEmpty()) {
                Text("适宜选择（点击立即应用）", fontSize = 11.sp, color = AppPalette.AccentBlue, fontWeight = FontWeight.Medium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(item.meta.suggestions.take(6), key = { it.trackId }) { cand ->
                        Column(
                            modifier = Modifier
                                .width(72.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                .clickable { onApplyCandidate(cand) }
                                .padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            AsyncImage(
                                model = cand.thumbnailUrl(),
                                contentDescription = cand.trackName,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(11.dp)),
                                contentScale = ContentScale.Crop,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = cand.trackName,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = cand.country,
                                fontSize = 9.sp,
                                color = AppPalette.AccentBlue,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onOpenEditor,
                    modifier = Modifier.weight(1f),
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    SymbolIcon(MiuixIcons.Symbol.Search, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("搜索/本地图", fontSize = 12.sp, maxLines = 1)
                }
                if (item.isInstalled) {
                    Button(
                        onClick = onStyleInstalled,
                        modifier = Modifier.weight(1f),
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        SymbolIcon(MiuixIcons.Symbol.MagicClone, null, modifier = Modifier.size(15.dp), tint = Color.White)
                        Spacer(Modifier.width(5.dp))
                        Text("本机高光圆角", fontSize = 12.sp, color = Color.White, maxLines = 1)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BadgeItemCard(
    item: AppIconItem,
    onOpenEditor: () -> Unit,
    onMarkClean: () -> Unit,
    onStyleInstalled: () -> Unit,
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WorkspaceIconPreview(item.iconFilePath, item.meta.iconUpdatedAt, size = 58.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = item.appName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        if (item.meta.badgeOverride == BadgeOverride.MANUAL_AD_BADGE) {
                            StatusTag("手动标注牛皮藓", AppPalette.AccentRed)
                        } else {
                            StatusTag("疑似评分 ${item.meta.badgeAnalysis.score}", AppPalette.AccentRed)
                        }
                        item.meta.badgeAnalysis.tags.forEach { tag ->
                            StatusTag(tag, AppPalette.AccentAmber)
                        }
                    }
                    if (item.meta.badgeNote.isNotBlank()) {
                        Text(
                            text = "备注：${item.meta.badgeNote}",
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    text = "标记干净",
                    onClick = onMarkClean,
                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "换图/详情",
                    onClick = onOpenEditor,
                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
                if (item.isInstalled) {
                    TextButton(
                        text = "本机原图",
                        onClick = onStyleInstalled,
                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyGlassHintCard(title: String, body: String) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = body,
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}
