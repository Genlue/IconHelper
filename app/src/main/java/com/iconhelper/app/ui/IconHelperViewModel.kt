package com.iconhelper.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iconhelper.app.IconHelperApp
import com.iconhelper.app.data.AppConfig
import com.iconhelper.app.data.AppIconItem
import com.iconhelper.app.data.AppUpdater
import com.iconhelper.app.data.BadgeAnalysis
import com.iconhelper.app.data.BadgeDetector
import com.iconhelper.app.data.BadgeOverride
import com.iconhelper.app.data.BatchProgress
import com.iconhelper.app.data.BuiltinIconEntry
import com.iconhelper.app.data.BuiltinIconSource
import com.iconhelper.app.data.CandidateIcon
import com.iconhelper.app.data.DynamicIconConfig
import com.iconhelper.app.data.DynamicIconEngine
import com.iconhelper.app.data.DynamicIconKind
import com.iconhelper.app.data.EdgeGlossConfig
import com.iconhelper.app.data.IconMetaRecord
import com.iconhelper.app.data.IconSearchSource
import com.iconhelper.app.data.IconSource
import com.iconhelper.app.data.ImageProcessor
import com.iconhelper.app.data.InstalledAppInfo
import com.iconhelper.app.data.InstalledAppsScanner
import com.iconhelper.app.data.ItunesIconClient
import com.iconhelper.app.data.LocalIconTransform
import com.iconhelper.app.data.MtzManager
import com.iconhelper.app.data.ReleaseInfo
import com.iconhelper.app.data.SystemAppAliases
import com.iconhelper.app.data.ThemeMetadata
import com.iconhelper.app.data.ThemeModeOption
import com.iconhelper.app.data.WorkspaceStore
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

enum class AppFilter(val label: String) {
    ALL("全部"),
    PENDING("待处理"),
    DONE("已完成"),
    BADGE("角标"),
    LOCKED("已锁定"),
}

data class MainUiState(
    val initialized: Boolean = false,
    val scanning: Boolean = false,
    val config: AppConfig = AppConfig(),
    val items: List<AppIconItem> = emptyList(),
    val batch: BatchProgress = BatchProgress(),
    val searchQuery: String = "",
    val appFilter: AppFilter = AppFilter.ALL,
    val editorPackage: String? = null,
    val editorInitialTab: Int = 0,
    val editorSearching: Boolean = false,
    val editorSearchResults: List<CandidateIcon> = emptyList(),
    val editorBuiltinSearching: Boolean = false,
    val editorBuiltinResults: List<BuiltinIconEntry> = emptyList(),
    val builtinTotalCount: Int = 0,
    val editorBusy: Boolean = false,
    val updateChecking: Boolean = false,
    val availableRelease: ReleaseInfo? = null,
    val showUpdateDialog: Boolean = false,
    val updateDownloading: Boolean = false,
    val updateDownloadProgress: Float = 0f,
    val updateDownloadedBytes: Long = 0L,
    val updateTotalBytes: Long = 0L,
    val updateDownloadedFile: File? = null,
    val updateError: String? = null,
) {
    val totalCount: Int get() = items.size
    val withIconCount: Int get() = items.count { it.hasIcon }
    val missingCount: Int get() = items.count { !it.hasIcon }
    val pendingCount: Int get() = items.count { !it.hasIcon || it.meta.isDisputed }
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
    private var builtinSearchJob: Job? = null
    private var updateDownloadJob: Job? = null

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            repo.clearLegacyDarkVariants()
            val store = repo.updateStore { st ->
                val cleaned = st.records.mapValues { (_, rec) ->
                    if (rec.hasDarkVariant || rec.matchedCountry == "双色") {
                        rec.copy(
                            hasDarkVariant = false,
                            matchedCountry = if (rec.matchedCountry == "双色") "内置" else rec.matchedCountry,
                        )
                    } else {
                        rec
                    }
                }
                val dyn = st.config.dynamicConfig.copy(
                    calendarAutoDark = false,
                    clockAutoDark = false,
                    marketAutoDark = false,
                    settingsAutoDark = false,
                )
                st.copy(config = st.config.copy(dynamicConfig = dyn), records = cleaned)
            }
            syncProxyPreference(store.config.bypassProxyForSearch)
            ImageProcessor.activeGlossConfig = store.config.edgeGlossConfig
            val builtinCount = runCatching { BuiltinIconSource.totalCount(app) }.getOrDefault(0)
            _uiState.update { it.copy(config = store.config, builtinTotalCount = builtinCount) }
            // Pre-extract & open built-in pack in background so the very first open renders immediately
            launch(Dispatchers.IO) {
                runCatching { BuiltinIconSource.warmUp(app) }
            }
            scanInstalledApps(silent = true)
            if (store.config.autoCheckUpdate) {
                checkForUpdates(manual = false)
            }
        }
    }

    private fun syncProxyPreference(bypass: Boolean) {
        itunes.bypassSystemProxy = bypass
        app.bypassProxyForSearch = bypass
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
                .thenBy { it.hasIcon }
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
                            matchedTrackName = if (isDyn && dynKind != null) "${dynKind.displayName}（动态）" else "",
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
                // Keep unlocked enabled special system icons' status labels aligned with what MTZ exports
                DynamicIconKind.entries.forEach { kind ->
                    val enabled = DynamicIconEngine.isKindEnabled(kind, st.config.dynamicConfig)
                    if (!enabled) return@forEach
                    val pkgs = (listOf(kind.primaryPackage) + kind.aliasPackages).filter { newRecords.containsKey(it) }
                    pkgs.forEach { pkg ->
                        val prev = newRecords[pkg] ?: return@forEach
                        if (!prev.locked && (prev.source == IconSource.NONE || prev.source == IconSource.ITUNES)) {
                            if (prev.source == IconSource.ITUNES) {
                                repo.deleteIconFile(pkg)
                            }
                            newRecords[pkg] = prev.copy(
                                source = IconSource.DYNAMIC,
                                matchedTrackName = if (kind.isDynamic) "${kind.displayName}（动态）" else "${kind.displayName}（预置）",
                                matchedCountry = if (kind.isDynamic) "DYN" else "REF",
                                isDisputed = false,
                                disputeReason = "",
                            )
                        }
                    }
                }
                st.copy(
                    config = st.config.copy(lastScanAt = System.currentTimeMillis()),
                    records = newRecords,
                )
            }
            syncDynamicPreviewsInternal(updated.config.dynamicConfig, forceRewrite = false)
            refreshFromStore(updated)
            _uiState.update { it.copy(scanning = false) }
            if (!silent) {
                emitMessage("已识别 ${scanned.size} 个桌面可见应用")
            }
            // Only auto-fetch if user explicitly enabled it in Theme settings (default OFF)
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

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun updateAppFilter(filter: AppFilter) {
        _uiState.update { it.copy(appFilter = filter) }
    }

    fun openEditor(packageName: String, initialTab: Int = 0) {
        val item = _uiState.value.items.find { it.packageName == packageName }
        _uiState.update {
            it.copy(
                editorPackage = packageName,
                editorInitialTab = initialTab,
                editorSearchResults = item?.meta?.suggestions.orEmpty(),
                editorSearching = false,
                editorBuiltinResults = emptyList(),
                editorBuiltinSearching = item != null,
            )
        }
        // Preload built-in matches (exact match first) so switching to "内置源" is instant
        if (item != null) {
            searchBuiltinForEditor(packageName, "")
        }
    }

    fun closeEditor() {
        builtinSearchJob?.cancel()
        builtinSearchJob = null
        _uiState.update {
            it.copy(
                editorPackage = null,
                editorInitialTab = 0,
                editorSearchResults = emptyList(),
                editorSearching = false,
                editorBuiltinResults = emptyList(),
                editorBuiltinSearching = false,
                editorBusy = false,
            )
        }
    }

    fun searchBuiltinForEditor(packageName: String, query: String) {
        val item = _uiState.value.items.find { it.packageName == packageName }
        builtinSearchJob?.cancel()
        builtinSearchJob = viewModelScope.launch {
            _uiState.update { it.copy(editorBuiltinSearching = true) }
            val labels = installedCache.associate { it.packageName to it.label }
            val results = BuiltinIconSource.search(
                context = app,
                query = query,
                preferredKey = packageName,
                installedLabels = labels,
                limit = if (query.isBlank()) 24 else 40,
            ).let { list ->
                // Also surface results matching the app's Chinese name when query is blank
                if (query.isBlank() && list.none { it.isExactMatch } && item != null) {
                    BuiltinIconSource.search(
                        context = app,
                        query = item.appName,
                        preferredKey = packageName,
                        installedLabels = labels,
                        limit = 24,
                    ).ifEmpty { list }
                } else {
                    list
                }
            }
            if (_uiState.value.editorPackage == packageName) {
                _uiState.update {
                    it.copy(
                        editorBuiltinSearching = false,
                        editorBuiltinResults = results,
                    )
                }
            }
        }
    }

    fun applyBuiltinIcon(
        packageName: String,
        entry: BuiltinIconEntry,
        lockAfter: Boolean = false,
        applyGlossOverride: Boolean? = null,
    ) {
        val item = _uiState.value.items.find { it.packageName == packageName } ?: return
        val applyGloss = applyGlossOverride ?: _uiState.value.config.applyGlossOnBuiltin
        viewModelScope.launch {
            _uiState.update { it.copy(editorBusy = true) }
            try {
                val lightBytes = BuiltinIconSource.loadLightPngBytes(
                    context = app,
                    entry = entry,
                    applyEdgeGloss = applyGloss,
                ) ?: throw IllegalStateException("读取内置图标失败")
                val analysis = repo.saveBuiltinIcon(
                    packageName = packageName,
                    lightPngBytes = lightBytes,
                    sensitivity = _uiState.value.config.badgeSensitivity,
                )
                val updated = repo.updateStore { st ->
                    val prev = st.records[packageName] ?: item.meta
                    st.copy(
                        records = st.records + (
                            packageName to prev.copy(
                                source = IconSource.BUILTIN,
                                locked = if (lockAfter) true else prev.locked,
                                matchedTrackId = null,
                                matchedTrackName = entry.key,
                                matchedArtist = "内置主题源",
                                matchedCountry = "内置",
                                matchScore = 100,
                                visualScore = null,
                                isDisputed = false,
                                disputeReason = "",
                                hasDarkVariant = false,
                                badgeAnalysis = analysis,
                                iconUpdatedAt = System.currentTimeMillis(),
                            )
                            ),
                    )
                }
                refreshFromStore(updated)
                emitMessage(
                    if (applyGloss) "已从内置源替换「${item.appName}」（已加高光）"
                    else "已从内置源替换「${item.appName}」",
                )
            } catch (e: Exception) {
                emitMessage("内置源替换失败：${e.message ?: "未知错误"}")
            } finally {
                _uiState.update { it.copy(editorBusy = false) }
            }
        }
    }

    fun batchFillMissingFromBuiltin() {
        if (_uiState.value.batch.running) {
            emitMessage("已有任务正在运行")
            return
        }
        batchJob = viewModelScope.launch {
            val targets = _uiState.value.items.filter { !it.hasIcon && !it.meta.locked }
            if (targets.isEmpty()) {
                emitMessage("没有待补齐的图标")
                return@launch
            }
            val sens = _uiState.value.config.badgeSensitivity
            val applyGloss = _uiState.value.config.applyGlossOnBuiltin
            val workers = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
            val sem = Semaphore(workers)
            val pendingMutex = Mutex()
            val pendingUpdates = linkedMapOf<String, (IconMetaRecord?) -> IconMetaRecord>()
            val doneCount = AtomicInteger(0)
            val matchedCount = AtomicInteger(0)

            _uiState.update {
                it.copy(
                    batch = BatchProgress(
                        running = true,
                        taskLabel = "从内置源补齐匹配图标",
                        total = targets.size,
                        workers = workers,
                    ),
                )
            }
            try {
                coroutineScope {
                    targets.map { item ->
                        async(Dispatchers.IO) {
                            sem.withPermit {
                                val exact = BuiltinIconSource.findExact(app, item.packageName, item.appName)
                                if (exact != null) {
                                    val light = BuiltinIconSource.loadLightPngBytes(
                                        context = app,
                                        entry = exact,
                                        applyEdgeGloss = applyGloss,
                                    )
                                    if (light != null) {
                                        val analysis = repo.saveBuiltinIcon(item.packageName, light, sens)
                                        val now = System.currentTimeMillis()
                                        pendingMutex.withLock {
                                            pendingUpdates[item.packageName] = { prev ->
                                                (prev ?: item.meta).copy(
                                                    source = IconSource.BUILTIN,
                                                    matchedTrackId = null,
                                                    matchedTrackName = exact.key,
                                                    matchedArtist = "内置主题源",
                                                    matchedCountry = "内置",
                                                    matchScore = 100,
                                                    visualScore = null,
                                                    isDisputed = false,
                                                    disputeReason = "",
                                                    hasDarkVariant = false,
                                                    badgeAnalysis = analysis,
                                                    iconUpdatedAt = now,
                                                )
                                            }
                                        }
                                        matchedCount.incrementAndGet()
                                    }
                                }
                                val done = doneCount.incrementAndGet()
                                _uiState.update {
                                    it.copy(
                                        batch = it.batch.copy(
                                            current = done,
                                            currentAppName = item.appName,
                                            succeeded = matchedCount.get(),
                                        ),
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                val batch = pendingMutex.withLock { LinkedHashMap(pendingUpdates) }
                if (batch.isNotEmpty()) {
                    repo.batchUpdateRecords(batch)
                }
                refreshFromStore()
                _uiState.update { it.copy(batch = BatchProgress(running = false)) }
                emitMessage("内置源补齐完成：命中 ${matchedCount.get()} / ${targets.size}")
            }
        }
    }

    fun checkForUpdates(manual: Boolean) {
        if (_uiState.value.updateChecking) return
        viewModelScope.launch {
            _uiState.update { it.copy(updateChecking = true, updateError = null) }
            val result = AppUpdater.checkLatestRelease()
            result.onSuccess { rel ->
                _uiState.update {
                    it.copy(
                        updateChecking = false,
                        availableRelease = rel,
                        showUpdateDialog = manual || rel.isNewer,
                        updateDownloadedFile = null,
                        updateDownloadProgress = 0f,
                        updateDownloadedBytes = 0L,
                        updateTotalBytes = rel.apkSizeBytes,
                        updateError = null,
                    )
                }
                if (manual && !rel.isNewer) {
                    emitMessage("当前已是最新版本 v${com.iconhelper.app.BuildConfig.VERSION_NAME}")
                }
            }.onFailure { err ->
                _uiState.update { it.copy(updateChecking = false) }
                if (manual) {
                    emitMessage("检查更新失败：${err.message ?: "请检查网络或代理"}")
                }
            }
        }
    }

    fun dismissUpdateDialog() {
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    fun startUpdateDownload() {
        val rel = _uiState.value.availableRelease ?: return
        if (_uiState.value.updateDownloading) return
        updateDownloadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    updateDownloading = true,
                    updateDownloadProgress = 0f,
                    updateDownloadedBytes = 0L,
                    updateTotalBytes = rel.apkSizeBytes,
                    updateError = null,
                    updateDownloadedFile = null,
                )
            }
            val result = AppUpdater.downloadApk(app, rel) { done, total ->
                val frac = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                _uiState.update {
                    it.copy(
                        updateDownloadedBytes = done,
                        updateTotalBytes = total,
                        updateDownloadProgress = frac,
                    )
                }
            }
            result.onSuccess { file ->
                _uiState.update {
                    it.copy(
                        updateDownloading = false,
                        updateDownloadProgress = 1f,
                        updateDownloadedFile = file,
                    )
                }
                installDownloadedUpdate()
            }.onFailure { err ->
                if (err is CancellationException) {
                    _uiState.update { it.copy(updateDownloading = false) }
                } else {
                    _uiState.update {
                        it.copy(
                            updateDownloading = false,
                            updateError = "下载失败：${err.message ?: "请检查网络"}",
                        )
                    }
                }
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        _uiState.update { it.copy(updateDownloading = false) }
    }

    fun installDownloadedUpdate() {
        val file = _uiState.value.updateDownloadedFile ?: return
        val started = runCatching { AppUpdater.installApk(app, file) }.getOrElse {
            emitMessage("拉起安装器失败：${it.message ?: "未知错误"}")
            return
        }
        if (!started) {
            emitMessage("请先允许「安装未知应用」权限，再点击立即安装")
        }
    }

    fun openReleaseInBrowser() {
        val url = _uiState.value.availableRelease?.htmlUrl ?: AppUpdater.RELEASES_PAGE
        AppUpdater.openReleasePage(app, url)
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
            syncProxyPreference(updated.config.bypassProxyForSearch)
            ImageProcessor.activeGlossConfig = updated.config.edgeGlossConfig
            refreshFromStore(updated)
        }
    }

    fun saveEdgeGlossConfig(cfg: EdgeGlossConfig) {
        viewModelScope.launch {
            val updated = repo.updateStore { it.copy(config = it.config.copy(edgeGlossConfig = cfg)) }
            ImageProcessor.activeGlossConfig = updated.config.edgeGlossConfig
            refreshFromStore(updated)
            emitMessage("已保存高光参数（${cfg.blend.shortLabel}）")
        }
    }

    fun clearAllAdaptationData() {
        batchJob?.cancel()
        viewModelScope.launch {
            val cleared = repo.clearAllAdaptationData()
            _uiState.update {
                it.copy(
                    config = cleared.config,
                    editorPackage = null,
                    editorSearchResults = emptyList(),
                    editorBuiltinResults = emptyList(),
                    batch = BatchProgress(running = false),
                )
            }
            refreshFromStore(cleared)
            scanInstalledApps(silent = true)
            emitMessage("已清除全部适配数据（已保留应用设置与高光参数）")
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
                                matchedTrackName = if (!kind.isDynamic) "${kind.displayName}（预置）" else "${kind.displayName}（动态）",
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
            emitMessage("特殊系统图标已更新")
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
            emitMessage(if (nextLocked) "已锁定「${item.appName}」" else "已解除「${item.appName}」锁定")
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
                BadgeOverride.MANUAL_AD_BADGE -> "已标注「${item.appName}」为角标异常"
                BadgeOverride.MANUAL_CLEAN -> "已标记「${item.appName}」为干净"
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
            emitMessage("已保存别名配置")
        }
    }

    fun searchCandidatesForEditor(
        packageName: String,
        keyword: String,
        region: String,
        source: IconSearchSource = _uiState.value.config.iconSearchSource,
    ) {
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
                        source = source,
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
                emitMessage("未找到匹配图标，可尝试其他关键词或使用本机裁切")
            }
        }
    }

    fun applyCandidate(
        packageName: String,
        candidate: CandidateIcon,
        lockAfter: Boolean = false,
        source: IconSearchSource = _uiState.value.config.iconSearchSource,
        applyGlossOverride: Boolean? = null,
    ) {
        val item = _uiState.value.items.find { it.packageName == packageName } ?: return
        val cfg = _uiState.value.config
        val applyGloss = applyGlossOverride ?: cfg.applyGlossOnJiejingku
        viewModelScope.launch {
            _uiState.update { it.copy(editorBusy = true) }
            try {
                val png = itunes.downloadIconPng1024(
                    candidate = candidate,
                    source = source,
                    applyGlossOnJiejingku = applyGloss,
                ) ?: throw IllegalStateException("下载 1024px 图标失败")
                val analysis = repo.saveIconBytesAndAnalyze(packageName, png, cfg.badgeSensitivity)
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
                                visualScore = candidate.visualScore,
                                isDisputed = false,
                                disputeReason = "",
                                hasDarkVariant = false,
                                badgeAnalysis = analysis,
                                iconUpdatedAt = System.currentTimeMillis(),
                            )
                            ),
                    )
                }
                refreshFromStore(updated)
                val glossNote = if (source == IconSearchSource.JIEJINGKU && applyGloss) " · 高光" else ""
                emitMessage("已应用「${candidate.trackName}」(${source.shortLabel}·${candidate.country}$glossNote)")
            } catch (e: Exception) {
                emitMessage("替换失败：${e.message ?: "未知错误"}")
            } finally {
                _uiState.update { it.copy(editorBusy = false) }
            }
        }
    }

    fun replaceWithLocalImage(packageName: String, uri: Uri, transform: LocalIconTransform) {
        val item = _uiState.value.items.find { it.packageName == packageName } ?: return
        val shouldLock = _uiState.value.config.autoLockManualIcons
        viewModelScope.launch {
            _uiState.update { it.copy(editorBusy = true) }
            try {
                val analysis = repo.saveLocalImageUri(
                    packageName = packageName,
                    uri = uri,
                    transform = transform,
                    sensitivity = _uiState.value.config.badgeSensitivity,
                )
                val updated = repo.updateStore { st ->
                    val prev = st.records[packageName] ?: item.meta
                    st.copy(
                        records = st.records + (
                            packageName to prev.copy(
                                source = IconSource.LOCAL_IMAGE,
                                locked = if (shouldLock) true else prev.locked,
                                matchedTrackName = "本地图片",
                                matchedArtist = "手动替换",
                                matchedCountry = "LOCAL",
                                matchScore = 100,
                                visualScore = null,
                                isDisputed = false,
                                disputeReason = "",
                                hasDarkVariant = false,
                                badgeAnalysis = analysis,
                                localTransform = transform,
                                iconUpdatedAt = System.currentTimeMillis(),
                            )
                            ),
                    )
                }
                refreshFromStore(updated)
                if (_uiState.value.editorPackage == packageName) {
                    closeEditor()
                }
                emitMessage(if (shouldLock) "已应用本地图片并锁定" else "已应用本地图片")
            } catch (e: Exception) {
                emitMessage("处理失败：${e.message ?: "未知错误"}")
            } finally {
                _uiState.update { it.copy(editorBusy = false) }
            }
        }
    }

    /**
     * Generates a clean iOS-cropped PNG from the installed app's launcher icon using the user's
     * scale / offset / fillMode / squircle / optional gloss settings.
     */
    fun generateFromInstalledAppIcon(
        packageName: String,
        transform: LocalIconTransform? = null,
        lockAfter: Boolean = false,
    ) {
        val item = _uiState.value.items.find { it.packageName == packageName } ?: return
        if (!item.isInstalled) {
            emitMessage("该包名未在本机安装，无法提取原图标")
            return
        }
        val effectiveTransform = transform ?: item.meta.localTransform
        val shouldLock = lockAfter || _uiState.value.config.autoLockManualIcons
        viewModelScope.launch {
            _uiState.update { it.copy(editorBusy = true) }
            try {
                val analysis = repo.generateStyledFromInstalledApp(
                    packageName = packageName,
                    transform = effectiveTransform,
                    sensitivity = _uiState.value.config.badgeSensitivity,
                )
                val updated = repo.updateStore { st ->
                    val prev = st.records[packageName] ?: item.meta
                    st.copy(
                        records = st.records + (
                            packageName to prev.copy(
                                source = IconSource.APP_STYLED,
                                locked = if (shouldLock) true else prev.locked,
                                matchedTrackName = "本机裁切（${effectiveTransform.fillMode.label}）",
                                matchedArtist = item.appName,
                                matchedCountry = "RAW",
                                matchScore = 100,
                                visualScore = null,
                                isDisputed = false,
                                disputeReason = "",
                                hasDarkVariant = false,
                                badgeAnalysis = analysis,
                                localTransform = effectiveTransform,
                                iconUpdatedAt = System.currentTimeMillis(),
                            )
                            ),
                    )
                }
                refreshFromStore(updated)
                if (_uiState.value.editorPackage == packageName) {
                    closeEditor()
                }
                emitMessage(if (shouldLock) "已保存「${item.appName}」本机裁切图标并锁定" else "已保存「${item.appName}」本机裁切图标")
            } catch (e: Exception) {
                emitMessage("处理失败：${e.message ?: "未知错误"}")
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
                            hasDarkVariant = false,
                            badgeAnalysis = BadgeAnalysis(),
                            extraOnlyInMtz = false,
                        )
                        ),
                )
            }
            refreshFromStore(updated)
            closeEditor()
            emitMessage("已移除该图标")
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
            emitMessage("已添加：$pkg")
        }
    }

    /**
     * Multi-threaded parallel App Store icon fetching using [Semaphore] + batched store writes.
     */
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
            val workers = cfg.parallelWorkers.coerceIn(2, 10)
            val sem = Semaphore(workers)
            val pendingMutex = Mutex()
            val pendingUpdates = linkedMapOf<String, (IconMetaRecord?) -> IconMetaRecord>()

            val doneCount = AtomicInteger(0)
            val succeeded = AtomicInteger(0)
            val skippedLocked = AtomicInteger(0)
            val disputed = AtomicInteger(0)
            val failed = AtomicInteger(0)

            _uiState.update {
                it.copy(
                    batch = BatchProgress(
                        running = true,
                        taskLabel = if (onlyMissing) "并行补齐缺失图标" else "并行更新全部图标",
                        current = 0,
                        total = targets.size,
                        workers = workers,
                    ),
                )
            }

            suspend fun flushPending(force: Boolean = false) {
                val batch: Map<String, (IconMetaRecord?) -> IconMetaRecord> = pendingMutex.withLock {
                    if (!force && pendingUpdates.size < 10) return@withLock emptyMap()
                    val copy = LinkedHashMap(pendingUpdates)
                    pendingUpdates.clear()
                    copy
                }
                if (batch.isNotEmpty()) {
                    val updated = repo.batchUpdateRecords(batch)
                    refreshFromStore(updated)
                }
            }

            try {
                coroutineScope {
                    targets.map { item ->
                        async(Dispatchers.IO) {
                            sem.withPermit {
                                if (item.meta.locked || DynamicIconEngine.isDynamicEnabled(item.packageName, cfg.dynamicConfig)) {
                                    skippedLocked.incrementAndGet()
                                } else {
                                    val res = runCatching {
                                        itunes.searchForApp(
                                            appName = item.appName,
                                            packageName = item.packageName,
                                            customAlias = item.meta.customAlias,
                                            preferCnFirst = cfg.preferCnFirst,
                                            fallbackRegions = cfg.fallbackRegions,
                                            source = cfg.iconSearchSource,
                                            context = app,
                                        )
                                    }.getOrNull()

                                    if (res == null) {
                                        failed.incrementAndGet()
                                    } else {
                                        val top = res.best
                                        if (res.isDisputed || top == null) {
                                            disputed.incrementAndGet()
                                            pendingMutex.withLock {
                                                pendingUpdates[item.packageName] = { prev ->
                                                    (prev ?: item.meta).copy(
                                                        isDisputed = true,
                                                        disputeReason = res.disputeReason,
                                                        matchScore = top?.matchScore ?: 0,
                                                        visualScore = top?.visualScore,
                                                        suggestions = res.candidates,
                                                    )
                                                }
                                            }
                                        } else {
                                            val png = itunes.downloadIconPng1024(
                                                candidate = top,
                                                source = cfg.iconSearchSource,
                                                applyGlossOnJiejingku = cfg.applyGlossOnJiejingku,
                                            )
                                            if (png != null) {
                                                val analysis = repo.saveIconBytesAndAnalyze(
                                                    packageName = item.packageName,
                                                    pngBytes = png,
                                                    sensitivity = cfg.badgeSensitivity,
                                                )
                                                val now = System.currentTimeMillis()
                                                pendingMutex.withLock {
                                                    pendingUpdates[item.packageName] = { prev ->
                                                        (prev ?: item.meta).copy(
                                                            source = IconSource.ITUNES,
                                                            matchedTrackId = top.trackId,
                                                            matchedTrackName = top.trackName,
                                                            matchedArtist = top.artistName,
                                                            matchedCountry = top.country,
                                                            matchScore = top.matchScore,
                                                            visualScore = top.visualScore,
                                                            isDisputed = false,
                                                            disputeReason = "",
                                                            hasDarkVariant = false,
                                                            suggestions = res.candidates,
                                                            badgeAnalysis = analysis,
                                                            iconUpdatedAt = now,
                                                        )
                                                    }
                                                }
                                                succeeded.incrementAndGet()
                                            } else {
                                                failed.incrementAndGet()
                                            }
                                        }
                                    }
                                }

                                val done = doneCount.incrementAndGet()
                                _uiState.update {
                                    it.copy(
                                        batch = it.batch.copy(
                                            current = done,
                                            currentAppName = item.appName,
                                            succeeded = succeeded.get(),
                                            skippedLocked = skippedLocked.get(),
                                            disputed = disputed.get(),
                                            failed = failed.get(),
                                        ),
                                    )
                                }
                                flushPending(force = false)
                            }
                        }
                    }.awaitAll()
                }
            } catch (_: CancellationException) {
                emitMessage("并行任务已取消")
            } finally {
                flushPending(force = true)
                refreshFromStore()
                _uiState.update { it.copy(batch = BatchProgress(running = false)) }
                emitMessage("完成：成功 ${succeeded.get()} · 跳过 ${skippedLocked.get()} · 待确认 ${disputed.get()} · 失败 ${failed.get()}")
            }
        }
    }

    /**
     * Parallel clean local-icon crop fallback (AUTO_COVER + squircle, NO ugly backdrop fill or fake gloss).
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
            val applyGloss = _uiState.value.config.applyGlossOnBuiltin
            val workers = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
            val sem = Semaphore(workers)
            val pendingMutex = Mutex()
            val pendingUpdates = linkedMapOf<String, (IconMetaRecord?) -> IconMetaRecord>()
            val doneCount = AtomicInteger(0)
            val okCount = AtomicInteger(0)

            _uiState.update {
                it.copy(
                    batch = BatchProgress(
                        running = true,
                        taskLabel = "并行生成本机圆角图标",
                        total = targets.size,
                        workers = workers,
                    ),
                )
            }
            try {
                coroutineScope {
                    targets.map { item ->
                        async(Dispatchers.Default) {
                            sem.withPermit {
                                val transform = item.meta.localTransform
                                runCatching {
                                    val analysis = repo.generateStyledFromInstalledApp(item.packageName, transform, sens)
                                    val now = System.currentTimeMillis()
                                    pendingMutex.withLock {
                                        pendingUpdates[item.packageName] = { prev ->
                                            (prev ?: item.meta).copy(
                                                source = IconSource.APP_STYLED,
                                                matchedTrackName = "本机裁切（${transform.fillMode.label}）",
                                                matchedCountry = "RAW",
                                                isDisputed = false,
                                                disputeReason = "",
                                                badgeAnalysis = analysis,
                                                localTransform = transform,
                                                iconUpdatedAt = now,
                                            )
                                        }
                                    }
                                    okCount.incrementAndGet()
                                }
                                val done = doneCount.incrementAndGet()
                                _uiState.update {
                                    it.copy(
                                        batch = it.batch.copy(
                                            current = done,
                                            currentAppName = item.appName,
                                            succeeded = okCount.get(),
                                        ),
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                val batch = pendingMutex.withLock { LinkedHashMap(pendingUpdates) }
                if (batch.isNotEmpty()) {
                    repo.batchUpdateRecords(batch)
                }
                refreshFromStore()
                _uiState.update { it.copy(batch = BatchProgress(running = false)) }
                emitMessage("已并行生成 ${okCount.get()} 个本机圆角图标")
            }
        }
    }

    /**
     * Multi-threaded local promo-badge analysis across all workspace PNGs.
     */
    fun scanAllBadgesLocally() {
        if (_uiState.value.batch.running) return
        batchJob = viewModelScope.launch {
            val files = repo.listWorkspaceIconFiles()
            if (files.isEmpty()) {
                emitMessage("当前还没有可检测的图标")
                return@launch
            }
            val sens = _uiState.value.config.badgeSensitivity
            val workers = Runtime.getRuntime().availableProcessors().coerceIn(2, 8)
            val sem = Semaphore(workers)
            val doneCount = AtomicInteger(0)
            val suspected = AtomicInteger(0)

            _uiState.update {
                it.copy(
                    batch = BatchProgress(
                        running = true,
                        taskLabel = "并行检测角标异常",
                        total = files.size,
                        workers = workers,
                    ),
                )
            }
            try {
                val results: List<Pair<String, BadgeAnalysis>> = coroutineScope {
                    files.entries.map { (pkg, file) ->
                        async(Dispatchers.Default) {
                            sem.withPermit {
                                val analysis = BadgeDetector.analyzeFile(file, sens)
                                if (analysis.isSuspected) suspected.incrementAndGet()
                                val done = doneCount.incrementAndGet()
                                if (done % 4 == 0 || done == files.size) {
                                    _uiState.update { it.copy(batch = it.batch.copy(current = done, currentAppName = pkg)) }
                                }
                                pkg to analysis
                            }
                        }
                    }.awaitAll()
                }
                val updates = results.associate { (pkg, analysis) ->
                    pkg to { prev: IconMetaRecord? ->
                        (prev ?: IconMetaRecord(packageName = pkg)).copy(badgeAnalysis = analysis)
                    }
                }
                val updated = repo.batchUpdateRecords(updates)
                refreshFromStore(updated)
            } finally {
                _uiState.update { it.copy(batch = BatchProgress(running = false)) }
                emitMessage("检测完成，发现 ${suspected.get()} 个疑似角标图标")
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
                    val now = System.currentTimeMillis()
                    result.importedPackages.forEach { pkg ->
                        val prev = map[pkg] ?: IconMetaRecord(packageName = pkg)
                        map[pkg] = prev.copy(
                            source = IconSource.MTZ_IMPORT,
                            extraOnlyInMtz = !installedPkgs.contains(pkg),
                            iconUpdatedAt = now,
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
                it.copy(batch = BatchProgress(running = true, taskLabel = "正在并行打包 MTZ", total = 1))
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
                    exportIconSize = store.config.exportIconSize,
                )
                val mb = String.format("%.2f", res.sizeBytes / (1024.0 * 1024.0))
                val dynCount = DynamicIconEngine.activeDynamicCount(store.config.dynamicConfig)
                emitMessage("导出成功：${res.iconCount} 图标(${res.exportIconSize}px) + $dynCount 动态包 + ${res.aliasEntryCount} 别名（$mb MB）")
            } catch (e: Exception) {
                emitMessage("导出失败：${e.message ?: "未知错误"}")
            } finally {
                _uiState.update { it.copy(batch = BatchProgress(running = false)) }
            }
        }
    }
}
