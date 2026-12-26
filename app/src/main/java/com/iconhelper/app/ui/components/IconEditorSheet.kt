package com.iconhelper.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.iconhelper.app.data.AppIconItem
import com.iconhelper.app.data.BadgeOverride
import com.iconhelper.app.data.BuiltinIconEntry
import com.iconhelper.app.data.BuiltinIconSource
import com.iconhelper.app.data.CandidateIcon
import com.iconhelper.app.data.IconSearchSource
import com.iconhelper.app.data.IconSource
import com.iconhelper.app.data.ImageProcessor
import com.iconhelper.app.data.LocalFillMode
import com.iconhelper.app.data.LocalIconTransform
import com.iconhelper.app.data.SystemAppAliases
import com.iconhelper.app.util.SquirclePath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Unlock
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
fun IconEditorSheet(
    item: AppIconItem?,
    initialTab: Int,
    searching: Boolean,
    builtinSearching: Boolean,
    busy: Boolean,
    searchResults: List<CandidateIcon>,
    builtinResults: List<BuiltinIconEntry>,
    builtinTotalCount: Int,
    defaultSearchSource: IconSearchSource,
    applyGlossOnJiejingku: Boolean,
    onToggleGlossOnJiejingku: (Boolean) -> Unit,
    applyGlossOnBuiltin: Boolean,
    onToggleGlossOnBuiltin: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onToggleLock: () -> Unit,
    onSetBadgeOverride: (BadgeOverride, String) -> Unit,
    onSaveAlias: (String, String) -> Unit,
    onSearch: (keyword: String, region: String, source: IconSearchSource) -> Unit,
    onApplyCandidate: (CandidateIcon, source: IconSearchSource, applyGloss: Boolean) -> Unit,
    onSearchBuiltin: (keyword: String) -> Unit,
    onApplyBuiltin: (BuiltinIconEntry, Boolean) -> Unit,
    onApplyLocalTransform: (LocalIconTransform) -> Unit,
    onLocalImageSelected: (Uri, LocalIconTransform) -> Unit,
    onRemoveIcon: () -> Unit,
) {
    val show = item != null
    var activeTab by remember(item?.packageName, initialTab) {
        mutableIntStateOf(initialTab.coerceIn(0, 3))
    }

    OverlayBottomSheet(
        show = show,
        title = item?.appName ?: "",
        backgroundColor = MiuixTheme.colorScheme.surface,
        onDismissRequest = onDismiss,
    ) {
        if (item == null) return@OverlayBottomSheet

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Compact comparison header
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (item.isInstalled) {
                        InstalledAppIcon(item.packageName, size = 40.dp)
                        Text(
                            text = " → ",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    WorkspaceIconPreview(
                        iconFilePath = item.iconFilePath,
                        updatedAt = item.meta.iconUpdatedAt,
                        size = 48.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = statusSourceLabel(item),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface,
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
                    if (busy) {
                        InfiniteProgressIndicator(modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(
                                if (item.meta.locked) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                else MiuixTheme.colorScheme.surfaceVariant,
                            )
                            .clickable(onClick = onToggleLock),
                        contentAlignment = Alignment.Center,
                    ) {
                        SymbolIcon(
                            symbol = if (item.meta.locked) MiuixIcons.Symbol.Lock else MiuixIcons.Symbol.Unlock,
                            contentDescription = if (item.meta.locked) "解除锁定" else "锁定",
                            modifier = Modifier.size(16.dp),
                            tint = if (item.meta.locked) MiuixTheme.colorScheme.primary
                            else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }

            // 4 focused tabs
            TabRowWithContour(
                tabs = listOf("搜图标", "内置源", "本机裁切", "更多"),
                selectedTabIndex = activeTab,
                onTabSelected = { activeTab = it },
                modifier = Modifier.fillMaxWidth(),
            )

            when (activeTab) {
                0 -> SearchTabContent(
                    item = item,
                    searching = searching,
                    searchResults = searchResults,
                    defaultSearchSource = defaultSearchSource,
                    applyGlossOnJiejingku = applyGlossOnJiejingku,
                    onToggleGlossOnJiejingku = onToggleGlossOnJiejingku,
                    onSearch = onSearch,
                    onApplyCandidate = onApplyCandidate,
                )

                1 -> BuiltinSourceTabContent(
                    item = item,
                    searching = builtinSearching,
                    results = builtinResults,
                    totalCount = builtinTotalCount,
                    applyGlossOnBuiltin = applyGlossOnBuiltin,
                    onToggleGlossOnBuiltin = onToggleGlossOnBuiltin,
                    onSearch = onSearchBuiltin,
                    onApply = onApplyBuiltin,
                )

                2 -> LocalCropTabContent(
                    item = item,
                    onApplyLocalTransform = onApplyLocalTransform,
                    onLocalImageSelected = onLocalImageSelected,
                )

                3 -> MoreTabContent(
                    item = item,
                    onSetBadgeOverride = onSetBadgeOverride,
                    onSaveAlias = onSaveAlias,
                    onRemoveIcon = onRemoveIcon,
                )
            }
        }
    }
}

@Composable
private fun SearchTabContent(
    item: AppIconItem,
    searching: Boolean,
    searchResults: List<CandidateIcon>,
    defaultSearchSource: IconSearchSource,
    applyGlossOnJiejingku: Boolean,
    onToggleGlossOnJiejingku: (Boolean) -> Unit,
    onSearch: (String, String, IconSearchSource) -> Unit,
    onApplyCandidate: (CandidateIcon, IconSearchSource, Boolean) -> Unit,
) {
    var searchKeyword by remember(item.packageName) { mutableStateOf(item.effectiveSearchName) }
    var selectedSource by remember(item.packageName, defaultSearchSource) { mutableStateOf(defaultSearchSource) }
    var selectedRegion by remember(item.packageName) { mutableStateOf("auto") }

    val regions = remember(selectedSource) {
        if (selectedSource == IconSearchSource.JIEJINGKU) {
            listOf(
                "auto" to "CN优先",
                "cn" to "CN",
                "us" to "US",
                "jp" to "JP",
            )
        } else {
            listOf(
                "auto" to "CN优先",
                "cn" to "CN",
                "us" to "US",
                "hk" to "HK",
                "tw" to "TW",
                "jp" to "JP",
                "kr" to "KR",
            )
        }
    }

    LaunchedEffect(selectedSource) {
        if (regions.none { it.first == selectedRegion }) {
            selectedRegion = "auto"
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                insideMargin = DpSize(14.dp, 11.dp),
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = { onSearch(searchKeyword, selectedRegion, selectedSource) },
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                SymbolIcon(
                    symbol = MiuixIcons.Symbol.Search,
                    contentDescription = "搜索",
                    modifier = Modifier.size(16.dp),
                    tint = MiuixTheme.colorScheme.onPrimary,
                )
            }
        }

        // Source switcher (per-icon override)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "搜索源",
                fontSize = 11.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            IconSearchSource.entries.forEach { src ->
                FilterChipPill(
                    label = src.shortLabel,
                    selected = selectedSource == src,
                    onClick = {
                        if (selectedSource != src) {
                            selectedSource = src
                            val nextRegion = if (src == IconSearchSource.JIEJINGKU && selectedRegion !in setOf("auto", "cn", "us", "jp")) "auto" else selectedRegion
                            if (searchKeyword.isNotBlank()) {
                                onSearch(searchKeyword, nextRegion, src)
                            }
                        }
                    },
                    horizontalPadding = 10.dp,
                )
            }
            if (selectedSource == IconSearchSource.JIEJINGKU) {
                Spacer(Modifier.weight(1f))
                FilterChipPill(
                    label = if (applyGlossOnJiejingku) "高光: 开" else "高光: 关",
                    selected = applyGlossOnJiejingku,
                    onClick = { onToggleGlossOnJiejingku(!applyGlossOnJiejingku) },
                    horizontalPadding = 9.dp,
                )
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                    StatusTag(
                        text = "推荐: $term",
                        color = AppPalette.Warning,
                        modifier = Modifier.clickable {
                            searchKeyword = term
                            onSearch(term, selectedRegion, selectedSource)
                        },
                    )
                }
            }
        }

        if (searching) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InfiniteProgressIndicator(modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "正在检索 ${selectedSource.shortLabel} (iOS)...",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        } else if (searchResults.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    searchResults.take(10).forEachIndexed { idx, cand ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                        CandidateRow(
                            candidate = cand,
                            onSelect = { onApplyCandidate(cand, selectedSource, applyGlossOnJiejingku) },
                        )
                    }
                }
            }
        } else {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (selectedSource == IconSearchSource.JIEJINGKU)
                        "捷径库模式：仅取 iOS 图标，优先 CN 与 1024px 原图，自动裁切官方圆角并按需叠加高光。"
                    else
                        "HQ-ICON 模式：获取 1024px 官方圆角图标；若无合适结果，可切换源或使用「本机裁切」。",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

/**
 * Interactive local icon & picked-image cropper:
 * - Drag directly to pan, pinch to zoom inside the real iOS squircle clip line
 * - Zero forced backdrop fill, zero fake shadow, zero forced gloss!
 */
@Composable
private fun LocalCropTabContent(
    item: AppIconItem,
    onApplyLocalTransform: (LocalIconTransform) -> Unit,
    onLocalImageSelected: (Uri, LocalIconTransform) -> Unit,
) {
    val context = LocalContext.current
    var transform by remember(item.packageName) {
        mutableStateOf(
            if (item.meta.source == IconSource.APP_STYLED || item.meta.source == IconSource.LOCAL_IMAGE) {
                item.meta.localTransform
            } else {
                item.meta.localTransform.copy(applyEdgeGloss = true)
            },
        )
    }
    var pickedUri by remember(item.packageName) { mutableStateOf<Uri?>(null) }
    var source by remember(item.packageName) { mutableStateOf<ImageProcessor.InstalledIconSource?>(null) }
    var previewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            pickedUri = uri
        }
    }

    // Load source bitmap (picked image takes priority over installed app icon)
    LaunchedEffect(item.packageName, pickedUri) {
        val loaded = withContext(Dispatchers.IO) {
            val uri = pickedUri
            if (uri != null) {
                val raw = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                val bmp = raw?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                bmp?.let { ImageProcessor.InstalledIconSource(isAdaptive = false, fullBitmap = it) }
            } else if (item.isInstalled) {
                ImageProcessor.extractInstalledIconSource(context, item.packageName, 420)
            } else {
                null
            }
        }
        source?.recycle()
        source = loaded
        // Default to ADAPTIVE_FULL only when user hasn't picked another mode? Keep user's saved transform!
    }

    DisposableEffect(item.packageName) {
        onDispose {
            source?.recycle()
            source = null
        }
    }

    // Render live preview whenever source or transform changes
    LaunchedEffect(source, transform) {
        val src = source ?: run {
            previewBitmap = null
            return@LaunchedEffect
        }
        val rendered = withContext(Dispatchers.Default) {
            ImageProcessor.renderWithTransform(src, transform, 288).asImageBitmap()
        }
        previewBitmap = rendered
    }

    val previewSizeDp = 168.dp

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Primary actions at top for quick one-tap access
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = { imagePicker.launch("image/*") },
                modifier = Modifier.weight(1f),
                insideMargin = PaddingValues(vertical = 12.dp),
            ) {
                Text(if (pickedUri != null) "换一张图片" else "选本地图片", fontSize = 13.sp, maxLines = 1)
            }
            Button(
                onClick = {
                    val uri = pickedUri
                    if (uri != null) {
                        onLocalImageSelected(uri, transform)
                    } else {
                        onApplyLocalTransform(transform)
                    }
                },
                enabled = source != null,
                modifier = Modifier.weight(1f),
                insideMargin = PaddingValues(vertical = 12.dp),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text("应用裁切", fontSize = 13.sp, color = MiuixTheme.colorScheme.onPrimary, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }

        // Live interactive preview with direct pan/zoom gestures
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp, horizontal = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(previewSizeDp)
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val w = size.width.coerceAtLeast(1).toFloat()
                                val h = size.height.coerceAtLeast(1).toFloat()
                                transform = transform.copy(
                                    scale = (transform.scale * zoom).coerceIn(0.55f, 2.2f),
                                    offsetX = (transform.offsetX + pan.x / w).coerceIn(-0.45f, 0.45f),
                                    offsetY = (transform.offsetY + pan.y / h).coerceIn(-0.45f, 0.45f),
                                )
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    // Subtle neutral checkerboard so transparency is easy to judge
                    Canvas(modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp))) {
                        val cell = 10.dp.toPx()
                        val light = Color(0xFFEAECEF)
                        val dark = Color(0xFFDCDFE4)
                        val cols = (size.width / cell).toInt() + 1
                        val rows = (size.height / cell).toInt() + 1
                        for (r in 0 until rows) {
                            for (c in 0 until cols) {
                                drawRect(
                                    color = if ((r + c) % 2 == 0) light else dark,
                                    topLeft = Offset(c * cell, r * cell),
                                    size = Size(cell, cell),
                                )
                            }
                        }
                    }

                    val bmp = previewBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = "预览",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit,
                        )
                    } else {
                        Text(
                            text = if (item.isInstalled) "加载中..." else "请先选择图片",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }

                    // Crisp squircle cut-line overlay so user sees exact iOS corner boundary
                    if (transform.applySquircle) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val path = SquirclePath.createForSize(size.width).asComposePath()
                            drawPath(
                                path = path,
                                color = Color(0xFF3482FF).copy(alpha = 0.65f),
                                style = Stroke(width = 1.5.dp.toPx()),
                            )
                        }
                    }
                }

                Text(
                    text = "可直接在预览框上拖动移动、双指缩放",
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )

                // Mode pills
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val modes = LocalFillMode.entries.filter { mode ->
                        mode != LocalFillMode.ADAPTIVE_FULL || source?.isAdaptive == true
                    }
                    items(modes) { mode ->
                        FilterChipPill(
                            label = mode.label,
                            selected = transform.fillMode == mode,
                            onClick = { transform = transform.copy(fillMode = mode) },
                            horizontalPadding = 10.dp,
                        )
                    }
                }

                // Simple solid background swatches (shown ONLY when user explicitly picks SOLID_BG)
                if (transform.fillMode == LocalFillMode.SOLID_BG) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("底色", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        listOf("#FFFFFF", "#F2F3F5", "#1C1C1E", "#000000").forEach { hex ->
                            val col = Color(android.graphics.Color.parseColor(hex))
                            val selected = transform.bgColorHex.equals(hex, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(col)
                                    .border(
                                        width = if (selected) 2.dp else 0.8.dp,
                                        color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.outline.copy(alpha = 0.4f),
                                        shape = CircleShape,
                                    )
                                    .clickable { transform = transform.copy(bgColorHex = hex) },
                            )
                        }
                    }
                }
            }
        }

        // Precision sliders
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TransformSliderRow(
                    label = "缩放",
                    valueText = "${(transform.scale * 100).roundToInt()}%",
                    value = transform.scale,
                    range = 0.55f..2.20f,
                    onValueChange = { transform = transform.copy(scale = it) },
                )
                TransformSliderRow(
                    label = "水平移动",
                    valueText = "${(transform.offsetX * 100).roundToInt()}%",
                    value = transform.offsetX,
                    range = -0.45f..0.45f,
                    onValueChange = { transform = transform.copy(offsetX = it) },
                )
                TransformSliderRow(
                    label = "垂直移动",
                    valueText = "${(transform.offsetY * 100).roundToInt()}%",
                    value = transform.offsetY,
                    range = -0.45f..0.45f,
                    onValueChange = { transform = transform.copy(offsetY = it) },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        text = "重置参数",
                        onClick = {
                            transform = LocalIconTransform(
                                applySquircle = transform.applySquircle,
                                applyEdgeGloss = true,
                                fillMode = transform.fillMode,
                                bgColorHex = transform.bgColorHex,
                            )
                        },
                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }

        // Simple switches
        Card(modifier = Modifier.fillMaxWidth()) {
            SwitchPreference(
                title = "保持 iOS 圆角裁切",
                checked = transform.applySquircle,
                onCheckedChange = { transform = transform.copy(applySquircle = it) },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            SwitchPreference(
                title = "添加边缘高光",
                summary = "默认开启，为图标边缘叠加液态玻璃高光",
                checked = transform.applyEdgeGloss,
                onCheckedChange = { transform = transform.copy(applyEdgeGloss = it) },
            )
        }
    }
}

@Composable
private fun TransformSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurface)
            Text(valueText, fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun MoreTabContent(
    item: AppIconItem,
    onSetBadgeOverride: (BadgeOverride, String) -> Unit,
    onSaveAlias: (String, String) -> Unit,
    onRemoveIcon: () -> Unit,
) {
    var customAlias by remember(item.packageName) { mutableStateOf(item.meta.customAlias) }
    var pkgAliases by remember(item.packageName) { mutableStateOf(item.meta.packageAliases.joinToString(", ")) }
    var badgeNote by remember(item.packageName) { mutableStateOf(item.meta.badgeNote) }
    val compactMargin = DpSize(14.dp, 11.dp)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("角标异常标注", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    FilterChipPill(
                        label = "自动检测",
                        selected = item.meta.badgeOverride == BadgeOverride.AUTO,
                        onClick = { onSetBadgeOverride(BadgeOverride.AUTO, badgeNote) },
                    )
                    FilterChipPill(
                        label = "标注异常",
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
                    label = "备注（例如：活动角标）",
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    insideMargin = compactMargin,
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("搜索别名与包名别名", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                TextField(
                    value = customAlias,
                    onValueChange = { customAlias = it },
                    label = "App Store 搜索别名",
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    insideMargin = compactMargin,
                )
                TextField(
                    value = pkgAliases,
                    onValueChange = { pkgAliases = it },
                    label = "导出同步写入的包名（逗号分隔）",
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    insideMargin = compactMargin,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(
                        onClick = { onSaveAlias(customAlias, pkgAliases) },
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        Text("保存别名", fontSize = 13.sp, color = MiuixTheme.colorScheme.onPrimary)
                    }
                }
            }
        }

        if (item.hasIcon) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    text = "移除此图标",
                    onClick = onRemoveIcon,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    colors = ButtonDefaults.textButtonColors(textColor = AppPalette.Danger),
                )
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
            .clickable(onClick = onSelect)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = candidate.thumbnailUrl(),
            contentDescription = candidate.trackName,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp)),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = candidate.trackName,
                fontSize = 14.sp,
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
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            StatusTag(
                text = candidate.country,
                color = if (candidate.country == "CN") AppPalette.Success else MiuixTheme.colorScheme.primary,
            )
            if (candidate.visualScore != null) {
                val v = candidate.visualScore
                val vColor = when {
                    v < 42 -> AppPalette.Danger
                    v < 56 -> AppPalette.Warning
                    v >= 70 -> AppPalette.Success
                    else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (v < 42) "文${candidate.matchScore} · 图$v 差异大" else "文${candidate.matchScore} · 图$v",
                    fontSize = 10.sp,
                    color = vColor,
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

@Composable
private fun BuiltinSourceTabContent(
    item: AppIconItem,
    searching: Boolean,
    results: List<BuiltinIconEntry>,
    totalCount: Int,
    applyGlossOnBuiltin: Boolean,
    onToggleGlossOnBuiltin: (Boolean) -> Unit,
    onSearch: (String) -> Unit,
    onApply: (BuiltinIconEntry, Boolean) -> Unit,
) {
    var keyword by remember(item.packageName) { mutableStateOf("") }

    LaunchedEffect(item.packageName) {
        if (results.isEmpty() && !searching && keyword.isBlank()) {
            onSearch("")
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            SwitchPreference(
                title = "叠加边缘高光",
                summary = "默认开启，取用内置源时自动添加高光（可取消）",
                checked = applyGlossOnBuiltin,
                onCheckedChange = onToggleGlossOnBuiltin,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(
                value = keyword,
                onValueChange = {
                    keyword = it
                    onSearch(it)
                },
                label = "搜内置源（${if (totalCount > 0) "$totalCount 图标" else "包名 / 名称"}）",
                useLabelAsPlaceholder = true,
                singleLine = true,
                insideMargin = DpSize(14.dp, 11.dp),
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = { onSearch(keyword) },
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                SymbolIcon(
                    symbol = MiuixIcons.Symbol.Search,
                    contentDescription = "搜索",
                    modifier = Modifier.size(16.dp),
                    tint = MiuixTheme.colorScheme.onPrimary,
                )
            }
        }

        if (searching) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InfiniteProgressIndicator(modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("正在检索内置主题源...", fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        } else if (results.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    results.forEachIndexed { idx, entry ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                        BuiltinIconRow(entry = entry, onSelect = { onApply(entry, applyGlossOnBuiltin) })
                    }
                }
            }
        } else {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "内置主题源共收录 $totalCount 个浅色单色图标。输入关键词（如「拨号」「微信」「com.android」）即可查找并一键替换。",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun BuiltinIconRow(
    entry: BuiltinIconEntry,
    onSelect: () -> Unit,
) {
    val context = LocalContext.current
    var lightBmp by remember(entry.lightBlobId) { mutableStateOf<ImageBitmap?>(null) }
    var loading by remember(entry.lightBlobId) { mutableStateOf(true) }

    LaunchedEffect(entry.lightBlobId) {
        loading = true
        var bmp = BuiltinIconSource.loadPreviewBitmap(context, entry.lightBlobId, 128)?.asImageBitmap()
        if (bmp == null) {
            kotlinx.coroutines.delay(180L)
            bmp = BuiltinIconSource.loadPreviewBitmap(context, entry.lightBlobId, 128)?.asImageBitmap()
        }
        lightBmp = bmp
        loading = false
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFFECEEF2)),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = lightBmp
            if (bmp != null) {
                Image(bitmap = bmp, contentDescription = entry.label, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            } else if (loading) {
                InfiniteProgressIndicator(modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.key,
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (entry.isExactMatch) {
            StatusTag("精准匹配", AppPalette.Success)
        } else {
            StatusTag("内置源", MiuixTheme.colorScheme.primary)
        }
    }
}

private fun statusSourceLabel(item: AppIconItem): String = when (item.meta.source) {
    IconSource.DYNAMIC -> item.meta.matchedTrackName.ifBlank { "特殊系统图标" }
    IconSource.BUILTIN -> "内置主题源 · ${item.meta.matchedCountry}"
    IconSource.ITUNES -> "App Store · ${item.meta.matchedCountry}"
    IconSource.LOCAL_IMAGE -> "本地图片"
    IconSource.APP_STYLED -> "本机裁切 · ${item.meta.localTransform.fillMode.label}"
    IconSource.MTZ_IMPORT -> "导入自 MTZ"
    IconSource.NONE -> if (item.meta.isDisputed) "待人工确认" else "尚未配置图标"
}
