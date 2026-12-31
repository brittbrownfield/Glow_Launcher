package com.glowlauncher.model

import kotlinx.serialization.Serializable

@Serializable
enum class HaloIntensity {
    SUBTLE,
    MEDIUM,
    VIVID
}

@Serializable
enum class TempUnit {
    FAHRENHEIT,
    CELSIUS
}

@Serializable
data class GlowSettings(
    val haloIntensity: HaloIntensity = HaloIntensity.MEDIUM,
    val unreadBoostEnabled: Boolean = true,
    val frostedDockPill: Boolean = true,
    val frostedGridTray: Boolean = false,
    val dockSlotCount: Int = 4,
    val showDockLabels: Boolean = false,
    val rightPageCount: Int = 1,
    val showPage2WeatherCard: Boolean = true,
    val useAutoLocation: Boolean = true,
    val manualCity: String = "",
    val manualLat: Double? = null,
    val manualLon: Double? = null,
    val tempUnit: TempUnit = TempUnit.FAHRENHEIT,
    val catchUpEnabled: Boolean = true,
    val hideCatchUpNoise: Boolean = true,
    val rssFeeds: List<RssFeedSource> = DefaultRssFeeds.defaults,
    val categoryOverrides: Map<String, CatchUpCategory> = emptyMap(),
    val favoriteTeams: List<FavoriteTeam> = emptyList(),
    /** Google News sections shown in Catch Up (ids from NewsFeeds.topics). */
    val newsTopics: Set<String> = setOf("top", "technology", "sports"),
    val localNewsCity: String = "",
    val customNewsTopics: List<String> = emptyList(),
    val teamNews: Boolean = true,
    /** Upcoming events on the home pill and at the top of Catch Up. */
    val showCalendar: Boolean = true,
    /** Double-tap empty Home space to turn the screen off (uses the accessibility service). */
    val doubleTapToSleep: Boolean = true,
    /** Glow and fill the dock while charging. */
    val chargingGlow: Boolean = true,
    /** Open the keyboard as soon as the app drawer opens. */
    val drawerAutoKeyboard: Boolean = true,
    /** Home pill: "swap" (date half shows what's timely) or "grow" (second line slides out). */
    val smartPillStyle: String = "grow",
    /** Page 2 weather card: full (with hourly) or compact. */
    val weatherCardCompact: Boolean = false,
    /** "auto" (sunrise/sunset), "day" or "night". */
    val themeMode: String = "auto",
    /** Music shows inside the smart pill (true) or as its own card (false). */
    val musicInPill: Boolean = true,
    /** Package of the icon pack in use, "" for every app's own icon, or [IconChoice.DARK]. */
    val iconPack: String = "",
    /** Apps with an icon of their own choosing: app key to an [IconRef], [IconRef.OWN] or [IconChoice.DARK]. */
    val iconOverrides: Map<String, String> = emptyMap(),
    /** The island around the camera, and its always-on display light. */
    val island: IslandSettings = IslandSettings()
)
