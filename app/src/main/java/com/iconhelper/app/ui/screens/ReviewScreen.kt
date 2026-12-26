package com.iconhelper.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
import com.iconhelper.app.ui.components.StatusTag
import com.iconhelper.app.ui.components.WorkspaceIconPreview
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ReviewScreen(
    state: MainUiState,
    selectedSubTab: Int,
    onSubTabSelected: (Int) -> Unit,
    contentPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    onOpenEditor: (String, Int) -> Unit,
    onApplyCandidate: (String, CandidateIcon) -> Unit,
    onBatchFillBuiltin: () -> Unit,
    onBatchStyleMissing: () -> Unit,
    onSetBadgeOverride: (String, BadgeOverride) -> Unit,
    onDetectBadges: () -> Unit,
) {
    val disputedItems = state.items.filter { it.meta.isDisputed || !it.hasIcon }
    val badgeItems = state.items.filter { it.hasBadge || it.meta.badgeOverride == BadgeOverride.MANUAL_AD_BADGE }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = contentPadding.calculateTopPadding() + 4.dp,
            bottom = contentPadding.calculateBottomPadding() + 12.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            TabRowWithContour(
                tabs = listOf("待确认 (${disputedItems.size})", "疑似角标 (${badgeItems.size})"),
                selectedTabIndex = selectedSubTab,
                onTabSelected = onSubTabSelected,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (selectedSubTab == 0) {
            if (state.missingCount > 0) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column {
                                Text(
                                    text = "还有 ${state.missingCount} 个应用未配置图标",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "可从内置主题源匹配（浅色单色），或使用本机原图裁切",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onBatchFillBuiltin,
                                    enabled = !state.batch.running,
                                    modifier = Modifier.weight(1f),
                                    insideMargin = PaddingValues(vertical = 9.dp),
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                ) {
                                    Text(
                                        text = "内置源补齐",
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onPrimary,
                                        maxLines = 1,
                                    )
                                }
                                Button(
                                    onClick = onBatchStyleMissing,
                                    enabled = !state.batch.running,
                                    modifier = Modifier.weight(1f),
                                    insideMargin = PaddingValues(vertical = 9.dp),
                                ) {
                                    Text(
                                        text = "批量裁切原图",
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            items(disputedItems, key = { it.packageName }) { item ->
                PendingItemCard(
                    item = item,
                    onOpenSearch = { onOpenEditor(item.packageName, 0) },
                    onOpenBuiltin = { onOpenEditor(item.packageName, 1) },
                    onOpenCrop = { onOpenEditor(item.packageName, 2) },
                    onApplyCandidate = { cand -> onApplyCandidate(item.packageName, cand) },
                )
            }

            if (disputedItems.isEmpty()) {
                item {
                    EmptyHintCard(
                        title = "没有待确认的应用",
                        body = "所有已安装应用都已匹配到图标。",
                    )
                }
            }
        } else {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("本地角标检测", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("多线程离线分析贴纸与活动横幅", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                        Spacer(Modifier.width(10.dp))
                        Button(
                            onClick = onDetectBadges,
                            enabled = !state.batch.running,
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text(
                                text = "开始检测",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            items(badgeItems, key = { it.packageName }) { item ->
                BadgeItemCard(
                    item = item,
                    onOpenSearch = { onOpenEditor(item.packageName, 0) },
                    onOpenBuiltin = { onOpenEditor(item.packageName, 1) },
                    onOpenCrop = { onOpenEditor(item.packageName, 2) },
                    onMarkClean = { onSetBadgeOverride(item.packageName, BadgeOverride.MANUAL_CLEAN) },
                )
            }

            if (badgeItems.isEmpty()) {
                item {
                    EmptyHintCard(
                        title = "暂无疑似角标图标",
                        body = "点击「开始检测」可对工作区所有图标进行离线分析。",
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingItemCard(
    item: AppIconItem,
    onOpenSearch: () -> Unit,
    onOpenBuiltin: () -> Unit,
    onOpenCrop: () -> Unit,
    onApplyCandidate: (CandidateIcon) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (item.isInstalled) {
                    InstalledAppIcon(item.packageName, size = 42.dp)
                } else {
                    WorkspaceIconPreview(item.iconFilePath, item.meta.iconUpdatedAt, size = 42.dp)
                }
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
                        text = item.meta.disputeReason.ifBlank { item.packageName },
                        fontSize = 11.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(6.dp))
                StatusTag(
                    text = if (item.meta.isDisputed) "争议" else "缺失",
                    color = if (item.meta.isDisputed) AppPalette.Warning else MiuixTheme.colorScheme.primary,
                )
            }

            if (item.meta.suggestions.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(item.meta.suggestions.take(6), key = { it.trackId }) { cand ->
                        Column(
                            modifier = Modifier
                                .width(68.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MiuixTheme.colorScheme.surfaceVariant)
                                .clickable { onApplyCandidate(cand) }
                                .padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            AsyncImage(
                                model = cand.thumbnailUrl(),
                                contentDescription = cand.trackName,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = cand.trackName,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = cand.visualScore?.let { "${cand.country} 图$it" } ?: cand.country,
                                fontSize = 9.sp,
                                color = when {
                                    cand.visualScore != null && cand.visualScore < 42 -> AppPalette.Danger
                                    cand.visualScore != null && cand.visualScore < 56 -> AppPalette.Warning
                                    else -> MiuixTheme.colorScheme.primary
                                },
                                maxLines = 1,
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
                    onClick = onOpenSearch,
                    modifier = Modifier.weight(1f),
                    insideMargin = PaddingValues(vertical = 9.dp),
                ) {
                    Text("搜图标", fontSize = 12.sp, maxLines = 1)
                }
                Button(
                    onClick = onOpenBuiltin,
                    modifier = Modifier.weight(1f),
                    insideMargin = PaddingValues(vertical = 9.dp),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        text = "内置源",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onPrimary,
                        maxLines = 1,
                    )
                }
                if (item.isInstalled) {
                    Button(
                        onClick = onOpenCrop,
                        modifier = Modifier.weight(1f),
                        insideMargin = PaddingValues(vertical = 9.dp),
                    ) {
                        Text(
                            text = "裁切原图",
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BadgeItemCard(
    item: AppIconItem,
    onOpenSearch: () -> Unit,
    onOpenBuiltin: () -> Unit,
    onOpenCrop: () -> Unit,
    onMarkClean: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WorkspaceIconPreview(item.iconFilePath, item.meta.iconUpdatedAt, size = 50.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = item.appName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            item.meta.badgeOverride == BadgeOverride.MANUAL_AD_BADGE -> item.meta.badgeNote.ifBlank { "手动标注角标异常" }
                            item.meta.badgeAnalysis.tags.isNotEmpty() -> item.meta.badgeAnalysis.tags.joinToString(" · ")
                            else -> "评分 ${item.meta.badgeAnalysis.score}"
                        },
                        fontSize = 11.5.sp,
                        color = AppPalette.Danger,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(
                    text = "标记干净",
                    onClick = onMarkClean,
                    insideMargin = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "内置源",
                    onClick = onOpenBuiltin,
                    insideMargin = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
                TextButton(
                    text = "换图标",
                    onClick = onOpenSearch,
                    insideMargin = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                )
                if (item.isInstalled) {
                    TextButton(
                        text = "裁切",
                        onClick = onOpenCrop,
                        insideMargin = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyHintCard(title: String, body: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 34.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(text = body, fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}
