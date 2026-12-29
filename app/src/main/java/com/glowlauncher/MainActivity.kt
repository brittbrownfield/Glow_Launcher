package com.glowlauncher

import android.Manifest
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
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.GridSlot
import com.glowlauncher.service.GlowAccessibilityService
import com.glowlauncher.service.GlowNotificationService
import com.glowlauncher.ui.components.AppActionSheet
import com.glowlauncher.ui.components.GlowFolderModal
import com.glowlauncher.ui.components.GlowWeatherCard
import com.glowlauncher.ui.drawer.AllAppsOverlay
import com.glowlauncher.ui.home.HomeScreen
import com.glowlauncher.ui.home.PermissionStatus
import com.glowlauncher.ui.settings.GlowSettingsOverlay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val homePressEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var currentLogicalPage: Int = 0
    private var lastAppliedBlurRadius: Int = 0

    private val viewModel: LauncherViewModel by viewModels {
        LauncherViewModel.Factory {
            val appCtx = applicationContext
            GlowNotificationService.ensureStoreInitialized(appCtx)
            val prefs = GlowPreferencesRepository(appCtx)
            LauncherViewModel(
                appsSource = InstalledAppsRepository(appCtx),
                prefsStore = prefs,
                weatherSource = WeatherRepository(appCtx, prefs),
                unreadCountsFlow = GlowNotificationService.unreadCountsFlow,
                nowPlayingFlow = GlowNotificationService.nowPlayingFlow,
                catchUpItemsFlow = GlowNotificationService.catchUpItemsFlow,
                newsSource = RssNewsRepository(),
                onMarkCatchUpItem = GlowNotificationService::markCaughtUp,
                onMarkAllCatchUp = GlowNotificationService::markAllCaughtUp,
                onSyncCategoryOverrides = GlowNotificationService::updateCategoryOverrides,
                usageStatsProvider = { apps -> UsageStatsEnricher.queryRecentRecords(appCtx, apps) },
                lastForegroundEventProvider = { UsageStatsEnricher.queryLastForegroundEvent(appCtx) }
            )
        }
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onResume(currentLogicalPage, readPermissionStatus())
        if (granted) viewModel.refreshWeather(force = true)
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                viewModel.onScreenOff()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

    override fun onResume() {
        super.onResume()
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

    @Composable
    private fun GlowLauncherRoot() {
        val uiState by viewModel.uiState.collectAsState()
        val scope = rememberCoroutineScope()
        val homePagerIndex = if (uiState.settings.catchUpEnabled) 1 else 0
        val pageCount = homePagerIndex + 1 + uiState.settings.rightPageCount
        val pagerState = rememberPagerState(initialPage = homePagerIndex, pageCount = { pageCount })
        var actionTarget by remember { mutableStateOf<ActionSheetTarget?>(null) }
        var openFolderId by remember { mutableStateOf<String?>(null) }
        val openFolder = uiState.layout.folders.firstOrNull { it.id == openFolderId }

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
                openFolderId = null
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
        val blurNeeded = drawerOpenEnoughForBlur || isOnCatchUp || openFolder != null || uiState.showSettings || uiState.showWeatherSheet || actionTarget != null
        val blurEnabled = remember(blurNeeded) { isCrossWindowBlurAvailable() }
        LaunchedEffect(blurNeeded) {
            applyOverlayBlur(blurNeeded)
        }

        BackHandler(enabled = true) {
            when {
                actionTarget != null -> actionTarget = null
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
                uiState = uiState,
                iconProvider = viewModel::getIconBitmap,
                pagerState = pagerState,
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
                            "Enable Swipe-Down Shade in Glow Settings (long-press wallpaper)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onLongPressWallpaper = viewModel::openSettings,
                onTogglePlayPause = { GlowNotificationService.togglePlayPause() },
                onWeatherClick = {
                    if (uiState.weather.snapshot == null) {
                        viewModel.openSettings()
                    } else if (uiState.settings.rightPageCount > 0 && uiState.settings.showPage2WeatherCard) {
                        scope.launch { pagerState.animateScrollToPage(homePagerIndex + 1) }
                    } else {
                        viewModel.openWeatherSheet()
                    }
                },
                onRefreshWeather = {
                    if (uiState.weather.snapshot == null) {
                        viewModel.openSettings()
                    } else {
                        viewModel.refreshWeather(force = true)
                    }
                },
                onSelectCatchUpCategory = viewModel::selectCatchUpCategory,
                onOpenCatchUpItem = { item ->
                    val opened = GlowNotificationService.openItemOrFallback(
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
                onOpenNotificationAccess = { openSystemSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
                modifier = Modifier
                    .blur(radius = homeBlurDp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                    .graphicsLayer {
                        val s = 1f - 0.035f * progress
                        scaleX = s
                        scaleY = s
                        alpha = if (uiState.showSettings) 0f else (1f - progress * 0.45f).coerceIn(0f, 1f)
                    }
            )

            // Full-screen stationary darkening scrim (no harsh horizontal seam above the sheet!)
            if (progress > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = (progress * 0.38f).coerceIn(0f, 0.38f)))
                )
            }

            // Pre-mounted warm All Apps bottom sheet sliding cleanly 1-to-1 from bottom edge at 120Hz!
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
                modifier = Modifier.graphicsLayer {
                    translationY = (1f - progress) * containerHeightPx
                    alpha = if (progress <= 0.002f) 0f else 1f
                }
            )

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
                    onRequestLocationPermission = {
                        locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    },
                    onOpenDefaultHomeSettings = { openSystemSettings(Settings.ACTION_HOME_SETTINGS) },
                    onOpenNotificationAccess = { openSystemSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
                    onOpenAccessibilitySettings = { openSystemSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS) },
                    onOpenUsageAccess = { openSystemSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS) },
                    onOpenOwnAppInfo = ::openOwnAppInfo,
                    onDismiss = viewModel::closeSettings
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
                GlowFolderModal(
                    folder = folder,
                    uiState = uiState,
                    iconProvider = viewModel::getIconBitmap,
                    onLaunchApp = viewModel::launchApp,
                    onRenameFolder = { newName -> viewModel.renameFolder(folder.id, newName) },
                    onRemoveAppFromFolder = { appKey, moveToGrid ->
                        viewModel.removeAppFromFolder(folder.id, appKey, moveToGrid)
                    },
                    onOpenAppInfo = viewModel::openAppInfo,
                    onDismiss = { openFolderId = null }
                )
            }

            actionTarget?.let { target ->
                val app = target.app
                val glowColor = Color(uiState.glowColorsByKey[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB)
                val existingSlot = target.homeSlot ?: uiState.layout.gridSlots.firstOrNull { it.appKey == app.key }
                val isPinnedHome = existingSlot != null
                val isPinnedDock = uiState.layout.dockSlots.any { it.appKey == app.key }

                AppActionSheet(
                    app = app,
                    glowColor = glowColor,
                    isPinnedHome = isPinnedHome,
                    isPinnedDock = isPinnedDock,
                    currentHomePage = existingSlot?.page,
                    rightPageCount = uiState.settings.rightPageCount,
                    onPinHome = { viewModel.togglePinHome(app.key, page = 0) },
                    onPinDock = { viewModel.togglePinDock(app.key) },
                    onMoveToPage = { page -> viewModel.moveAppToPage(app.key, page) },
                    onAppInfo = { viewModel.openAppInfo(app.packageName) },
                    onUninstall = { viewModel.requestUninstall(app.packageName) },
                    onDismiss = { actionTarget = null }
                )
            }
        }
    }
}
