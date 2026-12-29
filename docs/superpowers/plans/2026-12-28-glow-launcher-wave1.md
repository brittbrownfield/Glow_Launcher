# Glow_Launcher (Wave 1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build Wave 1 of `Glow_Launcher` — a native 120Hz Kotlin + Jetpack Compose Android home launcher APK for Google Pixel 10 Pro featuring standard Android app icons, an adaptive frosted-glass header pill, a 4×4 glowing Home grid, a persistent bottom dock, optional right pages with a frosted Glow Weather card, mid-screen swipe-down notification shade, and a floating frosted All Apps overlay (live search + 8 Suggested/Recent + A–Z with letter scrubber).

**Architecture:** Clean unidirectional state flow (`LauncherViewModel` → Compose UI) backed by pure, JVM-unit-tested domain modules (`BrandGlowColors`, `SuggestedAppsRanker`, `AppDrawerFilter`, `LayoutStateReducer`, `ReturnHomeFlarePolicy`), DataStore persistence using 2D `(page, col, row, spanX, spanY)` coordinates (ready for Wave 2 widgets/folders), `LauncherApps` + `Palette` cached icon/color loading, Open-Meteo weather with 30-min caching, and optional `NotificationListenerService` + `AccessibilityService` integrations that degrade cleanly when not granted.

**Tech Stack:** Kotlin 2.0, Jetpack Compose (BOM 2024.10.01) + Material 3, Gradle 8.8 / AGP 8.7, Android SDK 34–36 (`minSdk = 34`, `targetSdk = 35`, `compileSdk = 36`), AndroidX `Palette`, Jetpack DataStore Preferences, `kotlinx.serialization-json`, JUnit 4 + Kotlin Coroutines Test.

**Spec:** `docs/superpowers/specs/2026-12-28-glow-android-launcher-design.md`  
**Visual Reference:** `design/glow_phone_mockup.html`

## Global Constraints

- Repository: standalone `brittbrownfield/Glow_Launcher` (never modify `Glow-tv`).
- Package ID / Namespace: `com.glowlauncher`.
- SDK levels: `minSdk = 34`, `targetSdk = 35`, `compileSdk = 36`; Java/Kotlin JVM target 17.
- Standard Android app icons only — load via `LauncherApps.getActivityList(null, Process.myUserHandle())` (personal profile only; no Work Profile logic, no icon replacement).
- Real Pixel wallpaper via `android:windowShowWallpaper="true"`; Home/Page 2 pills & cards use translucent tinted glass + white rim + ambient glow; full-screen overlays (All Apps, Settings) use `Window.setBackgroundBlurRadius` compositor blur with scrim fallback.
- Exact curated brand-color overrides: YouTube `#FF1F2D`, Gmail `#EA4335`, Netflix `#FF1F2D`, Hulu `#1CE783`, Teams `#818CF8`, Spotify `#1ED760`, Disney+ `#3F8BFF`, Plex `#E5A00D`, Instagram `#F43F5E`, Chrome `#38BDF8`, Messages `#3B82F6`, Phone `#22C55E`.
- Halo presets: `Subtle` (default: `7dp` blur, `0.36` alpha; unread `14dp`/`0.72`), `Medium` (`12dp`/`0.56`; unread `18dp`/`0.86`), `Vivid` (`16dp`/`0.76`; unread `22dp`/`0.95`); Return-Home/press flare `24dp`/`0.90` + `1.5dp` white rim; overlay border color transition `450ms`.
- Weather uses Open-Meteo (zero API keys) + coarse location + manual city fallback.
- No TV chrome (`Home`, `All apps`, `Settings` pills) on Home screen.

## Review Focus

1. **Uninstalled apps leave stale pins, dock slots, or recent entries:** `LayoutStateReducer.pruneUninstalled` and `SuggestedAppsRanker.rankSuggestedApps` drop removed `appKey`s cleanly without corrupting remaining `(page, col, row)` coordinates or crashing.
2. **White/monochrome icons or empty Palette swatches produce gray/invisible halos:** `BrandGlowColors.selectGlowColor` applies curated overrides first, rejects low-saturation/near-white/near-black swatches, and falls back to `#3F8BFF` when no vibrant swatch exists.
3. **Screen-off/unlock, self-launch, or stale timestamps cause false Return-Home Flares:** `ReturnHomeFlarePolicy.evaluateOnResume` suppresses flares after `onScreenOff()`, ignores `com.glowlauncher` / `com.android.systemui`, expires launches older than 30 minutes, and downgrades unpinned apps to edge-only tint.
4. **Search queries with whitespace, mixed case, or zero matches in All Apps:** `AppDrawerFilter` trims/case-folds queries, hides Suggested while querying, returns empty results safely, and resolves border glow without `IndexOutOfBoundsException`.
5. **Shrinking dock (5→4), removing right pages, or malformed/offline Open-Meteo responses:** `LayoutStateReducer` trims out-of-range dock/page entries while preserving Page 0 pins, and `OpenMeteoClient` throws typed/caught parse errors so `WeatherRepository` falls back to cached weather instead of crashing.

---

## File Structure

- `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradle/wrapper/*`, `.gitignore`, `.github/workflows/build-apk.yml` — Gradle project setup & CI APK build.
- `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/**` — Android app module, `CATEGORY_HOME` manifest, transparent wallpaper theme, accessibility service config, launcher icon.
- `app/src/main/java/com/glowlauncher/model/{AppEntry,GridSlot,GlowSettings,WeatherState,NowPlayingState}.kt` — Immutable domain models.
- `app/src/main/java/com/glowlauncher/domain/{BrandGlowColors,SuggestedAppsRanker,AppDrawerFilter,LayoutStateReducer,ReturnHomeFlarePolicy}.kt` — Pure JVM-testable launcher business logic.
- `app/src/main/java/com/glowlauncher/data/prefs/GlowPreferencesRepository.kt` — DataStore persistence for settings, 2D grid/dock slots, and local launch history.
- `app/src/main/java/com/glowlauncher/data/apps/{InstalledAppsRepository,UsageStatsEnricher}.kt` — `LauncherApps` enumeration, LRU icon & `Palette` cache, default dock/home seeding, optional `UsageStatsManager`.
- `app/src/main/java/com/glowlauncher/data/weather/{OpenMeteoClient,WeatherRepository}.kt` — Open-Meteo forecast + geocoding client and 30-min cached repository.
- `app/src/main/java/com/glowlauncher/service/{GlowNotificationService,GlowAccessibilityService}.kt` — Unread counts + Now Playing listener, mid-screen swipe-down shade expander.
- `app/src/main/java/com/glowlauncher/ui/theme/GlowTokens.kt` — Validated frosted glass & OLED halo visual constants.
- `app/src/main/java/com/glowlauncher/ui/components/{GlowChrome,GlowAppTile,GlowWeatherCard,AppActionSheet}.kt` — Reusable Glow visual components.
- `app/src/main/java/com/glowlauncher/ui/home/HomeScreen.kt` — Pager (Home + Right Pages), Adaptive Top Pill, 4×4 grid, Persistent Bottom Dock, gestures, swap mode.
- `app/src/main/java/com/glowlauncher/ui/drawer/AllAppsOverlay.kt` — Floating frosted All Apps panel (live search, 8 Suggested, A–Z grid, right-edge letter scrubber).
- `app/src/main/java/com/glowlauncher/ui/settings/GlowSettingsOverlay.kt` — Frosted Glow Settings sheet + guided permission & "Allow restricted settings" setup.
- `app/src/main/java/com/glowlauncher/{LauncherViewModel,MainActivity}.kt` — State orchestration and launcher Activity with compositor blur & screen-off lifecycle.

---

### Task 1: Project Scaffolding, Manifest, Wallpaper Theme & CI Workflow

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `.gitignore`
- Create: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/res/values/themes.xml`, `app/src/main/res/values/strings.xml`, `app/src/main/res/xml/glow_accessibility_config.xml`
- Create: `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`, `app/src/main/res/drawable/ic_launcher_foreground.xml`, `app/src/main/res/drawable/ic_launcher_background.xml`
- Create: `.github/workflows/build-apk.yml`
- Test: `app/src/test/java/com/glowlauncher/BuildSmokeTest.kt`

**Interfaces:**
- Consumes: Preinstalled Gradle 8.8, OpenJDK 21, Android SDK 34–36 (`/opt/android-sdk`).
- Produces: Compilable Gradle Android project (`com.glowlauncher`) with Jetpack Compose, Material 3, Palette, DataStore, `kotlinx.serialization`, Coroutines, `CATEGORY_HOME` manifest, `windowShowWallpaper=true` theme, and CI APK workflow.

- [ ] **Step 1: Commit the approved spec and mockup as the initial docs baseline**

```bash
git add docs/superpowers/specs/2026-12-28-glow-android-launcher-design.md design/glow_phone_mockup.html docs/superpowers/plans/2026-12-28-glow-launcher-wave1.md
git commit -m "docs: add Glow_Launcher design spec, mockup, and Wave 1 plan"
```

- [ ] **Step 2: Create root Gradle files, version catalog (`gradle/libs.versions.toml`), wrapper (`gradle wrapper --gradle-version 8.8`), and `.gitignore`**

Pin AGP `8.7.2`, Kotlin `2.0.21`, Compose BOM `2024.10.01`, `androidx.palette:palette-ktx:1.0.0`, `androidx.datastore:datastore-preferences:1.1.1`, `org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3`, `androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7`, `androidx.activity:activity-compose:1.9.3`, `junit:junit:4.13.2`, `org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0`. Configure `local.properties` (gitignored) with `sdk.dir=/opt/android-sdk`.

- [ ] **Step 3: Create `app/build.gradle.kts`, `AndroidManifest.xml`, resources, and `.github/workflows/build-apk.yml`**

In `AndroidManifest.xml`:
- Permissions: `INTERNET`, `ACCESS_COARSE_LOCATION`, `QUERY_ALL_PACKAGES`, `PACKAGE_USAGE_STATS` (tools:ignore), `REQUEST_DELETE_PACKAGES`.
- `MainActivity`: `launchMode="singleTask"`, `clearTaskOnLaunch="true"`, `stateNotNeeded="true"`, `screenOrientation="portrait"`, `theme="@style/Theme.GlowLauncher"`, intent filters for `MAIN` + `HOME` + `DEFAULT` + `LAUNCHER`.
- Declare `com.glowlauncher.service.GlowNotificationService` (`BIND_NOTIFICATION_LISTENER_SERVICE`) and `com.glowlauncher.service.GlowAccessibilityService` (`BIND_ACCESSIBILITY_SERVICE`, referencing `@xml/glow_accessibility_config`).
- In `themes.xml`: `Theme.GlowLauncher` sets `android:windowShowWallpaper="true"`, `android:windowBackground="@android:color/transparent"`, `android:statusBarColor="@android:color/transparent"`, `android:navigationBarColor="@android:color/transparent"`.
- In `.github/workflows/build-apk.yml`: Ubuntu runner, JDK 21, runs `./gradlew testDebugUnitTest assembleDebug`, uploads `app/build/outputs/apk/debug/app-debug.apk` as an artifact.

- [ ] **Step 4: Write smoke unit test in `app/src/test/java/com/glowlauncher/BuildSmokeTest.kt`**

```kotlin
package com.glowlauncher

import org.junit.Assert.assertEquals
import org.junit.Test

class BuildSmokeTest {
    @Test
    fun toolchainCompilesAndRunsUnitTests() {
        assertEquals("com.glowlauncher", BuildConfig.APPLICATION_ID)
    }
}
```

- [ ] **Step 5: Run `./gradlew testDebugUnitTest` to verify Gradle & SDK setup passes**

Run: `./gradlew testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`, `BuildSmokeTest` PASS.

- [ ] **Step 6: Commit**

```bash
git add -A
git commit -m "chore: scaffold Glow_Launcher Kotlin Compose Android project and CI workflow"
```

---

### Task 2: Core Models, Brand Glow Color Extraction & Suggested Apps Ranker

**Files:**
- Create: `app/src/main/java/com/glowlauncher/model/AppEntry.kt`
- Create: `app/src/main/java/com/glowlauncher/model/GridSlot.kt`
- Create: `app/src/main/java/com/glowlauncher/model/GlowSettings.kt`
- Create: `app/src/main/java/com/glowlauncher/model/WeatherState.kt`
- Create: `app/src/main/java/com/glowlauncher/model/NowPlayingState.kt`
- Create: `app/src/main/java/com/glowlauncher/domain/BrandGlowColors.kt`
- Create: `app/src/main/java/com/glowlauncher/domain/SuggestedAppsRanker.kt`
- Test: `app/src/test/java/com/glowlauncher/domain/BrandGlowColorsTest.kt`
- Test: `app/src/test/java/com/glowlauncher/domain/SuggestedAppsRankerTest.kt`

**Interfaces:**
- Consumes: Task 1 Kotlin + `kotlinx.serialization` setup.
- Produces:
  - `data class AppEntry(val packageName: String, val activityName: String, val label: String, val versionCode: Long = 0L) { val key: String get() = "$packageName/$activityName" }`
  - `@Serializable data class GridSlot(val page: Int, val col: Int, val row: Int, val spanX: Int = 1, val spanY: Int = 1, val appKey: String)`
  - `@Serializable data class DockSlot(val index: Int, val appKey: String)`
  - `@Serializable data class LaunchRecord(val lastLaunchedMs: Long, val launchCount: Int)`
  - `enum class HaloIntensity { SUBTLE, MEDIUM, VIVID }`, `enum class TempUnit { FAHRENHEIT, CELSIUS }`, `@Serializable data class GlowSettings(...)`
  - `data class HourlyForecast(val label: String, val weatherCode: Int, val tempC: Double)`, `data class DailyForecast(val label: String, val weatherCode: Int, val maxTempC: Double, val minTempC: Double)`, `data class WeatherSnapshot(val locationLabel: String, val tempC: Double, val highC: Double, val lowC: Double, val weatherCode: Int, val isNight: Boolean, val hourly: List<HourlyForecast>, val daily: List<DailyForecast>, val fetchedAtMs: Long)`
  - `data class NowPlayingState(val packageName: String, val title: String, val artist: String, val isPlaying: Boolean)`
  - `BrandGlowColors.selectGlowColor(packageName: String, candidateColors: List<Int>, fallbackArgb: Int = DEFAULT_GLOW_ARGB): Int`
  - `SuggestedAppsRanker.rankSuggestedApps(apps: List<AppEntry>, launchRecords: Map<String, LaunchRecord>, nowMs: Long, limit: Int = 8): List<AppEntry>`

- [ ] **Step 1: Write failing tests in `BrandGlowColorsTest.kt` and `SuggestedAppsRankerTest.kt`**

```kotlin
// BrandGlowColorsTest.kt
@Test fun curatedOverrideWinsOverPaletteSwatches() {
    assertEquals(0xFFFF1F2D.toInt(), BrandGlowColors.selectGlowColor("com.google.android.youtube", listOf(0xFFFFFFFF.toInt())))
    assertEquals(0xFFEA4335.toInt(), BrandGlowColors.selectGlowColor("com.google.android.gm", emptyList()))
    assertEquals(0xFF1CE783.toInt(), BrandGlowColors.selectGlowColor("com.hulu.plus", emptyList()))
    assertEquals(0xFF818CF8.toInt(), BrandGlowColors.selectGlowColor("com.microsoft.teams", emptyList()))
    assertEquals(0xFF1ED760.toInt(), BrandGlowColors.selectGlowColor("com.spotify.music", emptyList()))
    assertEquals(0xFF3F8BFF.toInt(), BrandGlowColors.selectGlowColor("com.disney.disneyplus", emptyList()))
}

@Test fun rejectsNearWhiteNearBlackAndGraySwatches() {
    val white = 0xFFFAFAFA.toInt()
    val black = 0xFF0A0A0A.toInt()
    val gray = 0xFF808080.toInt()
    val teal = 0xFF14B8A6.toInt()
    assertEquals(teal, BrandGlowColors.selectGlowColor("com.example.custom", listOf(white, black, gray, teal)))
    assertEquals(BrandGlowColors.DEFAULT_GLOW_ARGB, BrandGlowColors.selectGlowColor("com.example.mono", listOf(white, black, gray)))
}
```

```kotlin
// SuggestedAppsRankerTest.kt
@Test fun ranksByRecencyAndFrequencyUpTo8AndDropsUninstalled() {
    val now = 1_000_000_000L
    val apps = (1..10).map { AppEntry("pkg.$it", "Main", "App $it") }
    val records = mapOf(
        "pkg.1/Main" to LaunchRecord(lastLaunchedMs = now - 60_000L, launchCount = 2),
        "pkg.2/Main" to LaunchRecord(lastLaunchedMs = now - 120_000L, launchCount = 40),
        "pkg.removed/Main" to LaunchRecord(lastLaunchedMs = now - 1_000L, launchCount = 99)
    )
    val ranked = SuggestedAppsRanker.rankSuggestedApps(apps, records, nowMs = now, limit = 8)
    assertEquals(8, ranked.size)
    assertTrue(ranked.none { it.packageName == "pkg.removed" })
    assertTrue(ranked.take(2).map { it.packageName }.containsAll(listOf("pkg.1", "pkg.2")))
}

@Test fun returnsAllAvailableWhenFewerThanLimit() {
    val apps = listOf(AppEntry("a", "Main", "Alpha"), AppEntry("b", "Main", "Beta"))
    val ranked = SuggestedAppsRanker.rankSuggestedApps(apps, emptyMap(), nowMs = 10_000L, limit = 8)
    assertEquals(listOf("Alpha", "Beta"), ranked.map { it.label })
}
```

- [ ] **Step 2: Run unit tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "com.glowlauncher.domain.*"`
Expected: FAIL (unresolved references).

- [ ] **Step 3: Implement models (`AppEntry.kt`, `GridSlot.kt`, `GlowSettings.kt`, `WeatherState.kt`, `NowPlayingState.kt`), `BrandGlowColors.kt`, and `SuggestedAppsRanker.kt`**

- In `BrandGlowColors`: include all 12 curated packages from Global Constraints (plus common Google/Pixel dialer/SMS package aliases), implement pure-Kotlin RGB→HSL saturation/lightness check (`saturation >= 0.25f && lightness in 0.16f..0.84f`) so it runs in JVM unit tests without Android `Color.RGBToHSV` mocks, and `DEFAULT_GLOW_ARGB = 0xFF3F8BFF.toInt()`.
- In `SuggestedAppsRanker`: score each installed app with a recency decay (`1.0 / (1.0 + ageHours / 12.0)`) weighted with `ln(1 + launchCount)` so very recent apps rise immediately while heavily used staples stay sticky; tie-break alphabetically by `label`.

- [ ] **Step 4: Run unit tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "com.glowlauncher.domain.*"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/glowlauncher/model app/src/main/java/com/glowlauncher/domain app/src/test/java/com/glowlauncher/domain
git commit -m "feat: add core launcher models, brand glow color selector, and suggested apps ranker"
```

---

### Task 3: 2D Grid/Dock Layout Reducer, All Apps Filter & Return-Home Flare Policy

**Files:**
- Create: `app/src/main/java/com/glowlauncher/domain/LayoutStateReducer.kt`
- Create: `app/src/main/java/com/glowlauncher/domain/AppDrawerFilter.kt`
- Create: `app/src/main/java/com/glowlauncher/domain/ReturnHomeFlarePolicy.kt`
- Test: `app/src/test/java/com/glowlauncher/domain/LayoutStateReducerTest.kt`
- Test: `app/src/test/java/com/glowlauncher/domain/AppDrawerFilterTest.kt`
- Test: `app/src/test/java/com/glowlauncher/domain/ReturnHomeFlarePolicyTest.kt`

**Interfaces:**
- Consumes: `AppEntry`, `GridSlot`, `DockSlot`, `BrandGlowColors.DEFAULT_GLOW_ARGB` (Task 2).
- Produces:
  - `data class LauncherLayoutState(val gridSlots: List<GridSlot>, val dockSlots: List<DockSlot>)`
  - `LayoutStateReducer`:
    - `pinToHome(state: LauncherLayoutState, appKey: String, page: Int = 0, cols: Int = 4, rows: Int = 4): LauncherLayoutState`
    - `unpinFromHome(state: LauncherLayoutState, appKey: String): LauncherLayoutState`
    - `pinToDock(state: LauncherLayoutState, appKey: String, maxDockSlots: Int): LauncherLayoutState`
    - `unpinFromDock(state: LauncherLayoutState, appKey: String): LauncherLayoutState`
    - `swapGridSlots(state: LauncherLayoutState, first: GridSlot, secondPage: Int, secondCol: Int, secondRow: Int): LauncherLayoutState`
    - `moveToPage(state: LauncherLayoutState, appKey: String, targetPage: Int, cols: Int = 4, rows: Int = 4): LauncherLayoutState`
    - `pruneUninstalled(state: LauncherLayoutState, installedKeys: Set<String>): LauncherLayoutState`
    - `resizeDock(state: LauncherLayoutState, maxDockSlots: Int): LauncherLayoutState`
    - `trimRightPages(state: LauncherLayoutState, rightPageCount: Int): LauncherLayoutState`
    - `pinnedKeys(state: LauncherLayoutState): Set<String>`
  - `AppDrawerFilter`:
    - `filterAlphabetical(apps: List<AppEntry>, query: String): List<AppEntry>`
    - `extractIndexLetters(apps: List<AppEntry>): List<Char>`
    - `resolveBorderColor(query: String, filteredApps: List<AppEntry>, focusedAppKey: String?, suggestedApps: List<AppEntry>, colorLookup: (String) -> Int): Int`
  - `ReturnHomeFlarePolicy`:
    - `sealed interface FlareOutcome { data object None; data class EdgeTintOnly(val packageName: String); data class IconAndEdge(val appKey: String, val packageName: String) }`
    - `evaluateOnResume(lastLaunchedAppKey: String?, lastLaunchedAtMs: Long, nowMs: Long, screenTurnedOffSinceLaunch: Boolean, currentPageAppKeys: Set<String>, launcherPackageName: String = "com.glowlauncher"): FlareOutcome`

- [ ] **Step 1: Write failing tests for all 3 domain units (covering Review Focus #1, #3, #4, #5)**

- `LayoutStateReducerTest`: pins into first free `(col, row)` in row-major order; swaps occupied and empty cells cleanly; prunes uninstalled keys without shifting remaining `(page, col, row)` coords; shrinks dock `5 -> 4` keeping first 4; trims removed right pages (`rightPageCount = 0` drops `page >= 1` while keeping `page == 0`).
- `AppDrawerFilterTest`: trims whitespace & case-folds (`"  SpO "` → Spotify); zero matches returns empty list and falls back to focused/suggested/default glow without throwing; extracts sorted A–Z rail letters (`#` bucket for digit-leading names); top search match wins border glow over focused app.
- `ReturnHomeFlarePolicyTest`: returns `IconAndEdge` when pinned on current page within 30 min; returns `EdgeTintOnly` when not on current page; returns `None` when `screenTurnedOffSinceLaunch == true`, when `packageName == "com.glowlauncher"` or `"com.android.systemui"`, or when age > 30 minutes.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "com.glowlauncher.domain.*"`
Expected: FAIL.

- [ ] **Step 3: Implement `LayoutStateReducer.kt`, `AppDrawerFilter.kt`, and `ReturnHomeFlarePolicy.kt`**

Keep all functions pure, immutable, and deterministic.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "com.glowlauncher.domain.*"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/glowlauncher/domain app/src/test/java/com/glowlauncher/domain
git commit -m "feat: add 2D layout reducer, All Apps filter, and return-home flare policy"
```

---

### Task 4: Persistence, Installed Apps Repository & System Services

**Files:**
- Create: `app/src/main/java/com/glowlauncher/data/prefs/GlowPreferencesRepository.kt`
- Create: `app/src/main/java/com/glowlauncher/data/apps/InstalledAppsRepository.kt`
- Create: `app/src/main/java/com/glowlauncher/data/apps/UsageStatsEnricher.kt`
- Create: `app/src/main/java/com/glowlauncher/service/GlowNotificationService.kt`
- Create: `app/src/main/java/com/glowlauncher/service/GlowAccessibilityService.kt`
- Test: `app/src/test/java/com/glowlauncher/data/prefs/GlowPreferencesSerializerTest.kt`

**Interfaces:**
- Consumes: `AppEntry`, `GridSlot`, `DockSlot`, `LaunchRecord`, `GlowSettings`, `NowPlayingState`, `LauncherLayoutState` (Tasks 2–3), `BrandGlowColors` (Task 2).
- Produces:
  - `GlowPreferencesRepository`:
    - `val settingsFlow: Flow<GlowSettings>`
    - `val layoutFlow: Flow<LauncherLayoutState>`
    - `val launchRecordsFlow: Flow<Map<String, LaunchRecord>>`
    - `suspend fun updateSettings(transform: (GlowSettings) -> GlowSettings)`
    - `suspend fun saveLayout(layout: LauncherLayoutState)`
    - `suspend fun recordLaunch(appKey: String, nowMs: Long)`
    - `suspend fun hasCompletedInitialSeed(): Boolean` / `suspend fun markInitialSeedComplete()`
  - `InstalledAppsRepository`:
    - `val appsFlow: StateFlow<List<AppEntry>>`
    - `val glowColorsFlow: StateFlow<Map<String, Int>>`
    - `fun getIconDrawable(appKey: String): Drawable?`
    - `fun launchApp(appKey: String): Boolean`
    - `fun openAppInfo(packageName: String)` / `fun requestUninstall(packageName: String)`
    - `fun computeDefaultSeedLayout(apps: List<AppEntry>): LauncherLayoutState` (seeds Dock with default dialer/SMS/browser/camera intents, Home with up to 16 top remaining apps).
  - `UsageStatsEnricher.hasPermission(context: Context): Boolean`, `queryRecentRecords(context: Context, lookbackMs: Long): Map<String, LaunchRecord>`, `queryLastForegroundPackage(context: Context, windowMs: Long): String?`
  - `GlowNotificationService.unreadCountsFlow: StateFlow<Map<String, Int>>`, `nowPlayingFlow: StateFlow<NowPlayingState?>`, `togglePlayPause()`, `isEnabled(context: Context): Boolean`
  - `GlowAccessibilityService.isEnabledFlow: StateFlow<Boolean>`, `expandNotificationShade(): Boolean`

- [ ] **Step 1: Write failing serializer round-trip test in `GlowPreferencesSerializerTest.kt`**

Verify `GlowSettings`, `LauncherLayoutState` (with `(page, col, row, spanX, spanY)`), and `Map<String, LaunchRecord>` serialize/deserialize cleanly with `kotlinx.serialization`, and corrupt/empty JSON safely falls back to defaults.

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.glowlauncher.data.prefs.GlowPreferencesSerializerTest"`
Expected: FAIL.

- [ ] **Step 3: Implement `GlowPreferencesRepository.kt`, `InstalledAppsRepository.kt`, `UsageStatsEnricher.kt`, `GlowNotificationService.kt`, and `GlowAccessibilityService.kt`**

- `InstalledAppsRepository`: enumerate personal-profile activities via `LauncherApps.getActivityList(null, Process.myUserHandle())` excluding `com.glowlauncher`; register `LauncherApps.Callback` for live install/uninstall/change updates; compute `Palette` swatches on `Dispatchers.Default` and cache ARGB colors per `(packageName, versionCode)` through `BrandGlowColors.selectGlowColor`; cache icons in an `LruCache<String, Drawable>`.
- `GlowNotificationService`: track active clearable non-ongoing notifications per package into `unreadCountsFlow`, and observe `MediaSessionManager.getActiveSessions` (wrapped in `runCatching` for SecurityException) into `nowPlayingFlow` + `togglePlayPause()`.
- `GlowAccessibilityService`: hold weak/static active instance set in `onServiceConnected`/`onUnbind`, invoke `performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)`.

- [ ] **Step 4: Run tests and verify compilation**

Run: `./gradlew testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/glowlauncher/data app/src/main/java/com/glowlauncher/service app/src/test/java/com/glowlauncher/data
git commit -m "feat: add DataStore prefs, InstalledApps repo, and notification/accessibility services"
```

---

### Task 5: Open-Meteo Weather Client & Repository

**Files:**
- Create: `app/src/main/java/com/glowlauncher/data/weather/OpenMeteoClient.kt`
- Create: `app/src/main/java/com/glowlauncher/data/weather/WeatherRepository.kt`
- Test: `app/src/test/java/com/glowlauncher/data/weather/OpenMeteoClientTest.kt`

**Interfaces:**
- Consumes: `WeatherSnapshot`, `HourlyForecast`, `DailyForecast`, `TempUnit` (Task 2).
- Produces:
  - `data class CityMatch(val name: String, val admin1: String?, val country: String?, val latitude: Double, val longitude: Double)`
  - `OpenMeteoClient`:
    - `fun parseForecastJson(json: String, locationLabel: String, fetchedAtMs: Long): WeatherSnapshot`
    - `fun parseGeocodingJson(json: String): List<CityMatch>`
    - `suspend fun fetchForecast(lat: Double, lon: Double, locationLabel: String): Result<WeatherSnapshot>`
    - `suspend fun searchCity(query: String): Result<List<CityMatch>>`
    - `fun formatTemp(tempC: Double, unit: TempUnit): Int` / `fun weatherSymbol(weatherCode: Int, isNight: Boolean): String` / `fun weatherConditionLabel(weatherCode: Int): String`
  - `WeatherRepository`:
    - `val weatherFlow: StateFlow<WeatherUiState>`
    - `suspend fun refreshIfStale(settings: GlowSettings, force: Boolean = false)` (30-min TTL, falls back to cached snapshot on network failure — Review Focus #5).

- [ ] **Step 1: Write failing tests in `OpenMeteoClientTest.kt` (covering Review Focus #5)**

Test valid Open-Meteo forecast JSON parsing (current temp, night flag, high/low, 5 hourly entries, 3 daily entries), city geocoding JSON parsing, `°C → °F` conversion (`0.0 → 32`, `6.1 → 43`), and malformed/incomplete JSON returning a clean `Result.failure` / throwing `IllegalArgumentException` rather than crashing with uncaught NPE.

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.glowlauncher.data.weather.OpenMeteoClientTest"`
Expected: FAIL.

- [ ] **Step 3: Implement `OpenMeteoClient.kt` and `WeatherRepository.kt`**

Use standard `HttpURLConnection` on `Dispatchers.IO` (5s connect/read timeouts, zero extra HTTP library bloat) with Open-Meteo's `https://api.open-meteo.com/v1/forecast` and `https://geocoding-api.open-meteo.com/v1/search`. In `WeatherRepository`, resolve coarse `LocationManager` coordinates when `settings.useAutoLocation` is true and permission granted, otherwise use `manualLat`/`manualLon`; preserve the last valid `WeatherSnapshot` if a refresh fails.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "com.glowlauncher.data.weather.OpenMeteoClientTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/glowlauncher/data/weather app/src/test/java/com/glowlauncher/data/weather
git commit -m "feat: add Open-Meteo weather client and cached weather repository"
```

---

### Task 6: Glow Visual System & Reusable Chrome Components

**Files:**
- Create: `app/src/main/java/com/glowlauncher/ui/theme/GlowTokens.kt`
- Create: `app/src/main/java/com/glowlauncher/ui/components/GlowChrome.kt`
- Create: `app/src/main/java/com/glowlauncher/ui/components/GlowAppTile.kt`
- Create: `app/src/main/java/com/glowlauncher/ui/components/GlowWeatherCard.kt`
- Create: `app/src/main/java/com/glowlauncher/ui/components/AppActionSheet.kt`

**Interfaces:**
- Consumes: `AppEntry`, `HaloIntensity`, `WeatherSnapshot`, `TempUnit`, `NowPlayingState` (Task 2), `OpenMeteoClient.formatTemp` / `weatherSymbol` / `weatherConditionLabel` (Task 5).
- Produces:
  - `GlowTokens.haloSpec(intensity: HaloIntensity, hasUnreadBoost: Boolean, isFlaring: Boolean): HaloSpec` (exact radii/alphas from Section 5.3 of spec).
  - `@Composable fun GlowFrostedPill(accentColor: Color, cornerRadius: Dp = 999.dp, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit)`
  - `@Composable fun GlowOverlayPanel(glowColor: Color, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit)` (450ms animated multi-layer glowing border + `1.5dp` white rim + frosted surface).
  - `@Composable fun GlowAppTile(app: AppEntry, iconDrawable: Drawable?, glowColor: Color, intensity: HaloIntensity, unreadCount: Int, unreadBoostEnabled: Boolean, isFlaring: Boolean, showLabel: Boolean, showPinDot: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier)` (renders standard Android icon with `BlurMaskFilter` / native canvas radial OLED halo behind it, glowing unread pill badge, and press/return-home flare).
  - `@Composable fun GlowWeatherCard(weather: WeatherSnapshot?, unit: TempUnit, isLoading: Boolean, onRefresh: () -> Unit, modifier: Modifier = Modifier)`
  - `@Composable fun AppActionSheet(app: AppEntry, glowColor: Color, isPinnedHome: Boolean, isPinnedDock: Boolean, rightPageCount: Int, onPinHome: () -> Unit, onPinDock: () -> Unit, onStartSwap: (() -> Unit)?, onMoveToPage: (Int) -> Unit, onAppInfo: () -> Unit, onUninstall: () -> Unit, onDismiss: () -> Unit)`

- [ ] **Step 1: Implement `GlowTokens.kt` with exact spec values**

Encode `Subtle` (`7dp`/`0.36`, unread `14dp`/`0.72`), `Medium` (`12dp`/`0.56`, unread `18dp`/`0.86`), `Vivid` (`16dp`/`0.76`, unread `22dp`/`0.95`), Flare (`24dp`/`0.90` + `1.5dp` white rim), and `OVERLAY_BORDER_ANIM_MS = 450`.

- [ ] **Step 2: Implement `GlowChrome.kt` (`GlowFrostedPill`, `GlowOverlayPanel`, `GlowDockTray`)**

Use `drawBehind` with native `android.graphics.Paint` + `BlurMaskFilter` (`BlurMaskFilter.Blur.NORMAL`) for smooth GPU-accelerated OLED blooms on API 34+ without clipping, layered under crisp `1.25–1.5dp` white rims and vertical frosted glass gradients. Animate `glowColor` with `animateColorAsState(tween(450, easing = FastOutSlowInEasing))`.

- [ ] **Step 3: Implement `GlowAppTile.kt`, `GlowWeatherCard.kt`, and `AppActionSheet.kt`**

In `GlowAppTile`, convert the real system `Drawable` via `remember(app.key, app.versionCode)` into an `ImageBitmap` (respecting adaptive icon clipping) — never substitute custom placeholder artwork — and paint the OLED halo behind it with `combinedClickable` for tap + long-press.

- [ ] **Step 4: Run `./gradlew compileDebugKotlin testDebugUnitTest` to verify UI components compile cleanly**

Run: `./gradlew compileDebugKotlin testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/glowlauncher/ui/theme app/src/main/java/com/glowlauncher/ui/components
git commit -m "feat: add Glow visual tokens, frosted glass panels, OLED icon tiles, and weather card"
```

---

### Task 7: Home Screen, Right Pages, All Apps Overlay & Glow Settings Overlay

**Files:**
- Create: `app/src/main/java/com/glowlauncher/ui/home/HomeScreen.kt`
- Create: `app/src/main/java/com/glowlauncher/ui/drawer/AllAppsOverlay.kt`
- Create: `app/src/main/java/com/glowlauncher/ui/settings/GlowSettingsOverlay.kt`

**Interfaces:**
- Consumes: `GlowTokens`, `GlowFrostedPill`, `GlowOverlayPanel`, `GlowAppTile`, `GlowWeatherCard`, `AppActionSheet` (Task 6), `AppDrawerFilter` (Task 3), models (Task 2).
- Produces:
  - `data class LauncherUiState(...)` (immutable UI snapshot consumed by all 3 screens).
  - `@Composable fun HomeScreen(uiState: LauncherUiState, iconProvider: (String) -> Drawable?, pagerState: PagerState, onLaunchApp: (String) -> Unit, onLongPressHomeApp: (AppEntry, GridSlot) -> Unit, onLongPressDockApp: (AppEntry) -> Unit, onSelectSwapTarget: (Int, Int, Int) -> Unit, onCancelSwap: () -> Unit, onSwipeUpAllApps: () -> Unit, onSwipeDownShade: () -> Unit, onLongPressWallpaper: () -> Unit, onTogglePlayPause: () -> Unit, onWeatherClick: () -> Unit, onRefreshWeather: () -> Unit)`
  - `@Composable fun AllAppsOverlay(uiState: LauncherUiState, iconProvider: (String) -> Drawable?, onQueryChange: (String) -> Unit, onFocusApp: (String) -> Unit, onLaunchApp: (String) -> Unit, onLongPressApp: (AppEntry) -> Unit, onDismiss: () -> Unit)`
  - `@Composable fun GlowSettingsOverlay(uiState: LauncherUiState, onUpdateSettings: ((GlowSettings) -> GlowSettings) -> Unit, onSearchCity: (String) -> Unit, onSelectCity: (CityMatch) -> Unit, onOpenDefaultHomeSettings: () -> Unit, onOpenNotificationAccess: () -> Unit, onOpenAccessibilitySettings: () -> Unit, onOpenUsageAccess: () -> Unit, onOpenOwnAppInfo: () -> Unit, onDismiss: () -> Unit)`

- [ ] **Step 1: Implement `HomeScreen.kt`**

- `HorizontalPager` with `pageCount = 1 + uiState.settings.rightPageCount`:
  - **Page 0 (Home):** Top Adaptive Frosted Pill (Calm Weather+Date + `44sp` light Clock; when `nowPlaying != null`, compact Weather+Clock row + stacked glowing Now Playing pill with play/pause), open middle wallpaper space, bottom 4×4 2D grid (`col 0..3, row 0..3`) with optional `Frosted Grid Tray` and interactive Swap Mode banner/cell targets.
  - **Pages 1..N (Right Pages):** Page 1 renders `GlowWeatherCard` (when `showPage2WeatherCard == true`) above a 4×2 grid (`row 0..1`), or full 4×4 when disabled; Pages 2+ render 4×4 grids.
- **Persistent Bottom Dock** anchored outside/below the `HorizontalPager` (visible across all pages, above `navigationBarsPadding()`): renders `settings.dockSlotCount` (4 or 5) slots inside optional `Frosted Dock Pill`, plus subtle page indicator dots and swipe-up pill handle.
- **Gestures:** Vertical drag detection on Home/Dock — upward swipe (`< -70dp`) calls `onSwipeUpAllApps()`, downward swipe (`> 70dp`) calls `onSwipeDownShade()`, long-press on empty wallpaper calls `onLongPressWallpaper()`.
- **Return-Home Screen-Edge Glow:** Brief animated radial/inset edge wash when `uiState.returnHomeFlareColor != null`, fading out smoothly over `1800ms`.

- [ ] **Step 2: Implement `AllAppsOverlay.kt`**

- Full-screen dimmed/blurred backdrop + `GlowOverlayPanel` inset `12dp` inside `systemBarsPadding()`.
- Compact header (`All apps · <count>` + `Hold to pin`), frosted `BasicTextField` search bar (IME Done launches first match), **Suggested · Recently used** 2×4 grid (hidden when query non-empty), thin frosted divider, **All apps · A–Z** 4-column grid with `•` pinned indicators, and a right-edge **A–Z fast-scrubber rail** that scrolls the `LazyVerticalGrid` to the first item of that letter and calls `onFocusApp` to smoothly shift the glowing panel border.
- Supports swipe-down from top of list or Back to dismiss.

- [ ] **Step 3: Implement `GlowSettingsOverlay.kt`**

- Floating `GlowOverlayPanel` with clean frosted sections for:
  1. **Appearance:** Halo Intensity (`Subtle` / `Medium` / `Vivid`), `Unread Notification Boost`, `Frosted Dock Pill`, `Frosted Home Grid Tray`, Dock Slots (`4` / `5`), `Show Dock Labels`.
  2. **Weather:** Auto Location vs. Manual City search input + selectable results, `°F` / `°C`.
  3. **Pages:** Right page count (`0..3`), `Page 2 Glow Weather Card` toggle.
  4. **Permissions & Pixel Setup:** Status badges (`Active` / `Off`) + buttons for Default Home App, Notification Access, Accessibility Service (Mid-screen Swipe-Down), Usage Access, and a dedicated **"Sideloaded APK? Tap App Info → ⋮ → Allow restricted settings"** button opening Glow's own App Info screen.

- [ ] **Step 4: Run `./gradlew compileDebugKotlin testDebugUnitTest`**

Run: `./gradlew compileDebugKotlin testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/glowlauncher/ui/home app/src/main/java/com/glowlauncher/ui/drawer app/src/main/java/com/glowlauncher/ui/settings
git commit -m "feat: add HomeScreen, Persistent Dock, AllAppsOverlay, and GlowSettingsOverlay"
```

---

### Task 8: LauncherViewModel, MainActivity Integration & Full APK Verification

**Files:**
- Create: `app/src/main/java/com/glowlauncher/LauncherViewModel.kt`
- Create: `app/src/main/java/com/glowlauncher/MainActivity.kt`
- Test: `app/src/test/java/com/glowlauncher/LauncherViewModelTest.kt`

**Interfaces:**
- Consumes: All domain modules (Tasks 2–3), repositories/services (Tasks 4–5), UI screens (Tasks 6–7).
- Produces: Complete, installable `Glow_Launcher` Wave 1 debug APK (`app/build/outputs/apk/debug/app-debug.apk`), verified by full unit test suite and pushed to `brittbrownfield/Glow_Launcher`.

- [ ] **Step 1: Write failing unit tests in `LauncherViewModelTest.kt`**

Test state coordination using fake/in-memory collaborators:
- Launching an app records a launch timestamp and arms Return-Home Flare; calling `onResume()` triggers the flare and auto-clears after timeout; calling `onScreenOff()` suppresses the flare.
- Toggling `pinToHome` / `pinToDock` / `swapGridSlots` updates `uiState.layout` and `pinnedKeys`.
- Updating `searchQuery` shifts `allAppsBorderColor` to the top matching app's glow color.
- Removing an app from installed apps prunes stale pins without crashing.

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.glowlauncher.LauncherViewModelTest"`
Expected: FAIL.

- [ ] **Step 3: Implement `LauncherViewModel.kt` and `MainActivity.kt`**

- `LauncherViewModel`: combines `InstalledAppsRepository`, `GlowPreferencesRepository`, `WeatherRepository`, `GlowNotificationService`, and `GlowAccessibilityService` into `StateFlow<LauncherUiState>`, handles initial first-run Dock/Home seeding, exposes all Home/AllApps/Settings actions, and triggers the 1.8s Return-Home Flare timer coroutine.
- `MainActivity`:
  - Edge-to-edge transparent system bars (`enableEdgeToEdge`).
  - Applies real Android 12+ compositor blur (`window.setBackgroundBlurRadius(72)` when All Apps or Glow Settings is open; `0` when closed, guarded by `windowManager.isCrossWindowBlurEnabled`).
  - Registers dynamic `Intent.ACTION_SCREEN_OFF` `BroadcastReceiver` calling `viewModel.onScreenOff()`.
  - Calls `viewModel.onResume()` in `onResume()` (refreshing permission statuses, weather if stale, and evaluating Return-Home Flare).
  - Handles `BackHandler` cleanly: dismisses Action Sheet → Settings → All Apps → Swap Mode → scrolls `Pager` back to Page 0 (never finishes the Home Activity).
  - Handles `onNewIntent` (Home button press): closes overlays and smoothly scrolls back to Page 0.

- [ ] **Step 4: Run full unit test suite and assemble installable debug APK**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: `BUILD SUCCESSFUL`, all unit tests PASS, `app/build/outputs/apk/debug/app-debug.apk` created.

- [ ] **Step 5: Commit and push to `brittbrownfield/Glow_Launcher`**

```bash
git add app/src/main/java/com/glowlauncher app/src/test/java/com/glowlauncher
git commit -m "feat: wire LauncherViewModel, MainActivity blur lifecycle, and verify Wave 1 APK"
git push -u origin main
```

---

## Self-Review Checklist (Completed)

- **Spec coverage:** Every Wave 1 requirement in `docs/superpowers/specs/2026-12-28-glow-android-launcher-design.md` maps directly to Tasks 1–8 (standard Android icons, curated + Palette glow extraction, 3 halo presets + Unread Boost + Return-Home Flare, adaptive frosted Weather/Clock + Now Playing pill, persistent 4/5-slot bottom Dock with Frosted Dock Pill toggle, optional Frosted Grid Tray, optional Right Pages + built-in Glow Weather card, swipe-up All Apps with live search + 8 Suggested + A–Z + right-edge scrubber + `•` pins, long-press Pin/Swap/Move/Info/Uninstall, mid-screen swipe-down Accessibility Service + "Allow restricted settings" guide, Open-Meteo zero-key weather, CI APK build). Wave 2 seams (`(page, col, row, spanX, spanY)` coordinates, `GlowNotificationService`) are in place without bloating Wave 1.
- **Step scan:** Every task has concrete files, exact interfaces, failing test assertions, verification commands, and commits; no "TBD" placeholders or transcript-length code dumps.
- **Type consistency:** `AppEntry.key`, `GridSlot`, `DockSlot`, `LauncherLayoutState`, `GlowSettings`, `WeatherSnapshot`, `NowPlayingState`, `FlareOutcome`, and all method signatures match identically across Tasks 2–8.
- **Review Focus:** All 5 failure modes are explicitly pinned by unit tests in Tasks 2, 3, 5, and 8.
