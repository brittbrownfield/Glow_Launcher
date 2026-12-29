# Glow_Launcher Wave 2 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deliver Glow_Launcher Phase 2 (Wave 2): full-perimeter glowing frosted glass panels, the left-swipe **Catch Up** panel (rolling 24-hour on-device Teams/Email/Social notification digest + curated RSS/Atom News + Home Adaptive Pill ping), drop-to-create frosted **App Folders**, and native Android **`AppWidgetHost` Widgets** on right pages, shipped as an in-place upgradeable AOT release APK (`v0.2.0-wave2`).

**Architecture:** Extend Wave 1's `kotlinx.serialization` layout/settings models (`ignoreUnknownKeys = true`) with backward-compatible `folders`, `widgets`, and Catch Up fields so existing Pixel 10 Pro layouts upgrade with zero data loss. Keep all hot UI state isolated in Compose child scopes/GPU layers for locked 120Hz performance, persist the rolling 24h notification digest locally without KSP/Room build overhead (atomic JSON file + in-memory `PendingIntent` map in `GlowNotificationService`), and test all domain logic (classification, RSS/Atom parsing, folder/widget layout mutations, and ViewModel flows) via JUnit + Coroutines tests on GitHub Actions CI.

**Tech Stack:** Kotlin 2.0.21, Jetpack Compose BOM 2024.10.01, Material 3, Android `NotificationListenerService`, `AppWidgetHost` / `AppWidgetManager`, `XmlPullParser` + `HttpURLConnection`, DataStore Preferences, `kotlinx.serialization`, JUnit 4, `kotlinx-coroutines-test`, GitHub Actions CI (`testDebugUnitTest assembleRelease`).

**Spec:** `docs/superpowers/specs/2026-12-28-glow-android-launcher-design.md` (Section 7 — Wave 2 Roadmap) + user feedback requesting full-perimeter frosted glass glow.

## Global Constraints

- **Repository isolation:** All changes stay strictly inside `brittbrownfield/Glow_Launcher` (branch `feat/wave1-launcher` or follow-on `feat/wave2-launcher`). Never modify `brittbrownfield/Glow-tv`.
- **SDK & device target:** `minSdk = 34`, `targetSdk = 35`, `compileSdk = 35`, portrait Google Pixel 10 Pro (Android 14–16, OLED, 120Hz).
- **In-place APK upgrades:** Sign `release` builds with `signing/glow-debug.keystore` and increment `versionCode` (`8+`) so the user never has to uninstall.
- **No external OAuth/API keys:** Catch Up uses on-device `NotificationListenerService` + free public RSS/Atom feeds (no Microsoft Entra/OAuth or paid APIs).
- **No Work Profile:** Personal profile apps only (`Process.myUserHandle()`).
- **Standard Android app icons:** Never replace system app icons with custom glyphs.
- **120Hz Compose discipline:** Isolated sibling `graphicsLayer` backdrops, zero `BlurMaskFilter` re-rasterization during scroll, AOT release APK (`isDebuggable = false`).

## Review Focus

1. **Backward compatibility with Wave 1 persisted layouts:** Existing Wave 1 users have `gridSlots` on `page = 0` (Home) and `page = 1` (Page 2) with no `folders` or `widgets` keys; adding left-swipe Catch Up as pager index `0` must map logical Home page `0` cleanly without shifting or losing a single pinned icon.
2. **Stale or canceled `PendingIntent`s in Catch Up:** Clicking a Catch Up card whose original notification was dismissed or whose `PendingIntent` throws `CanceledException` must seamlessly fall back to launching the source app instead of crashing or silently doing nothing.
3. **Malformed, slow, or redirecting RSS/Atom feeds:** Unreachable feeds, invalid XML, HTML entities/tags in descriptions, or missing pubDates must never crash or block the main thread; partial feed success must still render healthy feeds cleanly.
4. **Folder dissolution & uninstall pruning:** Removing an app from a 2-app folder (or uninstalling it while not being replaced by Play Store) must dissolve the remaining single app back onto the grid slot cleanly, and never leave orphan empty folders or duplicate `appKey`s.
5. **`AppWidgetHost` ID lifecycle & Android 14–16 bind/configure flows:** Canceling widget bind or configuration must call `deleteAppWidgetId` to avoid leaking widget IDs; removing a widget or shrinking `rightPageCount` must deallocate widget IDs and never crash if a widget provider was uninstalled.

---

### Task 1: Full-Perimeter Frosted Glass Glow (`GlowBottomSheetPanel`)

**Files:**
- Modify: `app/src/main/java/com/glowlauncher/ui/components/GlowChrome.kt`
- Modify: `app/src/main/java/com/glowlauncher/ui/drawer/AllAppsOverlay.kt`

**Interfaces:**
- Consumes: `GlowTokens.OVERLAY_BORDER_ANIM_MS`
- Produces:
  - `GlowBottomSheetPanel(glowColorProvider: () -> Color, modifier: Modifier = Modifier, cornerRadius: Dp = 30.dp, contentPadding: PaddingValues = ..., content: @Composable ColumnScope.() -> Unit)` — full-perimeter glowing rounded frosted-glass panel (outer multi-layer bloom around all 4 corners + sides + luminous inner edge glow wash, GPU-cached in a sibling `graphicsLayer` RenderNode so internal scrolling never re-rasterizes `BlurMaskFilter`).

- [ ] **Step 1: Upgrade `GlowBottomSheetBackdrop` in `GlowChrome.kt`**
  - Replace the top-only `capPath` with a full-perimeter rounded-rect outer bloom (two-layer `BlurMaskFilter` at `28.dp` + `10.dp`, `Paint.Style.STROKE`) plus a subtle inner edge glow wash (`16.dp` inset stroke, `alpha = 0.28f`) around all 4 sides of `RoundedCornerShape(cornerRadius)`.
  - Keep `GlowBottomSheetBackdrop` in its isolated sibling `Box(Modifier.matchParentSize().graphicsLayer { clip = false })` so scrolling inside the foreground `Column` still costs 0ms of backdrop re-rasterization.
- [ ] **Step 2: Inset `AllAppsOverlay` cleanly (`6.dp` horizontal, `6.dp` bottom above nav bar)**
  - Add `padding(horizontal = 6.dp)` + `navigationBarsPadding().padding(top = 8.dp, bottom = 6.dp)` on the outer sheet container so all 4 glowing rounded edges and corners shine visibly around the entire frosted glass panel (matching Glow TV's signature floating glass frame while still sliding up smoothly from the bottom edge).
- [ ] **Step 3: Verify existing unit tests still compile/pass & commit**
  - Commit message: `feat: wrap full-perimeter OLED glow around entire frosted glass drawer panel`

---

### Task 2: Catch Up Data Engine (24h Notification Digest + RSS/Atom News Client)

**Files:**
- Create: `app/src/main/java/com/glowlauncher/model/CatchUpModels.kt`
- Create: `app/src/main/java/com/glowlauncher/domain/CatchUpClassifier.kt`
- Create: `app/src/main/java/com/glowlauncher/data/catchup/CatchUpDigestStore.kt`
- Create: `app/src/main/java/com/glowlauncher/data/catchup/RssNewsClient.kt`
- Modify: `app/src/main/java/com/glowlauncher/service/GlowNotificationService.kt`
- Modify: `app/src/main/java/com/glowlauncher/model/GlowSettings.kt`
- Test: `app/src/test/java/com/glowlauncher/domain/CatchUpClassifierTest.kt`
- Test: `app/src/test/java/com/glowlauncher/data/catchup/RssNewsClientTest.kt`

**Interfaces:**
- Produces:
  - `CatchUpCategory` (`ALL`, `WORK`, `SOCIAL`, `NEWS`, `OTHER`)
  - `@Serializable data class CatchUpItem(val id: String, val notificationKey: String, val packageName: String, val appLabel: String, val title: String, val body: String, val timestampMs: Long, val category: CatchUpCategory, val isCaughtUp: Boolean = false)`
  - `@Serializable data class NewsArticle(val id: String, val title: String, val summary: String, val linkUrl: String, val sourceName: String, val publishedAtMs: Long)`
  - `@Serializable data class RssFeedSource(val id: String, val name: String, val url: String, val enabled: Boolean = true)`
  - `CatchUpClassifier.classify(packageName: String, overrides: Map<String, CatchUpCategory> = emptyMap()): CatchUpCategory`
  - `CatchUpClassifier.upsertAndPrune(existing: List<CatchUpItem>, incoming: CatchUpItem, nowMs: Long, retentionMs: Long = 86_400_000L, maxItems: Int = 80): List<CatchUpItem>`
  - `CatchUpClassifier.markCaughtUp(items: List<CatchUpItem>, itemId: String): List<CatchUpItem>`
  - `CatchUpClassifier.markAllCaughtUp(items: List<CatchUpItem>, category: CatchUpCategory = CatchUpCategory.ALL): List<CatchUpItem>`
  - `CatchUpClassifier.summarizeUnread(items: List<CatchUpItem>): CatchUpSummary`
  - `RssNewsClient.parseFeedXml(xml: String, sourceName: String, nowMs: Long): List<NewsArticle>`
  - `RssNewsClient.fetchEnabledFeeds(feeds: List<RssFeedSource>, nowMs: Long): List<NewsArticle>`
  - `GlowNotificationService.catchUpItemsFlow: StateFlow<List<CatchUpItem>>`
  - `GlowNotificationService.openItemOrFallback(context: Context, item: CatchUpItem, launchAppFallback: (String) -> Boolean): Boolean`
  - `GlowNotificationService.markCaughtUp(itemId: String)` / `markAllCaughtUp(category: CatchUpCategory)`
  - `GlowSettings` additions (all with defaults): `catchUpEnabled: Boolean = true`, `rssFeeds: List<RssFeedSource> = DefaultRssFeeds.defaults`, `categoryOverrides: Map<String, CatchUpCategory> = emptyMap()`

- [ ] **Step 1: Write unit tests for `CatchUpClassifierTest` and `RssNewsClientTest`**
  - `CatchUpClassifierTest`: verifies Teams/Outlook/Gmail/Slack → `WORK`; Instagram/X/Reddit/Discord/Messages/WhatsApp → `SOCIAL`; user override wins; 24h expiry prunes old items; duplicate `notificationKey` updates in place without duplicating; `markCaughtUp` & `markAllCaughtUp(WORK)` only clear matching items; `summarizeUnread` counts Work vs Social accurately.
  - `RssNewsClientTest`: parses RSS 2.0 (`<item>`, `<title>`, `<link>`, `<description>`, `<pubDate>`), Atom (`<entry>`, `<link href="...">`, `<summary>`, `<updated>`), strips HTML tags & entities (`&amp;`, `&quot;`, `&#39;`), returns empty list cleanly on malformed XML without throwing, ignores unsafe non-`http(s)` links.
- [ ] **Step 2: Implement `CatchUpModels.kt`, `CatchUpClassifier.kt`, `CatchUpDigestStore.kt`, and `RssNewsClient.kt`**
  - `CatchUpDigestStore` persists rolling 24h items to `filesDir/catchup_digest.json` via temp-file atomic rename (`ignoreUnknownKeys = true`), pruning >24h entries on load and save.
  - `RssNewsClient` parses RSS 2.0 and Atom with a pure JVM XML helper (no Android framework dependency in `parseFeedXml` so unit tests run cleanly on JVM!), enforces 6s connect/read timeouts, limits max 10 items per feed, deduplicates by link, and sorts newest first.
  - Curated default RSS feeds (`DefaultRssFeeds.defaults`): NPR News, The Verge, Ars Technica, and AP Top News (all HTTPS, free, no keys, individually toggleable in Settings).
- [ ] **Step 3: Expand `GlowNotificationService.kt` for rolling 24h digest & `PendingIntent` retention**
  - On `onListenerConnected()` and `onNotificationPosted()`, capture clearable non-ongoing, non-summary, non-transport notifications into `CatchUpDigestStore`, store their `sbn.notification.contentIntent` in a bounded `ConcurrentHashMap<String, PendingIntent>`, and publish `catchUpItemsFlow`.
  - Provide `openItemOrFallback` that calls `pendingIntent.send()` inside `runCatching` and falls back to launching the package on `CanceledException` or missing intent (Review Focus #2).
- [ ] **Step 4: Commit**
  - Commit message: `feat: add rolling 24h Catch Up notification digest store, classifier, and RSS/Atom news client`

---

### Task 3: Left-Swipe "Catch Up" Frosted Panel (`Page -1`) & Home Adaptive Pill Ping

**Files:**
- Create: `app/src/main/java/com/glowlauncher/ui/catchup/CatchUpScreen.kt`
- Modify: `app/src/main/java/com/glowlauncher/ui/home/HomeScreen.kt`
- Modify: `app/src/main/java/com/glowlauncher/MainActivity.kt`
- Modify: `app/src/main/java/com/glowlauncher/LauncherViewModel.kt`
- Modify: `app/src/main/java/com/glowlauncher/ui/home/LauncherUiState.kt`

**Interfaces:**
- Consumes: `GlowBottomSheetPanel`, `CatchUpItem`, `NewsArticle`, `CatchUpCategory`, `CatchUpSummary`
- Produces:
  - `CatchUpScreen(uiState, iconProvider, onSelectCategory, onOpenItem, onMarkCaughtUp, onMarkAllCaughtUp, onOpenArticle, onRefreshNews, onOpenNotificationAccess, onReturnHome, modifier)`
  - Logical page mapping helper in `HomeScreen` / `MainActivity`: when `catchUpEnabled` is true, `pagerIndex = 0` is Catch Up, `pagerIndex = 1` is logical Home page `0`, `pagerIndex = 2..` are logical Right Pages `1..N` (preserves 100% of Wave 1 `GridSlot.page` indices!).
  - Home button / Back gesture on Catch Up smoothly returns to logical Home page (`homePagerIndex`).

- [ ] **Step 1: Build `CatchUpScreen.kt`**
  - Renders inside the full-perimeter glowing frosted `GlowBottomSheetPanel` (glow color dynamically matches the selected tab or latest unread item's brand color: indigo for Work, rose/cyan for Social, amber/emerald for News).
  - Top bar: `"Catch Up"` title + unread count subtitle + refresh News icon button + `"Clear all"` checkmark pill.
  - Filter chip row (`All`, `Work`, `Social`, `News`) with live unread counts.
  - Guided 1-tap frosted prompt card if `Notification Access` is not yet enabled (with direct button to Notification Access settings + reminder that News cards already work).
  - Scrollable `LazyColumn` of frosted glass cards:
    - Notification cards (app icon, app name + relative timestamp, bold title, 2-line preview, brand-colored left glow bar, tap card to open via `openItemOrFallback`, tap `✓` button to mark caught up).
    - News cards (source pill + relative timestamp, bold headline, 2-line summary, tap to open article in browser via `Intent.ACTION_VIEW`).
  - Clean empty state (`"You're all caught up ✨"`).
- [ ] **Step 2: Wire `CatchUpScreen` as the left swipe page (`pagerIndex = 0`) + Home Adaptive Pill Ping**
  - Update `MainActivity` pager count & initial page (`homePagerIndex = if (catchUpEnabled) 1 else 0`, `pageCount = homePagerIndex + 1 + rightPageCount`), ensuring `onNewIntent` (Home button) and `BackHandler` return to `homePagerIndex`, and `applyOverlayBlur` blurs the wallpaper cleanly when settled on Catch Up!
  - Smoothly fade/translate the persistent bottom Dock out as the pager scrolls toward Catch Up (`pagerState.currentPage == 0`), keeping the Catch Up panel full-height and uncluttered.
  - In `HomeScreen`'s `AdaptiveHeader`, when `nowPlaying == null` and `catchUpSummary.totalUnread > 0`, show a sleek compact frosted **Catch Up ping pill** (e.g., `"3 Work · 2 Social to catch up"`) glowing in the latest unread app's color; tapping it smoothly swipes left to Catch Up!
- [ ] **Step 3: Commit**
  - Commit message: `feat: add left-swipe Catch Up frosted panel and Home adaptive ping pill`

---

### Task 4: Frosted App Folders (Drop-to-Create, Folder Modal, Rename & Prune)

**Files:**
- Modify: `app/src/main/java/com/glowlauncher/model/GridSlot.kt`
- Modify: `app/src/main/java/com/glowlauncher/domain/LayoutStateReducer.kt`
- Create: `app/src/main/java/com/glowlauncher/ui/components/GlowFolderTile.kt`
- Create: `app/src/main/java/com/glowlauncher/ui/components/GlowFolderModal.kt`
- Modify: `app/src/main/java/com/glowlauncher/ui/home/HomeScreen.kt`
- Modify: `app/src/main/java/com/glowlauncher/LauncherViewModel.kt`
- Modify: `app/src/main/java/com/glowlauncher/MainActivity.kt`
- Test: `app/src/test/java/com/glowlauncher/domain/LayoutStateReducerTest.kt`

**Interfaces:**
- Produces:
  - `@Serializable data class AppFolder(val id: String, val name: String, val page: Int, val col: Int, val row: Int, val appKeys: List<String>)`
  - `LauncherLayoutState.folders: List<AppFolder> = emptyList()`
  - `LayoutStateReducer.createFolderFromDrop(state, source, targetSlot, folderId, defaultName = "Folder"): LauncherLayoutState`
  - `LayoutStateReducer.addAppToFolder(state, source, folderId): LauncherLayoutState`
  - `LayoutStateReducer.removeAppFromFolder(state, folderId, appKey, moveToGrid: Boolean = false): LauncherLayoutState`
  - `LayoutStateReducer.renameFolder(state, folderId, newName): LauncherLayoutState`
  - `LayoutStateReducer.moveFolder(state, folderId, targetPage, targetCol, targetRow): LauncherLayoutState`
  - `LayoutStateReducer.pinnedKeys(state)` includes all `folder.appKeys` so foldered apps show `•` in All Apps and stay protected from premature uninstall pruning.
  - `LayoutStateReducer.pruneUninstalled(state, installedKeys)` removes uninstalled apps from folders and auto-dissolves any folder reduced to 1 app back into a regular `GridSlot` (or removes if 0).

- [ ] **Step 1: Write unit tests in `LayoutStateReducerTest.kt`**
  - Tests `createFolderFromDrop` (Grid→Grid & Dock→Grid), `addAppToFolder` (deduplicates if already inside), `removeAppFromFolder` (3→2 stays folder; 2→1 dissolves back to `GridSlot` at folder's `(page, col, row)`), `renameFolder`, `moveFolder` (swaps cleanly with occupied cell), `pruneUninstalled` (dissolves 1-app folder, drops 0-app folder), and `trimRightPages` (removes trimmed-page folders).
- [ ] **Step 2: Implement folder models & `LayoutStateReducer` mutations**
  - Update `GridSlot.kt` and `LayoutStateReducer.kt`; update `DragSource` with `DragSource.Folder(val folder: AppFolder)` and `DropTarget` with `DropTarget.FolderMerge(val targetSlot: GridSlot)` and `DropTarget.Folder(val folderId: String)`.
- [ ] **Step 3: Build `GlowFolderTile.kt` & `GlowFolderModal.kt` and wire drag-to-merge in `HomeScreen.kt`**
  - `GlowFolderTile`: frosted rounded-square 2×2 mini-icon preview (`56.dp`) with OLED halo tinted to its first app's brand color + aggregate unread count badge + folder label.
  - Dragging an app directly over the inner 60% center of another Home app shows a glowing folder-merge ring; dropping creates the folder! Dragging to an empty cell or outer swap zone swaps/moves as before; dragging onto an existing folder adds the app into it.
  - `GlowFolderModal`: centered full-perimeter glowing frosted overlay showing all apps inside the folder (4-column grid), tap title to edit/rename inline, tap app to launch, long-press app for `"Remove from folder"` / `"App Info"` / `"Uninstall"`, tap outside or Back to close.
- [ ] **Step 4: Commit**
  - Commit message: `feat: add drop-to-create frosted App Folders with rename, dissolve, and OLED halo`

---

### Task 5: Native Android Widgets (`AppWidgetHost`) on Right Pages

**Files:**
- Modify: `app/src/main/java/com/glowlauncher/model/GridSlot.kt`
- Modify: `app/src/main/java/com/glowlauncher/domain/LayoutStateReducer.kt`
- Create: `app/src/main/java/com/glowlauncher/data/widgets/GlowWidgetHostManager.kt`
- Create: `app/src/main/java/com/glowlauncher/ui/widgets/WidgetPickerOverlay.kt`
- Create: `app/src/main/java/com/glowlauncher/ui/widgets/GlowWidgetCard.kt`
- Modify: `app/src/main/java/com/glowlauncher/ui/home/HomeScreen.kt`
- Modify: `app/src/main/java/com/glowlauncher/MainActivity.kt`
- Modify: `app/src/main/java/com/glowlauncher/LauncherViewModel.kt`
- Test: `app/src/test/java/com/glowlauncher/domain/LayoutStateReducerTest.kt`

**Interfaces:**
- Produces:
  - `@Serializable data class WidgetSlot(val appWidgetId: Int, val providerPackage: String, val providerClass: String, val page: Int, val col: Int, val row: Int, val spanX: Int = 4, val spanY: Int = 2)`
  - `LauncherLayoutState.widgets: List<WidgetSlot> = emptyList()`
  - `LayoutStateReducer.addWidget(state, widget): LauncherLayoutState`
  - `LayoutStateReducer.resizeWidget(state, appWidgetId, spanX, spanY): LauncherLayoutState`
  - `LayoutStateReducer.removeWidget(state, appWidgetId): LauncherLayoutState`
  - `GlowWidgetHostManager(context: Context)`: `startListening()`, `stopListening()`, `allocateId()`, `deleteId(id)`, `loadInstalledProviders()`, `tryBindWidget(id, provider)`, `createBindIntent(id, provider)`, `createHostView(id, provider)`, `getAppWidgetInfo(id)`.

- [ ] **Step 1: Write unit tests for widget layout mutations in `LayoutStateReducerTest.kt`**
  - Verifies `addWidget`, `resizeWidget` (clamps `spanX` in `2..4`, `spanY` in `1..4`), `removeWidget`, and `trimRightPages` returning removed widget IDs (or pruning widgets on removed pages cleanly).
- [ ] **Step 2: Implement `WidgetSlot`, `LayoutStateReducer` widget helpers, and `GlowWidgetHostManager.kt`**
  - `GlowWidgetHostManager` uses `AppWidgetHost(appContext, HOST_ID)` (`HOST_ID = 1024`), registers `startListening()` in `MainActivity.onStart()` and `stopListening()` in `MainActivity.onStop()`, and caches `AppWidgetHostView`s cleanly per `appWidgetId`.
- [ ] **Step 3: Build `WidgetPickerOverlay.kt` & `GlowWidgetCard.kt` and wire bind/configure flows in `MainActivity.kt`**
  - `WidgetPickerOverlay`: full-perimeter glowing frosted overlay listing installed Android widgets grouped by app (searchable!), showing widget label + cell size (`4×2`, `2×2`, etc.).
  - Selecting a widget allocates an ID, attempts `bindAppWidgetIdIfAllowed`, launches `ACTION_APPWIDGET_BIND` via `ActivityResultLauncher` if permission is needed, then launches `provider.configure` if configured, and cleans up (`deleteId`) on cancel (Review Focus #5).
  - `GlowWidgetCard`: renders the live `AppWidgetHostView` via Compose `AndroidView` inside a subtle frosted rounded card (`24.dp` corners, faint white rim) on Right Pages (`page >= 1`), with a compact long-press/edit toolbar for height (`1–4` rows) and Remove (`deleteId` + `removeWidget`).
  - Add a subtle `"+ Add Widget"` frosted pill at the bottom of Right Pages (and an `"Add Widget"` button in Glow Settings).
- [ ] **Step 4: Commit**
  - Commit message: `feat: add native AppWidgetHost widget picker, hosting, resizing, and lifecycle cleanup`

---

### Task 6: Glow Settings Wave 2 Controls, Regression Tests, Whole-Branch Review & `v0.2.0-wave2` Release

**Files:**
- Modify: `app/src/main/java/com/glowlauncher/ui/settings/GlowSettingsOverlay.kt`
- Modify: `app/src/test/java/com/glowlauncher/LauncherViewModelTest.kt`
- Modify: `app/build.gradle.kts` (`versionCode = 8`, `versionName = "0.2.0-wave2"`)

- [ ] **Step 1: Add Wave 2 controls to `GlowSettingsOverlay.kt`**
  - New **Catch Up & News** section: toggle Catch Up left page on/off, toggle each RSS feed source on/off, add a custom RSS/Atom feed URL (validated `https://` or `http://`), and 1-tap Refresh News.
  - New **Widgets** quick action button (`Add Widget to Page 2`) right in the Pages section.
- [ ] **Step 2: Expand `LauncherViewModelTest.kt` for Wave 2 flows**
  - Test Catch Up unread summary + `markCaughtUp` / `markAllCaughtUp`, folder creation/rename/dissolution via ViewModel, and widget add/resize/remove via ViewModel.
- [ ] **Step 3: Push & verify GitHub Actions CI (`testDebugUnitTest assembleRelease`)**
  - Confirm all Wave 1 + Wave 2 unit tests and release APK build pass cleanly on CI.
- [ ] **Step 4: Run fresh `pro`-model whole-branch code review**
  - Dispatch a `research` subagent with `Model: "pro"` to audit the entire Wave 2 diff against the spec, `Review Focus`, thread safety, lifecycle leaks, and 120Hz Compose performance.
  - Fix every Critical/Important finding and re-verify green on CI.
- [ ] **Step 5: Tag & publish `v0.2.0-wave2` 1-Click Release APK**
  - Tag `v0.2.0-wave2`, push tag, verify CI publishes `Glow_Launcher-v0.2.0-wave2.apk`, and update the actionable 1-click download URL artifact.
