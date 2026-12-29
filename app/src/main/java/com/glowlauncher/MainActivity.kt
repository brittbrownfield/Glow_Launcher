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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.glowlauncher.data.apps.InstalledAppsRepository
import com.glowlauncher.data.apps.UsageStatsEnricher
import com.glowlauncher.data.prefs.GlowPreferencesRepository
import com.glowlauncher.data.weather.WeatherRepository
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.GridSlot
import com.glowlauncher.service.GlowAccessibilityService
import com.glowlauncher.service.GlowNotificationService
import com.glowlauncher.ui.components.AppActionSheet
import com.glowlauncher.ui.components.GlowWeatherCard
import com.glowlauncher.ui.drawer.AllAppsOverlay
import com.glowlauncher.ui.home.HomeScreen
import com.glowlauncher.ui.home.PermissionStatus
import com.glowlauncher.ui.settings.GlowSettingsOverlay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val homePressEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var currentPagerPage: Int = 0
    private var lastAppliedBlurRadius: Int = 0

    private val viewModel: LauncherViewModel by viewModels {
        LauncherViewModel.Factory {
            val appCtx = applicationContext
            val prefs = GlowPreferencesRepository(appCtx)
            LauncherViewModel(
                appsSource = InstalledAppsRepository(appCtx),
                prefsStore = prefs,
                weatherSource = WeatherRepository(appCtx, prefs),
                unreadCountsFlow = GlowNotificationService.unreadCountsFlow,
                nowPlayingFlow = GlowNotificationService.nowPlayingFlow,
                usageStatsProvider = { apps -> UsageStatsEnricher.queryRecentRecords(appCtx, apps) },
                lastForegroundEventProvider = { UsageStatsEnricher.queryLastForegroundEvent(appCtx) }
            )
        }
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onResume(currentPagerPage, readPermissionStatus())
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
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))

        setContent {
            GlowLauncherRoot()
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResume(
            currentPage = currentPagerPage,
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
        val targetRadius = if (enabled && isCrossWindowBlurAvailable()) 110 else 0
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
        val pageCount = 1 + uiState.settings.rightPageCount
        val pagerState = rememberPagerState(initialPage = 0, pageCount = { pageCount })
        var actionTarget by remember { mutableStateOf<ActionSheetTarget?>(null) }

        // Silky 120Hz finger-tracking progress for All Apps drawer (0f = Home, 1f = All Apps open)
        val drawerProgress = remember { Animatable(0f) }
        var containerHeightPx by remember { mutableFloatStateOf(2200f) }
        val drawerSpring = remember {
            spring<Float>(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        }

        fun animateDrawerTo(open: Boolean) {
            scope.launch {
                if (open) {
                    viewModel.openAllApps()
                    drawerProgress.animateTo(1f, drawerSpring)
                } else {
                    drawerProgress.animateTo(0f, drawerSpring)
                    viewModel.closeAllApps()
                }
            }
        }

        fun handleDrawerDragDelta(dyPx: Float) {
            val dragDistance = (containerHeightPx * 0.55f).coerceAtLeast(300f)
            val next = (drawerProgress.value - dyPx / dragDistance).coerceIn(0f, 1f)
            if (next > 0.01f && !uiState.showAllApps) {
                viewModel.openAllApps()
            }
            scope.launch {
                drawerProgress.snapTo(next)
            }
        }

        fun handleDrawerDragEnd(velocityY: Float) {
            val shouldOpen = when {
                velocityY < -450f -> true
                velocityY > 450f -> false
                else -> drawerProgress.value >= 0.30f
            }
            animateDrawerTo(shouldOpen)
        }

        // Keep drawerProgress synced when ViewModel closes overlays (e.g. launching an app)
        LaunchedEffect(uiState.showAllApps) {
            if (!uiState.showAllApps && drawerProgress.value > 0f) {
                drawerProgress.snapTo(0f)
            }
        }

        LaunchedEffect(pagerState.currentPage) {
            currentPagerPage = pagerState.currentPage
        }

        LaunchedEffect(uiState.userMessage) {
            uiState.userMessage?.let { msg ->
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                viewModel.consumeUserMessage()
            }
        }

        LaunchedEffect(Unit) {
            homePressEvents.collect {
                actionTarget = null
                if (drawerProgress.value > 0f) {
                    animateDrawerTo(false)
                }
                if (pagerState.currentPage != 0) {
                    pagerState.animateScrollToPage(0)
                }
            }
        }

        val drawerActive = drawerProgress.value > 0.02f
        val blurNeeded = drawerActive || uiState.showSettings || uiState.showWeatherSheet || actionTarget != null
        val blurEnabled = remember(blurNeeded) { isCrossWindowBlurAvailable() }
        LaunchedEffect(blurNeeded) {
            applyOverlayBlur(blurNeeded)
        }

        BackHandler(enabled = true) {
            when {
                actionTarget != null -> actionTarget = null
                uiState.showWeatherSheet -> viewModel.closeWeatherSheet()
                uiState.showSettings -> viewModel.closeSettings()
                drawerProgress.value > 0.02f || uiState.showAllApps -> animateDrawerTo(false)
                pagerState.currentPage != 0 -> scope.launch { pagerState.animateScrollToPage(0) }
                else -> Unit
            }
        }

        val progress = drawerProgress.value
        val homeVisualAlpha = when {
            uiState.showSettings -> 0f
            else -> (1f - progress * 1.25f).coerceIn(0f, 1f)
        }
        val homeVisualScale = 1f - 0.045f * progress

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
                        scope.launch { pagerState.animateScrollToPage(1) }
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
                modifier = Modifier.graphicsLayer {
                    alpha = homeVisualAlpha
                    scaleX = homeVisualScale
                    scaleY = homeVisualScale
                }
            )

            // Finger-tracking 120Hz All Apps Drawer
            if (progress > 0.002f) {
                AllAppsOverlay(
                    uiState = uiState,
                    iconProvider = viewModel::getIconBitmap,
                    blurEnabled = blurEnabled,
                    onQueryChange = viewModel::updateSearchQuery,
                    onFocusApp = viewModel::focusDrawerApp,
                    onLaunchApp = viewModel::launchApp,
                    onLongPressApp = { app -> actionTarget = ActionSheetTarget(app, null) },
                    onDrawerDragDelta = ::handleDrawerDragDelta,
                    onDrawerDragEnd = ::handleDrawerDragEnd,
                    modifier = Modifier.graphicsLayer {
                        translationY = (1f - progress) * containerHeightPx * 0.42f
                        alpha = (progress * 1.35f).coerceIn(0f, 1f)
                        val s = 0.96f + 0.04f * progress
                        scaleX = s
                        scaleY = s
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
