package com.glowlauncher

import android.graphics.drawable.Drawable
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
        var seeded = false

        override val settingsFlow: Flow<GlowSettings> = settings
        override val layoutFlow: Flow<LauncherLayoutState> = layout
        override val launchRecordsFlow: Flow<Map<String, LaunchRecord>> = records

        override suspend fun updateSettings(transform: (GlowSettings) -> GlowSettings) {
            settings.value = transform(settings.value)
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
        val launched = mutableListOf<String>()

        override fun getIconDrawable(appKey: String): Drawable? = null
        override fun launchApp(appKey: String): Boolean {
            launched += appKey
            return true
        }
        override fun openAppInfo(packageName: String) = Unit
        override fun requestUninstall(packageName: String) = Unit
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
        override suspend fun searchCity(query: String): List<CityMatch> = emptyList()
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
            clockMs = { nowMs }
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

        // Flare clears automatically after duration
        advanceTimeBy(2_000L)
        runCurrent()
        assertNull(vm.uiState.value.flareAppKey)
        assertNull(vm.uiState.value.flareEdgeColorArgb)

        // Launch again, turn screen off -> unlock must NOT flare
        vm.launchApp("com.spotify.music/Main")
        runCurrent()
        vm.onScreenOff()
        nowMs += 5_000L
        vm.onResume(currentPage = 0)
        runCurrent()
        assertNull(vm.uiState.value.flareAppKey)
    }

    @Test
    fun searchQueryShiftsAllAppsBorderColorToTopMatch() = runTest(testDispatcher) {
        val vm = LauncherViewModel(
            appsSource = FakeAppsSource(sampleApps),
            prefsStore = FakePrefsStore(),
            weatherSource = FakeWeatherSource(),
            unreadCountsFlow = MutableStateFlow(emptyMap()),
            nowPlayingFlow = MutableStateFlow(null)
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
    fun pinUnpinSwapAndUninstallPruneUpdateLayoutCleanly() = runTest(testDispatcher) {
        val prefs = FakePrefsStore()
        val apps = FakeAppsSource(sampleApps)
        val vm = LauncherViewModel(
            appsSource = apps,
            prefsStore = prefs,
            weatherSource = FakeWeatherSource(),
            unreadCountsFlow = MutableStateFlow(emptyMap()),
            nowPlayingFlow = MutableStateFlow(null)
        )
        runCurrent()

        // Toggle pin Teams to Home
        vm.togglePinHome("com.microsoft.teams/Main")
        runCurrent()
        assertTrue(vm.uiState.value.layout.gridSlots.any { it.appKey == "com.microsoft.teams/Main" })

        // Swap Spotify (0,0) with empty (3,3)
        val spotifySlot = vm.uiState.value.layout.gridSlots.first { it.appKey == "com.spotify.music/Main" }
        vm.startSwapMode(spotifySlot)
        vm.selectSwapTarget(page = 0, col = 3, row = 3)
        runCurrent()
        assertTrue(vm.uiState.value.layout.gridSlots.any { it.appKey == "com.spotify.music/Main" && it.col == 3 && it.row == 3 })
        assertNull(vm.uiState.value.swapSourceSlot)

        // Uninstall Hulu -> pruned cleanly from layout without crash
        apps.appsFlow.value = sampleApps.filterNot { it.packageName == "com.hulu.plus" }
        advanceUntilIdle()
        assertTrue(vm.uiState.value.layout.gridSlots.none { it.appKey == "com.hulu.plus/Main" })
    }
}
