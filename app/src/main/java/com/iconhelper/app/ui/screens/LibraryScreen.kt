package com.iconhelper.app.ui.screens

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
import com.iconhelper.app.data.AppIconItem
import com.iconhelper.app.data.BadgeOverride
import com.iconhelper.app.data.IconSource
import com.iconhelper.app.ui.LibraryFilter
import com.iconhelper.app.ui.MainUiState
import com.iconhelper.app.ui.components.AppPalette
import com.iconhelper.app.ui.components.FilterChipPill
import com.iconhelper.app.ui.components.InstalledAppIcon
import com.iconhelper.app.ui.components.StatusTag
import com.iconhelper.app.ui.components.SymbolIcon
import com.iconhelper.app.ui.components.WorkspaceIconPreview
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Unlock
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun LibraryScreen(
    state: MainUiState,
    backdrop: Backdrop,
    contentPadding: PaddingValues,
    showAddDialog: Boolean,
    onDismissAddDialog: () -> Unit,
    onQueryChange: (String) -> Unit,
    onFilterChange: (LibraryFilter) -> Unit,
    onOpenEditor: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onAddCustomPackage: (String, String, String) -> Unit,
) {
    val filtered = remember(state.items, state.libraryQuery, state.libraryFilter) {
        val q = state.libraryQuery.trim().lowercase()
        state.items.filter { item ->
            val passFilter = when (state.libraryFilter) {
                LibraryFilter.ALL -> true
                LibraryFilter.HAS_ICON -> item.hasIcon
                LibraryFilter.MISSING -> !item.hasIcon
                LibraryFilter.BADGE -> item.hasBadge
                LibraryFilter.DISPUTED -> item.meta.isDisputed
                LibraryFilter.LOCKED -> item.meta.locked
                LibraryFilter.SYSTEM -> item.isSystemApp
                LibraryFilter.USER -> item.isInstalled && !item.isSystemApp
                LibraryFilter.MTZ_ONLY -> !item.isInstalled && item.hasIcon
            }
            if (!passFilter) return@filter false
            if (q.isEmpty()) true
            else item.appName.lowercase().contains(q) ||
                item.packageName.lowercase().contains(q) ||
                item.displayAlias.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 14.dp,
            end = 14.dp,
            top = contentPadding.calculateTopPadding() + 6.dp,
            bottom = contentPadding.calculateBottomPadding() + 12.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        // Glass search field scrolls cleanly with content
        item {
            GlassTextField(
                value = state.libraryQuery,
                onValueChange = onQueryChange,
                label = "搜索应用名 / 包名 / 别名",
                useLabelAsPlaceholder = true,
                singleLine = true,
                cornerRadius = 18.dp,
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
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Filter pills row
        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                items(LibraryFilter.entries) { filter ->
                    FilterChipPill(
                        label = filter.label,
                        selected = state.libraryFilter == filter,
                        onClick = { onFilterChange(filter) },
                    )
                }
            }
        }

        items(filtered, key = { it.packageName }) { item ->
            LibraryIconRow(
                item = item,
                onClick = { onOpenEditor(item.packageName) },
                onToggleLock = { onToggleLock(item.packageName) },
            )
        }

        if (filtered.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 44.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "没有匹配的应用或图标",
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddCustomPackageGlassDialog(
            backdrop = backdrop,
            onDismiss = onDismissAddDialog,
            onConfirm = { pkg, name, alias ->
                onAddCustomPackage(pkg, name, alias)
                onDismissAddDialog()
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryIconRow(
    item: AppIconItem,
    onClick: () -> Unit,
    onToggleLock: () -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (item.isInstalled) {
                InstalledAppIcon(item.packageName, size = 34.dp)
                Spacer(Modifier.width(6.dp))
            }
            WorkspaceIconPreview(
                iconFilePath = item.iconFilePath,
                updatedAt = item.meta.iconUpdatedAt,
                size = 48.dp,
            )
            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.appName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.displayAlias.isNotBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "→ ${item.displayAlias}",
                            fontSize = 11.sp,
                            color = AppPalette.AccentBlue,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = item.packageName,
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    if (item.meta.locked) {
                        StatusTag("不动", AppPalette.AccentBlue)
                    }
                    if (item.hasBadge) {
                        StatusTag(
                            if (item.meta.badgeOverride == BadgeOverride.MANUAL_AD_BADGE) "牛皮藓·手动" else "牛皮藓 ${item.meta.badgeAnalysis.score}",
                            AppPalette.AccentRed,
                        )
                    } else if (item.meta.badgeOverride == BadgeOverride.MANUAL_CLEAN) {
                        StatusTag("已确认干净", AppPalette.AccentEmerald)
                    }
                    if (item.meta.isDisputed) {
                        StatusTag("争议", AppPalette.AccentAmber)
                    }
                    when (item.meta.source) {
                        IconSource.DYNAMIC -> StatusTag("动态", AppPalette.AccentViolet)
                        IconSource.APP_STYLED -> StatusTag("本机高光圆角", AppPalette.AccentIndigo)
                        IconSource.LOCAL_IMAGE -> StatusTag("本地图", AppPalette.AccentCyan)
                        IconSource.ITUNES -> {
                            if (item.meta.matchedCountry.isNotBlank()) {
                                StatusTag(item.meta.matchedCountry, AppPalette.AccentEmerald)
                            }
                        }
                        IconSource.MTZ_IMPORT -> StatusTag("MTZ", MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        IconSource.NONE -> Unit
                    }
                    if (item.isSystemApp) {
                        StatusTag("系统", MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
            }

            IconButton(onClick = onToggleLock) {
                SymbolIcon(
                    symbol = if (item.meta.locked) MiuixIcons.Symbol.Lock else MiuixIcons.Symbol.Unlock,
                    contentDescription = if (item.meta.locked) "解除锁定" else "锁定不动",
                    modifier = Modifier.size(20.dp),
                    tint = if (item.meta.locked) AppPalette.AccentBlue else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f),
                )
            }
        }
    }
}

@Composable
private fun AddCustomPackageGlassDialog(
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onConfirm: (pkg: String, appName: String, alias: String) -> Unit,
) {
    var pkg by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }

    GlassDialog(
        show = true,
        backdrop = backdrop,
        title = "添加自定义包名 / 别名",
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextField(
                value = pkg,
                onValueChange = { pkg = it },
                label = "Android 包名（如 com.example.app）",
                useLabelAsPlaceholder = true,
                singleLine = true,
                insideMargin = DpSize(14.dp, 12.dp),
            )
            TextField(
                value = name,
                onValueChange = { name = it },
                label = "显示名称",
                useLabelAsPlaceholder = true,
                singleLine = true,
                insideMargin = DpSize(14.dp, 12.dp),
            )
            TextField(
                value = alias,
                onValueChange = { alias = it },
                label = "App Store 搜索别名（可选）",
                useLabelAsPlaceholder = true,
                singleLine = true,
                insideMargin = DpSize(14.dp, 12.dp),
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
                    Text("添加", color = Color.White, fontSize = 13.sp)
                }
            }
        }
    }
}
