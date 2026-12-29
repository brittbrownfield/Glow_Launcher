package com.glowlauncher

import android.graphics.drawable.Drawable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.glowlauncher.data.apps.InstalledAppsSource
import com.glowlauncher.data.prefs.GlowPreferencesStore
import com.glowlauncher.data.weather.CityMatch
import com.glowlauncher.data.weather.WeatherSource
import com.glowlauncher.domain.AppDrawerFilter
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.domain.LayoutStateReducer
import com.glowlauncher.domain.ReturnHomeFlarePolicy
import com.glowlauncher.domain.SuggestedAppsRanker
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.GridSlot
import com.glowlauncher.model.LaunchRecord
import com.glowlauncher.model.LauncherLayoutState
import com.glowlauncher.model.NowPlayingState
import com.glowlauncher.ui.home.LauncherUiState
import com.glowlauncher.ui.home.PermissionStatus
import com.glowlauncher.ui.theme.GlowTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LauncherViewModel(
    private val appsSource: InstalledAppsSource,
    private val prefsStore: GlowPreferencesStore,
    private val weatherSource: WeatherSource,
    private val unreadCountsFlow: StateFlow<Map<String, Int>>,
    private val nowPlayingFlow: StateFlow<NowPlayingState?>,
    private val usageStatsProvider: (List<AppEntry>) -> Map<String, LaunchRecord> = { emptyMap() },
    private val lastForegroundPackageProvider: () -> String? = { null },
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val flareDurationMs: Long = GlowTokens.RETURN_FLARE_DURATION_MS
) : ViewModel() {

    private val searchQueryFlow = MutableStateFlow("")
    private val drawerFocusedKeyFlow = MutableStateFlow<String?>(null)
    private val showAllAppsFlow = MutableStateFlow(false)
    private val showSettingsFlow = MutableStateFlow(false)
    private val showWeatherSheetFlow = MutableStateFlow(false)
    private val swapSourceFlow = MutableStateFlow<GridSlot?>(null)
    private val flareAppKeyFlow = MutableStateFlow<String?>(null)
    private val flareEdgeColorFlow = MutableStateFlow<Int?>(null)
    private val cityResultsFlow = MutableStateFlow<List<CityMatch>>(emptyList())
    private val permissionStatusFlow = MutableStateFlow(PermissionStatus())
    private val usageRecordsFlow = MutableStateFlow<Map<String, LaunchRecord>>(emptyMap())

    private val _uiState = MutableStateFlow(LauncherUiState())
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()

    private var lastLaunchedAppKey: String? = null
    private var lastLaunchedAtMs: Long = 0L
    private var screenTurnedOffSinceLaunch: Boolean = false
    private var flareClearJob: Job? = null

    init {
        observeState()
        observeInitialSeedAndPruning()
    }

    private fun observeState() {
        val coreFlow = combine(
            appsSource.appsFlow,
            appsSource.glowColorsFlow,
            prefsStore.layoutFlow,
            prefsStore.settingsFlow,
            prefsStore.launchRecordsFlow
        ) { apps, colors, layout, settings, localRecords ->
            CoreSnapshot(apps, colors, layout, settings, localRecords)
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
            cityResultsFlow
        ) { swap, flareKey, flareEdge, cities ->
            InteractionSnapshot(swap, flareKey, flareEdge, cities)
        }

        viewModelScope.launch {
            combine(coreFlow, liveFlow, chromeFlow, interactionFlow) { core, live, chrome, inter ->
                val appsByKey = core.apps.associateBy { it.key }
                val colorsByPkg = core.apps.associate { app ->
                    app.packageName to (core.colors[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB)
                }
                val mergedRecords = mergeLaunchRecords(core.localRecords, live.usageRecords)
                val suggested = SuggestedAppsRanker.rankSuggestedApps(
                    apps = core.apps,
                    launchRecords = mergedRecords,
                    nowMs = clockMs(),
                    limit = 8
                )
                val filteredAlpha = AppDrawerFilter.filterAlphabetical(core.apps, chrome.query)
                val indexLetters = AppDrawerFilter.extractIndexLetters(core.apps)
                val borderColor = AppDrawerFilter.resolveBorderColor(
                    query = chrome.query,
                    filteredApps = filteredAlpha,
                    focusedAppKey = chrome.focusedKey,
                    suggestedApps = suggested,
                    colorLookup = { key -> core.colors[key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB }
                )

                LauncherUiState(
                    allApps = core.apps,
                    appsByKey = appsByKey,
                    glowColorsByKey = core.colors,
                    glowColorsByPackage = colorsByPkg,
                    layout = core.layout,
                    pinnedKeys = LayoutStateReducer.pinnedKeys(core.layout),
                    settings = core.settings,
                    weather = live.weather,
                    unreadCountsByPackage = live.unread,
                    nowPlaying = live.nowPlaying,
                    suggestedApps = suggested,
                    searchQuery = chrome.query,
                    filteredAlphaApps = filteredAlpha,
                    indexLetters = indexLetters,
                    drawerFocusedAppKey = chrome.focusedKey,
                    allAppsBorderColorArgb = borderColor,
                    showAllApps = chrome.showAllApps,
                    showSettings = chrome.showSettings,
                    showWeatherSheet = chrome.showWeather,
                    swapSourceSlot = inter.swapSource,
                    flareAppKey = inter.flareAppKey,
                    flareEdgeColorArgb = inter.flareEdgeColor,
                    citySearchResults = inter.cityResults,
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
                    val currentLayout = _uiState.value.layout
                    val pruned = LayoutStateReducer.pruneUninstalled(currentLayout, installedKeys)
                    if (pruned != currentLayout) {
                        prefsStore.saveLayout(pruned)
                    }
                }
            }
        }
    }

    fun getIconDrawable(appKey: String): Drawable? = appsSource.getIconDrawable(appKey)

    fun launchApp(appKey: String) {
        val launched = appsSource.launchApp(appKey)
        if (!launched) return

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
        clearFlare()
    }

    fun onResume(currentPage: Int, permissions: PermissionStatus? = null) {
        if (permissions != null) {
            permissionStatusFlow.value = permissions
        }

        val currentState = _uiState.value
        val usageEnriched = usageStatsProvider(currentState.allApps)
        if (usageEnriched.isNotEmpty()) {
            usageRecordsFlow.value = usageEnriched
        }

        // If Usage Access is granted, detect the most recent foreground app even after task switching
        val foregroundPkg = lastForegroundPackageProvider()
        val effectiveLastKey = if (foregroundPkg != null) {
            currentState.allApps.firstOrNull { it.packageName == foregroundPkg }?.key
                ?: lastLaunchedAppKey
        } else {
            lastLaunchedAppKey
        }
        val effectiveLaunchTime = if (foregroundPkg != null && effectiveLastKey != lastLaunchedAppKey) {
            clockMs()
        } else {
            lastLaunchedAtMs
        }

        val currentPageKeys = buildSet {
            currentState.layout.gridSlots.filter { it.page == currentPage }.forEach { add(it.appKey) }
            currentState.layout.dockSlots.forEach { add(it.appKey) }
        }

        val outcome = ReturnHomeFlarePolicy.evaluateOnResume(
            lastLaunchedAppKey = effectiveLastKey,
            lastLaunchedAtMs = effectiveLaunchTime,
            nowMs = clockMs(),
            screenTurnedOffSinceLaunch = screenTurnedOffSinceLaunch,
            currentPageAppKeys = currentPageKeys
        )

        // Consume launch marker so subsequent resumes don't re-flare the same launch
        lastLaunchedAppKey = null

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

        viewModelScope.launch {
            weatherSource.refreshIfStale(currentState.settings, force = false)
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
        cityResultsFlow.value = emptyList()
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
            val current = _uiState.value.layout
            val isPinned = current.gridSlots.any { it.appKey == appKey }
            val updated = if (isPinned) {
                LayoutStateReducer.unpinFromHome(current, appKey)
            } else {
                LayoutStateReducer.pinToHome(current, appKey, page = page)
            }
            prefsStore.saveLayout(updated)
        }
    }

    fun togglePinDock(appKey: String) {
        viewModelScope.launch {
            val current = _uiState.value.layout
            val maxDock = _uiState.value.settings.dockSlotCount
            val isPinned = current.dockSlots.any { it.appKey == appKey }
            val updated = if (isPinned) {
                LayoutStateReducer.unpinFromDock(current, appKey)
            } else {
                LayoutStateReducer.pinToDock(current, appKey, maxDockSlots = maxDock)
            }
            prefsStore.saveLayout(updated)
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
            val updated = LayoutStateReducer.swapGridSlots(_uiState.value.layout, source, page, col, row)
            prefsStore.saveLayout(updated)
        }
    }

    fun moveAppToPage(appKey: String, targetPage: Int) {
        viewModelScope.launch {
            val rows = if (targetPage == 1 && _uiState.value.settings.showPage2WeatherCard) 2 else 4
            val updated = LayoutStateReducer.moveToPage(_uiState.value.layout, appKey, targetPage, cols = 4, rows = rows)
            prefsStore.saveLayout(updated)
        }
    }

    fun openAppInfo(packageName: String) = appsSource.openAppInfo(packageName)

    fun requestUninstall(packageName: String) = appsSource.requestUninstall(packageName)

    fun updateSettings(transform: (GlowSettings) -> GlowSettings) {
        viewModelScope.launch {
            val oldSettings = _uiState.value.settings
            val newSettings = transform(oldSettings)
            prefsStore.updateSettings { newSettings }

            var layout = _uiState.value.layout
            var layoutChanged = false
            if (newSettings.dockSlotCount < oldSettings.dockSlotCount) {
                layout = LayoutStateReducer.resizeDock(layout, newSettings.dockSlotCount)
                layoutChanged = true
            }
            if (newSettings.rightPageCount < oldSettings.rightPageCount) {
                layout = LayoutStateReducer.trimRightPages(layout, newSettings.rightPageCount)
                layoutChanged = true
            }
            if (layoutChanged) {
                prefsStore.saveLayout(layout)
            }
            if (newSettings.useAutoLocation != oldSettings.useAutoLocation ||
                newSettings.manualLat != oldSettings.manualLat
            ) {
                weatherSource.refreshIfStale(newSettings, force = true)
            }
        }
    }

    fun searchCity(query: String) {
        viewModelScope.launch {
            cityResultsFlow.value = weatherSource.searchCity(query)
        }
    }

    fun selectCity(city: CityMatch) {
        cityResultsFlow.value = emptyList()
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
                    launchCount = existing.launchCount + rec.launchCount
                )
            }
        }
        return merged
    }

    private data class CoreSnapshot(
        val apps: List<AppEntry>,
        val colors: Map<String, Int>,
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
        val cityResults: List<CityMatch>
    )

    class Factory(
        private val appsSource: InstalledAppsSource,
        private val prefsStore: GlowPreferencesStore,
        private val weatherSource: WeatherSource,
        private val unreadCountsFlow: StateFlow<Map<String, Int>>,
        private val nowPlayingFlow: StateFlow<NowPlayingState?>,
        private val usageStatsProvider: (List<AppEntry>) -> Map<String, LaunchRecord>,
        private val lastForegroundPackageProvider: () -> String?
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LauncherViewModel(
                appsSource = appsSource,
                prefsStore = prefsStore,
                weatherSource = weatherSource,
                unreadCountsFlow = unreadCountsFlow,
                nowPlayingFlow = nowPlayingFlow,
                usageStatsProvider = usageStatsProvider,
                lastForegroundPackageProvider = lastForegroundPackageProvider
            ) as T
        }
    }
}
