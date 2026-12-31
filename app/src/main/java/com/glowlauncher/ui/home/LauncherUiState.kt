package com.glowlauncher.ui.home

import com.glowlauncher.data.weather.CityMatch
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.CatchUpCategory
import com.glowlauncher.model.CatchUpItem
import com.glowlauncher.model.CatchUpSummary
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.GridSlot
import com.glowlauncher.model.LauncherLayoutState
import com.glowlauncher.model.NewsUiState
import com.glowlauncher.model.NowPlayingState
import com.glowlauncher.model.WeatherUiState

data class PermissionStatus(
    val isDefaultHome: Boolean = false,
    val notificationAccessEnabled: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val usageAccessEnabled: Boolean = false,
    val locationGranted: Boolean = false
)

data class LauncherUiState(
    val allApps: List<AppEntry> = emptyList(),
    val appsByKey: Map<String, AppEntry> = emptyMap(),
    val glowColorsByKey: Map<String, Int> = emptyMap(),
    /** Changes when icons are redrawn, so tiles ask for them again. */
    val iconEpoch: Int = 0,
    val glowColorsByPackage: Map<String, Int> = emptyMap(),
    val layout: LauncherLayoutState = LauncherLayoutState(),
    val pinnedKeys: Set<String> = emptySet(),
    val settings: GlowSettings = GlowSettings(),
    val weather: WeatherUiState = WeatherUiState(),
    val unreadCountsByPackage: Map<String, Int> = emptyMap(),
    val nowPlaying: NowPlayingState? = null,
    val catchUpItems: List<CatchUpItem> = emptyList(),
    val catchUpSummary: CatchUpSummary = CatchUpSummary(),
    val catchUpCategory: CatchUpCategory = CatchUpCategory.ALL,
    val news: NewsUiState = NewsUiState(),
    val suggestedApps: List<AppEntry> = emptyList(),
    val searchQuery: String = "",
    val filteredAlphaApps: List<AppEntry> = emptyList(),
    val indexLetters: List<Char> = emptyList(),
    val drawerFocusedAppKey: String? = null,
    val allAppsBorderColorArgb: Int = BrandGlowColors.DEFAULT_GLOW_ARGB,
    val showAllApps: Boolean = false,
    val showSettings: Boolean = false,
    val showWeatherSheet: Boolean = false,
    val swapSourceSlot: GridSlot? = null,
    val flareAppKey: String? = null,
    val flareEdgeColorArgb: Int? = null,
    val citySearchResults: List<CityMatch> = emptyList(),
    val isSearchingCity: Boolean = false,
    val citySearchError: String? = null,
    val citySearchPerformed: Boolean = false,
    val userMessage: String? = null,
    val permissions: PermissionStatus = PermissionStatus()
)
