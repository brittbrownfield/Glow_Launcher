package com.glowlauncher

import com.glowlauncher.data.catchup.NewsFeeds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.glowlauncher.data.apps.ForegroundAppEvent
import com.glowlauncher.data.apps.InstalledAppsSource
import com.glowlauncher.data.catchup.NewsSource
import com.glowlauncher.data.catchup.RssNewsClient
import com.glowlauncher.data.prefs.GlowPreferencesStore
import com.glowlauncher.data.weather.CityMatch
import com.glowlauncher.data.weather.WeatherSource
import com.glowlauncher.domain.AppDrawerFilter
import com.glowlauncher.domain.BackupCodec
import com.glowlauncher.domain.GlowBackup
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.domain.CatchUpClassifier
import com.glowlauncher.domain.LayoutStateReducer
import com.glowlauncher.domain.ReturnHomeFlarePolicy
import com.glowlauncher.domain.SuggestedAppsRanker
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.CatchUpCategory
import com.glowlauncher.model.CatchUpItem
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.GridSlot
import com.glowlauncher.model.LaunchRecord
import com.glowlauncher.model.LauncherLayoutState
import com.glowlauncher.model.NewsUiState
import com.glowlauncher.model.NowPlayingState
import com.glowlauncher.model.RssFeedSource
import com.glowlauncher.model.WidgetSlot
import com.glowlauncher.ui.home.LauncherUiState
import com.glowlauncher.ui.home.PermissionStatus
import com.glowlauncher.ui.theme.GlowTokens
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private object EmptyNewsSource : NewsSource {
    override val newsFlow: StateFlow<NewsUiState> = MutableStateFlow(NewsUiState())
    override suspend fun refreshIfStale(feeds: List<RssFeedSource>, force: Boolean) = Unit
}

class LauncherViewModel(
    private val appsSource: InstalledAppsSource,
    private val prefsStore: GlowPreferencesStore,
    private val weatherSource: WeatherSource,
    private val unreadCountsFlow: StateFlow<Map<String, Int>>,
    private val nowPlayingFlow: StateFlow<NowPlayingState?>,
    private val catchUpItemsFlow: StateFlow<List<CatchUpItem>> = MutableStateFlow(emptyList()),
    private val newsSource: NewsSource = EmptyNewsSource,
    private val onMarkCatchUpItem: (String) -> Unit = {},
    private val onMarkAllCatchUp: (CatchUpCategory) -> Unit = {},
    private val onSyncCategoryOverrides: (Map<String, CatchUpCategory>) -> Unit = {},
    private val onWidgetsTrimmed: (List<Int>) -> Unit = {},
    /** Puts a widget from a backup back in place, or null when it has to be added by hand. */
    private val reviveWidget: (WidgetSlot) -> WidgetSlot? = { null },
    private val usageStatsProvider: (List<AppEntry>) -> Map<String, LaunchRecord> = { emptyMap() },
    private val lastForegroundEventProvider: () -> ForegroundAppEvent? = { null },
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val flareDurationMs: Long = GlowTokens.RETURN_FLARE_DURATION_MS,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private val searchQueryFlow = MutableStateFlow("")
    private val drawerFocusedKeyFlow = MutableStateFlow<String?>(null)
    private val showAllAppsFlow = MutableStateFlow(false)
    private val showSettingsFlow = MutableStateFlow(false)
    private val showWeatherSheetFlow = MutableStateFlow(false)
    private val swapSourceFlow = MutableStateFlow<GridSlot?>(null)
    private val flareAppKeyFlow = MutableStateFlow<String?>(null)
    private val flareEdgeColorFlow = MutableStateFlow<Int?>(null)
    private val citySearchStateFlow = MutableStateFlow(CitySearchUiState())
    private val userMessageFlow = MutableStateFlow<String?>(null)
    private val permissionStatusFlow = MutableStateFlow(PermissionStatus())
    private val usageRecordsFlow = MutableStateFlow<Map<String, LaunchRecord>>(emptyMap())
    private val catchUpCategoryFlow = MutableStateFlow(CatchUpCategory.ALL)

    private val _uiState = MutableStateFlow(LauncherUiState())
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()

    /** The walkthrough: first run, or asked for again from Settings. */
    private val _showSetup = MutableStateFlow(false)
    val showSetup: StateFlow<Boolean> = _showSetup.asStateFlow()

    /** A backup that has been read and is waiting for a yes. */
    private val _pendingBackup = MutableStateFlow<GlowBackup?>(null)
    val pendingBackup: StateFlow<GlowBackup?> = _pendingBackup.asStateFlow()

    private val _restoredCount = MutableStateFlow(0)
    val restoredCount: StateFlow<Int> = _restoredCount.asStateFlow()

    private var lastLaunchedAppKey: String? = null
    private var lastLaunchedAtMs: Long = 0L
    private var screenTurnedOffSinceLaunch: Boolean = false
    private var screenOffAtMs: Long = 0L
    private var lastConsumedUsageEventMs: Long = 0L
    private var flareClearJob: Job? = null

    init {
        observeState()
        observeInitialSeedAndPruning()
        viewModelScope.launch { prefsStore.setupNeededFlow.distinctUntilChanged().collect { if (it) _showSetup.value = true } }
    }

    override fun onCleared() {
        appsSource.unregister()
        super.onCleared()
    }

    private fun observeState() {
        val coreFlow = combine(
            appsSource.appsFlow,
            combine(appsSource.glowColorsFlow, appsSource.iconEpochFlow, ::Pair),
            prefsStore.layoutFlow,
            prefsStore.settingsFlow,
            prefsStore.launchRecordsFlow
        ) { apps, colors, layout, settings, localRecords ->
            CoreSnapshot(apps, colors.first, colors.second, layout, settings, localRecords)
        }

        val liveFlow = combine(
            weatherSource.weatherFlow,
            unreadCountsFlow,
            nowPlayingFlow,
            usageRecordsFlow,
            permissionStatusFlow
        ) { weather, unread, nowPlaying, usageRecords, perms ->
            LiveSnapshot(weather, unread, nowPlaying, usageRecords, perms)
        }

        val catchUpFlow = combine(
            catchUpItemsFlow,
            catchUpCategoryFlow,
            newsSource.newsFlow
        ) { items, category, news ->
            CatchUpSnapshot(items, category, news)
        }

        val chromeFlow = combine(
            searchQueryFlow,
            drawerFocusedKeyFlow,
            showAllAppsFlow,
            showSettingsFlow,
            showWeatherSheetFlow
        ) { query, focused, showAllApps, showSettings, showWeather ->
            ChromeSnapshot(query, focused, showAllApps, showSettings, showWeather)
        }

        val interactionFlow = combine(
            swapSourceFlow,
            flareAppKeyFlow,
            flareEdgeColorFlow,
            citySearchStateFlow,
            userMessageFlow
        ) { swap, flareKey, flareEdge, cityState, message ->
            InteractionSnapshot(swap, flareKey, flareEdge, cityState, message)
        }

        viewModelScope.launch {
            combine(coreFlow, liveFlow, catchUpFlow, chromeFlow, interactionFlow) { core, live, catchUp, chrome, inter ->
                val appsByKey = core.apps.associateBy { it.key }
                val colorsByPkg = core.apps.associate { app ->
                    app.packageName to (core.colors[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB)
                }
                val mergedRecords = mergeLaunchRecords(core.localRecords, live.usageRecords)
                val suggested = if (mergedRecords.isNotEmpty()) {
                    SuggestedAppsRanker.rankSuggestedApps(
                        apps = core.apps,
                        launchRecords = mergedRecords,
                        nowMs = clockMs(),
                        limit = 8,
                        requireUsageHistory = true,
                        hourOfDay = java.time.Instant.ofEpochMilli(clockMs()).atZone(java.time.ZoneId.systemDefault()).hour,
                        onHomeKeys = LayoutStateReducer.pinnedKeys(core.layout)
                    )
                } else {
                    emptyList()
                }
                val filteredAlpha = AppDrawerFilter.filterAlphabetical(core.apps, chrome.query)
                val indexLetters = AppDrawerFilter.extractIndexLetters(core.apps)
                val validFocusKey = chrome.focusedKey?.takeIf { it in appsByKey }
                val borderColor = AppDrawerFilter.resolveBorderColor(
                    query = chrome.query,
                    filteredApps = filteredAlpha,
                    focusedAppKey = validFocusKey,
                    suggestedApps = suggested,
                    colorLookup = { key -> core.colors[key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB }
                )
                val activeCatchUp = CatchUpClassifier.visibleItems(
                    CatchUpClassifier.pruneExpired(catchUp.items, clockMs()),
                    hideNoise = core.settings.hideCatchUpNoise
                )
                val catchUpSummary = CatchUpClassifier.summarizeUnread(activeCatchUp)

                LauncherUiState(
                    allApps = core.apps,
                    appsByKey = appsByKey,
                    glowColorsByKey = core.colors,
                    iconEpoch = core.iconEpoch,
                    glowColorsByPackage = colorsByPkg,
                    layout = core.layout,
                    pinnedKeys = LayoutStateReducer.pinnedKeys(core.layout),
                    settings = core.settings,
                    weather = live.weather,
                    unreadCountsByPackage = live.unread,
                    nowPlaying = live.nowPlaying,
                    catchUpItems = activeCatchUp,
                    catchUpSummary = catchUpSummary,
                    catchUpCategory = catchUp.category,
                    news = catchUp.news,
                    suggestedApps = suggested,
                    searchQuery = chrome.query,
                    filteredAlphaApps = filteredAlpha,
                    indexLetters = indexLetters,
                    drawerFocusedAppKey = validFocusKey,
                    allAppsBorderColorArgb = borderColor,
                    showAllApps = chrome.showAllApps,
                    showSettings = chrome.showSettings,
                    showWeatherSheet = chrome.showWeather,
                    swapSourceSlot = inter.swapSource,
                    flareAppKey = inter.flareAppKey,
                    flareEdgeColorArgb = inter.flareEdgeColor,
                    citySearchResults = inter.cityState.results,
                    isSearchingCity = inter.cityState.isSearching,
                    citySearchError = inter.cityState.error,
                    citySearchPerformed = inter.cityState.performed,
                    userMessage = inter.userMessage,
                    permissions = live.permissions
                )
            }.collect { state ->
                _uiState.value = state
            }
        }
    }

    private fun observeInitialSeedAndPruning() {
        viewModelScope.launch {
            appsSource.appsFlow.collect { apps ->
                if (apps.isEmpty()) return@collect
                if (!prefsStore.hasCompletedInitialSeed()) {
                    val seeded = appsSource.computeDefaultSeedLayout(apps)
                    prefsStore.saveLayout(seeded)
                    prefsStore.markInitialSeedComplete()
                } else {
                    val installedKeys = apps.map { it.key }.toSet()
                    prefsStore.updateLayout { current -> withoutMissingApps(current, installedKeys) }
                }
            }
        }
    }

    private fun withoutMissingApps(layout: LauncherLayoutState, installedKeys: Set<String>): LauncherLayoutState {
        // Protect packages currently undergoing Play Store replacement or still installed
        val keepKeys = buildSet {
            addAll(installedKeys)
            LayoutStateReducer.pinnedKeys(layout).forEach { key ->
                val pkg = key.substringBefore('/')
                if (appsSource.isPackageReplacing(pkg) || appsSource.isPackageInstalled(pkg)) {
                    add(key)
                }
            }
        }
        return LayoutStateReducer.pruneUninstalled(layout, keepKeys)
    }

    // ---------- setup and backup ----------

    fun replaySetup() {
        closeSettings()
        _showSetup.value = true
    }

    fun finishSetup() {
        _showSetup.value = false
        viewModelScope.launch { prefsStore.markSetupDone() }
    }

    fun say(message: String) {
        userMessageFlow.value = message
    }

    suspend fun exportBackup(): String =
        BackupCodec.encode(prefsStore.settingsFlow.first(), prefsStore.layoutFlow.first(), clockMs())

    /** Reads a picked file; [confirmRestore] is what applies it. */
    fun offerBackup(raw: String?) {
        val backup = raw?.let(BackupCodec::decode)
        if (backup == null) say("That isn't a Glow backup") else _pendingBackup.value = backup
    }

    fun cancelRestore() {
        _pendingBackup.value = null
    }

    fun confirmRestore() {
        val backup = _pendingBackup.value ?: return
        _pendingBackup.value = null
        viewModelScope.launch {
            val before = prefsStore.settingsFlow.first()
            val oldWidgets = prefsStore.layoutFlow.first().widgets.map { it.appWidgetId }
            val widgets = backup.layout.widgets.mapNotNull(reviveWidget)
            val installed = appsSource.appsFlow.value.map { it.key }.toSet()
            val layout = backup.layout.copy(widgets = widgets)
            prefsStore.replaceSetup(
                backup.settings,
                // Before the app list has loaded there's nothing to check against; it's checked when it does.
                if (installed.isEmpty()) layout else withoutMissingApps(layout, installed)
            )
            (oldWidgets - widgets.map { it.appWidgetId }.toSet()).takeIf { it.isNotEmpty() }?.let(onWidgetsTrimmed)
            _restoredCount.value++
            val lost = backup.layout.widgets.size - widgets.size
            say(
                when (lost) {
                    0 -> "Backup restored"
                    1 -> "Backup restored. 1 widget needs adding again."
                    else -> "Backup restored. $lost widgets need adding again."
                }
            )
            if (backup.settings.categoryOverrides != before.categoryOverrides) onSyncCategoryOverrides(backup.settings.categoryOverrides)
            launch { newsSource.refreshIfStale(NewsFeeds.effective(backup.settings), force = true) }
            launch { weatherSource.refreshIfStale(backup.settings, force = true) }
        }
    }

    /** Gives one app its own icon: a picture from a pack, [IconRef.OWN], or null to follow the pack again. */
    fun setAppIcon(appKey: String, icon: String?) = updateSettings {
        it.copy(iconOverrides = if (icon == null) it.iconOverrides - appKey else it.iconOverrides + (appKey to icon))
    }

    fun getIconBitmap(appKey: String): ImageBitmap? = appsSource.getIconBitmap(appKey)

    fun launchApp(appKey: String) {
        val launched = appsSource.launchApp(appKey)
        if (launched) onAppOpened(appKey)
    }

    /** An app was opened from Glow, directly or by one of its shortcuts. */
    fun onAppOpened(appKey: String) {
        val now = clockMs()
        lastLaunchedAppKey = appKey
        lastLaunchedAtMs = now
        screenTurnedOffSinceLaunch = false
        showAllAppsFlow.value = false
        searchQueryFlow.value = ""

        viewModelScope.launch {
            prefsStore.recordLaunch(appKey, now)
        }
    }

    fun onScreenOff() {
        screenTurnedOffSinceLaunch = true
        screenOffAtMs = clockMs()
        clearFlare()
    }

    fun onResume(currentPage: Int, permissions: PermissionStatus? = null) {
        if (permissions != null) {
            permissionStatusFlow.value = permissions
        }

        viewModelScope.launch {
            val currentState = _uiState.value
            val (usageEnriched, fgEvent) = withContext(ioDispatcher) {
                usageStatsProvider(currentState.allApps) to lastForegroundEventProvider()
            }
            if (usageEnriched.isNotEmpty()) {
                usageRecordsFlow.value = usageEnriched
            }

            // Pick freshest unconsumed source: Glow launch vs UsageStats foreground event
            val freshUsageEvent = fgEvent?.takeIf { event ->
                event.eventTimeMs > lastConsumedUsageEventMs && event.eventTimeMs > screenOffAtMs
            }

            val (effectiveKey, effectiveTimeMs, suppressedByScreenOff) = when {
                freshUsageEvent != null && freshUsageEvent.eventTimeMs >= lastLaunchedAtMs -> {
                    val key = currentState.allApps.firstOrNull { it.packageName == freshUsageEvent.packageName }?.key
                        ?: "${freshUsageEvent.packageName}/main"
                    lastConsumedUsageEventMs = freshUsageEvent.eventTimeMs
                    Triple(key, freshUsageEvent.eventTimeMs, false)
                }

                lastLaunchedAppKey != null -> {
                    Triple(lastLaunchedAppKey, lastLaunchedAtMs, screenTurnedOffSinceLaunch)
                }

                else -> Triple(null, 0L, false)
            }

            // Consume launch marker & screen-off suppression once evaluated
            lastLaunchedAppKey = null
            screenTurnedOffSinceLaunch = false

            val currentPageKeys = buildSet {
                currentState.layout.gridSlots.filter { it.page == currentPage }.forEach { add(it.appKey) }
                currentState.layout.dockSlots.forEach { add(it.appKey) }
            }

            val outcome = ReturnHomeFlarePolicy.evaluateOnResume(
                lastLaunchedAppKey = effectiveKey,
                lastLaunchedAtMs = effectiveTimeMs,
                nowMs = clockMs(),
                screenTurnedOffSinceLaunch = suppressedByScreenOff,
                currentPageAppKeys = currentPageKeys
            )

            when (outcome) {
                ReturnHomeFlarePolicy.FlareOutcome.None -> Unit
                is ReturnHomeFlarePolicy.FlareOutcome.EdgeTintOnly -> {
                    val color = currentState.glowColorsByPackage[outcome.packageName]
                        ?: BrandGlowColors.selectGlowColor(outcome.packageName, emptyList())
                    triggerFlare(appKey = null, edgeColorArgb = color)
                }

                is ReturnHomeFlarePolicy.FlareOutcome.IconAndEdge -> {
                    val color = currentState.glowColorsByKey[outcome.appKey]
                        ?: currentState.glowColorsByPackage[outcome.packageName]
                        ?: BrandGlowColors.DEFAULT_GLOW_ARGB
                    triggerFlare(appKey = outcome.appKey, edgeColorArgb = color)
                }
            }

            weatherSource.refreshIfStale(currentState.settings, force = false)
            if (currentState.settings.catchUpEnabled) {
                newsSource.refreshIfStale(NewsFeeds.effective(currentState.settings), force = false)
            }
        }
    }

    private fun triggerFlare(appKey: String?, edgeColorArgb: Int) {
        flareClearJob?.cancel()
        flareAppKeyFlow.value = appKey
        flareEdgeColorFlow.value = edgeColorArgb
        flareClearJob = viewModelScope.launch {
            delay(flareDurationMs)
            clearFlare()
        }
    }

    private fun clearFlare() {
        flareClearJob?.cancel()
        flareAppKeyFlow.value = null
        flareEdgeColorFlow.value = null
    }

    fun consumeUserMessage() {
        userMessageFlow.value = null
    }

    fun openAllApps() {
        showSettingsFlow.value = false
        showWeatherSheetFlow.value = false
        swapSourceFlow.value = null
        showAllAppsFlow.value = true
    }

    fun closeAllApps() {
        showAllAppsFlow.value = false
        searchQueryFlow.value = ""
        drawerFocusedKeyFlow.value = null
    }

    fun openSettings() {
        showAllAppsFlow.value = false
        showWeatherSheetFlow.value = false
        swapSourceFlow.value = null
        showSettingsFlow.value = true
    }

    fun closeSettings() {
        showSettingsFlow.value = false
        citySearchStateFlow.value = CitySearchUiState()
    }

    fun openWeatherSheet() {
        showWeatherSheetFlow.value = true
        refreshWeather(force = false)
    }

    fun closeWeatherSheet() {
        showWeatherSheetFlow.value = false
    }

    fun closeAllOverlays() {
        closeAllApps()
        closeSettings()
        closeWeatherSheet()
        swapSourceFlow.value = null
    }

    fun updateSearchQuery(query: String) {
        searchQueryFlow.value = query
    }

    fun focusDrawerApp(appKey: String) {
        drawerFocusedKeyFlow.value = appKey
    }

    fun togglePinHome(appKey: String, page: Int = 0) {
        viewModelScope.launch {
            var fullPageWarning = false
            prefsStore.updateLayout { current ->
                val isInGrid = current.gridSlots.any { it.appKey == appKey }
                val containingFolder = current.folders.firstOrNull { appKey in it.appKeys }
                when {
                    isInGrid -> LayoutStateReducer.unpinFromHome(current, appKey)
                    containingFolder != null -> LayoutStateReducer.removeAppFromFolder(current, containingFolder.id, appKey, moveToGrid = false)
                    else -> {
                        val next = LayoutStateReducer.pinToHome(current, appKey, page = page)
                        if (next == current) fullPageWarning = true
                        next
                    }
                }
            }
            if (fullPageWarning) {
                userMessageFlow.value = "Home grid is full — unpin an app or move to Page 2"
            }
        }
    }

    fun togglePinDock(appKey: String) {
        viewModelScope.launch {
            val maxDock = _uiState.value.settings.dockSlotCount
            var replacedSlot = false
            prefsStore.updateLayout { current ->
                val isPinned = current.dockSlots.any { it.appKey == appKey }
                if (isPinned) {
                    LayoutStateReducer.unpinFromDock(current, appKey)
                } else {
                    if (current.dockSlots.size >= maxDock) replacedSlot = true
                    LayoutStateReducer.pinToDock(current, appKey, maxDockSlots = maxDock)
                }
            }
            if (replacedSlot) {
                userMessageFlow.value = "Replaced last dock slot"
            }
        }
    }

    fun startSwapMode(source: GridSlot) {
        swapSourceFlow.value = source
    }

    fun cancelSwapMode() {
        swapSourceFlow.value = null
    }

    fun selectSwapTarget(page: Int, col: Int, row: Int) {
        val source = swapSourceFlow.value ?: return
        swapSourceFlow.value = null
        viewModelScope.launch {
            prefsStore.updateLayout { current ->
                LayoutStateReducer.swapGridSlots(current, source, page, col, row)
            }
        }
    }

    fun applyDragDrop(
        source: com.glowlauncher.domain.DragSource,
        target: com.glowlauncher.domain.DropTarget
    ) {
        viewModelScope.launch {
            prefsStore.updateLayout { current ->
                LayoutStateReducer.applyDragDrop(current, source, target)
            }
        }
    }

    fun setFolderGlow(folderId: String, argb: Int?) {
        viewModelScope.launch {
            prefsStore.updateLayout { current -> LayoutStateReducer.setFolderGlow(current, folderId, argb) }
        }
    }

    fun setFolderShape(folderId: String, shape: String) {
        viewModelScope.launch {
            prefsStore.updateLayout { current -> LayoutStateReducer.setFolderShape(current, folderId, shape) }
        }
    }

    fun renameFolder(folderId: String, newName: String) {
        viewModelScope.launch {
            prefsStore.updateLayout { current ->
                LayoutStateReducer.renameFolder(current, folderId, newName)
            }
        }
    }

    fun removeAppFromFolder(folderId: String, appKey: String, moveToGrid: Boolean = false) {
        viewModelScope.launch {
            var fullWarning = false
            val settings = _uiState.value.settings
            prefsStore.updateLayout { current ->
                val folder = current.folders.firstOrNull { it.id == folderId }
                val pageRows = if (folder != null) effectiveRowsForPage(folder.page, settings, current) else 4
                val next = LayoutStateReducer.removeAppFromFolder(current, folderId, appKey, moveToGrid, pageMaxRows = pageRows)
                if (moveToGrid && next == current) fullWarning = true
                next
            }
            if (fullWarning) {
                userMessageFlow.value = "Home grid is full — free a slot first"
            }
        }
    }

    fun addWidget(widget: com.glowlauncher.model.WidgetSlot) {
        viewModelScope.launch {
            val settings = _uiState.value.settings
            prefsStore.updateLayout { current ->
                val added = LayoutStateReducer.addWidget(current, widget)
                val maxRows = effectiveRowsForPage(widget.page, settings, added)
                LayoutStateReducer.reflowPageToMaxRows(added, page = widget.page, maxRows = maxRows, cols = 4)
            }
        }
    }

    fun resizeWidget(appWidgetId: Int, spanX: Int, spanY: Int) {
        viewModelScope.launch {
            prefsStore.updateLayout { current ->
                LayoutStateReducer.resizeWidget(current, appWidgetId, spanX, spanY)
            }
        }
    }

    fun removeWidget(appWidgetId: Int) {
        viewModelScope.launch {
            prefsStore.updateLayout { current ->
                LayoutStateReducer.removeWidget(current, appWidgetId)
            }
        }
    }

    fun moveAppToPage(appKey: String, targetPage: Int) {
        viewModelScope.launch {
            val currentState = _uiState.value
            val rows = effectiveRowsForPage(targetPage, currentState.settings, currentState.layout)
            var full = false
            prefsStore.updateLayout { current ->
                val next = LayoutStateReducer.moveToPage(current, appKey, targetPage, cols = 4, rows = rows)
                if (next == current) full = true
                next
            }
            if (full) {
                userMessageFlow.value = "Page ${targetPage + 1} is full"
            }
        }
    }

    private fun effectiveRowsForPage(
        page: Int,
        settings: GlowSettings,
        layout: LauncherLayoutState
    ): Int {
        if (page == 0) return 4
        val showWeather = page == 1 && settings.showPage2WeatherCard
        val hasWidgets = layout.widgets.any { it.page == page }
        return when {
            showWeather && hasWidgets -> 2
            showWeather || hasWidgets -> 3
            else -> 4
        }
    }

    fun openAppInfo(packageName: String) = appsSource.openAppInfo(packageName)

    fun requestUninstall(packageName: String) = appsSource.requestUninstall(packageName)

    fun updateSettings(transform: (GlowSettings) -> GlowSettings) {
        viewModelScope.launch {
            var previous = GlowSettings()
            val updated = prefsStore.updateSettings { current ->
                previous = current
                transform(current)
            }

            if (NewsFeeds.effective(updated) != NewsFeeds.effective(previous)) {
                launch { newsSource.refreshIfStale(NewsFeeds.effective(updated), force = true) }
            }

            val needDockResize = updated.dockSlotCount < previous.dockSlotCount
            val needPageTrim = updated.rightPageCount < previous.rightPageCount
            val needPage1Reflow = updated.showPage2WeatherCard && !previous.showPage2WeatherCard

            if (needDockResize || needPageTrim || needPage1Reflow) {
                var trimmedWidgetIds: List<Int> = emptyList()
                prefsStore.updateLayout { layout ->
                    var next = layout
                    if (needDockResize) next = LayoutStateReducer.resizeDock(next, updated.dockSlotCount)
                    if (needPageTrim) {
                        val beforeIds = next.widgets.map { it.appWidgetId }.toSet()
                        next = LayoutStateReducer.trimRightPages(next, updated.rightPageCount)
                        val afterIds = next.widgets.map { it.appWidgetId }.toSet()
                        trimmedWidgetIds = (beforeIds - afterIds).toList()
                    }
                    if (needPage1Reflow) {
                        val maxRows = effectiveRowsForPage(page = 1, settings = updated, layout = next)
                        next = LayoutStateReducer.reflowPageToMaxRows(next, page = 1, maxRows = maxRows, cols = 4)
                    }
                    next
                }
                if (trimmedWidgetIds.isNotEmpty()) {
                    onWidgetsTrimmed(trimmedWidgetIds)
                }
            }

            if (updated.categoryOverrides != previous.categoryOverrides) {
                onSyncCategoryOverrides(updated.categoryOverrides)
            }

            if (updated.useAutoLocation != previous.useAutoLocation ||
                updated.manualLat != previous.manualLat ||
                updated.manualLon != previous.manualLon
            ) {
                weatherSource.refreshIfStale(updated, force = true)
            }
        }
    }

    fun searchCity(query: String) {
        viewModelScope.launch {
            citySearchStateFlow.value = CitySearchUiState(isSearching = true, performed = true)
            val result = weatherSource.searchCity(query)
            citySearchStateFlow.value = result.fold(
                onSuccess = { matches ->
                    CitySearchUiState(results = matches, isSearching = false, error = null, performed = true)
                },
                onFailure = { err ->
                    CitySearchUiState(
                        results = emptyList(),
                        isSearching = false,
                        error = err.message ?: "Unable to search cities right now",
                        performed = true
                    )
                }
            )
        }
    }

    fun selectCity(city: CityMatch) {
        citySearchStateFlow.value = CitySearchUiState()
        updateSettings {
            it.copy(
                useAutoLocation = false,
                manualCity = city.name,
                manualLat = city.latitude,
                manualLon = city.longitude
            )
        }
    }

    fun refreshWeather(force: Boolean = true) {
        viewModelScope.launch {
            weatherSource.refreshIfStale(_uiState.value.settings, force = force)
        }
    }

    fun selectCatchUpCategory(category: CatchUpCategory) {
        catchUpCategoryFlow.value = category
        if (category == CatchUpCategory.NEWS || category == CatchUpCategory.ALL) {
            refreshNews(force = false)
        }
    }

    fun markCatchUpItemDone(itemId: String) {
        onMarkCatchUpItem(itemId)
    }

    fun markAllCatchUpDone(category: CatchUpCategory = CatchUpCategory.ALL) {
        onMarkAllCatchUp(category)
    }

    fun refreshNews(force: Boolean = true) {
        viewModelScope.launch {
            newsSource.refreshIfStale(NewsFeeds.effective(_uiState.value.settings), force = force)
        }
    }

    fun toggleRssFeed(feedId: String) {
        viewModelScope.launch {
            val updated = prefsStore.updateSettings { settings ->
                val nextFeeds = settings.rssFeeds.map { feed ->
                    if (feed.id == feedId) feed.copy(enabled = !feed.enabled) else feed
                }
                settings.copy(rssFeeds = nextFeeds)
            }
            newsSource.refreshIfStale(NewsFeeds.effective(updated), force = true)
        }
    }

    fun addCustomRssFeed(name: String, url: String) {
        val trimmedUrl = url.trim()
        if (!RssNewsClient.isValidFeedUrl(trimmedUrl)) {
            userMessageFlow.value = "Feed URL must be a valid https:// address"
            return
        }
        val cleanName = name.trim().ifEmpty {
            trimmedUrl.substringAfter("://").substringBefore('/').removePrefix("www.")
        }
        val newFeed = RssFeedSource(
            id = "custom_${trimmedUrl.hashCode()}",
            name = cleanName,
            url = trimmedUrl,
            enabled = true
        )
        viewModelScope.launch {
            val updated = prefsStore.updateSettings { settings ->
                if (settings.rssFeeds.any { it.url.equals(trimmedUrl, ignoreCase = true) }) {
                    settings
                } else {
                    settings.copy(rssFeeds = settings.rssFeeds + newFeed)
                }
            }
            newsSource.refreshIfStale(NewsFeeds.effective(updated), force = true)
        }
    }

    fun removeRssFeed(feedId: String) {
        updateSettings { settings ->
            settings.copy(rssFeeds = settings.rssFeeds.filterNot { it.id == feedId })
        }
    }

    fun launchPackage(packageName: String): Boolean {
        val entry = _uiState.value.allApps.firstOrNull { it.packageName == packageName } ?: return false
        launchApp(entry.key)
        return true
    }

    private fun mergeLaunchRecords(
        local: Map<String, LaunchRecord>,
        usage: Map<String, LaunchRecord>
    ): Map<String, LaunchRecord> {
        if (usage.isEmpty()) return local
        val merged = local.toMutableMap()
        for ((key, rec) in usage) {
            val existing = merged[key]
            merged[key] = if (existing == null) {
                rec
            } else {
                LaunchRecord(
                    lastLaunchedMs = maxOf(existing.lastLaunchedMs, rec.lastLaunchedMs),
                    launchCount = existing.launchCount + rec.launchCount,
                    // Usage history covers the same opens as local records, so prefer it.
                    hourCounts = if (rec.hourCounts.size == 24) rec.hourCounts else existing.hourCounts
                )
            }
        }
        return merged
    }

    private data class CitySearchUiState(
        val results: List<CityMatch> = emptyList(),
        val isSearching: Boolean = false,
        val error: String? = null,
        val performed: Boolean = false
    )

    private data class CoreSnapshot(
        val apps: List<AppEntry>,
        val colors: Map<String, Int>,
        val iconEpoch: Int,
        val layout: LauncherLayoutState,
        val settings: GlowSettings,
        val localRecords: Map<String, LaunchRecord>
    )

    private data class LiveSnapshot(
        val weather: com.glowlauncher.model.WeatherUiState,
        val unread: Map<String, Int>,
        val nowPlaying: NowPlayingState?,
        val usageRecords: Map<String, LaunchRecord>,
        val permissions: PermissionStatus
    )

    private data class CatchUpSnapshot(
        val items: List<CatchUpItem>,
        val category: CatchUpCategory,
        val news: NewsUiState
    )

    private data class ChromeSnapshot(
        val query: String,
        val focusedKey: String?,
        val showAllApps: Boolean,
        val showSettings: Boolean,
        val showWeather: Boolean
    )

    private data class InteractionSnapshot(
        val swapSource: GridSlot?,
        val flareAppKey: String?,
        val flareEdgeColor: Int?,
        val cityState: CitySearchUiState,
        val userMessage: String?
    )

    class Factory(
        private val createViewModel: () -> LauncherViewModel
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = createViewModel() as T
    }
}
