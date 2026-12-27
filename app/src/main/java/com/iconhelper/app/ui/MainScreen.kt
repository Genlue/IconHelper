package com.iconhelper.app.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.iconhelper.app.ui.components.AppPalette
import com.iconhelper.app.ui.components.DynamicIconsSheet
import com.iconhelper.app.ui.components.IconEditorSheet
import com.iconhelper.app.ui.components.NavIcons
import com.iconhelper.app.ui.components.SymbolIcon
import com.iconhelper.app.ui.components.UpdateDialog
import com.iconhelper.app.ui.screens.AppsScreen
import com.iconhelper.app.ui.screens.ReviewScreen
import com.iconhelper.app.ui.screens.ThemeScreen
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun MainScreen(
    viewModel: IconHelperViewModel,
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val backdrop = rememberLayerBackdrop()

    val scrollBehaviorApps = MiuixScrollBehavior()
    val scrollBehaviorReview = MiuixScrollBehavior()
    val scrollBehaviorTheme = MiuixScrollBehavior()

    var selectedTab by remember { mutableIntStateOf(0) }
    var reviewSubTab by remember { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showDynamicSheet by remember { mutableStateOf(false) }

    val activeScrollBehavior = when (selectedTab) {
        0 -> scrollBehaviorApps
        1 -> scrollBehaviorReview
        else -> scrollBehaviorTheme
    }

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

    // Use "*/*" so Android / HyperOS DocumentsUI preserves the exact `.mtz` extension
    val exportMtzLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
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
        exportMtzLauncher.launch("$baseTitle.mtz")
    }

    val alertTotal = state.items.count { it.meta.isDisputed || !it.hasIcon } + state.badgeCount
    val navItems = remember(alertTotal) {
        listOf(
            GlassNavigationItem(
                icon = NavIcons.Apps,
                label = "应用",
            ),
            GlassNavigationItem(
                icon = NavIcons.Review,
                label = "处理",
                badge = if (alertTotal > 0) {
                    {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(AppPalette.Danger),
                        )
                    }
                } else {
                    null
                },
            ),
            GlassNavigationItem(
                icon = NavIcons.Theme,
                label = "主题",
            ),
        )
    }

    val titles = listOf("应用", "处理", "主题")
    val subtitles = listOf(
        "HyperOS 图标助手",
        "待确认 ${state.items.count { it.meta.isDisputed || !it.hasIcon }} · 疑似角标 ${state.badgeCount}",
        state.config.themeMetadata.title.ifBlank { "MTZ 主题打包" },
    )

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val contentPadding = PaddingValues(
        top = statusTop + 122.dp,
        bottom = navBottom + 96.dp,
    )

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        containerColor = MiuixTheme.colorScheme.surface,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Clean solid Miuix surface recorded into backdrop for real liquid-glass refraction
            // (NO rainbow/mesh gradient blobs!)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MiuixTheme.colorScheme.surface)
                    .layerBackdrop(backdrop),
            ) {
                when (selectedTab) {
                    0 -> AppsScreen(
                        state = state,
                        contentPadding = contentPadding,
                        scrollBehavior = scrollBehaviorApps,
                        showAddDialog = showAddDialog,
                        onDismissAddDialog = { showAddDialog = false },
                        onQueryChange = { viewModel.updateSearchQuery(it) },
                        onFilterChange = { viewModel.updateAppFilter(it) },
                        onScanApps = { viewModel.scanInstalledApps() },
                        onBatchMissing = { viewModel.startBatchFetch(onlyMissing = true) },
                        onRematchAll = { viewModel.startBatchFetch(onlyMissing = false) },
                        onCancelBatch = { viewModel.cancelBatch() },
                        onOpenEditor = { pkg, tab -> viewModel.openEditor(pkg, tab) },
                        onToggleLock = { viewModel.toggleLock(it) },
                        onAddCustomPackage = { pkg, name, alias -> viewModel.addCustomPackage(pkg, name, alias) },
                    )

                    1 -> ReviewScreen(
                        state = state,
                        selectedSubTab = reviewSubTab,
                        onSubTabSelected = { reviewSubTab = it },
                        contentPadding = contentPadding,
                        scrollBehavior = scrollBehaviorReview,
                        onOpenEditor = { pkg, tab -> viewModel.openEditor(pkg, tab) },
                        onApplyCandidate = { pkg, cand -> viewModel.applyCandidate(pkg, cand) },
                        onBatchFillBuiltin = { viewModel.batchFillMissingFromBuiltin() },
                        onBatchStyleMissing = { viewModel.batchFallbackStyleMissingApps() },
                        onSetBadgeOverride = { pkg, ov -> viewModel.setBadgeOverride(pkg, ov) },
                        onDetectBadges = { viewModel.scanAllBadgesLocally() },
                    )

                    2 -> ThemeScreen(
                        state = state,
                        contentPadding = contentPadding,
                        scrollBehavior = scrollBehaviorTheme,
                        onImportMtz = openImportMtz,
                        onExportMtz = openExportMtz,
                        onSaveMetadata = { viewModel.updateThemeMetadata(it) },
                        onUpdateConfig = { viewModel.updateConfig(it) },
                        onSetThemeMode = { viewModel.setThemeMode(it) },
                        onOpenDynamicStudio = { showDynamicSheet = true },
                        onBatchFillBuiltin = { viewModel.batchFillMissingFromBuiltin() },
                        onSaveEdgeGloss = { viewModel.saveEdgeGlossConfig(it) },
                        onClearAdaptationData = { viewModel.clearAllAdaptationData() },
                        onCheckUpdate = { viewModel.checkForUpdates(manual = true) },
                    )
                }
            }

            // Smooth full-resolution Gaussian frosted blur band (eliminates pixelated pyramid aliasing!)
            val surfaceColor = MiuixTheme.colorScheme.surface
            val bandHeight = statusTop + 92.dp
            val scrollAlpha = (activeScrollBehavior.state.collapsedFraction * 1.6f).coerceIn(0f, 1f)
            if (scrollAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(bandHeight)
                        .graphicsLayer {
                            alpha = scrollAlpha
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.0f to Color.Black,
                                    0.60f to Color.Black,
                                    0.85f to Color.Black.copy(alpha = 0.45f),
                                    1.0f to Color.Transparent,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { RectangleShape },
                            effects = {
                                blur(24.dp.toPx())
                            },
                        )
                        .background(
                            Brush.verticalGradient(
                                0.0f to surfaceColor.copy(alpha = 0.78f),
                                0.65f to surfaceColor.copy(alpha = 0.62f),
                                1.0f to surfaceColor.copy(alpha = 0.0f),
                            ),
                        ),
                )
            }

            // Authentic Miuix Liquid-Glass Expanding Large-Title TopAppBar
            GlassTopAppBar(
                title = titles[selectedTab],
                largeTitle = titles[selectedTab],
                subtitle = subtitles[selectedTab],
                expandable = true,
                progressiveBlur = false,
                bandBrush = Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)),
                scrollBehavior = activeScrollBehavior,
                backdrop = backdrop,
                modifier = Modifier.align(Alignment.TopCenter),
                actions = {
                    if (selectedTab == 0) {
                        GlassIconButton(
                            onClick = { showAddDialog = true },
                            backdrop = backdrop,
                        ) {
                            SymbolIcon(
                                symbol = MiuixIcons.Symbol.Add,
                                contentDescription = "添加包名",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        GlassIconButton(
                            onClick = { viewModel.scanInstalledApps() },
                            backdrop = backdrop,
                        ) {
                            SymbolIcon(
                                symbol = MiuixIcons.Symbol.Refresh,
                                contentDescription = "重新扫描",
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                },
            )

            // Snackbar floated above the floating glass bottom navigation pill
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 86.dp, start = 16.dp, end = 16.dp),
            ) {
                SnackbarHost(state = snackbarHostState)
            }

            // Authentic Miuix Floating Liquid-Glass Navigation Bar
            GlassNavigationBar(
                items = navItems,
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
                backdrop = backdrop,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 10.dp),
            )
        }

        val editorItem = state.editorItem
        IconEditorSheet(
            item = editorItem,
            initialTab = state.editorInitialTab,
            searching = state.editorSearching,
            builtinSearching = state.editorBuiltinSearching,
            busy = state.editorBusy,
            searchResults = state.editorSearchResults,
            builtinResults = state.editorBuiltinResults,
            builtinTotalCount = state.builtinTotalCount,
            defaultSearchSource = state.config.iconSearchSource,
            applyGlossOnJiejingku = state.config.applyGlossOnJiejingku,
            onToggleGlossOnJiejingku = { enabled -> viewModel.updateConfig { it.copy(applyGlossOnJiejingku = enabled) } },
            applyGlossOnBuiltin = state.config.applyGlossOnBuiltin,
            onToggleGlossOnBuiltin = { enabled -> viewModel.updateConfig { it.copy(applyGlossOnBuiltin = enabled) } },
            onDismiss = { viewModel.closeEditor() },
            onToggleLock = { editorItem?.let { viewModel.toggleLock(it.packageName) } },
            onSetBadgeOverride = { ov, note -> editorItem?.let { viewModel.setBadgeOverride(it.packageName, ov, note) } },
            onSaveAlias = { alias, pkgAliases -> editorItem?.let { viewModel.saveCustomAlias(it.packageName, alias, pkgAliases) } },
            onSearch = { kw, region, source -> editorItem?.let { viewModel.searchCandidatesForEditor(it.packageName, kw, region, source) } },
            onApplyCandidate = { cand, source, applyGloss -> editorItem?.let { viewModel.applyCandidate(it.packageName, cand, source = source, applyGlossOverride = applyGloss) } },
            onSearchBuiltin = { kw -> editorItem?.let { viewModel.searchBuiltinForEditor(it.packageName, kw) } },
            onApplyBuiltin = { entry, applyGloss -> editorItem?.let { viewModel.applyBuiltinIcon(it.packageName, entry, applyGlossOverride = applyGloss) } },
            onApplyLocalTransform = { tf -> editorItem?.let { viewModel.generateFromInstalledAppIcon(it.packageName, tf) } },
            onLocalImageSelected = { uri, tf -> editorItem?.let { viewModel.replaceWithLocalImage(it.packageName, uri, tf) } },
            onRemoveIcon = { editorItem?.let { viewModel.removeIcon(it.packageName) } },
        )

        DynamicIconsSheet(
            show = showDynamicSheet,
            initialConfig = state.config.dynamicConfig,
            onDismiss = { showDynamicSheet = false },
            onSave = { cfg -> viewModel.saveDynamicConfig(cfg) },
        )

        UpdateDialog(
            show = state.showUpdateDialog,
            release = state.availableRelease,
            downloading = state.updateDownloading,
            progress = state.updateDownloadProgress,
            downloadedBytes = state.updateDownloadedBytes,
            totalBytes = state.updateTotalBytes,
            hasDownloadedFile = state.updateDownloadedFile != null,
            errorText = state.updateError,
            onDismiss = { viewModel.dismissUpdateDialog() },
            onStartDownload = { viewModel.startUpdateDownload() },
            onCancelDownload = { viewModel.cancelUpdateDownload() },
            onInstallNow = { viewModel.installDownloadedUpdate() },
            onOpenBrowser = { viewModel.openReleaseInBrowser() },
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
