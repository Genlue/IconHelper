package com.iconhelper.app.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.iconhelper.app.ui.components.AmbientMeshBackground
import com.iconhelper.app.ui.components.AppPalette
import com.iconhelper.app.ui.components.DynamicIconsSheet
import com.iconhelper.app.ui.components.IconEditorSheet
import com.iconhelper.app.ui.components.NavIcons
import com.iconhelper.app.ui.components.SymbolIcon
import com.iconhelper.app.ui.screens.DashboardScreen
import com.iconhelper.app.ui.screens.DisputedScreen
import com.iconhelper.app.ui.screens.LibraryScreen
import com.iconhelper.app.ui.screens.ThemeScreen
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import androidx.compose.foundation.layout.fillMaxWidth

@Composable
fun MainScreen(
    viewModel: IconHelperViewModel,
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val backdrop = rememberLayerBackdrop()

    var selectedTab by remember { mutableIntStateOf(0) }
    var disputedSubTab by remember { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showDynamicSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val importMtzLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            val name = queryDisplayName(context, uri) ?: "imported.mtz"
            viewModel.importMtz(uri, name)
        }
    }

    val exportMtzLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.exportMtz(uri)
        }
    }

    val openImportMtz: () -> Unit = {
        importMtzLauncher.launch(arrayOf("*/*"))
    }
    val openExportMtz: () -> Unit = {
        val baseTitle = state.config.themeMetadata.title.ifBlank { "IconHelper_iOS" }
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        exportMtzLauncher.launch("${baseTitle}_HyperOS4.mtz")
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val contentPadding = PaddingValues(
        top = statusTop + if (selectedTab == 2) 126.dp else 68.dp,
        bottom = navBottom + 96.dp,
    )

    val alertTotal = state.disputedCount + state.badgeCount
    val navItems = remember(alertTotal) {
        listOf(
            GlassNavigationItem(
                icon = NavIcons.Home,
                label = "总览",
            ),
            GlassNavigationItem(
                icon = NavIcons.Grid,
                label = "图标库",
            ),
            GlassNavigationItem(
                icon = NavIcons.Alert,
                label = "争议",
                badge = if (alertTotal > 0) {
                    {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(AppPalette.AccentRed),
                        )
                    }
                } else {
                    null
                },
            ),
            GlassNavigationItem(
                icon = NavIcons.Package,
                label = "主题",
            ),
        )
    }

    val titles = listOf(
        "图标助手",
        "图标库",
        "争议与审查",
        "主题打包",
    )
    val subtitles = listOf(
        "HyperOS 4 · iOS 图标管理",
        "已就绪 ${state.withIconCount} / ${state.totalCount}",
        "争议 ${state.disputedCount} · 牛皮藓 ${state.badgeCount}",
        if (state.config.lastMtzName.isNotBlank()) state.config.lastMtzName else "uiVersion 120 · adapter 18.0",
    )

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        containerColor = Color.Transparent,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
        // Layer recorded into backdrop for real liquid-glass refraction/blur
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop),
        ) {
            AmbientMeshBackground()

            when (selectedTab) {
                0 -> DashboardScreen(
                    state = state,
                    contentPadding = contentPadding,
                    onScanApps = { viewModel.scanInstalledApps() },
                    onBatchMissing = { viewModel.startBatchFetch(onlyMissing = true) },
                    onBatchUpdateAll = { viewModel.startBatchFetch(onlyMissing = false) },
                    onBatchStyleLocal = { viewModel.batchFallbackStyleMissingApps() },
                    onDetectBadges = { viewModel.scanAllBadgesLocally() },
                    onCancelBatch = { viewModel.cancelBatch() },
                    onImportMtz = openImportMtz,
                    onExportMtz = openExportMtz,
                    onNavigateLibrary = { filter ->
                        viewModel.updateLibraryFilter(filter)
                        selectedTab = 1
                    },
                    onNavigateDisputed = { subTab ->
                        disputedSubTab = subTab
                        selectedTab = 2
                    },
                    onOpenEditor = { pkg -> viewModel.openEditor(pkg) },
                    onOpenDynamicStudio = { showDynamicSheet = true },
                )

                1 -> LibraryScreen(
                    state = state,
                    backdrop = backdrop,
                    contentPadding = contentPadding,
                    showAddDialog = showAddDialog,
                    onDismissAddDialog = { showAddDialog = false },
                    onQueryChange = { viewModel.updateLibraryQuery(it) },
                    onFilterChange = { viewModel.updateLibraryFilter(it) },
                    onOpenEditor = { viewModel.openEditor(it) },
                    onToggleLock = { viewModel.toggleLock(it) },
                    onAddCustomPackage = { pkg, name, alias -> viewModel.addCustomPackage(pkg, name, alias) },
                )

                2 -> DisputedScreen(
                    state = state,
                    selectedSubTab = disputedSubTab,
                    contentPadding = contentPadding,
                    onOpenEditor = { viewModel.openEditor(it) },
                    onApplyCandidate = { pkg, cand -> viewModel.applyCandidate(pkg, cand) },
                    onStyleInstalledIcon = { pkg -> viewModel.generateFromInstalledAppIcon(pkg) },
                    onBatchStyleMissing = { viewModel.batchFallbackStyleMissingApps() },
                    onSetBadgeOverride = { pkg, ov -> viewModel.setBadgeOverride(pkg, ov) },
                    onDetectBadges = { viewModel.scanAllBadgesLocally() },
                )

                3 -> ThemeScreen(
                    state = state,
                    backdrop = backdrop,
                    contentPadding = contentPadding,
                    onImportMtz = openImportMtz,
                    onExportMtz = openExportMtz,
                    onSaveMetadata = { viewModel.updateThemeMetadata(it) },
                    onUpdateConfig = { viewModel.updateConfig(it) },
                    onSetThemeMode = { viewModel.setThemeMode(it) },
                    onOpenDynamicStudio = { showDynamicSheet = true },
                )
            }
        }

        // Floating Liquid-Glass Top App Bar
        GlassTopAppBar(
            title = titles[selectedTab],
            subtitle = subtitles[selectedTab],
            expandable = false,
            progressiveBlur = true,
            backdrop = backdrop,
            modifier = Modifier.align(Alignment.TopCenter),
            actions = {
                when (selectedTab) {
                    0 -> GlassIconButton(
                        onClick = { viewModel.scanInstalledApps() },
                        backdrop = backdrop,
                    ) {
                        SymbolIcon(
                            symbol = MiuixIcons.Symbol.Refresh,
                            contentDescription = "重新扫描",
                            modifier = Modifier.size(19.dp),
                        )
                    }

                    1 -> GlassIconButton(
                        onClick = { showAddDialog = true },
                        backdrop = backdrop,
                    ) {
                        SymbolIcon(
                            symbol = MiuixIcons.Symbol.Add,
                            contentDescription = "添加包名",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            },
        )

        // Pinned liquid-glass segmented control OUTSIDE layerBackdrop (prevents RenderNode recursion!)
        if (selectedTab == 2) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = statusTop + 68.dp, start = 14.dp, end = 14.dp)
                    .fillMaxWidth(),
            ) {
                GlassSegmentedTabRow(
                    tabs = listOf("争议软件 (${state.disputedCount})", "牛皮藓 (${state.badgeCount})"),
                    selectedIndex = disputedSubTab,
                    onSelect = { disputedSubTab = it },
                    backdrop = backdrop,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Snackbar floated cleanly above the glass bottom navigation pill
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 86.dp, start = 16.dp, end = 16.dp),
        ) {
            SnackbarHost(state = snackbarHostState)
        }

        // Floating Miuix Liquid-Glass Navigation Bar!
        GlassNavigationBar(
            items = navItems,
            selectedIndex = selectedTab,
            onSelect = { selectedTab = it },
            backdrop = backdrop,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 10.dp),
        )
        }

        val editorItem = state.editorItem
        IconEditorSheet(
            item = editorItem,
            backdrop = backdrop,
            searching = state.editorSearching,
            busy = state.editorBusy,
            searchResults = state.editorSearchResults,
            applySquircleDefault = state.config.applySquircleOnLocalImport,
            onDismiss = { viewModel.closeEditor() },
            onToggleLock = { editorItem?.let { viewModel.toggleLock(it.packageName) } },
            onSetBadgeOverride = { ov, note -> editorItem?.let { viewModel.setBadgeOverride(it.packageName, ov, note) } },
            onSaveAlias = { alias, pkgAliases -> editorItem?.let { viewModel.saveCustomAlias(it.packageName, alias, pkgAliases) } },
            onSearch = { kw, region -> editorItem?.let { viewModel.searchCandidatesForEditor(it.packageName, kw, region) } },
            onApplyCandidate = { cand -> editorItem?.let { viewModel.applyCandidate(it.packageName, cand) } },
            onLocalImageSelected = { uri, squircle -> editorItem?.let { viewModel.replaceWithLocalImage(it.packageName, uri, squircle) } },
            onGenerateFromInstalled = { editorItem?.let { viewModel.generateFromInstalledAppIcon(it.packageName) } },
            onRemoveIcon = { editorItem?.let { viewModel.removeIcon(it.packageName) } },
        )

        DynamicIconsSheet(
            show = showDynamicSheet,
            backdrop = backdrop,
            initialConfig = state.config.dynamicConfig,
            onDismiss = { showDynamicSheet = false },
            onSave = { cfg -> viewModel.saveDynamicConfig(cfg) },
        )
    }
}

private fun queryDisplayName(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
