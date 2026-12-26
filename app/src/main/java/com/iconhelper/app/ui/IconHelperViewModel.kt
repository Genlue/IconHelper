package com.iconhelper.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iconhelper.app.IconHelperApp
import com.iconhelper.app.data.AppConfig
import com.iconhelper.app.data.AppIconItem
import com.iconhelper.app.data.BadgeAnalysis
import com.iconhelper.app.data.BadgeDetector
import com.iconhelper.app.data.BadgeOverride
import com.iconhelper.app.data.BatchProgress
import com.iconhelper.app.data.CandidateIcon
import com.iconhelper.app.data.DynamicIconConfig
import com.iconhelper.app.data.DynamicIconEngine
import com.iconhelper.app.data.DynamicIconKind
import com.iconhelper.app.data.IconMetaRecord
import com.iconhelper.app.data.IconSource
import com.iconhelper.app.data.InstalledAppInfo
import com.iconhelper.app.data.InstalledAppsScanner
import com.iconhelper.app.data.ItunesIconClient
import com.iconhelper.app.data.MtzManager
import com.iconhelper.app.data.SystemAppAliases
import com.iconhelper.app.data.ThemeMetadata
import com.iconhelper.app.data.ThemeModeOption
import com.iconhelper.app.data.WorkspaceStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LibraryFilter(val label: String) {
    ALL("全部"),
    HAS_ICON("有图标"),
    MISSING("缺图标"),
    BADGE("牛皮藓"),
    DISPUTED("争议"),
    LOCKED("已锁定"),
    SYSTEM("系统"),
    USER("第三方"),
    MTZ_ONLY("仅MTZ"),
}

data class MainUiState(
    val initialized: Boolean = false,
    val scanning: Boolean = false,
    val config: AppConfig = AppConfig(),
    val items: List<AppIconItem> = emptyList(),
    val batch: BatchProgress = BatchProgress(),
    val libraryQuery: String = "",
    val libraryFilter: LibraryFilter = LibraryFilter.ALL,
    val sortByName: Boolean = true,
    val editorPackage: String? = null,
    val editorSearching: Boolean = false,
    val editorSearchResults: List<CandidateIcon> = emptyList(),
    val editorBusy: Boolean = false,
) {
    val totalCount: Int get() = items.size
    val withIconCount: Int get() = items.count { it.hasIcon }
    val missingCount: Int get() = items.count { !it.hasIcon }
    val lockedCount: Int get() = items.count { it.meta.locked }
    val badgeCount: Int get() = items.count { it.hasBadge }
    val disputedCount: Int get() = items.count { it.meta.isDisputed }
    val styledCount: Int get() = items.count { it.meta.source == IconSource.APP_STYLED }
    val editorItem: AppIconItem? get() = editorPackage?.let { pkg -> items.find { it.packageName == pkg } }
}

class IconHelperViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as IconHelperApp
    private val repo = app.repository
    private val itunes = ItunesIconClient()

    private var installedCache: List<InstalledAppInfo> = emptyList()
    private var batchJob: Job? = null

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            val store = repo.loadStore()
            _uiState.update { it.copy(config = store.config) }
            scanInstalledApps(silent = true)
        }
    }

    private fun emitMessage(msg: String) {
        _messages.tryEmit(msg)
    }

    private fun rebuildItems(store: WorkspaceStore): List<AppIconItem> {
        val iconFiles = repo.listWorkspaceIconFiles()
        val installedMap = installedCache.associateBy { it.packageName }
        val allPackages = linkedSetOf<String>()
        installedCache.forEach { allPackages += it.packageName }
        iconFiles.keys.forEach { allPackages += it }
        store.records.keys.forEach { pkg ->
            val rec = store.records[pkg]
            if (rec != null && (rec.locked || rec.extraOnlyInMtz || rec.customAlias.isNotBlank() || rec.badgeOverride != BadgeOverride.AUTO || rec.packageAliases.isNotEmpty())) {
                allPackages += pkg
            }
        }

        val items = allPackages.map { pkg ->
            val installed = installedMap[pkg]
            val existingMeta = store.records[pkg] ?: IconMetaRecord(
                packageName = pkg,
                appName = installed?.label ?: pkg,
                isDisputed = installed != null && SystemAppAliases.isKnownDisputed(pkg, installed.label),
                disputeReason = if (installed != null) SystemAppAliases.ruleFor(pkg, installed.label)?.disputedHint.orEmpty() else "",
                extraOnlyInMtz = installed == null && iconFiles.containsKey(pkg),
            )
            val appName = installed?.label ?: existingMeta.appName.ifBlank { pkg }
            AppIconItem(
                packageName = pkg,
                appName = appName,
                isInstalled = installed != null,
                isSystemApp = installed?.isSystemApp ?: false,
                iconFilePath = iconFiles[pkg]?.absolutePath,
                meta = existingMeta.copy(appName = appName),
            )
        }

        return items.sortedWith(
            compareByDescending<AppIconItem> { it.meta.locked }
                .thenByDescending { it.hasBadge }
                .thenByDescending { it.meta.isDisputed }
                .thenBy { it.isSystemApp }
                .thenBy { it.appName.lowercase() },
        )
    }

    private suspend fun refreshFromStore(store: WorkspaceStore? = null) {
        val current = store ?: repo.loadStore()
        val built = withContext(Dispatchers.Default) { rebuildItems(current) }
        _uiState.update {
            it.copy(
                initialized = true,
                config = current.config,
                items = built,
            )
        }
    }

    fun scanInstalledApps(silent: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(scanning = true) }
            val store = repo.loadStore()
            val scanned = InstalledAppsScanner.scan(app, store.config.includeSystemApps)
            installedCache = scanned
            val updated = repo.updateStore { st ->
                val newRecords = st.records.toMutableMap()
                for (info in scanned) {
                    val prev = newRecords[info.packageName]
                    val dynKind = DynamicIconEngine.kindForPackage(info.packageName)
                    val isDyn = dynKind != null && DynamicIconEngine.isDynamicEnabled(info.packageName, st.config.dynamicConfig)
                    if (prev == null) {
                        val rule = SystemAppAliases.ruleFor(info.packageName, info.label)
                        newRecords[info.packageName] = IconMetaRecord(
                            packageName = info.packageName,
                            appName = info.label,
                            source = if (isDyn) IconSource.DYNAMIC else IconSource.NONE,
                            matchedTrackName = if (isDyn && dynKind != null) "${dynKind.displayName}（HyperOS 4）" else "",
                            isDisputed = if (isDyn) false else rule?.disputedHint != null,
                            disputeReason = if (isDyn) "" else rule?.disputedHint.orEmpty(),
                        )
                    } else if (prev.appName != info.label || prev.extraOnlyInMtz) {
                        newRecords[info.packageName] = prev.copy(
                            appName = info.label,
                            extraOnlyInMtz = false,
                        )
                    }
                }
                st.copy(
                    config = st.config.copy(lastScanAt = System.currentTimeMillis()),
                    records = newRecords,
                )
            }
            // Automatically materialize crisp preview PNGs for enabled dynamic icons (Calendar / Clock)
            syncDynamicPreviewsInternal(updated.config.dynamicConfig, forceRewrite = false)
            refreshFromStore(updated)
            _uiState.update { it.copy(scanning = false) }
            if (!silent) {
                emitMessage("已识别 ${scanned.size} 个桌面可见应用")
            }
            // Automatically fetch obvious matches (skip locked, dynamic & already-classified disputed apps)
            if (updated.config.autoMatchAfterScan && !_uiState.value.batch.running) {
                val hasUnmatched = _uiState.value.items.any {
                    it.isInstalled &&
                        !it.hasIcon &&
                        !it.meta.locked &&
                        !it.meta.isDisputed &&
                        !DynamicIconEngine.isDynamicEnabled(it.packageName, updated.config.dynamicConfig)
                }
                if (hasUnmatched) {
                    startBatchFetch(onlyMissing = true, skipAlreadyDisputed = silent)
                }
            }
        }
    }

    fun updateLibraryQuery(query: String) {
        _uiState.update { it.copy(libraryQuery = query) }
    }

    fun updateLibraryFilter(filter: LibraryFilter) {
        _uiState.update { it.copy(libraryFilter = filter) }
    }

    fun toggleSortMode() {
        _uiState.update { it.copy(sortByName = !it.sortByName) }
    }

    fun openEditor(packageName: String) {
        val item = _uiState.value.items.find { it.packageName == packageName }
        _uiState.update {
            it.copy(
                editorPackage = packageName,
                editorSearchResults = item?.meta?.suggestions.orEmpty(),
                editorSearching = false,
            )
        }
    }

    fun closeEditor() {
        _uiState.update {
            it.copy(
                editorPackage = null,
                editorSearchResults = emptyList(),
                editorSearching = false,
                editorBusy = false,
            )
        }
    }

    fun setThemeMode(mode: ThemeModeOption) {
        viewModelScope.launch {
            val updated = repo.updateStore { it.copy(config = it.config.copy(themeMode = mode)) }
            refreshFromStore(updated)
        }
    }

    fun updateConfig(transform: (AppConfig) -> AppConfig) {
        viewModelScope.launch {
            val updated = repo.updateStore { it.copy(config = transform(it.config)) }
            refreshFromStore(updated)
        }
    }

    fun updateThemeMetadata(meta: ThemeMetadata) {
        viewModelScope.launch {
            val updated = repo.updateStore { it.copy(config = it.config.copy(themeMetadata = meta)) }
            refreshFromStore(updated)
            emitMessage("主题信息已保存")
        }
    }

    fun saveDynamicConfig(cfg: DynamicIconConfig) {
        viewModelScope.launch {
            val updated = repo.updateStore { st ->
                val map = st.records.toMutableMap()
                DynamicIconKind.entries.forEach { kind ->
                    val enabled = DynamicIconEngine.isKindEnabled(kind, cfg)
                    val targetPkgs = (listOf(kind.primaryPackage) + kind.aliasPackages).filter { pkg ->
                        installedCache.any { it.packageName == pkg } || map.containsKey(pkg) || pkg == kind.primaryPackage
                    }
                    targetPkgs.forEach { pkg ->
                        val prev = map[pkg] ?: IconMetaRecord(packageName = pkg, appName = kind.displayName)
                        if (enabled && !prev.locked) {
                            map[pkg] = prev.copy(
                                source = IconSource.DYNAMIC,
                                matchedTrackName = if (!kind.isDynamic) "${kind.displayName}（参考主题预置）" else "${kind.displayName}（参考主题动态包）",
                                matchedCountry = if (!kind.isDynamic) "REF" else "DYN",
                                isDisputed = false,
                                disputeReason = "",
                                iconUpdatedAt = System.currentTimeMillis(),
                            )
                        } else if (!enabled && prev.source == IconSource.DYNAMIC) {
                            map[pkg] = prev.copy(source = IconSource.NONE)
                        }
                    }
                }
                st.copy(config = st.config.copy(dynamicConfig = cfg), records = map)
            }
            syncDynamicPreviewsInternal(cfg, forceRewrite = true)
            refreshFromStore(updated)
            emitMessage("动态图标配置已保存并更新预览")
        }
    }

    private suspend fun syncDynamicPreviewsInternal(cfg: DynamicIconConfig, forceRewrite: Boolean) {
        val installedPkgs = installedCache.map { it.packageName }.toSet()
        for (kind in DynamicIconKind.entries) {
            if (!DynamicIconEngine.isKindEnabled(kind, cfg)) continue
            val targets = (listOf(kind.primaryPackage) + kind.aliasPackages.filter { installedPkgs.contains(it) }).distinct()
            for (pkg in targets) {
                val existing = repo.existingIconPath(pkg)
                if (forceRewrite || existing == null) {
                    runCatching { repo.saveDynamicPreview(pkg, kind, cfg) }
                }
            }
        }
    }

    fun toggleLock(packageName: String) {
        viewModelScope.launch {
            val item = _uiState.value.items.find { it.packageName == packageName } ?: return@launch
            val nextLocked = !item.meta.locked
            val updated = repo.updateStore { st ->
                val prev = st.records[packageName] ?: item.meta
                st.copy(records = st.records + (packageName to prev.copy(locked = nextLocked)))
            }
            refreshFromStore(updated)
            emitMessage(if (nextLocked) "已锁定「${item.appName}」，更新时将保留不动" else "已解除「${item.appName}」锁定")
        }
    }

    fun setBadgeOverride(packageName: String, override: BadgeOverride, note: String = "") {
        viewModelScope.launch {
            val item = _uiState.value.items.find { it.packageName == packageName } ?: return@launch
            val updated = repo.updateStore { st ->
                val prev = st.records[packageName] ?: item.meta
                st.copy(
                    records = st.records + (
                        packageName to prev.copy(
                            badgeOverride = override,
                            badgeNote = note.ifBlank { if (override == BadgeOverride.AUTO) "" else prev.badgeNote },
                        )
                        ),
                )
            }
            refreshFromStore(updated)
            val msg = when (override) {
                BadgeOverride.MANUAL_AD_BADGE -> "已手动标注「${item.appName}」为牛皮藓"
                BadgeOverride.MANUAL_CLEAN -> "已手动标记「${item.appName}」为干净图标"
                BadgeOverride.AUTO -> "已恢复「${item.appName}」自动检测"
            }
            emitMessage(msg)
        }
    }

    fun saveCustomAlias(packageName: String, alias: String, packageAliasesText: String) {
        viewModelScope.launch {
            val item = _uiState.value.items.find { it.packageName == packageName } ?: return@launch
            val pkgAliases = packageAliasesText
                .split(',', '，', '\n', ' ')
                .map { it.trim().removeSuffix(".png") }
                .filter { it.isNotEmpty() && it != packageName }
                .distinct()
            val updated = repo.updateStore { st ->
                val prev = st.records[packageName] ?: item.meta
                st.copy(
                    records = st.records + (
                        packageName to prev.copy(
                            customAlias = alias.trim(),
                            packageAliases = pkgAliases,
                        )
                        ),
                )
            }
            refreshFromStore(updated)
            emitMessage("已保存「${item.appName}」别名配置")
        }
    }

    fun searchCandidatesForEditor(packageName: String, keyword: String, region: String) {
        val item = _uiState.value.items.find { it.packageName == packageName } ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(editorSearching = true) }
            val results = runCatching {
                if (region == "auto") {
                    val cfg = _uiState.value.config
                    itunes.searchForApp(
                        appName = keyword,
                        packageName = packageName,
                        customAlias = keyword,
                        preferCnFirst = cfg.preferCnFirst,
                        fallbackRegions = cfg.fallbackRegions,
                        context = app,
                    ).candidates
                } else {
                    itunes.searchByKeywordOrUrl(
                        query = keyword,
                        country = region.lowercase(),
                        limit = 16,
                        compareName = item.appName,
                        context = app,
                        installedPackageName = packageName,
                    )
                }
            }.getOrElse {
                emitMessage("搜索失败：${it.message ?: "请检查网络"}")
                emptyList()
            }
            _uiState.update { it.copy(editorSearching = false, editorSearchResults = results) }
            if (results.isEmpty()) {
                emitMessage("未找到 iOS 图标候选，可尝试其他关键词或使用本机图标生成")
            }
        }
    }

    fun applyCandidate(packageName: String, candidate: CandidateIcon, lockAfter: Boolean = false) {
        val item = _uiState.value.items.find { it.packageName == packageName } ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(editorBusy = true) }
            try {
                val png = itunes.downloadOfficialRoundedPng1024(candidate)
                    ?: throw IllegalStateException("下载 1024px 图标失败")
                val analysis = repo.saveIconBytesAndAnalyze(packageName, png, _uiState.value.config.badgeSensitivity)
                val updated = repo.updateStore { st ->
                    val prev = st.records[packageName] ?: item.meta
                    st.copy(
                        records = st.records + (
                            packageName to prev.copy(
                                source = IconSource.ITUNES,
                                locked = if (lockAfter) true else prev.locked,
                                matchedTrackId = candidate.trackId,
                                matchedTrackName = candidate.trackName,
                                matchedArtist = candidate.artistName,
                                matchedCountry = candidate.country,
                                matchScore = candidate.matchScore,
                                isDisputed = false,
                                disputeReason = "",
                                badgeAnalysis = analysis,
                                iconUpdatedAt = System.currentTimeMillis(),
                            )
                            ),
                    )
                }
                refreshFromStore(updated)
                emitMessage("已应用「${candidate.trackName}」(${candidate.country} · 1024px PNG)")
            } catch (e: Exception) {
                emitMessage("替换失败：${e.message ?: "未知错误"}")
            } finally {
                _uiState.update { it.copy(editorBusy = false) }
            }
        }
    }

    fun replaceWithLocalImage(packageName: String, uri: Uri, applySquircle: Boolean) {
        val item = _uiState.value.items.find { it.packageName == packageName } ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(editorBusy = true) }
            try {
                val analysis = repo.saveLocalImageUri(
                    packageName = packageName,
                    uri = uri,
                    applySquircleMask = applySquircle,
                    sensitivity = _uiState.value.config.badgeSensitivity,
                )
                val updated = repo.updateStore { st ->
                    val prev = st.records[packageName] ?: item.meta
                    st.copy(
                        records = st.records + (
                            packageName to prev.copy(
                                source = IconSource.LOCAL_IMAGE,
                                locked = true,
                                matchedTrackName = "本地图片",
                                matchedArtist = "手动替换",
                                matchedCountry = "LOCAL",
                                matchScore = 100,
                                isDisputed = false,
                                disputeReason = "",
                                badgeAnalysis = analysis,
                                iconUpdatedAt = System.currentTimeMillis(),
                            )
                            ),
                    )
                }
                refreshFromStore(updated)
                emitMessage("已使用本地图片替换「${item.appName}」并自动锁定")
            } catch (e: Exception) {
                emitMessage("本地图片处理失败：${e.message ?: "未知错误"}")
            } finally {
                _uiState.update { it.copy(editorBusy = false) }
            }
        }
    }

    /**
     * Converts the installed Android app's own launcher icon into a 1024px iOS-styled PNG
     * (matching specular highlight + official squircle rounded-corner crop).
     */
    fun generateFromInstalledAppIcon(packageName: String, lockAfter: Boolean = false) {
        val item = _uiState.value.items.find { it.packageName == packageName } ?: return
        if (!item.isInstalled) {
            emitMessage("该包名未在本机安装，无法提取原图标")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(editorBusy = true) }
            try {
                val analysis = repo.generateStyledFromInstalledApp(
                    packageName = packageName,
                    sensitivity = _uiState.value.config.badgeSensitivity,
                )
                val updated = repo.updateStore { st ->
                    val prev = st.records[packageName] ?: item.meta
                    st.copy(
                        records = st.records + (
                            packageName to prev.copy(
                                source = IconSource.APP_STYLED,
                                locked = if (lockAfter) true else prev.locked,
                                matchedTrackName = "本机图标优化（高光+圆角）",
                                matchedArtist = item.appName,
                                matchedCountry = "RAW",
                                matchScore = 100,
                                isDisputed = false,
                                disputeReason = "",
                                badgeAnalysis = analysis,
                                iconUpdatedAt = System.currentTimeMillis(),
                            )
                            ),
                    )
                }
                refreshFromStore(updated)
                emitMessage("已将「${item.appName}」本机图标处理为 iOS 高光圆角 1024px PNG")
            } catch (e: Exception) {
                emitMessage("处理本机图标失败：${e.message ?: "未知错误"}")
            } finally {
                _uiState.update { it.copy(editorBusy = false) }
            }
        }
    }

    fun removeIcon(packageName: String) {
        viewModelScope.launch {
            repo.deleteIconFile(packageName)
            val updated = repo.updateStore { st ->
                val prev = st.records[packageName]
                if (prev == null) st
                else st.copy(
                    records = st.records + (
                        packageName to prev.copy(
                            source = IconSource.NONE,
                            locked = false,
                            matchedTrackId = null,
                            matchedTrackName = "",
                            matchedCountry = "",
                            badgeAnalysis = BadgeAnalysis(),
                            extraOnlyInMtz = false,
                        )
                        ),
                )
            }
            refreshFromStore(updated)
            closeEditor()
            emitMessage("已从工作区/MTZ 中移除该图标")
        }
    }

    fun addCustomPackage(packageName: String, appName: String, alias: String) {
        val pkg = packageName.trim().removeSuffix(".png")
        if (pkg.isBlank() || pkg.contains('/') || pkg.contains(' ')) {
            emitMessage("请输入合法的包名（例如 com.tencent.mm）")
            return
        }
        viewModelScope.launch {
            val updated = repo.updateStore { st ->
                val prev = st.records[pkg] ?: IconMetaRecord(packageName = pkg)
                st.copy(
                    records = st.records + (
                        pkg to prev.copy(
                            appName = appName.trim().ifBlank { pkg },
                            customAlias = alias.trim(),
                            extraOnlyInMtz = true,
                        )
                        ),
                )
            }
            refreshFromStore(updated)
            emitMessage("已添加自定义包名：$pkg")
        }
    }

    fun startBatchFetch(onlyMissing: Boolean, skipAlreadyDisputed: Boolean = false) {
        if (_uiState.value.batch.running) {
            emitMessage("已有任务正在运行")
            return
        }
        batchJob = viewModelScope.launch {
            val snapshot = _uiState.value.items
            val targets = snapshot.filter { item ->
                item.isInstalled &&
                    (!onlyMissing || !item.hasIcon) &&
                    (!skipAlreadyDisputed || !item.meta.isDisputed)
            }
            if (targets.isEmpty()) {
                emitMessage(if (onlyMissing) "所有已安装应用都已有图标" else "未检测到本机应用")
                return@launch
            }
            val cfg = _uiState.value.config
            var succeeded = 0
            var skippedLocked = 0
            var disputed = 0
            var failed = 0

            _uiState.update {
                it.copy(
                    batch = BatchProgress(
                        running = true,
                        taskLabel = if (onlyMissing) "补齐缺失图标（跳过锁定）" else "更新全部图标（跳过锁定）",
                        current = 0,
                        total = targets.size,
                    ),
                )
            }

            try {
                targets.forEachIndexed { idx, item ->
                    _uiState.update {
                        it.copy(
                            batch = it.batch.copy(
                                current = idx,
                                currentAppName = item.appName,
                                succeeded = succeeded,
                                skippedLocked = skippedLocked,
                                disputed = disputed,
                                failed = failed,
                            ),
                        )
                    }

                    if (item.meta.locked || DynamicIconEngine.isDynamicEnabled(item.packageName, cfg.dynamicConfig)) {
                        skippedLocked++
                        return@forEachIndexed
                    }

                    val res = runCatching {
                        itunes.searchForApp(
                            appName = item.appName,
                            packageName = item.packageName,
                            customAlias = item.meta.customAlias,
                            preferCnFirst = cfg.preferCnFirst,
                            fallbackRegions = cfg.fallbackRegions,
                            context = app,
                        )
                    }.getOrNull()

                    if (res == null) {
                        failed++
                        return@forEachIndexed
                    }

                    val top = res.best
                    if (res.isDisputed || top == null) {
                        disputed++
                        // Download best suggestion ONLY if none exists and confidence isn't terrible
                        val updated = repo.updateStore { st ->
                            val prev = st.records[item.packageName] ?: item.meta
                            st.copy(
                                records = st.records + (
                                    item.packageName to prev.copy(
                                        isDisputed = true,
                                        disputeReason = res.disputeReason,
                                        suggestions = res.candidates,
                                    )
                                    ),
                            )
                        }
                        if (idx % 4 == 0) refreshFromStore(updated)
                    } else {
                        val png = itunes.downloadOfficialRoundedPng1024(top)
                        if (png != null) {
                            val analysis = repo.saveIconBytesAndAnalyze(
                                packageName = item.packageName,
                                pngBytes = png,
                                sensitivity = cfg.badgeSensitivity,
                            )
                            val updated = repo.updateStore { st ->
                                val prev = st.records[item.packageName] ?: item.meta
                                st.copy(
                                    records = st.records + (
                                        item.packageName to prev.copy(
                                            source = IconSource.ITUNES,
                                            matchedTrackId = top.trackId,
                                            matchedTrackName = top.trackName,
                                            matchedArtist = top.artistName,
                                            matchedCountry = top.country,
                                            matchScore = top.matchScore,
                                            isDisputed = false,
                                            disputeReason = "",
                                            suggestions = res.candidates,
                                            badgeAnalysis = analysis,
                                            iconUpdatedAt = System.currentTimeMillis(),
                                        )
                                        ),
                                )
                            }
                            succeeded++
                            if (idx % 3 == 0) refreshFromStore(updated)
                        } else {
                            failed++
                        }
                    }
                }
            } catch (_: CancellationException) {
                emitMessage("批量任务已取消")
            } finally {
                refreshFromStore()
                _uiState.update { it.copy(batch = BatchProgress(running = false)) }
                emitMessage("完成：成功 $succeeded · 锁定跳过 $skippedLocked · 争议 $disputed · 失败 $failed")
            }
        }
    }

    /**
     * Generates iOS-styled icons (glossy highlight + official squircle crop) from local launcher icons
     * for all installed apps that currently have no icon.
     */
    fun batchFallbackStyleMissingApps() {
        if (_uiState.value.batch.running) return
        batchJob = viewModelScope.launch {
            val targets = _uiState.value.items.filter { it.isInstalled && !it.hasIcon && !it.meta.locked }
            if (targets.isEmpty()) {
                emitMessage("没有需要兜底处理的缺失应用")
                return@launch
            }
            val sens = _uiState.value.config.badgeSensitivity
            var ok = 0
            _uiState.update {
                it.copy(
                    batch = BatchProgress(
                        running = true,
                        taskLabel = "生成本机高光圆角兜底图标",
                        total = targets.size,
                    ),
                )
            }
            try {
                targets.forEachIndexed { idx, item ->
                    _uiState.update { it.copy(batch = it.batch.copy(current = idx, currentAppName = item.appName, succeeded = ok)) }
                    runCatching {
                        val analysis = repo.generateStyledFromInstalledApp(item.packageName, sens)
                        repo.updateStore { st ->
                            val prev = st.records[item.packageName] ?: item.meta
                            st.copy(
                                records = st.records + (
                                    item.packageName to prev.copy(
                                        source = IconSource.APP_STYLED,
                                        matchedTrackName = "本机图标优化（高光+圆角）",
                                        matchedCountry = "RAW",
                                        isDisputed = false,
                                        disputeReason = "",
                                        badgeAnalysis = analysis,
                                        iconUpdatedAt = System.currentTimeMillis(),
                                    )
                                    ),
                            )
                        }
                        ok++
                    }
                }
            } finally {
                refreshFromStore()
                _uiState.update { it.copy(batch = BatchProgress(running = false)) }
                emitMessage("已为 $ok 个本机应用生成高光圆角图标")
            }
        }
    }

    fun scanAllBadgesLocally() {
        if (_uiState.value.batch.running) return
        batchJob = viewModelScope.launch {
            val files = repo.listWorkspaceIconFiles()
            if (files.isEmpty()) {
                emitMessage("当前还没有可检测的图标")
                return@launch
            }
            val sens = _uiState.value.config.badgeSensitivity
            var suspected = 0
            _uiState.update {
                it.copy(
                    batch = BatchProgress(
                        running = true,
                        taskLabel = "本地图像处理检测牛皮藓",
                        total = files.size,
                    ),
                )
            }
            try {
                val results = mutableMapOf<String, BadgeAnalysis>()
                files.entries.forEachIndexed { idx, (pkg, file) ->
                    if (idx % 4 == 0) {
                        _uiState.update { it.copy(batch = it.batch.copy(current = idx, currentAppName = pkg)) }
                    }
                    val a = withContext(Dispatchers.Default) { BadgeDetector.analyzeFile(file, sens) }
                    results[pkg] = a
                    if (a.isSuspected) suspected++
                }
                val updated = repo.updateStore { st ->
                    val map = st.records.toMutableMap()
                    results.forEach { (pkg, analysis) ->
                        val prev = map[pkg] ?: IconMetaRecord(packageName = pkg)
                        map[pkg] = prev.copy(badgeAnalysis = analysis)
                    }
                    st.copy(records = map)
                }
                refreshFromStore(updated)
            } finally {
                _uiState.update { it.copy(batch = BatchProgress(running = false)) }
                emitMessage("本地检测完成，发现 $suspected 个疑似牛皮藓图标")
            }
        }
    }

    fun cancelBatch() {
        batchJob?.cancel()
    }

    fun importMtz(uri: Uri, displayName: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(batch = BatchProgress(running = true, taskLabel = "正在解析 MTZ 图标包", total = 1))
            }
            try {
                val store = repo.loadStore()
                val lockedSet = store.records.filterValues { it.locked }.keys
                val result = MtzManager.importMtz(app, uri, repo.workspaceDir, lockedSet)
                val updated = repo.updateStore { st ->
                    val map = st.records.toMutableMap()
                    val installedPkgs = installedCache.map { it.packageName }.toSet()
                    result.importedPackages.forEach { pkg ->
                        val prev = map[pkg] ?: IconMetaRecord(packageName = pkg)
                        map[pkg] = prev.copy(
                            source = IconSource.MTZ_IMPORT,
                            extraOnlyInMtz = !installedPkgs.contains(pkg),
                            iconUpdatedAt = System.currentTimeMillis(),
                        )
                    }
                    val oldMeta = st.config.themeMetadata
                    st.copy(
                        config = st.config.copy(
                            lastMtzName = displayName,
                            lastMtzCount = result.importedCount + result.skippedLockedCount,
                            themeMetadata = oldMeta.copy(
                                title = result.parsedTitle ?: oldMeta.title,
                                author = result.parsedAuthor ?: oldMeta.author,
                                version = result.parsedVersion ?: oldMeta.version,
                            ),
                        ),
                        records = map,
                    )
                }
                refreshFromStore(updated)
                emitMessage("已导入 ${result.importedCount} 个图标，跳过已锁定 ${result.skippedLockedCount} 个")
            } catch (e: Exception) {
                emitMessage("导入失败：${e.message ?: "无效的 MTZ 文件"}")
            } finally {
                _uiState.update { it.copy(batch = BatchProgress(running = false)) }
            }
        }
    }

    fun exportMtz(outputUri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(batch = BatchProgress(running = true, taskLabel = "正在打包 HyperOS 4 MTZ", total = 1))
            }
            try {
                val store = repo.loadStore()
                val iconFiles = repo.listWorkspaceIconFiles()
                val aliases = store.records
                    .filterValues { it.packageAliases.isNotEmpty() }
                    .mapValues { it.value.packageAliases }
                val res = MtzManager.exportMtz(
                    context = app,
                    outputUri = outputUri,
                    metadata = store.config.themeMetadata,
                    iconEntries = iconFiles,
                    packageAliases = aliases,
                    dynamicConfig = store.config.dynamicConfig,
                )
                val mb = String.format("%.2f", res.sizeBytes / (1024.0 * 1024.0))
                val dynCount = DynamicIconEngine.activeDynamicCount(store.config.dynamicConfig)
                emitMessage("导出成功：${res.iconCount} 静态图标 + $dynCount 动态包 + ${res.aliasEntryCount} 别名（$mb MB）")
            } catch (e: Exception) {
                emitMessage("导出失败：${e.message ?: "未知错误"}")
            } finally {
                _uiState.update { it.copy(batch = BatchProgress(running = false)) }
            }
        }
    }
}
