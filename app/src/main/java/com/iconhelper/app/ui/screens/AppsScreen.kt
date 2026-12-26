package com.iconhelper.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iconhelper.app.data.AppIconItem
import com.iconhelper.app.data.BadgeOverride
import com.iconhelper.app.data.IconSource
import com.iconhelper.app.ui.AppFilter
import com.iconhelper.app.ui.MainUiState
import com.iconhelper.app.ui.components.AppPalette
import com.iconhelper.app.ui.components.FilterChipPill
import com.iconhelper.app.ui.components.InstalledAppIcon
import com.iconhelper.app.ui.components.SymbolIcon
import com.iconhelper.app.ui.components.WorkspaceIconPreview
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Unlock
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AppsScreen(
    state: MainUiState,
    contentPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    showAddDialog: Boolean,
    onDismissAddDialog: () -> Unit,
    onQueryChange: (String) -> Unit,
    onFilterChange: (AppFilter) -> Unit,
    onScanApps: () -> Unit,
    onBatchMissing: () -> Unit,
    onRematchAll: () -> Unit,
    onCancelBatch: () -> Unit,
    onOpenEditor: (String, Int) -> Unit,
    onToggleLock: (String) -> Unit,
    onAddCustomPackage: (String, String, String) -> Unit,
) {
    var showRematchDialog by remember { mutableStateOf(false) }
    val filtered = remember(state.items, state.searchQuery, state.appFilter) {
        val q = state.searchQuery.trim().lowercase()
        state.items.filter { item ->
            val passFilter = when (state.appFilter) {
                AppFilter.ALL -> true
                AppFilter.PENDING -> !item.hasIcon || item.meta.isDisputed
                AppFilter.DONE -> item.hasIcon && !item.meta.isDisputed
                AppFilter.BADGE -> item.hasBadge
                AppFilter.LOCKED -> item.meta.locked
            }
            if (!passFilter) return@filter false
            if (q.isEmpty()) true
            else item.appName.lowercase().contains(q) ||
                item.packageName.lowercase().contains(q) ||
                item.displayAlias.lowercase().contains(q)
        }
    }

    val ratio = if (state.totalCount > 0) state.withIconCount.toFloat() / state.totalCount else 0f
    val percent = (ratio * 100).toInt()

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
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Clean Miuix summary card (NO rainbow/purple gradients)
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                text = "已适配 ${state.withIconCount} / ${state.totalCount}",
                                style = MiuixTheme.textStyles.headline1,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "待处理 ${state.pendingCount} · 已锁定 ${state.lockedCount} · 角标 ${state.badgeCount}",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        Text(
                            text = "$percent%",
                            style = MiuixTheme.textStyles.title3,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }

                    LinearProgressIndicator(
                        progress = ratio,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (state.missingCount > 0) {
                            Button(
                                onClick = onBatchMissing,
                                enabled = !state.batch.running,
                                modifier = Modifier.weight(1f),
                                insideMargin = PaddingValues(vertical = 10.dp),
                                colors = ButtonDefaults.buttonColorsPrimary(),
                            ) {
                                Text(
                                    text = "补齐 (${state.missingCount})",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onPrimary,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                            Button(
                                onClick = { showRematchDialog = true },
                                enabled = !state.batch.running,
                                modifier = Modifier.weight(1f),
                                insideMargin = PaddingValues(vertical = 10.dp),
                            ) {
                                Text(
                                    text = "重新匹配",
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                )
                            }
                            Button(
                                onClick = onScanApps,
                                enabled = !state.scanning && !state.batch.running,
                                modifier = Modifier.weight(0.78f),
                                insideMargin = PaddingValues(vertical = 10.dp),
                            ) {
                                Text(
                                    text = if (state.scanning) "扫描中" else "扫描",
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                )
                            }
                        } else {
                            Button(
                                onClick = { showRematchDialog = true },
                                enabled = !state.batch.running,
                                modifier = Modifier.weight(1f),
                                insideMargin = PaddingValues(vertical = 10.dp),
                                colors = ButtonDefaults.buttonColorsPrimary(),
                            ) {
                                Text(
                                    text = "重新匹配",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onPrimary,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                            Button(
                                onClick = onScanApps,
                                enabled = !state.scanning && !state.batch.running,
                                modifier = Modifier.weight(1f),
                                insideMargin = PaddingValues(vertical = 10.dp),
                            ) {
                                Text(
                                    text = if (state.scanning) "扫描中..." else "扫描应用",
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Inline batch progress card (only visible while a task is running)
        if (state.batch.running) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (state.batch.workers > 1) "${state.batch.taskLabel} · ${state.batch.workers}线程" else state.batch.taskLabel,
                                style = MiuixTheme.textStyles.headline2,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            TextButton(
                                text = "取消",
                                onClick = onCancelBatch,
                                insideMargin = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                colors = ButtonDefaults.textButtonColors(textColor = AppPalette.Danger),
                            )
                        }
                        LinearProgressIndicator(
                            progress = state.batch.fraction,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "${state.batch.current}/${state.batch.total}  ${state.batch.currentAppName}  (成功 ${state.batch.succeeded} · 跳过 ${state.batch.skippedLocked} · 待确认 ${state.batch.disputed})",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Search input
        item {
            TextField(
                value = state.searchQuery,
                onValueChange = onQueryChange,
                label = "搜索应用名、包名或别名",
                useLabelAsPlaceholder = true,
                singleLine = true,
                leadingIcon = {
                    SymbolIcon(
                        symbol = MiuixIcons.Symbol.Search,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(start = 12.dp, end = 6.dp)
                            .size(18.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                },
                insideMargin = DpSize(12.dp, 11.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // 5 clean, non-overlapping filter chips
        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                items(AppFilter.entries) { filter ->
                    val count = when (filter) {
                        AppFilter.ALL -> state.totalCount
                        AppFilter.PENDING -> state.pendingCount
                        AppFilter.DONE -> state.items.count { it.hasIcon && !it.meta.isDisputed }
                        AppFilter.BADGE -> state.badgeCount
                        AppFilter.LOCKED -> state.lockedCount
                    }
                    FilterChipPill(
                        label = "${filter.label} $count",
                        selected = state.appFilter == filter,
                        onClick = { onFilterChange(filter) },
                        horizontalPadding = 10.dp,
                    )
                }
            }
        }

        // Authentic Miuix grouped Card for all app rows
        if (filtered.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(0.dp),
                ) {
                    Column {
                        filtered.forEachIndexed { idx, item ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 72.dp, end = 16.dp),
                                )
                            }
                            AppIconRow(
                                item = item,
                                onClick = { onOpenEditor(item.packageName, if (!item.hasIcon && item.meta.isDisputed) 1 else 0) },
                                onToggleLock = { onToggleLock(item.packageName) },
                            )
                        }
                    }
                }
            }
        } else {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = if (state.initialized) "没有匹配的应用" else "正在扫描本机应用...",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddCustomPackageDialog(
            onDismiss = onDismissAddDialog,
            onConfirm = { pkg, name, alias ->
                onAddCustomPackage(pkg, name, alias)
                onDismissAddDialog()
            },
        )
    }

    if (showRematchDialog) {
        val unlockedCount = state.items.count { it.isInstalled && !it.meta.locked }
        OverlayDialog(
            show = true,
            title = "重新匹配全部应用？",
            summary = "将对 $unlockedCount 个未锁定应用重新开始一次适配（已锁定及系统特殊图标会保留不变）。",
            onDismissRequest = { showRematchDialog = false },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showRematchDialog = false },
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        showRematchDialog = false
                        onRematchAll()
                    },
                    insideMargin = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        text = "开始重新匹配",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun AppIconRow(
    item: AppIconItem,
    onClick: () -> Unit,
    onToggleLock: () -> Unit,
) {
    val dotColor = when {
        item.hasBadge -> AppPalette.Danger
        item.meta.isDisputed -> AppPalette.Warning
        item.meta.locked -> MiuixTheme.colorScheme.primary
        !item.hasIcon -> MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f)
        else -> null
    }

    val statusText = buildString {
        when {
            item.meta.source == IconSource.DYNAMIC -> append(item.meta.matchedTrackName.ifBlank { "特殊系统图标" })
            item.meta.source == IconSource.BUILTIN -> append("内置源 · ${item.meta.matchedCountry}")
            item.meta.source == IconSource.ITUNES -> append("App Store · ${item.meta.matchedCountry}")
            item.meta.source == IconSource.APP_STYLED -> append("本机裁切 · ${item.meta.localTransform.fillMode.label}")
            item.meta.source == IconSource.LOCAL_IMAGE -> append("本地图片")
            item.meta.source == IconSource.MTZ_IMPORT -> append("来自 MTZ")
            item.meta.isDisputed -> {
                val vs = item.meta.visualScore
                if (vs != null && vs < 42) append("图标差异大（图$vs%）· 待确认")
                else if (vs != null) append("相似度偏低（图$vs%）· 待确认")
                else append("待人工确认")
            }
            else -> append("未匹配图标")
        }
        if (item.meta.isDisputed && item.meta.source != IconSource.NONE) {
            val vs = item.meta.visualScore
            append(if (vs != null && vs < 42) " · 图标差异大" else " · 待确认")
        }
        if (item.hasBadge) {
            append(if (item.meta.badgeOverride == BadgeOverride.MANUAL_AD_BADGE) " · 角标异常" else " · 疑似角标")
        }
        if (item.meta.locked) {
            append(" · 已锁定")
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(46.dp)) {
            if (item.hasIcon) {
                WorkspaceIconPreview(
                    iconFilePath = item.iconFilePath,
                    updatedAt = item.meta.iconUpdatedAt,
                    size = 46.dp,
                )
            } else if (item.isInstalled) {
                InstalledAppIcon(
                    packageName = item.packageName,
                    size = 46.dp,
                    modifier = Modifier.alpha(0.68f),
                )
            } else {
                WorkspaceIconPreview(iconFilePath = null, updatedAt = 0L, size = 46.dp)
            }

            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(MiuixTheme.colorScheme.surfaceContainer)
                        .padding(1.5.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.appName,
                style = MiuixTheme.textStyles.headline1,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = statusText,
                style = MiuixTheme.textStyles.body2,
                color = when {
                    item.hasBadge -> AppPalette.Danger
                    item.meta.isDisputed -> AppPalette.Warning
                    else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        IconButton(onClick = onToggleLock) {
            SymbolIcon(
                symbol = if (item.meta.locked) MiuixIcons.Symbol.Lock else MiuixIcons.Symbol.Unlock,
                contentDescription = if (item.meta.locked) "解除锁定" else "锁定",
                modifier = Modifier.size(18.dp),
                tint = if (item.meta.locked) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.38f),
            )
        }
    }
}

@Composable
private fun AddCustomPackageDialog(
    onDismiss: () -> Unit,
    onConfirm: (pkg: String, appName: String, alias: String) -> Unit,
) {
    var pkg by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }

    OverlayDialog(
        show = true,
        title = "添加自定义包名",
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextField(
                value = pkg,
                onValueChange = { pkg = it },
                label = "Android 包名（如 com.example.app）",
                useLabelAsPlaceholder = true,
                singleLine = true,
                insideMargin = DpSize(14.dp, 11.dp),
            )
            TextField(
                value = name,
                onValueChange = { name = it },
                label = "显示名称",
                useLabelAsPlaceholder = true,
                singleLine = true,
                insideMargin = DpSize(14.dp, 11.dp),
            )
            TextField(
                value = alias,
                onValueChange = { alias = it },
                label = "App Store 搜索别名（可选）",
                useLabelAsPlaceholder = true,
                singleLine = true,
                insideMargin = DpSize(14.dp, 11.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    text = "取消",
                    onClick = onDismiss,
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onConfirm(pkg, name, alias) },
                    insideMargin = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text("添加", color = MiuixTheme.colorScheme.onPrimary, fontSize = 13.sp)
                }
            }
        }
    }
}
