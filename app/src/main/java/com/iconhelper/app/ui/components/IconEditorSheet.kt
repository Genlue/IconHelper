package com.iconhelper.app.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.iconhelper.app.data.AppIconItem
import com.iconhelper.app.data.BadgeOverride
import com.iconhelper.app.data.CandidateIcon
import com.iconhelper.app.data.IconSource
import com.iconhelper.app.data.SystemAppAliases
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.MagicClone
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Unlock
import top.yukonga.miuix.kmp.theme.MiuixTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IconEditorSheet(
    item: AppIconItem?,
    backdrop: Backdrop,
    searching: Boolean,
    busy: Boolean,
    searchResults: List<CandidateIcon>,
    applySquircleDefault: Boolean,
    onDismiss: () -> Unit,
    onToggleLock: () -> Unit,
    onSetBadgeOverride: (BadgeOverride, String) -> Unit,
    onSaveAlias: (String, String) -> Unit,
    onSearch: (keyword: String, region: String) -> Unit,
    onApplyCandidate: (CandidateIcon) -> Unit,
    onLocalImageSelected: (Uri, Boolean) -> Unit,
    onGenerateFromInstalled: () -> Unit,
    onRemoveIcon: () -> Unit,
) {
    val show = item != null
    var searchKeyword by remember(item?.packageName) { mutableStateOf(item?.effectiveSearchName.orEmpty()) }
    var selectedRegion by remember(item?.packageName) { mutableStateOf("auto") }
    var customAlias by remember(item?.packageName) { mutableStateOf(item?.meta?.customAlias.orEmpty()) }
    var pkgAliases by remember(item?.packageName) { mutableStateOf(item?.meta?.packageAliases?.joinToString(", ").orEmpty()) }
    var badgeNote by remember(item?.packageName) { mutableStateOf(item?.meta?.badgeNote.orEmpty()) }
    var squircleLocal by remember(item?.packageName, applySquircleDefault) { mutableStateOf(applySquircleDefault) }
    val compactMargin = DpSize(14.dp, 11.dp)

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            onLocalImageSelected(uri, squircleLocal)
        }
    }

    LaunchedEffect(item?.packageName) {
        if (item != null && searchResults.isEmpty()) {
            val hint = item.effectiveSearchName
            if (hint.isNotBlank()) searchKeyword = hint
        }
    }

    GlassBottomSheet(
        show = show,
        backdrop = backdrop,
        title = item?.appName ?: "",
        onDismissRequest = onDismiss,
    ) { sheetPadding ->
        if (item == null) return@GlassBottomSheet

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = sheetPadding.calculateTopPadding() + 4.dp,
                    bottom = sheetPadding.calculateBottomPadding() + 24.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            // Top preview comparison GlassCard
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                if (item.isInstalled) {
                                    InstalledAppIcon(item.packageName, size = 54.dp)
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(MiuixTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("MTZ", fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text("本机", fontSize = 10.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                            Text(
                                text = "  →  ",
                                fontSize = 16.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                WorkspaceIconPreview(
                                    iconFilePath = item.iconFilePath,
                                    updatedAt = item.meta.iconUpdatedAt,
                                    size = 64.dp,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text("导出 1024px", fontSize = 10.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (busy) {
                                InfiniteProgressIndicator(modifier = Modifier.size(22.dp))
                            }
                            val srcLabel = when (item.meta.source) {
                                IconSource.DYNAMIC -> "动态图标 · fancy_icons"
                                IconSource.ITUNES -> "App Store · ${item.meta.matchedCountry}"
                                IconSource.LOCAL_IMAGE -> "本地图片替换"
                                IconSource.APP_STYLED -> "本机高光圆角"
                                IconSource.MTZ_IMPORT -> "导入自 MTZ"
                                IconSource.NONE -> "尚未配置"
                            }
                            StatusTag(
                                text = srcLabel,
                                color = when (item.meta.source) {
                                    IconSource.DYNAMIC -> AppPalette.AccentViolet
                                    IconSource.APP_STYLED -> AppPalette.AccentIndigo
                                    IconSource.LOCAL_IMAGE -> AppPalette.AccentCyan
                                    IconSource.ITUNES -> AppPalette.AccentBlue
                                    else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                            )
                            if (item.meta.locked) {
                                StatusTag("已锁定 · 不动", AppPalette.AccentBlue)
                            }
                            if (item.hasBadge) {
                                StatusTag(
                                    if (item.meta.badgeOverride == BadgeOverride.MANUAL_AD_BADGE) "手动标注牛皮藓" else "疑似牛皮藓 ${item.meta.badgeAnalysis.score}",
                                    AppPalette.AccentRed,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = item.packageName,
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.meta.isDisputed && item.meta.disputeReason.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "争议提示：${item.meta.disputeReason}",
                            fontSize = 11.sp,
                            color = AppPalette.AccentAmber,
                        )
                    }
                    if (item.meta.badgeAnalysis.tags.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            item.meta.badgeAnalysis.tags.forEach { tag ->
                                StatusTag(tag, AppPalette.AccentRed)
                            }
                        }
                    }
                }
            }

            // Quick lock + local image
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onToggleLock,
                    modifier = Modifier.weight(1f),
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
                    colors = if (item.meta.locked) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
                ) {
                    SymbolIcon(
                        symbol = if (item.meta.locked) MiuixIcons.Symbol.Lock else MiuixIcons.Symbol.Unlock,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (item.meta.locked) Color.White else MiuixTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (item.meta.locked) "已锁定(不动)" else "锁定为不动",
                        fontSize = 12.sp,
                        color = if (item.meta.locked) Color.White else MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }

                Button(
                    onClick = { imagePicker.launch("image/*") },
                    modifier = Modifier.weight(1f),
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
                ) {
                    SymbolIcon(
                        symbol = MiuixIcons.Symbol.Image,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("本地图片", fontSize = 12.sp, maxLines = 1)
                }
            }

            if (item.isInstalled) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onGenerateFromInstalled,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SettingsIconBadge(MiuixIcons.Symbol.MagicClone, AppPalette.AccentIndigo, size = 36.dp, iconSize = 20.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "用本机图标生成（同款高光 + iOS 圆角）",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "适合无对应 iOS 版的应用，自动裁切 1024px PNG",
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }

            // Manual badge override
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("牛皮藓标注（本地检测 + 手动记录）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        FilterChipPill(
                            label = "自动判断",
                            selected = item.meta.badgeOverride == BadgeOverride.AUTO,
                            onClick = { onSetBadgeOverride(BadgeOverride.AUTO, badgeNote) },
                        )
                        FilterChipPill(
                            label = "标注牛皮藓",
                            selected = item.meta.badgeOverride == BadgeOverride.MANUAL_AD_BADGE,
                            onClick = { onSetBadgeOverride(BadgeOverride.MANUAL_AD_BADGE, badgeNote) },
                        )
                        FilterChipPill(
                            label = "标记干净",
                            selected = item.meta.badgeOverride == BadgeOverride.MANUAL_CLEAN,
                            onClick = { onSetBadgeOverride(BadgeOverride.MANUAL_CLEAN, badgeNote) },
                        )
                    }
                    TextField(
                        value = badgeNote,
                        onValueChange = { badgeNote = it },
                        label = "备注（例如：618活动角标）",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        insideMargin = compactMargin,
                    )
                }
            }

            // App Store search
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("App Store 搜索替换（1024px 官方圆角 PNG）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextField(
                            value = searchKeyword,
                            onValueChange = { searchKeyword = it },
                            label = "关键词 / App Store 链接 / ID",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                            insideMargin = compactMargin,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { onSearch(searchKeyword, selectedRegion) },
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            SymbolIcon(
                                symbol = MiuixIcons.Symbol.Search,
                                contentDescription = "搜索",
                                modifier = Modifier.size(16.dp),
                                tint = Color.White,
                            )
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val regions = listOf(
                            "auto" to "CN优先",
                            "cn" to "CN",
                            "us" to "US",
                            "hk" to "HK",
                            "tw" to "TW",
                            "jp" to "JP",
                            "kr" to "KR",
                        )
                        items(regions) { (code, label) ->
                            FilterChipPill(
                                label = label,
                                selected = selectedRegion == code,
                                onClick = { selectedRegion = code },
                            )
                        }
                    }

                    val ruleTerms = remember(item.packageName, item.appName) {
                        SystemAppAliases.ruleFor(item.packageName, item.appName)?.suggestedTerms.orEmpty()
                    }
                    if (ruleTerms.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(ruleTerms) { term ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(AppPalette.AccentAmber.copy(alpha = 0.14f))
                                        .clickable {
                                            searchKeyword = term
                                            onSearch(term, selectedRegion)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text("推荐: $term", fontSize = 11.sp, color = AppPalette.AccentAmber)
                                }
                            }
                        }
                    }

                    if (searching) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            InfiniteProgressIndicator(modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("正在检索 App Store iOS 图标...", fontSize = 12.sp)
                        }
                    } else if (searchResults.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            searchResults.take(10).forEach { cand ->
                                CandidateRow(
                                    candidate = cand,
                                    onSelect = { onApplyCandidate(cand) },
                                )
                            }
                        }
                    }
                }
            }

            // Alias editor
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("应用名别名 & 包名别名", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    TextField(
                        value = customAlias,
                        onValueChange = { customAlias = it },
                        label = "搜索别名（如：Photos / 微信 / 替代名）",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        insideMargin = compactMargin,
                    )
                    TextField(
                        value = pkgAliases,
                        onValueChange = { pkgAliases = it },
                        label = "MTZ 包名别名（逗号分隔，导出同步写入）",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        insideMargin = compactMargin,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChipPill(
                            label = if (squircleLocal) "本地图圆角: 开" else "本地图圆角: 关",
                            selected = squircleLocal,
                            onClick = { squircleLocal = !squircleLocal },
                        )
                        Button(
                            onClick = { onSaveAlias(customAlias, pkgAliases) },
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text("保存别名", fontSize = 12.sp, color = Color.White)
                        }
                    }
                }
            }

            if (item.hasIcon) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        text = "从 MTZ 移除此图标",
                        onClick = onRemoveIcon,
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        colors = ButtonDefaults.textButtonColors(textColor = AppPalette.AccentRed),
                    )
                }
            }
        }
    }
}

@Composable
private fun CandidateRow(
    candidate: CandidateIcon,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f))
            .clickable(onClick = onSelect)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = candidate.thumbnailUrl(),
            contentDescription = candidate.trackName,
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(11.dp)),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = candidate.trackName,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${candidate.artistName} · ${candidate.genre}",
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        Column(horizontalAlignment = Alignment.End) {
            StatusTag(candidate.country, if (candidate.country == "CN") AppPalette.AccentEmerald else AppPalette.AccentBlue)
            if (candidate.visualScore != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "文${candidate.matchScore}%·图${candidate.visualScore}%",
                    fontSize = 9.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            } else if (candidate.matchScore > 0) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${candidate.matchScore}%",
                    fontSize = 10.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}
