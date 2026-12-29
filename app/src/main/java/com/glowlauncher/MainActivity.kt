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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

    private lateinit var appsRepository: InstalledAppsRepository
    private val homePressEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var currentPagerPage: Int = 0

    private val viewModel: LauncherViewModel by viewModels {
        LauncherViewModel.Factory(
            appsSource = appsRepository,
            prefsStore = GlowPreferencesRepository(applicationContext),
            weatherSource = WeatherRepository(applicationContext),
            unreadCountsFlow = GlowNotificationService.unreadCountsFlow,
            nowPlayingFlow = GlowNotificationService.nowPlayingFlow,
            usageStatsProvider = { apps -> UsageStatsEnricher.queryRecentRecords(applicationContext, apps) },
            lastForegroundPackageProvider = { UsageStatsEnricher.queryLastForegroundPackage(applicationContext) }
        )
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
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
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)

        appsRepository = InstalledAppsRepository(applicationContext)
        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }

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
        appsRepository.unregister()
        super.onDestroy()
    }

    private fun applyOverlayBlur(enabled: Boolean) {
        runCatching {
            if (windowManager.isCrossWindowBlurEnabled) {
                window.setBackgroundBlurRadius(if (enabled) 72 else 0)
            }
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

        return PermissionStatus(
            isDefaultHome = defaultHomePkg == packageName,
            notificationAccessEnabled = GlowNotificationService.isEnabled(this),
            accessibilityEnabled = GlowAccessibilityService.isEnabled(this),
            usageAccessEnabled = UsageStatsEnricher.hasPermission(this)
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

        LaunchedEffect(pagerState.currentPage) {
            currentPagerPage = pagerState.currentPage
        }

        LaunchedEffect(Unit) {
            homePressEvents.collect {
                actionTarget = null
                if (pagerState.currentPage != 0) {
                    pagerState.animateScrollToPage(0)
                }
            }
        }

        // Toggle real Android compositor wallpaper blur when any floating overlay is open
        val overlayOpen = uiState.showAllApps || uiState.showSettings || uiState.showWeatherSheet || actionTarget != null
        LaunchedEffect(overlayOpen) {
            applyOverlayBlur(overlayOpen)
        }

        // Back gesture hierarchy — never finishes Home Activity
        BackHandler(enabled = true) {
            when {
                actionTarget != null -> actionTarget = null
                uiState.showWeatherSheet -> viewModel.closeWeatherSheet()
                uiState.showSettings -> viewModel.closeSettings()
                uiState.showAllApps -> viewModel.closeAllApps()
                uiState.swapSourceSlot != null -> viewModel.cancelSwapMode()
                pagerState.currentPage != 0 -> scope.launch { pagerState.animateScrollToPage(0) }
                else -> Unit
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            HomeScreen(
                uiState = uiState,
                iconProvider = viewModel::getIconDrawable,
                pagerState = pagerState,
                onLaunchApp = viewModel::launchApp,
                onLongPressHomeApp = { app, slot -> actionTarget = ActionSheetTarget(app, slot) },
                onLongPressDockApp = { app -> actionTarget = ActionSheetTarget(app, null) },
                onSelectSwapTarget = viewModel::selectSwapTarget,
                onCancelSwap = viewModel::cancelSwapMode,
                onSwipeUpAllApps = viewModel::openAllApps,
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
                    if (uiState.settings.rightPageCount > 0 && uiState.settings.showPage2WeatherCard) {
                        scope.launch { pagerState.animateScrollToPage(1) }
                    } else {
                        viewModel.openWeatherSheet()
                    }
                },
                onRefreshWeather = { viewModel.refreshWeather(force = true) }
            )

            // Floating Frosted All Apps Overlay
            AnimatedVisibility(
                visible = uiState.showAllApps,
                enter = fadeIn() + scaleIn(initialScale = 0.94f),
                exit = fadeOut() + scaleOut(targetScale = 0.96f)
            ) {
                AllAppsOverlay(
                    uiState = uiState,
                    iconProvider = viewModel::getIconDrawable,
                    onQueryChange = viewModel::updateSearchQuery,
                    onFocusApp = viewModel::focusDrawerApp,
                    onLaunchApp = viewModel::launchApp,
                    onLongPressApp = { app -> actionTarget = ActionSheetTarget(app, null) },
                    onDismiss = viewModel::closeAllApps
                )
            }

            // Floating Frosted Glow Settings Overlay
            AnimatedVisibility(
                visible = uiState.showSettings,
                enter = fadeIn() + scaleIn(initialScale = 0.95f),
                exit = fadeOut() + scaleOut(targetScale = 0.96f)
            ) {
                GlowSettingsOverlay(
                    uiState = uiState,
                    onUpdateSettings = viewModel::updateSettings,
                    onSearchCity = viewModel::searchCity,
                    onSelectCity = viewModel::selectCity,
                    onOpenDefaultHomeSettings = { openSystemSettings(Settings.ACTION_HOME_SETTINGS) },
                    onOpenNotificationAccess = { openSystemSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
                    onOpenAccessibilitySettings = { openSystemSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS) },
                    onOpenUsageAccess = { openSystemSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS) },
                    onOpenOwnAppInfo = ::openOwnAppInfo,
                    onDismiss = viewModel::closeSettings
                )
            }

            // Expanded Frosted Weather Sheet (when Page 2 weather card is disabled)
            AnimatedVisibility(
                visible = uiState.showWeatherSheet,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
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

            // Long-press Frosted Context Menu
            actionTarget?.let { target ->
                val app = target.app
                val glowColor = Color(uiState.glowColorsByKey[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB)
                val isPinnedHome = uiState.layout.gridSlots.any { it.appKey == app.key }
                val isPinnedDock = uiState.layout.dockSlots.any { it.appKey == app.key }

                AppActionSheet(
                    app = app,
                    glowColor = glowColor,
                    isPinnedHome = isPinnedHome,
                    isPinnedDock = isPinnedDock,
                    rightPageCount = uiState.settings.rightPageCount,
                    onPinHome = { viewModel.togglePinHome(app.key, page = 0) },
                    onPinDock = { viewModel.togglePinDock(app.key) },
                    onStartSwap = target.homeSlot?.let { slot -> { viewModel.startSwapMode(slot) } },
                    onMoveToPage = { page -> viewModel.moveAppToPage(app.key, page) },
                    onAppInfo = { viewModel.openAppInfo(app.packageName) },
                    onUninstall = { viewModel.requestUninstall(app.packageName) },
                    onDismiss = { actionTarget = null }
                )
            }
        }
    }
}
