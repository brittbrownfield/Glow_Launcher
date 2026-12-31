package com.glowlauncher

import android.app.role.RoleManager
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.lifecycleScope
import com.glowlauncher.domain.BackupCodec
import com.glowlauncher.ui.settings.RestoreAsk
import com.glowlauncher.ui.setup.Disclosure
import com.glowlauncher.ui.setup.DisclosureAsk
import com.glowlauncher.ui.setup.SetupScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.glowlauncher.ui.theme.LocalOnGlass
import androidx.compose.runtime.CompositionLocalProvider
import com.glowlauncher.model.GameState
import com.glowlauncher.data.sports.EspnScores
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.glowlauncher.data.apps.InstalledAppsRepository
import com.glowlauncher.data.apps.UsageStatsEnricher
import com.glowlauncher.data.catchup.RssNewsRepository
import com.glowlauncher.data.prefs.GlowPreferencesRepository
import com.glowlauncher.data.weather.WeatherRepository
import com.glowlauncher.data.widgets.GlowWidgetHostManager
import com.glowlauncher.data.widgets.InstalledWidgetOption
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.GridSlot
import com.glowlauncher.model.WidgetSlot
import com.glowlauncher.service.GlowAccessibilityService
import com.glowlauncher.service.GlowNotificationService
import com.glowlauncher.data.search.DeviceSearch
import com.glowlauncher.data.search.ShortcutResult
import com.glowlauncher.model.iconChoice
import com.glowlauncher.ui.settings.IconPickerOverlay
import kotlinx.coroutines.flow.map
import com.glowlauncher.ui.components.AppActionSheet
import com.glowlauncher.ui.components.GlowFolderModal
import com.glowlauncher.ui.components.GlowWeatherCard
import com.glowlauncher.ui.drawer.AllAppsOverlay
import com.glowlauncher.ui.home.HomeScreen
import com.glowlauncher.ui.home.PermissionStatus
import com.glowlauncher.ui.settings.GlowSettingsOverlay
import com.glowlauncher.ui.widgets.WidgetPickerOverlay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    companion object {
        private const val REQ_WIDGET_CONFIGURE = 2048
        private const val KEY_PENDING_WIDGET_ID = "pending_widget_id"
        private const val KEY_PENDING_WIDGET_PROVIDER = "pending_widget_provider"
        private const val KEY_PENDING_WIDGET_SPAN_X = "pending_widget_span_x"
        private const val KEY_PENDING_WIDGET_SPAN_Y = "pending_widget_span_y"
        private const val KEY_PENDING_WIDGET_PAGE = "pending_widget_page"
    }

    private val homePressEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var currentLogicalPage: Int = 0
    private var lastAppliedBlurRadius: Int = 0

    private val widgetHostManager: GlowWidgetHostManager by lazy {
        GlowWidgetHostManager.getInstance(applicationContext)
    }
    private var pendingWidgetId: Int? = null
    private var pendingWidgetProvider: android.content.ComponentName? = null
    private var pendingWidgetSpanX: Int = 4
    private var pendingWidgetSpanY: Int = 2
    private var pendingWidgetPage: Int = 1

    private val viewModel: LauncherViewModel by viewModels {
        LauncherViewModel.Factory {
            val appCtx = applicationContext
            GlowNotificationService.ensureStoreInitialized(appCtx)
            val hostMgr = GlowWidgetHostManager.getInstance(appCtx)
            val prefs = GlowPreferencesRepository(appCtx)
            LauncherViewModel(
                appsSource = InstalledAppsRepository(appCtx, prefs.settingsFlow.map { it.iconChoice }),
                prefsStore = prefs,
                weatherSource = WeatherRepository(appCtx, prefs),
                unreadCountsFlow = GlowNotificationService.unreadCountsFlow,
                nowPlayingFlow = GlowNotificationService.nowPlayingFlow,
                catchUpItemsFlow = GlowNotificationService.catchUpItemsFlow,
                newsSource = RssNewsRepository(),
                onMarkCatchUpItem = GlowNotificationService::markCaughtUp,
                onMarkAllCatchUp = GlowNotificationService::markAllCaughtUp,
                onSyncCategoryOverrides = GlowNotificationService::updateCategoryOverrides,
                onWidgetsTrimmed = { ids -> ids.forEach { hostMgr.deleteId(it) } },
                reviveWidget = hostMgr::revive,
                usageStatsProvider = { apps -> UsageStatsEnricher.queryRecentRecords(appCtx, apps) },
                lastForegroundEventProvider = { UsageStatsEnricher.queryLastForegroundEvent(appCtx) }
            )
        }
    }

    private val homeRoleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    private val saveBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) lifecycleScope.launch {
            val raw = viewModel.exportBackup()
            val saved = withContext(Dispatchers.IO) {
                runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(raw.toByteArray()) } }.isSuccess
            }
            viewModel.say(if (saved) "Backup saved" else "Couldn't save the backup there")
        }
    }

    private val openBackupLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) lifecycleScope.launch {
            viewModel.offerBackup(
                withContext(Dispatchers.IO) {
                    runCatching {
                        contentResolver.openInputStream(uri)!!.use { it.readNBytes(BackupCodec.MAX_BYTES).decodeToString() }
                    }.getOrNull()
                }
            )
        }
    }

    private fun saveBackup() {
        runCatching { saveBackupLauncher.launch("Glow backup ${java.time.LocalDate.now()}.json") }
            .onFailure { viewModel.say("No app here can save files") }
    }

    /** Any file type: Drive and others don't always call the file JSON. */
    private fun pickBackup() {
        runCatching { openBackupLauncher.launch(arrayOf("*/*")) }.onFailure { viewModel.say("No app here can open files") }
    }

    /** Android's own "use as Home?" question, or the settings page where it isn't offered. */
    private fun requestHome() {
        val roles = getSystemService(RoleManager::class.java)
        val asked = roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME) &&
            runCatching { homeRoleLauncher.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME)) }.isSuccess
        if (!asked) openSystemSettings(Settings.ACTION_HOME_SETTINGS)
    }

    private val sideloaded: Boolean by lazy {
        runCatching { packageManager.getInstallSourceInfo(packageName).installingPackageName }.getOrNull() != "com.android.vending"
    }

    /** Called only once [disclosure] has been read and agreed to. */
    private fun turnOn(disclosure: Disclosure) = when (disclosure) {
        Disclosure.NOTIFICATIONS -> openSystemSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        Disclosure.ACCESSIBILITY -> openSystemSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        Disclosure.USAGE -> openSystemSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        Disclosure.LOCATION -> locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onResume(currentLogicalPage, readPermissionStatus())
        if (granted) viewModel.refreshWeather(force = true)
    }

    private val widgetBindLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = pendingWidgetId
        val provider = pendingWidgetProvider
        if (result.resultCode == Activity.RESULT_OK && id != null && provider != null) {
            proceedAfterWidgetBound(id, provider, pendingWidgetSpanX, pendingWidgetSpanY, pendingWidgetPage)
        } else {
            cancelPendingWidget()
        }
    }

    @Deprecated("Required for AppWidgetHost.startAppWidgetConfigureActivityForResult on Android 14-16")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_WIDGET_CONFIGURE) {
            val id = pendingWidgetId
            val provider = pendingWidgetProvider
            if (resultCode == Activity.RESULT_OK && id != null && provider != null) {
                finalizeWidgetPlacement(id, provider, pendingWidgetSpanX, pendingWidgetSpanY, pendingWidgetPage)
            } else {
                cancelPendingWidget()
            }
        }
    }

    private fun startWidgetBindFlow(option: InstalledWidgetOption, targetPage: Int) {
        cancelPendingWidget()
        val id = widgetHostManager.allocateId()
        pendingWidgetId = id
        pendingWidgetProvider = option.provider
        pendingWidgetSpanX = option.defaultSpanX
        pendingWidgetSpanY = option.defaultSpanY
        pendingWidgetPage = targetPage

        if (widgetHostManager.tryBindWidget(id, option.provider)) {
            proceedAfterWidgetBound(id, option.provider, option.defaultSpanX, option.defaultSpanY, targetPage)
        } else {
            val intent = widgetHostManager.createBindIntent(id, option.provider)
            runCatching { widgetBindLauncher.launch(intent) }.onFailure { cancelPendingWidget() }
        }
    }

    private fun proceedAfterWidgetBound(
        appWidgetId: Int,
        provider: android.content.ComponentName,
        spanX: Int,
        spanY: Int,
        targetPage: Int
    ) {
        val info = widgetHostManager.getAppWidgetInfo(appWidgetId) ?: widgetHostManager.findProviderInfo(provider)
        if (info?.configure != null) {
            val launched = runCatching {
                widgetHostManager.appWidgetHost.startAppWidgetConfigureActivityForResult(
                    this,
                    appWidgetId,
                    0,
                    REQ_WIDGET_CONFIGURE,
                    null
                )
                true
            }.getOrDefault(false)
            if (!launched) {
                finalizeWidgetPlacement(appWidgetId, provider, spanX, spanY, targetPage)
            }
        } else {
            finalizeWidgetPlacement(appWidgetId, provider, spanX, spanY, targetPage)
        }
    }

    private fun finalizeWidgetPlacement(
        appWidgetId: Int,
        provider: android.content.ComponentName,
        spanX: Int,
        spanY: Int,
        targetPage: Int
    ) {
        pendingWidgetId = null
        pendingWidgetProvider = null
        viewModel.addWidget(
            WidgetSlot(
                appWidgetId = appWidgetId,
                providerPackage = provider.packageName,
                providerClass = provider.className,
                page = targetPage.coerceAtLeast(1),
                spanX = spanX,
                spanY = spanY
            )
        )
    }

    private fun cancelPendingWidget() {
        pendingWidgetId?.let { widgetHostManager.deleteId(it) }
        pendingWidgetId = null
        pendingWidgetProvider = null
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                viewModel.onScreenOff()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingWidgetId?.let { outState.putInt(KEY_PENDING_WIDGET_ID, it) }
        pendingWidgetProvider?.let { outState.putString(KEY_PENDING_WIDGET_PROVIDER, it.flattenToString()) }
        outState.putInt(KEY_PENDING_WIDGET_SPAN_X, pendingWidgetSpanX)
        outState.putInt(KEY_PENDING_WIDGET_SPAN_Y, pendingWidgetSpanY)
        outState.putInt(KEY_PENDING_WIDGET_PAGE, pendingWidgetPage)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null && savedInstanceState.containsKey(KEY_PENDING_WIDGET_ID)) {
            pendingWidgetId = savedInstanceState.getInt(KEY_PENDING_WIDGET_ID)
            pendingWidgetProvider = savedInstanceState.getString(KEY_PENDING_WIDGET_PROVIDER)
                ?.let { android.content.ComponentName.unflattenFromString(it) }
            pendingWidgetSpanX = savedInstanceState.getInt(KEY_PENDING_WIDGET_SPAN_X, 4)
            pendingWidgetSpanY = savedInstanceState.getInt(KEY_PENDING_WIDGET_SPAN_Y, 2)
            pendingWidgetPage = savedInstanceState.getInt(KEY_PENDING_WIDGET_PAGE, 1)
        }
        GlowNotificationService.ensureStoreInitialized(applicationContext)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        registerReceiver(
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            Context.RECEIVER_NOT_EXPORTED
        )

        setContent {
            GlowLauncherRoot()
        }
    }

    override fun onStart() {
        super.onStart()
        widgetHostManager.startListening()
    }

    override fun onStop() {
        widgetHostManager.stopListening()
        super.onStop()
    }

    /** Keeps the island from repeating what Home is showing. */
    private var launcherResumed = false
    private var homeUncovered = true

    private fun publishScene() =
        com.glowlauncher.island.IslandHost.setLauncher(visible = launcherResumed, homeVisible = homeUncovered)

    override fun onPause() {
        launcherResumed = false
        publishScene()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        launcherResumed = true
        publishScene()
        viewModel.onResume(
            currentPage = currentLogicalPage,
            permissions = readPermissionStatus()
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        viewModel.closeAllOverlays()
        homePressEvents.tryEmit(Unit)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenOffReceiver) }
        widgetHostManager.clearViewCache()
        super.onDestroy()
    }

    private fun isCrossWindowBlurAvailable(): Boolean {
        return runCatching { windowManager.isCrossWindowBlurEnabled }.getOrDefault(false)
    }

    private fun applyOverlayBlur(enabled: Boolean) {
        val targetRadius = if (enabled && isCrossWindowBlurAvailable()) 96 else 0
        if (targetRadius == lastAppliedBlurRadius) return
        lastAppliedBlurRadius = targetRadius
        runCatching {
            val attrs = window.attributes
            attrs.blurBehindRadius = targetRadius
            if (targetRadius > 0) {
                attrs.flags = attrs.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            } else {
                attrs.flags = attrs.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
            }
            window.attributes = attrs
            window.setBackgroundBlurRadius(targetRadius)
        }
    }

    private fun readPermissionStatus(): PermissionStatus {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val defaultHomePkg = runCatching {
            packageManager.resolveActivity(
                homeIntent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )?.activityInfo?.packageName
        }.getOrNull()

        val locationGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        return PermissionStatus(
            isDefaultHome = defaultHomePkg == packageName,
            notificationAccessEnabled = GlowNotificationService.isEnabled(this),
            accessibilityEnabled = GlowAccessibilityService.isEnabled(this),
            usageAccessEnabled = UsageStatsEnricher.hasPermission(this),
            locationGranted = locationGranted
        )
    }

    private fun openSystemSettings(action: String) {
        runCatching {
            startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Pixel's "Wallpaper & style" when it's there, otherwise any wallpaper picker. */
    private fun openWallpaperPicker() {
        val base = Intent(Intent.ACTION_SET_WALLPAPER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pixel = Intent(base).setPackage("com.google.android.apps.wallpaper")
        val ok = runCatching { startActivity(pixel) }.isSuccess
        if (!ok) runCatching { startActivity(Intent.createChooser(base, "Wallpaper").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun openOwnAppInfo() {
        runCatching {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }

    private data class ActionSheetTarget(
        val app: AppEntry,
        val homeSlot: GridSlot? = null
    )

    /** Opens a weather app: Pixel Weather, then Google's weather page, then a web search. */
    private fun openWeatherApp() {
        val candidates = listOfNotNull(
            packageManager.getLaunchIntentForPackage("com.google.android.apps.weather"),
            Intent(Intent.ACTION_VIEW, Uri.parse("dynact://velour/weather/ProxyActivity")).setComponent(
                android.content.ComponentName(
                    "com.google.android.googlequicksearchbox",
                    "com.google.android.apps.gsa.velour.DynamicActivityTrampoline"
                )
            ),
            Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, "weather"),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=weather"))
        )
        for (intent in candidates) {
            val ok = runCatching {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            if (ok) return
        }
        viewModel.openWeatherSheet()
    }

    private fun openShortcut(app: AppEntry, shortcut: ShortcutResult) {
        if (DeviceSearch.startShortcut(this, shortcut)) viewModel.onAppOpened(app.key)
        else viewModel.say("${app.label} didn't open that shortcut")
    }

    private fun openUrl(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    @Composable
    private fun GlowLauncherRoot() {
        val uiState by viewModel.uiState.collectAsState()
        val scope = rememberCoroutineScope()
        val showSetup by viewModel.showSetup.collectAsState()
        val pendingBackup by viewModel.pendingBackup.collectAsState()
        val restoredCount by viewModel.restoredCount.collectAsState()
        var disclosure by rememberSaveable { mutableStateOf<Disclosure?>(null) }
        // Explains sensitive access before it's first given; once it's on, there's nothing left to agree to.
        fun openAccess(kind: Disclosure) {
            val on = with(uiState.permissions) {
                when (kind) {
                    Disclosure.NOTIFICATIONS -> notificationAccessEnabled
                    Disclosure.ACCESSIBILITY -> accessibilityEnabled
                    Disclosure.USAGE -> usageAccessEnabled
                    Disclosure.LOCATION -> locationGranted
                }
            }
            if (on) turnOn(kind) else disclosure = kind
        }
        val games by EspnScores.gamesFlow.collectAsState()

        // Calendar: on screen, every 2 minutes (keeps "in 15 min" honest) and whenever events change.
        LaunchedEffect(uiState.settings.showCalendar) {
            if (!uiState.settings.showCalendar) {
                com.glowlauncher.data.calendar.CalendarRepository.clear()
                return@LaunchedEffect
            }
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        scope.launch { com.glowlauncher.data.calendar.CalendarRepository.refresh(this@MainActivity) }
                    }
                }
                runCatching {
                    contentResolver.registerContentObserver(android.provider.CalendarContract.CONTENT_URI, true, observer)
                }
                try {
                    while (true) {
                        com.glowlauncher.data.calendar.CalendarRepository.refresh(this@MainActivity)
                        kotlinx.coroutines.delay(2 * 60_000L)
                    }
                } finally {
                    contentResolver.unregisterContentObserver(observer)
                }
            }
        }

        // Favorite-team scores: every minute while a game is live, every 15 minutes otherwise,
        // only while the launcher is on screen.
        // Day / night: Auto follows sunrise and sunset from the forecast (clock if it's stale).
        var themeTick by remember { mutableStateOf(0) }
        LaunchedEffect(Unit) {
            while (true) {
                kotlinx.coroutines.delay(60_000L)
                themeTick++
            }
        }
        val systemDark = (androidx.compose.ui.platform.LocalConfiguration.current.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val themeIsDay = remember(uiState.settings.themeMode, systemDark, themeTick) {
            when (uiState.settings.themeMode) {
                "day" -> true
                "night" -> false
                // Auto follows the phone's own dark theme (including its sunset schedule).
                else -> !systemDark
            }
        }
        SideEffect { com.glowlauncher.ui.theme.GlowTheme.isDay = themeIsDay }

        LaunchedEffect(uiState.settings.favoriteTeams) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    EspnScores.refresh(uiState.settings.favoriteTeams)
                    val anyLive = EspnScores.gamesFlow.value.any { it.state == GameState.LIVE }
                    kotlinx.coroutines.delay(if (anyLive) 60_000L else 15 * 60_000L)
                }
            }
        }
        val homePagerIndex = if (uiState.settings.catchUpEnabled) 1 else 0
        val pageCount = homePagerIndex + 1 + uiState.settings.rightPageCount
        val pagerState = rememberPagerState(initialPage = homePagerIndex, pageCount = { pageCount })
        var actionTarget by remember { mutableStateOf<ActionSheetTarget?>(null) }
        var iconTarget by remember { mutableStateOf<AppEntry?>(null) }
        var openFolderId by remember { mutableStateOf<String?>(null) }
        val openFolder = uiState.layout.folders.firstOrNull { it.id == openFolderId }
        var widgetPickerTargetPage by remember { mutableStateOf<Int?>(null) }
        var installedWidgets by remember { mutableStateOf<List<InstalledWidgetOption>>(emptyList()) }

        LaunchedEffect(widgetPickerTargetPage) {
            if (widgetPickerTargetPage != null) {
                installedWidgets = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    widgetHostManager.loadInstalledWidgets()
                }
            }
        }

        // Keep logical Home centered if the user toggles Catch Up on/off in Settings
        var lastCatchUpEnabled by remember { mutableStateOf(uiState.settings.catchUpEnabled) }
        LaunchedEffect(uiState.settings.catchUpEnabled) {
            if (lastCatchUpEnabled != uiState.settings.catchUpEnabled) {
                lastCatchUpEnabled = uiState.settings.catchUpEnabled
                pagerState.scrollToPage(homePagerIndex)
            }
        }

        // 0f = closed (off bottom edge), 1f = fully open — driven directly via GPU graphicsLayer!
        val drawerProgress = remember { Animatable(0f) }
        var containerHeightPx by remember { mutableFloatStateOf(4000f) }
        val drawerSpring = remember {
            spring<Float>(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium
            )
        }

        fun animateDrawerTo(open: Boolean, initialVelocity: Float = 0f) {
            scope.launch {
                val target = if (open) 1f else 0f
                val normalizedVel = (-initialVelocity / containerHeightPx.coerceAtLeast(1f)).coerceIn(-8f, 8f)
                drawerProgress.animateTo(
                    targetValue = target,
                    animationSpec = drawerSpring,
                    initialVelocity = normalizedVel
                )
                if (!open) {
                    viewModel.closeAllApps()
                }
            }
        }

        fun handleDrawerDragDelta(dyPx: Float) {
            val dragSpan = (containerHeightPx * 0.72f).coerceAtLeast(400f)
            val next = (drawerProgress.value - dyPx / dragSpan).coerceIn(0f, 1f)
            scope.launch {
                drawerProgress.snapTo(next)
            }
        }

        fun handleDrawerDragEnd(velocityY: Float) {
            val shouldOpen = when {
                velocityY < -500f -> true
                velocityY > 500f -> false
                else -> drawerProgress.value >= 0.25f
            }
            animateDrawerTo(shouldOpen, initialVelocity = velocityY)
        }

        // Sync drawer closed immediately if an app is launched from inside All Apps
        LaunchedEffect(uiState.showAllApps) {
            if (!uiState.showAllApps && drawerProgress.value > 0f && !drawerProgress.isRunning) {
                drawerProgress.snapTo(0f)
            }
        }

        LaunchedEffect(pagerState.currentPage, homePagerIndex) {
            currentLogicalPage = (pagerState.currentPage - homePagerIndex).coerceAtLeast(0)
            if (uiState.settings.catchUpEnabled && pagerState.currentPage == 0) {
                viewModel.refreshNews(force = false)
            }
        }

        LaunchedEffect(uiState.userMessage) {
            uiState.userMessage?.let { msg ->
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                viewModel.consumeUserMessage()
            }
        }

        LaunchedEffect(homePagerIndex) {
            homePressEvents.collect {
                actionTarget = null
                iconTarget = null
                openFolderId = null
                widgetPickerTargetPage = null
                if (drawerProgress.value > 0f) {
                    animateDrawerTo(false)
                }
                if (pagerState.currentPage != homePagerIndex) {
                    pagerState.animateScrollToPage(homePagerIndex)
                }
            }
        }

        val drawerOpenEnoughForBlur by remember { derivedStateOf { drawerProgress.value > 0.08f } }
        val isOnCatchUp = uiState.settings.catchUpEnabled && pagerState.currentPage == 0
        val blurNeeded = showSetup || disclosure != null || pendingBackup != null || drawerOpenEnoughForBlur || isOnCatchUp || openFolder != null || widgetPickerTargetPage != null || uiState.showSettings || uiState.showWeatherSheet || actionTarget != null || iconTarget != null
        val homeShowing = !blurNeeded && pagerState.currentPage == homePagerIndex
        SideEffect {
            homeUncovered = homeShowing
            publishScene()
        }
        // Anything set to "Island only" leaves Home, as long as the island is really running.
        val islandRunning by GlowAccessibilityService.isEnabledFlow.collectAsState()
        val homeUiState = remember(uiState, islandRunning) {
            val island = uiState.settings.island
            uiState.copy(
                nowPlaying = uiState.nowPlaying.takeIf { com.glowlauncher.domain.IslandPolicy.homeShowsMusic(island, islandRunning) },
                settings = uiState.settings.copy(
                    chargingGlow = uiState.settings.chargingGlow &&
                        com.glowlauncher.domain.IslandPolicy.homeShowsCharging(island, islandRunning)
                )
            )
        }
        val blurEnabled = remember(blurNeeded) { isCrossWindowBlurAvailable() }
        LaunchedEffect(blurNeeded) {
            applyOverlayBlur(blurNeeded)
        }

        var homeMenuAt by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
        BackHandler(enabled = true) {
            when {
                homeMenuAt != null -> homeMenuAt = null
                iconTarget != null -> iconTarget = null
                actionTarget != null -> actionTarget = null
                widgetPickerTargetPage != null -> widgetPickerTargetPage = null
                openFolder != null -> openFolderId = null
                uiState.showWeatherSheet -> viewModel.closeWeatherSheet()
                uiState.showSettings -> viewModel.closeSettings()
                drawerProgress.value > 0.02f -> animateDrawerTo(false)
                pagerState.currentPage != homePagerIndex -> scope.launch { pagerState.animateScrollToPage(homePagerIndex) }
                else -> Unit
            }
        }

        val progress = drawerProgress.value
        val homeBlurDp = if (uiState.showSettings) 22.dp else ((progress * 22f).toInt().coerceIn(0, 22)).dp

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    containerHeightPx = size.height.toFloat().coerceAtLeast(1f)
                }
        ) {
            HomeScreen(
                uiState = homeUiState,
                iconProvider = viewModel::getIconBitmap,
                pagerState = pagerState,
                widgetHostManager = widgetHostManager,
                onLaunchApp = viewModel::launchApp,
                onOpenFolder = { folder -> openFolderId = folder.id },
                onLongPressHomeApp = { app, slot -> actionTarget = ActionSheetTarget(app, slot) },
                onLongPressDockApp = { app -> actionTarget = ActionSheetTarget(app, null) },
                onDragDrop = viewModel::applyDragDrop,
                onDrawerDragDelta = ::handleDrawerDragDelta,
                onDrawerDragEnd = ::handleDrawerDragEnd,
                onTapAllAppsHandle = { animateDrawerTo(true) },
                onSwipeDownShade = {
                    val expanded = GlowAccessibilityService.expandNotificationShade()
                    if (!expanded) {
                        Toast.makeText(
                            this@MainActivity,
                            "Enable Glow gestures & island in Glow Settings (long-press wallpaper)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onUpdateSettings = viewModel::updateSettings,
                onDoubleTapSleep = {
                    if (!GlowAccessibilityService.lockScreen()) {
                        Toast.makeText(
                            this@MainActivity,
                            "Turn on Glow's accessibility service in Glow Settings to double-tap to sleep",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onLongPressWallpaper = { pos -> homeMenuAt = pos },
                onTogglePlayPause = { GlowNotificationService.togglePlayPause() },
                onWeatherClick = {
                    if (uiState.weather.snapshot == null) viewModel.openSettings() else openWeatherApp()
                },
                onRefreshWeather = {
                    if (uiState.weather.snapshot == null) {
                        viewModel.openSettings()
                    } else {
                        viewModel.refreshWeather(force = true)
                        openWeatherApp()
                    }
                },
                games = games,
                onOpenGame = { game -> openUrl(game.linkUrl.ifEmpty { "https://www.espn.com/" }) },
                onSelectCatchUpCategory = viewModel::selectCatchUpCategory,
                onOpenCatchUpItem = { item ->
                    val opened = GlowNotificationService.openItemOrFallback(
                        context = this@MainActivity,
                        item = item,
                        launchPackageFallback = viewModel::launchPackage
                    )
                    if (opened) {
                        viewModel.markCatchUpItemDone(item.id)
                    }
                },
                onMarkCatchUpItem = viewModel::markCatchUpItemDone,
                onMarkAllCatchUp = viewModel::markAllCatchUpDone,
                onOpenNewsArticle = { article ->
                    runCatching {
                        startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(article.linkUrl))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                },
                onRefreshNews = { viewModel.refreshNews(force = true) },
                onOpenNotificationAccess = { openAccess(Disclosure.NOTIFICATIONS) },
                onRequestAddWidget = { page -> widgetPickerTargetPage = page.coerceAtLeast(1) },
                onResizeWidget = viewModel::resizeWidget,
                onRemoveWidget = { id ->
                    widgetHostManager.deleteId(id)
                    viewModel.removeWidget(id)
                },
                modifier = Modifier
                    .blur(radius = homeBlurDp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                    .graphicsLayer {
                        val s = 1f - 0.035f * progress
                        scaleX = s
                        scaleY = s
                        alpha = if (uiState.showSettings || showSetup) 0f else (1f - progress * 0.45f).coerceIn(0f, 1f)
                    }
            )
            homeMenuAt?.let { at ->
                com.glowlauncher.ui.home.HomeLongPressMenu(
                    anchor = at,
                    onWallpaper = ::openWallpaperPicker,
                    onWidgets = {
                        if (uiState.settings.rightPageCount == 0) {
                            viewModel.updateSettings { it.copy(rightPageCount = 1) }
                        }
                        widgetPickerTargetPage = currentLogicalPage.coerceAtLeast(1)
                    },
                    onSettings = viewModel::openSettings,
                    onDismiss = { homeMenuAt = null }
                )
            }

            // Full-screen stationary darkening scrim (no harsh horizontal seam above the sheet!)
            if (progress > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = (progress * 0.38f).coerceIn(0f, 0.38f)))
                )
            }

            // Pre-mounted warm All Apps bottom sheet sliding cleanly 1-to-1 from bottom edge at 120Hz!
            CompositionLocalProvider(LocalOnGlass provides true) {
                AllAppsOverlay(
                    uiState = uiState,
                    iconProvider = viewModel::getIconBitmap,
                    onQueryChange = viewModel::updateSearchQuery,
                    onFocusApp = viewModel::focusDrawerApp,
                    onLaunchApp = { appKey ->
                        viewModel.launchApp(appKey)
                        scope.launch { drawerProgress.snapTo(0f) }
                    },
                    onLongPressApp = { app -> actionTarget = ActionSheetTarget(app, null) },
                    onDrawerDragDelta = ::handleDrawerDragDelta,
                    onDrawerDragEnd = ::handleDrawerDragEnd,
                    onOpenCatchUpItem = { item ->
                        val opened = GlowNotificationService.openItemOrFallback(
                            context = this@MainActivity,
                            item = item,
                            launchPackageFallback = viewModel::launchPackage
                        )
                        if (opened) viewModel.markCatchUpItemDone(item.id)
                    },
                    onOpenArticle = { article -> openUrl(article.linkUrl) },
                    onCloseDrawer = {
                        viewModel.updateSearchQuery("")
                        scope.launch { drawerProgress.snapTo(0f) }
                    },
                    isOpen = progress >= 0.98f,
                    modifier = Modifier.graphicsLayer {
                        translationY = (1f - progress) * containerHeightPx
                        alpha = if (progress <= 0.002f) 0f else 1f
                    }
                )
            }

            AnimatedVisibility(
                visible = uiState.showSettings,
                enter = fadeIn() + scaleIn(initialScale = 0.95f),
                exit = fadeOut() + scaleOut(targetScale = 0.96f)
            ) {
                GlowSettingsOverlay(
                    uiState = uiState,
                    blurEnabled = blurEnabled,
                    onUpdateSettings = viewModel::updateSettings,
                    onSearchCity = viewModel::searchCity,
                    onSelectCity = viewModel::selectCity,
                    onRequestLocationPermission = { openAccess(Disclosure.LOCATION) },
                    onOpenDefaultHomeSettings = { openSystemSettings(Settings.ACTION_HOME_SETTINGS) },
                    onOpenNotificationAccess = { openAccess(Disclosure.NOTIFICATIONS) },
                    onOpenAccessibilitySettings = { openAccess(Disclosure.ACCESSIBILITY) },
                    onOpenUsageAccess = { openAccess(Disclosure.USAGE) },
                    onOpenOwnAppInfo = ::openOwnAppInfo,
                    onToggleRssFeed = viewModel::toggleRssFeed,
                    onAddCustomRssFeed = viewModel::addCustomRssFeed,
                    onRemoveRssFeed = viewModel::removeRssFeed,
                    onOpenWidgetPicker = {
                        viewModel.closeSettings()
                        if (uiState.settings.rightPageCount == 0) {
                            viewModel.updateSettings { it.copy(rightPageCount = 1) }
                        }
                        widgetPickerTargetPage = currentLogicalPage.coerceAtLeast(1)
                    },
                    iconProvider = viewModel::getIconBitmap,
                    sideloaded = sideloaded,
                    onSaveBackup = ::saveBackup,
                    onRestoreBackup = ::pickBackup,
                    onReplaySetup = viewModel::replaySetup,
                    onDismiss = viewModel::closeSettings,
                    // The question on top is glass too, and would show the page through it.
                    modifier = Modifier.graphicsLayer { alpha = if (disclosure != null || pendingBackup != null) 0f else 1f }
                )
            }

            AnimatedVisibility(
                visible = uiState.showWeatherSheet,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = if (blurEnabled) 0.45f else 0.72f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = viewModel::closeWeatherSheet
                        )
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    GlowWeatherCard(
                        weather = uiState.weather.snapshot,
                        unit = uiState.settings.tempUnit,
                        isLoading = uiState.weather.isLoading,
                        onRefresh = { viewModel.refreshWeather(force = true) }
                    )
                }
            }

            openFolder?.let { folder ->
                CompositionLocalProvider(LocalOnGlass provides true) {
                    GlowFolderModal(
                        folder = folder,
                        uiState = uiState,
                        iconProvider = viewModel::getIconBitmap,
                        onLaunchApp = viewModel::launchApp,
                        onRenameFolder = { newName -> viewModel.renameFolder(folder.id, newName) },
                        onSetGlow = { argb -> viewModel.setFolderGlow(folder.id, argb) },
                        onSetShape = { shape -> viewModel.setFolderShape(folder.id, shape) },
                        onRemoveAppFromFolder = { appKey, moveToGrid ->
                            viewModel.removeAppFromFolder(folder.id, appKey, moveToGrid)
                        },
                        onOpenAppInfo = viewModel::openAppInfo,
                        onShortcut = ::openShortcut,
                        onChangeIcon = { openFolderId = null; iconTarget = it },
                        onDismiss = { openFolderId = null }
                    )
                }
            }

            widgetPickerTargetPage?.let { targetPage ->
                WidgetPickerOverlay(
                    widgets = installedWidgets,
                    targetPage = targetPage,
                    uiState = uiState,
                    iconProvider = viewModel::getIconBitmap,
                    onSelectWidget = { option ->
                        widgetPickerTargetPage = null
                        startWidgetBindFlow(option, targetPage)
                    },
                    onDismiss = { widgetPickerTargetPage = null }
                )
            }

            actionTarget?.let { target ->
                val app = target.app
                val glowColor = Color(uiState.glowColorsByKey[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB)
                val existingSlot = target.homeSlot ?: uiState.layout.gridSlots.firstOrNull { it.appKey == app.key }
                val existingFolder = uiState.layout.folders.firstOrNull { app.key in it.appKeys }
                val isPinnedHome = existingSlot != null || existingFolder != null
                val isPinnedDock = uiState.layout.dockSlots.any { it.appKey == app.key }

                AppActionSheet(
                    app = app,
                    glowColor = glowColor,
                    isPinnedHome = isPinnedHome,
                    isPinnedDock = isPinnedDock,
                    currentHomePage = existingSlot?.page ?: existingFolder?.page,
                    rightPageCount = uiState.settings.rightPageCount,
                    onShortcut = { openShortcut(app, it) },
                    onPinHome = { viewModel.togglePinHome(app.key, page = 0) },
                    onPinDock = { viewModel.togglePinDock(app.key) },
                    onMoveToPage = { page -> viewModel.moveAppToPage(app.key, page) },
                    onChangeIcon = { iconTarget = app },
                    onAppInfo = { viewModel.openAppInfo(app.packageName) },
                    onUninstall = { viewModel.requestUninstall(app.packageName) },
                    onDismiss = { actionTarget = null }
                )
            }

            iconTarget?.let { app ->
                IconPickerOverlay(
                    app = app,
                    glowColor = Color(uiState.glowColorsByKey[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB),
                    settings = uiState.settings,
                    currentIcon = viewModel.getIconBitmap(app.key),
                    onPick = { icon -> viewModel.setAppIcon(app.key, icon); iconTarget = null },
                    onDismiss = { iconTarget = null }
                )
            }

            AnimatedVisibility(visible = showSetup, enter = fadeIn(), exit = fadeOut() + scaleOut(targetScale = 0.96f)) {
                // Hidden, not gone, while a question is on top, so it comes back on the same page.
                Box(Modifier.graphicsLayer { alpha = if (disclosure != null || pendingBackup != null) 0f else 1f }) {
                    SetupScreen(
                        uiState = uiState,
                        blurEnabled = blurEnabled,
                        iconProvider = viewModel::getIconBitmap,
                        sideloaded = sideloaded,
                        restoredCount = restoredCount,
                        onUpdateSettings = viewModel::updateSettings,
                        onAgreed = ::turnOn,
                        onOpenUsage = { openAccess(Disclosure.USAGE) },
                        onRequestHome = ::requestHome,
                        onOpenAppInfo = ::openOwnAppInfo,
                        onRestore = ::pickBackup,
                        onFinish = viewModel::finishSetup
                    )
                }
            }

            disclosure?.let { kind ->
                DisclosureAsk(kind, onAgree = { disclosure = null; turnOn(kind) }, onDismiss = { disclosure = null })
            }
            pendingBackup?.let { backup ->
                RestoreAsk(backup, onRestore = viewModel::confirmRestore, onDismiss = viewModel::cancelRestore)
            }
        }
    }
}
