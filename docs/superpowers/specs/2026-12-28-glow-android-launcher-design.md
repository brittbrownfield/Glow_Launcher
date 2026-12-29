# Glow_Launcher (Android) — Design Document

**Date:** 2026-12-28  
**Repository:** New standalone GitHub repository `brittbrownfield/Glow_Launcher` (**Public**, separate from `Glow-tv`)  
**Target Device:** Google Pixel 10 Pro (Android 14–16, portrait, OLED, 120Hz, gesture navigation)  
**Delivery Model:** Phased Native Build — **Wave 1** (Core Daily-Driver APK first) → **Wave 2** (Catch Up, Widgets, Drag-and-Drop & Folders)

---

## 1. Intent & Why

The user runs **Glow TV** on Google TV — characterized by a calm, wallpaper-first layout, translucent frosted-glass pills, floating frosted-glass overlay panels wrapped in dynamic glowing rounded borders, and per-app color halos.

On their daily phone (a **Pixel 10 Pro** currently running stock Pixel Launcher), their layout is already minimal (weather pill, bottom 4×4 app grid, Google Discover on the left, and a second 4×4 + large weather page on the right), but stock Android feels flat and visually disconnected from their Glow aesthetic.

**Glow_Launcher** brings Glow TV's frosted-glass and living-glow visual identity natively to Android phones — redesigned for touch rather than porting TV-only chrome.

---

## 2. Goals, Non-Goals & Anti-Goals

### Goals
- **Authentic Glow visual language on OLED:** Wallpaper-first Home screen, frosted-glass pills, floating frosted-glass overlay panels with dynamic glowing rounded borders, and refined per-app colored halos.
- **Standard Android app icons:** Render each installed app's real system/adaptive icon via `LauncherApps` / `PackageManager` (never replace icons with custom stylized glyphs), extracting each app's brand color automatically for its halo.
- **Persistent bottom dock:** Dedicated dock along the bottom for core daily apps (Phone, Messages/Texts, Chrome, Camera, etc.), anchored below the main 4×4 home grid across Home and Right Pages.
- **Creative, non-redundant Home header:** Frosted-glass Weather + Clock pill that adapts for Now Playing media or Catch Up pings — intentionally omitting Glow TV's `All apps` and `Settings` pills since Android provides swipe-up All Apps and pull-down Quick Settings.
- **Fast phone-native All Apps drawer:** Swipe-up floating frosted panel with a live frosted search bar, **8 Suggested / Recently Used** apps on top, and an **A–Z alphabetical grid** below with a right-edge letter scrubber and `•` indicators for Home/Dock-pinned apps.
- **Optional right pages:** Swipe right for additional pages (4×4 grids + built-in frosted Glow Weather card in Wave 1; standard Android widgets in Wave 2).
- **Mid-screen swipe-down for notifications:** Pull down anywhere on empty Home space to expand the Android notification shade (via an optional `AccessibilityService` with guided setup).
- **Left-swipe "Catch Up" screen (Wave 2):** Replace Google Discover with a Glow-styled frosted panel pulling live + recent notifications from Teams, Email, and Social via `NotificationListenerService`, plus curated RSS News cards.
- **Fast path to real device testing:** Ship Wave 1 as an installable APK early so halo feel and ergonomics can be validated on Pixel 10 Pro OLED hardware before Wave 2 is built.

### Non-Goals
- No TV "Trending Now" media discovery page.
- No unofficial Google Discover companion bridge APK.
- No custom icon pack engine or glyph replacement in v1.
- No Android Work Profile (managed profile) support — all user apps (including Teams/Outlook) are installed in the personal profile from the Play Store.
- No tablet, foldable, or landscape layouts in v1 (portrait Pixel 10 Pro first).
- No Play Store release pipeline in v1 (direct sideload APK + GitHub Actions artifact).

### Anti-Goals (Failure Modes to Avoid)
- **Rainbow visual clutter:** Idle halos must never look garish or loud. Default to whisper-soft diffused OLED underglows (`Subtle`), with an intensity control (`Subtle` / `Medium` / `Vivid`) and brighter emphasis reserved for real signals (unread notifications, brief return-home flare).
- **Sluggishness or jank:** Must stay smooth at 120Hz; icon bitmaps, extracted palette colors, and app lists are cached off the main thread.
- **Fragile corporate logins:** Catch Up must not require Microsoft Entra/OAuth app registration or paid social APIs.

---

## 3. Approaches Considered

| Approach | Summary | Trade-offs |
|---|---|---|
| **1. Native Kotlin + Jetpack Compose — Phased Build *(Selected)*** | Standalone Android launcher (`CATEGORY_HOME`) in `Glow_Launcher` built with Kotlin + Jetpack Compose. **Wave 1** ships Home (adaptive frosted pill, 4×4 grid, persistent bottom dock, refined halos + intensity tuning, mid-screen shade swipe), optional right pages (built-in frosted Glow Weather card), and the frosted All Apps drawer (Search + 8 Suggested + A–Z). **Wave 2** layers on Left Catch Up, `AppWidgetHost`, drag-and-drop rearranging, and App Folders. | Cleanest 120Hz performance, exact control over frosted glass & glowing borders, and gets a real APK onto Pixel 10 Pro quickly while keeping clean schema seams for Wave 2. |
| **2. Native Kotlin + Jetpack Compose — Full v1 All at Once** | Same stack, building Home, All Apps, Catch Up, Widgets, Drag-and-Drop, and Folders before first install. | Everything arrives at once, but delays hands-on OLED visual validation on the Pixel 10 Pro. |
| **3. Fork an Open-Source Launcher (Lawnchair / Launcher3)** | Restyle AOSP Launcher3 / Lawnchair into Glow. | Huge, rigid codebase; far slower to reshape into floating glowing frosted-glass panels and a custom Catch Up feed than building cleanly in Compose. |

**Decision:** **Approach 1 (Native Kotlin + Jetpack Compose — Phased Build)** in a new separate repository `brittbrownfield/Glow_Launcher`.

---

## 4. Platform Constraints & Architectural Calls

- **SDK & Build Environment:** `minSdk = 34` (Android 14+, tailored for Pixel 10 Pro), `targetSdk = 35`, `compileSdk = 36`, Kotlin + Jetpack Compose + Material 3, Gradle 8.8, OpenJDK 21. *(Planning scope for initial implementation plan: **Wave 1** with clean architectural seams for Wave 2; Wave 2 gets its own follow-on plan once Wave 1 is validated on device.)*
- **Wallpaper & Frosted Glass Strategy *(Builder/Architect Call)*:**
  - Launcher Activity uses `android:windowShowWallpaper="true"` with a transparent window so the user's real Pixel static or live wallpaper shows naturally behind Home.
  - Because Android 14–16 does not allow selective real-time blur of live wallpaper frames behind individual Compose cards, **Home & Page 2 pills/cards** use crisp **translucent tinted glass + white rim + top inner highlight + ambient outer glow** (visually faithful on OLED wallpapers and 100% compatible with Pixel live wallpapers).
  - **Full-screen overlays** (All Apps, Catch Up, Glow Settings) apply **real Android compositor blur** (`Window.setBackgroundBlurRadius`) over the live wallpaper, with a clean dark translucent scrim fallback if system blur is disabled.
- **Standard Icons & Brand Glow Extraction:**
  - Load real system/adaptive icons via `LauncherApps.getActivityList(null, Process.myUserHandle())` (personal profile).
  - Extract dominant/vibrant glow colors asynchronously via AndroidX `Palette`, cached locally per `(packageName, versionCode)`.
  - Curated brand-color override table ensures white-background or monochrome icons still glow accurately (e.g., YouTube `#FF1F2D`, Gmail `#EA4335`, Netflix `#FF1F2D`, Hulu `#1CE783`, Teams `#818CF8`, Spotify `#1ED760`, Disney+ `#3F8BFF`, Plex `#E5A00D`, Instagram `#F43F5E`, Chrome `#38BDF8`, Messages `#3B82F6`, Phone `#22C55E`).
- **2D Grid Coordinate Schema from Day 1 *(Builder/Architect Call)*:**
  - Persist Home and Right Page slots with explicit `(page, col, row)` coordinates and `spanX`/`spanY` metadata from Wave 1 (even though Wave 1 uses 1×1 icons and Long-Press Pin/Move/Swap) so Wave 2 `AppWidgetHost` widgets, drag-and-drop, and folders drop in cleanly without a storage rewrite.
- **Weather Data (Zero API-Key Setup):**
  - Open-Meteo API (free, no key) + coarse location (`LocationManager` / `FusedLocationProviderClient`) with manual city fallback in Glow Settings, cached locally (~30 min refresh).
- **Unread Boost, Now Playing & Return-Home Flare *(Builder/Architect Call)*:**
  - Include a lightweight `GlowNotificationService` (`NotificationListenerService`) in Wave 1 solely for live per-package unread counts and `MediaSessionManager` Now Playing metadata (degrading cleanly if not granted), ready to expand into the Catch Up Room digest in Wave 2.
  - **Return-Home Flare:** Tracks launches from Glow locally by default (zero permissions; resets on `ACTION_SCREEN_OFF` / unlock to prevent false flares) and automatically upgrades to `UsageStatsManager.queryEvents()` if the user enables Usage Access. Returning from an unpinned app plays only a subtle brief screen-edge tint in that app's color.
- **Mid-Screen Swipe-Down Notification Shade:**
  - Implemented via a minimal, dedicated `GlowAccessibilityService` invoking `performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)` when swiping down on empty Home space.
  - Glow Settings includes a clear, guided step-by-step helper for Android 13–16's one-time **"Allow restricted settings"** toggle (required for sideloaded APKs before enabling Accessibility or Notification Access).

---

## 5. Visual Design Tokens (Validated in Interactive Mockup)

These tokens capture the exact visual look validated in `glow_phone_mockup.html` (which will also be copied into `design/glow_phone_mockup.html` in `Glow_Launcher` as visual reference):

### 5.1 Frosted Glass Pill (Top Adaptive Pill & Optional Frosted Dock Pill)
- **Surface:** Vertical gradient `rgba(255,255,255, 0.21)` → `rgba(255,255,255, 0.08)` over dark glass scrim.
- **Border:** `1.25dp` solid `rgba(255,255,255, 0.52)`, pill corner radius (`999dp` for compact pills, `20–24dp` for expanded Now Playing / Dock pill).
- **Highlight & Glow:** Subtle `1dp` top inner white highlight (`alpha 0.45`) + soft outer ambient glow (`~18dp` spread in wallpaper/weather/media accent at `alpha 0.35–0.60`).
- **Adaptive Header Composition:**
  - **Calm:** Frosted Weather + Date pill (`☾ 43° Clear | Mon, Dec 28`) above a clean light-weight clock (`44sp`).
  - **Now Playing (or Wave 2 Catch Up Ping):** Compact Weather/Clock pill on top row, with the glowing Now Playing card (Spotify/media accent border + icon + title/artist + play/pause) stacked cleanly `10dp` below it.

### 5.2 Floating Frosted Overlay Panel (All Apps, Wave 2 Catch Up, Settings)
- **Backdrop:** Real compositor wallpaper blur (`~24–32dp` blur radius) + dark tint scrim so white text stays crisp over any wallpaper.
- **Panel Frame:** Inset `12dp` from screen edges (respecting status/nav bar insets), `26dp` corner radius.
- **Surface:** Gradient `rgba(255,255,255, 0.14)` → `rgba(10,18,26, 0.46)`.
- **Signature Glow TV Multi-Layer Glowing Border:**
  - Crisp `1.5dp` white-tinted rim (`rgba(255,255,255, 0.72)`).
  - Inner glow wash (`~22dp` inset in `panelGlow` at `alpha 0.32`).
  - Two-layer outer bloom (`~18dp` at `alpha 0.85` + `~38dp` at `alpha 0.48` in `panelGlow`).
  - Color transitions smoothly over **`450ms`** ease-out whenever the active color changes.

### 5.3 Refined Per-App OLED Halos (Home Grid & Dock)
Rendered behind each standard Android icon via custom Compose radial/blurred glow canvas (`drawBehind` / `BlurMaskFilter` / `RenderEffect`), with **3 user-selectable presets**:

| Preset | Quiet App Halo | Unread Boost Halo | Return-Home / Press Flare |
|---|---|---|---|
| **Subtle *(Default)*** | Soft tight glow (`~7dp` blur, `alpha 0.36`) | Medium glow (`~14dp` blur, `alpha 0.72`) + glowing count pill | Bright bloom (`~24dp` blur, `alpha 0.90`) + `1.5dp` white rim + brief subtle screen-edge tint (~1.8s fade) |
| **Medium** | Balanced glow (`~12dp` blur, `alpha 0.56`) | Strong glow (`~18dp` blur, `alpha 0.86`) + glowing count pill | Same crisp flare |
| **Vivid** | Bold Glow TV halo (`~16dp` blur, `alpha 0.76`) | Vivid glow (`~22dp` blur, `alpha 0.95`) + glowing count pill | Same crisp flare |

---

## 6. Wave 1 Functional Specification

### 6.1 Navigation & Gestures
- **Horizontal Pager:**
  - **Page 0 (Home):** Wallpaper-first Home screen.
  - **Pages 1..N (Optional Right Pages):** Ships with Page 1 enabled (Frosted Glow Weather Card + 4×2 app slots); users can add/remove pages in Settings.
- **Swipe Up (from anywhere on Home or Dock):** Opens the **All Apps** frosted overlay. Back gesture or swipe down at top of list closes it.
- **Swipe Down (on empty Home space):** Expands Android's notification shade via `GlowAccessibilityService` (or nudges user to enable it if toggled on without permission).
- **Long-Press Empty Wallpaper:** Opens the frosted **Glow Settings** overlay.

### 6.2 Home Screen & Persistent Dock
- **Top Zone:** Adaptive Frosted Glass Pill (Weather + Clock at rest; stacks compact Now Playing pill when media is active). Tapping weather opens an expanded frosted Weather sheet (or jumps to Page 2).
- **Middle Zone:** Open wallpaper breathing room.
- **4×4 Home App Grid:** 16 slots (`(page=0, col=0..3, row=0..3)`) displaying standard Android app icons, labels, refined per-app OLED halos, Unread Boost badges, Return-Home Flare, and an optional **Frosted Grid Tray** toggle.
- **Persistent Bottom Dock:** Fixed beneath the horizontal pager (stays visible on Home and Right Pages) above gesture-nav insets.
  - Default **4 slots** (configurable `4` or `5` in Settings), auto-seeded on first launch with the device's default **Phone**, **Messages/Texts**, **Browser**, and **Camera** apps.
  - Standard Android app icons (no labels by default, toggleable) with refined OLED halos, optionally wrapped in a sleek **Frosted Dock Pill** (default on — matching the top frosted pill aesthetic).

### 6.3 All Apps Overlay (Swipe Up)
- **Header:** Compact grid icon + `All apps · <count>` + subtle `Hold to pin` hint.
- **Frosted Search Bar:** Live instant filter; smoothly cross-fades the panel's glowing border to the top matching app's brand color. IME Done/Go launches the top match.
- **Suggested / Recently Used (8 Apps):** 2 rows × 4 columns at the top ranked by recency + launch frequency (local launch history immediately; optionally enriched by `UsageStatsManager`). Hidden while searching.
- **All Apps (A–Z Alphabetical Grid):** 4-column alphabetical grid below a thin divider. Home/Dock-pinned apps display a `•` dot prefix on their label.
- **Right-Edge A–Z Fast-Scrubber Rail:** Tap or drag a letter to jump directly to that letter and shift the panel border glow to its first app.
- **Default Panel Glow:** Starts on the `#1` most recently used app's color; updates smoothly on search, A–Z scrub, or long-press.

### 6.4 Icon Long-Press Actions (Wave 1)
Long-pressing any icon in Home, Dock, or All Apps illuminates the icon/panel in that app's glow color and opens a compact frosted context menu:
- `Pin to Home` / `Remove from Home`
- `Pin to Dock` / `Remove from Dock`
- `Swap Position` / `Move to Page 2` (clean tap-target swap mode for Wave 1 rearranging)
- `App Info` / `Uninstall`

### 6.5 Glow Settings Overlay (Long-Press Empty Wallpaper)
- **Appearance:** Halo Intensity (`Subtle` / `Medium` / `Vivid`), `Unread Notification Boost`, `Frosted Dock Pill`, `Frosted Home Grid Tray`, Dock Slots (`4` / `5`), Dock Labels toggle.
- **Weather:** Auto Location vs. Manual City search, `°F` / `°C`.
- **Pages:** Add/remove right pages, toggle built-in Frosted Glow Weather Card on Page 2.
- **Permissions & Setup:** Status badges + one-tap launchers for **Default Home App**, **Notification Access** (Unread Boost + Now Playing), **Accessibility Service** (Mid-Screen Swipe-Down, with "Allow restricted settings" hint), and **Usage Access** (smarter 8 Suggested apps).

---

## 7. Wave 2 Roadmap (After Wave 1 Validation on Pixel 10 Pro)

1. **Left-Swipe "Catch Up" Panel (Page `-1`):**
   - Floating frosted-glass panel with dynamic glowing border.
   - `GlowNotificationService` persists a rolling 24-hour on-device Room digest for Teams, Email, Messages, and Social notifications (grouped into `All`, `Work`, `Social`, `News` with customizable app-to-category mapping).
   - Lightweight Kotlin RSS/Atom reader for curated News cards.
   - Tap card to open source `PendingIntent` / app; tap checkmark to mark caught up; Home Adaptive Pill shows glowing Catch Up ping summary when unread items are waiting.
2. **Standard Android Widget Hosting (`AppWidgetHost`):** Add, resize, and remove Android widgets on Right Pages using the `(page, col, row, spanX, spanY)` grid schema already laid in Wave 1.
3. **Full Drag-and-Drop & App Folders:** Direct drag-and-drop across cells/pages/dock and drop-to-create frosted App Folders (with dynamic glow matching the folder's top/active app).

---

## 8. Left to the Builder

- Kotlin package structure, ViewModel/state architecture, and Gradle version catalog (`libs.versions.toml`).
- Exact Compose animation springs, icon bitmap LRU cache sizing, Room/DataStore persistence schemas, and Open-Meteo JSON parsing.
- Automated unit tests (8-Suggested ranking, color extraction + curated fallback, pin/swap state mutations, A–Z filtering/grouping) and a GitHub Actions workflow that builds and attaches a debug/signed installable `.apk` artifact on push.
