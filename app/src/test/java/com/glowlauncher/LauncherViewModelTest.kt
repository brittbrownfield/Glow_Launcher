package com.glowlauncher

import androidx.compose.ui.graphics.ImageBitmap
import com.glowlauncher.data.apps.ForegroundAppEvent
import com.glowlauncher.data.apps.InstalledAppsSource
import com.glowlauncher.data.prefs.GlowPreferencesStore
import com.glowlauncher.data.weather.CityMatch
import com.glowlauncher.data.weather.WeatherSource
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.DockSlot
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.GridSlot
import com.glowlauncher.model.LaunchRecord
import com.glowlauncher.model.LauncherLayoutState
import com.glowlauncher.model.NowPlayingState
import com.glowlauncher.model.WeatherSnapshot
import com.glowlauncher.model.WeatherUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LauncherViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakePrefsStore : GlowPreferencesStore {
        val settings = MutableStateFlow(GlowSettings())
        val layout = MutableStateFlow(LauncherLayoutState())
        val records = MutableStateFlow<Map<String, LaunchRecord>>(emptyMap())
        var cachedWeather: WeatherSnapshot? = null
        var seeded = false

        override val settingsFlow: Flow<GlowSettings> = settings
        override val layoutFlow: Flow<LauncherLayoutState> = layout
        override val launchRecordsFlow: Flow<Map<String, LaunchRecord>> = records

        override suspend fun updateSettings(transform: (GlowSettings) -> GlowSettings): GlowSettings {
            val next = transform(settings.value)
            settings.value = next
            return next
        }

        override suspend fun updateLayout(transform: (LauncherLayoutState) -> LauncherLayoutState): LauncherLayoutState {
            val next = transform(layout.value)
            layout.value = next
            return next
        }

        override suspend fun replaceSetup(settings: GlowSettings, layout: LauncherLayoutState) {
            this.settings.value = settings
            this.layout.value = layout
        }

        override suspend fun saveLayout(layout: LauncherLayoutState) {
            this.layout.value = layout
        }

        override suspend fun recordLaunch(appKey: String, nowMs: Long) {
            val cur = records.value.toMutableMap()
            val prev = cur[appKey]
            cur[appKey] = LaunchRecord(nowMs, (prev?.launchCount ?: 0) + 1)
            records.value = cur
        }

        override suspend fun hasCompletedInitialSeed(): Boolean = seeded
        override suspend fun markInitialSeedComplete() { seeded = true }
        override suspend fun loadCachedWeather(): WeatherSnapshot? = cachedWeather
        override suspend fun saveCachedWeather(snapshot: WeatherSnapshot) { cachedWeather = snapshot }
    }

    private class FakeAppsSource(initialApps: List<AppEntry>) : InstalledAppsSource {
        override val appsFlow = MutableStateFlow(initialApps)
        override val glowColorsFlow = MutableStateFlow(
            mapOf(
                "com.spotify.music/Main" to 0xFF1ED760.toInt(),
                "com.hulu.plus/Main" to 0xFF1CE783.toInt(),
                "com.microsoft.teams/Main" to 0xFF818CF8.toInt()
            )
        )
        override val iconEpochFlow = MutableStateFlow(0)
        val launched = mutableListOf<String>()
        var replacingPackages: Set<String> = emptySet()
        var unregistered = false

        override fun getIconBitmap(appKey: String): ImageBitmap? = null
        override fun launchApp(appKey: String): Boolean {
            launched += appKey
            return true
        }
        override fun openAppInfo(packageName: String) = Unit
        override fun requestUninstall(packageName: String) = Unit
        override fun isPackageReplacing(packageName: String): Boolean = packageName in replacingPackages
        override fun isPackageInstalled(packageName: String): Boolean =
            appsFlow.value.any { it.packageName == packageName }
        override fun unregister() { unregistered = true }
        override fun computeDefaultSeedLayout(apps: List<AppEntry>): LauncherLayoutState {
            return LauncherLayoutState(
                gridSlots = apps.take(2).mapIndexed { i, app -> GridSlot(0, i, 0, appKey = app.key) },
                dockSlots = apps.lastOrNull()?.let { listOf(DockSlot(0, it.key)) } ?: emptyList()
            )
        }
    }

    private class FakeWeatherSource : WeatherSource {
        override val weatherFlow: StateFlow<WeatherUiState> = MutableStateFlow(WeatherUiState())
        override suspend fun refreshIfStale(settings: GlowSettings, force: Boolean) = Unit
        override suspend fun searchCity(query: String): Result<List<CityMatch>> = Result.success(emptyList())
    }

    private val sampleApps = listOf(
        AppEntry("com.spotify.music", "Main", "Spotify"),
        AppEntry("com.hulu.plus", "Main", "Hulu"),
        AppEntry("com.microsoft.teams", "Main", "Teams")
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun launchAppTriggersReturnHomeFlareAndScreenOffSuppressesIt() = runTest(testDispatcher) {
        var nowMs = 1_000_000L
        val prefs = FakePrefsStore()
        val apps = FakeAppsSource(sampleApps)
        val vm = LauncherViewModel(
            appsSource = apps,
            prefsStore = prefs,
            weatherSource = FakeWeatherSource(),
            unreadCountsFlow = MutableStateFlow(emptyMap()),
            nowPlayingFlow = MutableStateFlow<NowPlayingState?>(null),
            clockMs = { nowMs },
            ioDispatcher = testDispatcher
        )
        runCurrent()

        vm.launchApp("com.spotify.music/Main")
        runCurrent()
        assertEquals(listOf("com.spotify.music/Main"), apps.launched)

        nowMs += 5_000L
        vm.onResume(currentPage = 0)
        runCurrent()
        assertEquals("com.spotify.music/Main", vm.uiState.value.flareAppKey)
        assertEquals(0xFF1ED760.toInt(), vm.uiState.value.flareEdgeColorArgb)

        advanceTimeBy(2_000L)
        runCurrent()
        assertNull(vm.uiState.value.flareAppKey)
        assertNull(vm.uiState.value.flareEdgeColorArgb)

        // Screen off suppresses pre-screen-off launch
        vm.launchApp("com.spotify.music/Main")
        runCurrent()
        vm.onScreenOff()
        nowMs += 5_000L
        vm.onResume(currentPage = 0)
        runCurrent()
        assertNull(vm.uiState.value.flareAppKey)
    }

    @Test
    fun usageStatsEventDoesNotReflareRepeatedlyAndRecoversAfterScreenOff() = runTest(testDispatcher) {
        var nowMs = 5_000_000L
        var lastEvent: ForegroundAppEvent? = ForegroundAppEvent("com.spotify.music", nowMs - 10_000L)
        val vm = LauncherViewModel(
            appsSource = FakeAppsSource(sampleApps),
            prefsStore = FakePrefsStore(),
            weatherSource = FakeWeatherSource(),
            unreadCountsFlow = MutableStateFlow(emptyMap()),
            nowPlayingFlow = MutableStateFlow(null),
            lastForegroundEventProvider = { lastEvent },
            clockMs = { nowMs },
            ioDispatcher = testDispatcher
        )
        runCurrent()

        // First resume flares Spotify
        vm.onResume(currentPage = 0)
        runCurrent()
        assertEquals("com.spotify.music/Main", vm.uiState.value.flareAppKey)

        advanceTimeBy(2_000L)
        runCurrent()
        assertNull(vm.uiState.value.flareAppKey)

        // Second resume with SAME old usage event must NOT re-flare
        nowMs += 10_000L
        vm.onResume(currentPage = 0)
        runCurrent()
        assertNull(vm.uiState.value.flareAppKey)

        // Screen turns off, then user opens Hulu AFTER screen-off -> new event MUST flare
        vm.onScreenOff()
        nowMs += 10_000L
        lastEvent = ForegroundAppEvent("com.hulu.plus", nowMs - 2_000L)
        vm.onResume(currentPage = 0)
        runCurrent()
        assertEquals("com.hulu.plus/Main", vm.uiState.value.flareAppKey)
    }

    @Test
    fun restoringABackupReplacesTheSetupAndReportsWhatIsMissing() = runTest(testDispatcher) {
        val prefs = FakePrefsStore()
        val dropped = mutableListOf<Int>()
        val vm = LauncherViewModel(
            appsSource = FakeAppsSource(sampleApps),
            prefsStore = prefs,
            weatherSource = FakeWeatherSource(),
            unreadCountsFlow = MutableStateFlow(emptyMap()),
            nowPlayingFlow = MutableStateFlow<NowPlayingState?>(null),
            onWidgetsTrimmed = { dropped += it },
            reviveWidget = { w -> w.copy(appWidgetId = 70).takeIf { w.providerPackage == "ok" } },
            ioDispatcher = testDispatcher
        )
        runCurrent()
        val widgets = listOf(
            com.glowlauncher.model.WidgetSlot(1, "ok", "W", 1), com.glowlauncher.model.WidgetSlot(2, "gone", "W", 1)
        )
        val saved = com.glowlauncher.domain.BackupCodec.encode(
            GlowSettings(manualCity = "Seattle"),
            LauncherLayoutState(
                gridSlots = listOf(GridSlot(0, 3, 3, appKey = "com.hulu.plus/Main"), GridSlot(0, 0, 0, appKey = "not.installed/Main")),
                widgets = widgets
            ),
            1L
        )
        prefs.layout.value = prefs.layout.value.copy(widgets = listOf(com.glowlauncher.model.WidgetSlot(9, "old", "W", 1)))

        vm.offerBackup("a photo")
        runCurrent()
        assertNull(vm.pendingBackup.value)
        assertEquals("That isn't a Glow backup", vm.uiState.value.userMessage)

        vm.offerBackup(saved)
        runCurrent()
        assertEquals("nothing changes before a yes", "", prefs.settings.value.manualCity)

        vm.confirmRestore()
        runCurrent()
        assertEquals("Seattle", prefs.settings.value.manualCity)
        assertEquals(listOf("com.hulu.plus/Main"), prefs.layout.value.gridSlots.map { it.appKey })
        assertEquals(listOf(70), prefs.layout.value.widgets.map { it.appWidgetId })
        assertEquals(listOf(9), dropped)
        assertEquals("Backup restored. 1 widget needs adding again.", vm.uiState.value.userMessage)
        assertNull(vm.pendingBackup.value)
        assertEquals("Seattle", com.glowlauncher.domain.BackupCodec.decode(vm.exportBackup())!!.settings.manualCity)
    }

    @Test
    fun searchQueryShiftsAllAppsBorderColorToTopMatch() = runTest(testDispatcher) {
        val vm = LauncherViewModel(
            appsSource = FakeAppsSource(sampleApps),
            prefsStore = FakePrefsStore(),
            weatherSource = FakeWeatherSource(),
            unreadCountsFlow = MutableStateFlow(emptyMap()),
            nowPlayingFlow = MutableStateFlow(null),
            ioDispatcher = testDispatcher
        )
        runCurrent()

        vm.updateSearchQuery("hulu")
        runCurrent()
        assertEquals(listOf("Hulu"), vm.uiState.value.filteredAlphaApps.map { it.label })
        assertEquals(0xFF1CE783.toInt(), vm.uiState.value.allAppsBorderColorArgb)

        vm.updateSearchQuery("teams")
        runCurrent()
        assertEquals(0xFF818CF8.toInt(), vm.uiState.value.allAppsBorderColorArgb)
    }

    @Test
    fun pinUnpinSwapReplacingProtectionAndUninstallPruneWorkCleanly() = runTest(testDispatcher) {
        val prefs = FakePrefsStore()
        val apps = FakeAppsSource(sampleApps)
        val vm = LauncherViewModel(
            appsSource = apps,
            prefsStore = prefs,
            weatherSource = FakeWeatherSource(),
            unreadCountsFlow = MutableStateFlow(emptyMap()),
            nowPlayingFlow = MutableStateFlow(null),
            ioDispatcher = testDispatcher
        )
        runCurrent()

        vm.togglePinHome("com.microsoft.teams/Main")
        runCurrent()
        assertTrue(vm.uiState.value.layout.gridSlots.any { it.appKey == "com.microsoft.teams/Main" })

        val spotifySlot = vm.uiState.value.layout.gridSlots.first { it.appKey == "com.spotify.music/Main" }
        vm.startSwapMode(spotifySlot)
        vm.selectSwapTarget(page = 0, col = 3, row = 3)
        runCurrent()
        assertTrue(vm.uiState.value.layout.gridSlots.any { it.appKey == "com.spotify.music/Main" && it.col == 3 && it.row == 3 })
        assertNull(vm.uiState.value.swapSourceSlot)

        // Rapid setting toggles preserve both updates atomically
        vm.updateSettings { it.copy(frostedGridTray = true) }
        vm.updateSettings { it.copy(showDockLabels = true) }
        runCurrent()
        assertTrue(vm.uiState.value.settings.frostedGridTray)
        assertTrue(vm.uiState.value.settings.showDockLabels)

        // Mid-update replacing package must NOT prune pin
        apps.replacingPackages = setOf("com.hulu.plus")
        apps.appsFlow.value = sampleApps.filterNot { it.packageName == "com.hulu.plus" }
        advanceUntilIdle()
        assertTrue(vm.uiState.value.layout.gridSlots.any { it.appKey == "com.hulu.plus/Main" })

        // Update completes (Hulu returns), then true uninstall prunes pin cleanly
        apps.replacingPackages = emptySet()
        apps.appsFlow.value = sampleApps
        advanceUntilIdle()
        apps.appsFlow.value = sampleApps.filterNot { it.packageName == "com.hulu.plus" }
        advanceUntilIdle()
        assertTrue(vm.uiState.value.layout.gridSlots.none { it.appKey == "com.hulu.plus/Main" })
    }

    @Test
    fun wave2CatchUpFoldersAndWidgetTrimmingWorkCleanly() = runTest(testDispatcher) {
        val prefs = FakePrefsStore()
        val apps = FakeAppsSource(sampleApps)
        val catchUpFlow = MutableStateFlow(
            listOf(
                com.glowlauncher.model.CatchUpItem(
                    id = "c1",
                    notificationKey = "nk1",
                    packageName = "com.microsoft.teams",
                    appLabel = "Teams",
                    title = "Standup",
                    body = "Starting in 5m",
                    timestampMs = 999_000L,
                    category = com.glowlauncher.model.CatchUpCategory.WORK
                )
            )
        )
        val trimmedWidgets = mutableListOf<Int>()
        val vm = LauncherViewModel(
            appsSource = apps,
            prefsStore = prefs,
            weatherSource = FakeWeatherSource(),
            unreadCountsFlow = MutableStateFlow(emptyMap()),
            nowPlayingFlow = MutableStateFlow(null),
            catchUpItemsFlow = catchUpFlow,
            onMarkCatchUpItem = { id ->
                catchUpFlow.value = catchUpFlow.value.map { if (it.id == id) it.copy(isCaughtUp = true) else it }
            },
            onWidgetsTrimmed = { trimmedWidgets += it },
            clockMs = { 1_000_000L },
            ioDispatcher = testDispatcher
        )
        runCurrent()

        // Catch Up summary counts live Work item and clears when marked caught up
        assertEquals(1, vm.uiState.value.catchUpSummary.workUnread)
        vm.markCatchUpItemDone("c1")
        runCurrent()
        assertEquals(0, vm.uiState.value.catchUpSummary.totalUnread)

        // Create folder from drop, rename it, and remove app (dissolving back to GridSlot)
        val slot0 = vm.uiState.value.layout.gridSlots[0]
        val slot1 = vm.uiState.value.layout.gridSlots[1]
        vm.applyDragDrop(
            com.glowlauncher.domain.DragSource.Grid(slot0),
            com.glowlauncher.domain.DropTarget.FolderMerge(slot1)
        )
        runCurrent()
        val folder = vm.uiState.value.layout.folders.single()
        vm.renameFolder(folder.id, "Media")
        runCurrent()
        assertEquals("Media", vm.uiState.value.layout.folders.single().name)

        vm.removeAppFromFolder(folder.id, slot0.appKey, moveToGrid = false)
        runCurrent()
        assertTrue(vm.uiState.value.layout.folders.isEmpty())

        // Adding widget to page 1 then shrinking rightPageCount to 0 notifies trimmed widget IDs
        vm.addWidget(
            com.glowlauncher.model.WidgetSlot(
                appWidgetId = 77,
                providerPackage = "com.google.android.calendar",
                providerClass = "CalendarWidget",
                page = 1
            )
        )
        runCurrent()
        assertEquals(1, vm.uiState.value.layout.widgets.size)

        vm.updateSettings { it.copy(rightPageCount = 0) }
        runCurrent()
        assertTrue(vm.uiState.value.layout.widgets.isEmpty())
        assertEquals(listOf(77), trimmedWidgets)
    }
}

