package com.glowlauncher.ui.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.zIndex
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.drawBehind
import com.glowlauncher.ui.theme.GlowTheme
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import com.glowlauncher.ui.widgets.CardEditOverlay
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.service.GlowNotificationService
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import com.glowlauncher.ui.components.chargeColor
import com.glowlauncher.ui.components.chargingGlow
import com.glowlauncher.ui.components.rememberBatteryState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import com.glowlauncher.data.calendar.CalendarRepository
import com.glowlauncher.data.calendar.CalendarEvent
import com.glowlauncher.ui.components.weatherGlowColor
import androidx.compose.animation.animateContentSize
import com.glowlauncher.data.sports.EspnScores
import com.glowlauncher.model.SportsLeagues
import com.glowlauncher.model.GameState
import com.glowlauncher.model.TeamGame
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.AnimatedContent
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import com.glowlauncher.R
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.data.weather.OpenMeteoClient
import com.glowlauncher.data.widgets.GlowWidgetHostManager
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.domain.DragSource
import com.glowlauncher.domain.DropTarget
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.AppFolder
import com.glowlauncher.model.CatchUpCategory
import com.glowlauncher.model.CatchUpItem
import com.glowlauncher.model.DockSlot
import com.glowlauncher.model.GridSlot
import com.glowlauncher.model.NewsArticle
import com.glowlauncher.model.NowPlayingState
import com.glowlauncher.ui.catchup.CatchUpScreen
import com.glowlauncher.ui.components.GlowAppTile
import com.glowlauncher.ui.components.GlowFolderTile
import com.glowlauncher.ui.components.GlowFrostedPill
import com.glowlauncher.ui.components.GlowFrostedTray
import com.glowlauncher.ui.components.GlowWeatherCard
import com.glowlauncher.ui.theme.GlowTokens
import com.glowlauncher.ui.widgets.GlowWidgetCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt

private data class ActiveDragSession(
    val source: DragSource,
    val app: AppEntry?,
    val folder: AppFolder?,
    val glowColor: Color,
    val fingerPosInRoot: Offset,
    val totalTravelPx: Float = 0f
)

@Composable
fun HomeScreen(
    uiState: LauncherUiState,
    iconProvider: (String) -> ImageBitmap?,
    pagerState: PagerState,
    widgetHostManager: GlowWidgetHostManager?,
    onLaunchApp: (String) -> Unit,
    onOpenFolder: (AppFolder) -> Unit,
    onLongPressHomeApp: (AppEntry, GridSlot) -> Unit,
    onLongPressDockApp: (AppEntry) -> Unit,
    onDragDrop: (DragSource, DropTarget) -> Unit,
    onDrawerDragDelta: (Float) -> Unit,
    onDrawerDragEnd: (Float) -> Unit,
    onTapAllAppsHandle: () -> Unit,
    onSwipeDownShade: () -> Unit,
    onDoubleTapSleep: () -> Unit = {},
    onUpdateSettings: ((GlowSettings) -> GlowSettings) -> Unit = {},
    onLongPressWallpaper: (Offset) -> Unit,
    games: List<TeamGame> = emptyList(),
    onOpenGame: (TeamGame) -> Unit = {},
    onTogglePlayPause: () -> Unit,
    onWeatherClick: () -> Unit,
    onRefreshWeather: () -> Unit,
    onSelectCatchUpCategory: (CatchUpCategory) -> Unit,
    onOpenCatchUpItem: (CatchUpItem) -> Unit,
    onMarkCatchUpItem: (String) -> Unit,
    onMarkAllCatchUp: (CatchUpCategory) -> Unit,
    onOpenNewsArticle: (NewsArticle) -> Unit,
    onRefreshNews: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onRequestAddWidget: (Int) -> Unit,
    onResizeWidget: (Int, Int, Int) -> Unit,
    onRemoveWidget: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var clockTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            clockTick = System.currentTimeMillis()
            delay(15_000L)
        }
    }

    val flareAlpha by animateFloatAsState(
        targetValue = if (uiState.flareEdgeColorArgb != null) 0.52f else 0f,
        animationSpec = tween(durationMillis = 420),
        label = "edgeFlareAlpha"
    )
    val flareColor = Color(uiState.flareEdgeColorArgb ?: BrandGlowColors.DEFAULT_GLOW_ARGB)

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val shadeSwipeThresholdPx = with(density) { 70.dp.toPx() }
    val dragMoveThresholdPx = with(density) { 14.dp.toPx() }

    val homePagerIndex = if (uiState.settings.catchUpEnabled) 1 else 0
    val isOnCatchUp = uiState.settings.catchUpEnabled && pagerState.currentPage == 0
    val isOnRightPage = pagerState.currentPage > homePagerIndex

    // Widget edit mode: long-press a right page to show Add Widget, resize and remove controls.
    var widgetEditMode by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState.currentPage) { widgetEditMode = false }

    // Screen-space hit-test registries for live direct drag-and-drop
    val gridCellBounds = remember { mutableStateMapOf<Triple<Int, Int, Int>, Rect>() }
    val dockSlotBounds = remember { mutableStateMapOf<Int, Rect>() }
    var activeDrag by remember { mutableStateOf<ActiveDragSession?>(null) }
    var rootWidthPx by remember { mutableFloatStateOf(1080f) }

    fun activeRowsForPage(logicalPage: Int): Int {
        if (logicalPage == 0) return 4
        val showWeather = logicalPage == 1 && uiState.settings.showPage2WeatherCard
        val hasWidgets = uiState.layout.widgets.any { it.page == logicalPage }
        return when {
            showWeather && hasWidgets -> 2
            showWeather || hasWidgets -> 3
            else -> 4
        }
    }

    fun findDropTarget(pos: Offset, source: DragSource?): DropTarget? {
        val currentLogicalPage = pagerState.currentPage - homePagerIndex
        if (currentLogicalPage < 0) return null
        val maxDockSlots = uiState.settings.dockSlotCount.coerceIn(4, 5)
        if (source !is DragSource.Folder) {
            dockSlotBounds.entries
                .filter { (idx, _) -> idx in 0 until maxDockSlots }
                .firstOrNull { (_, rect) -> rect.inflate(14f).contains(pos) }
                ?.let { return DropTarget.Dock(it.key) }
        }
        val maxRows = activeRowsForPage(currentLogicalPage)
        val cellHit = gridCellBounds.entries
            .filter { (key, _) -> key.first == currentLogicalPage && key.third in 0 until maxRows }
            .firstOrNull { (_, rect) -> rect.inflate(10f).contains(pos) }
            ?: return null

        val (page, col, row) = cellHit.key
        val rect = cellHit.value

        if (source != null && source !is DragSource.Folder) {
            val existingFolder = uiState.layout.folders.firstOrNull {
                it.page == page && it.col == col && it.row == row
            }
            if (existingFolder != null) {
                return DropTarget.Folder(existingFolder.id)
            }

            val existingSlot = uiState.layout.gridSlots.firstOrNull {
                it.page == page && it.col == col && it.row == row
            }
            val isDifferentSlot = existingSlot != null &&
                (source !is DragSource.Grid || source.slot != existingSlot)
            if (isDifferentSlot && existingSlot != null) {
                val distFromCenter = hypot(pos.x - rect.center.x, pos.y - rect.center.y)
                val mergeRadius = rect.minDimension * 0.30f
                if (distFromCenter <= mergeRadius) {
                    return DropTarget.FolderMerge(existingSlot)
                }
            }
        }
        return DropTarget.Grid(page, col, row)
    }

    val hoveredTarget: DropTarget? = activeDrag?.let { session ->
        if (session.totalTravelPx >= dragMoveThresholdPx) {
            findDropTarget(session.fingerPosInRoot, session.source)
        } else {
            null
        }
    }

    // Edge-hover auto page flip while dragging an icon near left/right edge (stays within Home + Right Pages)
    LaunchedEffect(activeDrag?.fingerPosInRoot, pagerState.currentPage, uiState.settings.rightPageCount, homePagerIndex) {
        val drag = activeDrag ?: return@LaunchedEffect
        if (drag.totalTravelPx < dragMoveThresholdPx) return@LaunchedEffect
        val maxPagerIndex = homePagerIndex + uiState.settings.rightPageCount
        if (maxPagerIndex <= homePagerIndex) return@LaunchedEffect

        val x = drag.fingerPosInRoot.x
        when {
            x > rootWidthPx * 0.90f && pagerState.currentPage < maxPagerIndex -> {
                delay(420L)
                pagerState.animateScrollToPage(pagerState.currentPage + 1)
            }
            x < rootWidthPx * 0.10f && pagerState.currentPage > homePagerIndex -> {
                delay(420L)
                pagerState.animateScrollToPage(pagerState.currentPage - 1)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                rootWidthPx = coords.size.width.toFloat().coerceAtLeast(1f)
            }
            .drawWithCache {
                val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 22.dp.toPx()
                    maskFilter = BlurMaskFilter(36.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                }
                onDrawBehind {
                    if (flareAlpha > 0.01f) {
                        edgePaint.color = flareColor.copy(alpha = flareAlpha).toArgb()
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, edgePaint)
                        }
                    }
                }
            }
            .pointerInput(isOnCatchUp, isOnRightPage, uiState.settings.doubleTapToSleep) {
                if (!isOnCatchUp) {
                    detectTapGestures(
                        onTap = { if (widgetEditMode) widgetEditMode = false },
                        onDoubleTap = if (uiState.settings.doubleTapToSleep && !isOnRightPage) {
                            { _ -> onDoubleTapSleep() }
                        } else {
                            null
                        },
                        onLongPress = { pos ->
                            if (isOnRightPage) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                widgetEditMode = !widgetEditMode
                            } else {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPressWallpaper(pos)
                            }
                        }
                    )
                }
            }
            .pointerInput(shadeSwipeThresholdPx, isOnCatchUp) {
                if (isOnCatchUp) return@pointerInput
                var trackingDrawerUp = false
                var downwardSum = 0f
                val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()

                detectVerticalDragGestures(
                    onDragStart = {
                        trackingDrawerUp = false
                        downwardSum = 0f
                        tracker.resetTracking()
                    },
                    onDragCancel = {
                        if (trackingDrawerUp) onDrawerDragEnd(0f)
                        trackingDrawerUp = false
                        downwardSum = 0f
                    },
                    onVerticalDrag = { change, dy ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (!trackingDrawerUp && dy < -3f && downwardSum <= 0f) {
                            trackingDrawerUp = true
                        }
                        if (trackingDrawerUp) {
                            onDrawerDragDelta(dy)
                        } else if (dy > 0f) {
                            downwardSum += dy
                        }
                    },
                    onDragEnd = {
                        val vy = runCatching { tracker.calculateVelocity().y }.getOrDefault(0f)
                        if (trackingDrawerUp) {
                            onDrawerDragEnd(vy)
                        } else if (downwardSum >= shadeSwipeThresholdPx) {
                            onSwipeDownShade()
                        }
                        trackingDrawerUp = false
                        downwardSum = 0f
                    }
                )
            }
    ) {
        val catchUpFraction = if (!uiState.settings.catchUpEnabled) {
            0f
        } else {
            val pagePosition = pagerState.currentPage + pagerState.currentPageOffsetFraction
            (1f - pagePosition).coerceIn(0f, 1f)
        }
        val dockSlidePx = with(density) { 132.dp.toPx() }
        val dockReserve = if (uiState.settings.showDockLabels) 134.dp else 120.dp

        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val handleStartDrag: (DragSource, AppEntry?, AppFolder?, Color, Offset) -> Unit = { source, app, folder, glow, startPos ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                activeDrag = ActiveDragSession(source, app, folder, glow, startPos, 0f)
            }
            val handleDragMove: (Offset) -> Unit = { delta ->
                activeDrag = activeDrag?.let { cur ->
                    cur.copy(
                        fingerPosInRoot = cur.fingerPosInRoot + delta,
                        totalTravelPx = cur.totalTravelPx + hypot(delta.x, delta.y)
                    )
                }
            }
            val handleDragEnd: () -> Unit = {
                val finished = activeDrag
                activeDrag = null
                if (finished != null) {
                    if (finished.totalTravelPx < dragMoveThresholdPx) {
                        when (val src = finished.source) {
                            is DragSource.Grid -> finished.app?.let { onLongPressHomeApp(it, src.slot) }
                            is DragSource.Dock -> finished.app?.let { onLongPressDockApp(it) }
                            is DragSource.Folder -> finished.folder?.let { onOpenFolder(it) }
                        }
                    } else {
                        findDropTarget(finished.fingerPosInRoot, finished.source)?.let { target ->
                            onDragDrop(finished.source, target)
                        }
                    }
                }
            }

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = activeDrag == null,
                modifier = Modifier.fillMaxSize()
            ) { pagerIndex ->
                val logicalPage = pagerIndex - homePagerIndex
                when {
                    uiState.settings.catchUpEnabled && pagerIndex == 0 -> {
                        CatchUpScreen(
                            uiState = uiState,
                            iconProvider = iconProvider,
                            onSelectCategory = onSelectCatchUpCategory,
                            onOpenItem = onOpenCatchUpItem,
                            onMarkCaughtUp = onMarkCatchUpItem,
                            onMarkAllCaughtUp = onMarkAllCatchUp,
                            onOpenArticle = onOpenNewsArticle,
                            onRefreshNews = onRefreshNews,
                            onOpenNotificationAccess = onOpenNotificationAccess
                        )
                    }

                    logicalPage == 0 -> {
                        HomePrimaryPage(
                            uiState = uiState,
                            clockTick = clockTick,
                            iconProvider = iconProvider,
                            activeDrag = activeDrag,
                            hoveredTarget = hoveredTarget,
                            bottomPadding = dockReserve,
                            onRegisterCellBounds = { key, rect -> gridCellBounds[key] = rect },
                            onUnregisterCellBounds = { key -> gridCellBounds.remove(key) },
                            onLaunchApp = onLaunchApp,
                            onOpenFolder = onOpenFolder,
                            onStartDrag = handleStartDrag,
                            onDragMove = handleDragMove,
                            onDragEnd = handleDragEnd,
                            onDragCancel = { activeDrag = null },
                            onTogglePlayPause = onTogglePlayPause,
                            onWeatherClick = onWeatherClick,
                            games = games,
                            onOpenGame = onOpenGame,
                            onOpenCatchUp = {
                                if (uiState.settings.catchUpEnabled) {
                                    scope.launch { pagerState.animateScrollToPage(0) }
                                }
                            }
                        )
                    }

                    else -> {
                        HomeRightPage(
                            pageIndex = logicalPage,
                            uiState = uiState,
                            iconProvider = iconProvider,
                            widgetHostManager = widgetHostManager,
                            activeDrag = activeDrag,
                            hoveredTarget = hoveredTarget,
                            bottomPadding = dockReserve,
                            onRegisterCellBounds = { key, rect -> gridCellBounds[key] = rect },
                            onUnregisterCellBounds = { key -> gridCellBounds.remove(key) },
                            onLaunchApp = onLaunchApp,
                            onOpenFolder = onOpenFolder,
                            onStartDrag = handleStartDrag,
                            onDragMove = handleDragMove,
                            onDragEnd = handleDragEnd,
                            onDragCancel = { activeDrag = null },
                            onRefreshWeather = onRefreshWeather,
                            onRequestAddWidget = { onRequestAddWidget(logicalPage) },
                            editMode = widgetEditMode,
                            onExitEditMode = { widgetEditMode = false },
                            onResizeWidget = onResizeWidget,
                            onRemoveWidget = onRemoveWidget,
                            onEnterEditMode = { widgetEditMode = true },
                            onUpdateSettings = onUpdateSettings
                        )
                    }
                }
            }

            if (catchUpFraction < 0.99f) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .graphicsLayer {
                            translationY = catchUpFraction * dockSlidePx
                            alpha = (1f - catchUpFraction * 1.4f).coerceIn(0f, 1f)
                        }
                ) {
                    if (uiState.settings.rightPageCount > 0 || uiState.settings.catchUpEnabled) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val totalPages = homePagerIndex + 1 + uiState.settings.rightPageCount
                            for (i in 0 until totalPages) {
                                val active = pagerState.currentPage == i
                                val isCatchUpDot = uiState.settings.catchUpEnabled && i == 0
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 4.dp)
                                        .height(6.dp)
                                        .width(if (active) 18.dp else 6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                active -> Color.White
                                                isCatchUpDot && uiState.catchUpSummary.totalUnread > 0 -> Color(0xFF818CF8)
                                                else -> Color.White.copy(alpha = 0.40f)
                                            }
                                        )
                                        .clickable { scope.launch { pagerState.animateScrollToPage(i) } }
                                )
                            }
                        }
                    }

                    PersistentBottomDock(
                        uiState = uiState,
                        iconProvider = iconProvider,
                        activeDrag = activeDrag,
                        hoveredTarget = hoveredTarget,
                        onRegisterDockBounds = { index, rect -> dockSlotBounds[index] = rect },
                        onUnregisterDockBounds = { index -> dockSlotBounds.remove(index) },
                        onLaunchApp = onLaunchApp,
                        onStartDrag = { source, app, glow, startPos ->
                            handleStartDrag(source, app, null, glow, startPos)
                        },
                        onDragMove = handleDragMove,
                        onDragEnd = handleDragEnd,
                        onDragCancel = { activeDrag = null },
                        onTapAllAppsHandle = onTapAllAppsHandle
                    )
                }
            }
        }

        // Lifted floating icon or folder following finger smoothly during drag-and-drop
        activeDrag?.let { drag ->
            if (drag.totalTravelPx >= dragMoveThresholdPx) {
                val halfIconPx = with(density) { 32.dp.toPx() }
                Box(
                    modifier = Modifier.offset {
                        IntOffset(
                            (drag.fingerPosInRoot.x - halfIconPx).roundToInt(),
                            (drag.fingerPosInRoot.y - halfIconPx - 24f).roundToInt()
                        )
                    }
                ) {
                    val draggedApp = drag.app
                    val draggedFolder = drag.folder
                    if (draggedApp != null) {
                        GlowAppTile(
                            app = draggedApp,
                            iconBitmap = iconProvider(draggedApp.key),
                            glowColor = drag.glowColor,
                            intensity = uiState.settings.haloIntensity,
                            unreadCount = 0,
                            unreadBoostEnabled = false,
                            isFlaring = true,
                            showLabel = false,
                            showPinDot = false,
                            iconSize = 62.dp
                        )
                    } else if (draggedFolder != null) {
                        GlowFolderTile(
                            folder = draggedFolder,
                            iconBitmaps = draggedFolder.appKeys.take(4).map { iconProvider(it) },
                            glowColor = drag.glowColor,
                            intensity = uiState.settings.haloIntensity,
                            totalUnreadCount = 0,
                            unreadBoostEnabled = false,
                            iconSize = 62.dp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomePrimaryPage(
    uiState: LauncherUiState,
    clockTick: Long,
    iconProvider: (String) -> ImageBitmap?,
    activeDrag: ActiveDragSession?,
    hoveredTarget: DropTarget?,
    bottomPadding: Dp,
    onRegisterCellBounds: (Triple<Int, Int, Int>, Rect) -> Unit,
    onUnregisterCellBounds: (Triple<Int, Int, Int>) -> Unit,
    onLaunchApp: (String) -> Unit,
    onOpenFolder: (AppFolder) -> Unit,
    onStartDrag: (DragSource, AppEntry?, AppFolder?, Color, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onWeatherClick: () -> Unit,
    onOpenCatchUp: () -> Unit,
    games: List<TeamGame> = emptyList(),
    onOpenGame: (TeamGame) -> Unit = {}
) {
    val now = remember(clockTick) { LocalDateTime.now() }
    val timeText = remember(now) { now.format(DateTimeFormatter.ofPattern("h:mm", Locale.getDefault())) }
    val dateText = remember(now) { now.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())) }

    // The header floats over the page instead of taking layout space, so a growing pill
    // (music, timely items) never squeezes the app grid; it only covers empty space.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
      Box(Modifier.align(Alignment.TopCenter).zIndex(1f)) {
        AdaptiveTopHeader(
            uiState = uiState,
            timeText = timeText,
            dateText = dateText,
            onWeatherClick = onWeatherClick,
            onTogglePlayPause = onTogglePlayPause,
            onOpenCatchUp = onOpenCatchUp,
            games = games,
            onOpenGame = onOpenGame,
            iconProviderForHeader = iconProvider
        )
      }

        val gridContent: @Composable () -> Unit = {
            GridMatrix(
                page = 0,
                rows = 4,
                cols = 4,
                uiState = uiState,
                iconProvider = iconProvider,
                activeDrag = activeDrag,
                hoveredTarget = hoveredTarget,
                onRegisterCellBounds = onRegisterCellBounds,
                onUnregisterCellBounds = onUnregisterCellBounds,
                onLaunchApp = onLaunchApp,
                onOpenFolder = onOpenFolder,
                onStartDrag = onStartDrag,
                onDragMove = onDragMove,
                onDragEnd = onDragEnd,
                onDragCancel = onDragCancel
            )
        }

        if (uiState.settings.frostedGridTray) {
            GlowFrostedTray(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = bottomPadding)
            ) {
                gridContent()
            }
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = bottomPadding)
            ) {
                gridContent()
            }
        }
    }
}

@Composable
private fun AdaptiveTopHeader(
    uiState: LauncherUiState,
    timeText: String,
    dateText: String,
    onWeatherClick: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onOpenCatchUp: () -> Unit,
    games: List<TeamGame> = emptyList(),
    onOpenGame: (TeamGame) -> Unit = {},
    iconProviderForHeader: (String) -> ImageBitmap? = { null }
) {
    val snapshot = uiState.weather.snapshot
    val weatherAccent = if (snapshot == null) GlowTokens.AmbientDefaultAccent else weatherGlowColor(snapshot)
    val weatherLabel = if (snapshot != null) {
        val sym = OpenMeteoClient.weatherSymbol(snapshot.weatherCode, snapshot.isNight)
        val temp = OpenMeteoClient.formatTemp(snapshot.tempC, uiState.settings.tempUnit)
        val cond = OpenMeteoClient.weatherConditionLabel(snapshot.weatherCode)
        "$sym ${temp}° $cond"
    } else {
        "☾ Weather"
    }

    val nowPlaying: NowPlayingState? = uiState.nowPlaying

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // One smart pill: weather on the left; the right half shows the date, or whatever is
        // timely right now (meeting soon, live game, messages to catch up), and the glow
        // takes that item's color. Back to weather + date when nothing is going on.
        val tickerItems = rememberTickerItems(uiState, games)
        val current = rememberRotatingTicker(tickerItems)
        val headerContext = LocalContext.current
        val compactWeather = if (snapshot != null) {
            val sym = OpenMeteoClient.weatherSymbol(snapshot.weatherCode, snapshot.isNight)
            "$sym ${OpenMeteoClient.formatTemp(snapshot.tempC, uiState.settings.tempUnit)}°"
        } else "☾"
        val growStyle = uiState.settings.smartPillStyle == "grow"
        val openCurrent: () -> Unit = {
            when (val item = current) {
                null -> onWeatherClick()
                is TickerItem.CatchUp -> onOpenCatchUp()
                is TickerItem.Game -> onOpenGame(item.game)
                is TickerItem.Event -> runCatching { headerContext.startActivity(CalendarRepository.openIntent(item.event)) }
                is TickerItem.Rain -> onWeatherClick()
                is TickerItem.Alarm -> runCatching {
                    item.showIntent?.send()
                        ?: headerContext.startActivity(android.content.Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                is TickerItem.Delivery -> runCatching {
                    headerContext.packageManager.getLaunchIntentForPackage(item.packageName)?.let {
                        headerContext.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
        }
        val noRipple = remember { MutableInteractionSource() }
        val noRipple2 = remember { MutableInteractionSource() }
        // Music can live inside the pill as its own line (with art and controls).
        val pillMusic = nowPlaying?.takeIf { uiState.settings.musicInPill }
        // Expanded / compact sticks between launcher restarts.
        val musicPrefs = remember { headerContext.getSharedPreferences("glow_music", android.content.Context.MODE_PRIVATE) }
        var musicExpanded by remember { mutableStateOf(musicPrefs.getBoolean("expanded", false)) }
        // The first few times the slim player shows up, it "peeks": stretches down a little and
        // springs back, hinting that it opens. Stops for good once it has been opened.
        val musicPeek = remember { androidx.compose.animation.core.Animatable(0f) }
        val hasMusic = nowPlaying != null && uiState.settings.musicInPill
        LaunchedEffect(hasMusic) {
            if (!hasMusic || musicExpanded) return@LaunchedEffect
            if (musicPrefs.getBoolean("hint_done", false)) return@LaunchedEffect
            val shown = musicPrefs.getInt("hint_count", 0)
            if (shown >= 3) return@LaunchedEffect
            musicPrefs.edit().putInt("hint_count", shown + 1).apply()
            delay(1_200L)
            repeat(2) {
                musicPeek.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
                musicPeek.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 380f))
                delay(250L)
            }
        }
        val musicGlow = pillMusic?.let { np ->
            np.artColor?.let { Color(it) } ?: Color(
                uiState.glowColorsByPackage[np.packageName] ?: BrandGlowColors.selectGlowColor(np.packageName, emptyList())
            )
        }
        val twoLine = growStyle && current != null && pillMusic == null
        // Stadium: fully rounded ends in every state (a big radius clamps to half the height);
        // only the opened music player turns into a rounded card.
        val pillCorner by androidx.compose.animation.core.animateDpAsState(
            if (pillMusic != null && musicExpanded) 40.dp else 64.dp, tween(350), label = "pillCorner"
        )
        GlowFrostedPill(
            accentColor = musicGlow ?: current?.glow ?: weatherAccent,
            cornerRadius = pillCorner,
            contentPadding = when {
                pillMusic != null -> PaddingValues(0.dp)
                twoLine -> PaddingValues(horizontal = 32.dp, vertical = 12.dp)
                else -> PaddingValues(horizontal = 20.dp, vertical = 11.dp)
            },
            modifier = if (pillMusic != null) Modifier.fillMaxWidth() else Modifier
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.animateContentSize()) {
           // While music plays, the player takes over the whole pill.
           AnimatedVisibility(
               visible = pillMusic == null,
               enter = fadeIn(tween(300)) + expandVertically(tween(350)),
               exit = fadeOut(tween(200)) + shrinkVertically(tween(300))
           ) {
           Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            // Size changes animate inside the pill; animating the pill itself clips its glow
            // into a box.
            if (growStyle) {
                // Grow: weather and date stay put; a second line slides out inside the same glass.
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.animateContentSize()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable(interactionSource = noRipple, indication = null, onClick = onWeatherClick)
                    ) {
                        Text(weatherLabel, color = GlowTokens.Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("|", color = GlowTokens.Ink.copy(alpha = 0.45f), fontSize = 16.sp)
                        Text(dateText, color = GlowTokens.Ink.copy(alpha = 0.92f), fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                    AnimatedVisibility(
                        visible = current != null,
                        enter = fadeIn(tween(300)) + expandVertically(tween(350)),
                        exit = fadeOut(tween(250)) + shrinkVertically(tween(300))
                    ) {
                        var lastItem by remember { mutableStateOf(current) }
                        if (current != null) lastItem = current
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 5.dp)) {
                            AnimatedContent(
                                targetState = lastItem,
                                transitionSpec = {
                                    (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
                                },
                                contentKey = { it?.let { item -> item.key + item.hashCode() } ?: "none" },
                                label = "growLine",
                                modifier = Modifier.clickable(interactionSource = noRipple2, indication = null, onClick = openCurrent)
                            ) { item -> if (item != null) TickerItemRow(item, textSize = 14.sp) }
                        }
                    }
                }
            } else {
                // Swap: the date half turns into whatever is timely.
                Text(
                    text = if (current != null) compactWeather else weatherLabel,
                    color = GlowTokens.Ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(interactionSource = noRipple, indication = null, onClick = onWeatherClick)
                )
                Text("|", color = GlowTokens.Ink.copy(alpha = 0.45f), fontSize = 16.sp)
                AnimatedContent(
                    targetState = current,
                    transitionSpec = {
                        (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
                    },
                    contentKey = { it?.let { item -> item.key + item.hashCode() } ?: "date" },
                    label = "smartPill",
                    modifier = Modifier.animateContentSize().clickable(interactionSource = noRipple2, indication = null, onClick = openCurrent)
                ) { item ->
                    if (item == null) {
                        Text(dateText, color = GlowTokens.Ink.copy(alpha = 0.92f), fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    } else {
                        TickerItemRow(item, textSize = 15.sp)
                    }
                }
            }
           }
           }
            AnimatedVisibility(
                visible = pillMusic != null,
                enter = fadeIn(tween(300)) + expandVertically(tween(350)),
                exit = fadeOut(tween(250)) + shrinkVertically(tween(300))
            ) {
                var lastMusic by remember { mutableStateOf(pillMusic) }
                if (pillMusic != null) lastMusic = pillMusic
                lastMusic?.let { np ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        MusicLine(
                            np = np,
                            glowIn = musicGlow ?: GlowTokens.AmbientDefaultAccent,
                            appIcon = uiState.allApps.firstOrNull { it.packageName == np.packageName }?.let { iconProviderForHeader(it.key) },
                            appLabel = uiState.allApps.firstOrNull { it.packageName == np.packageName }?.label,
                            onTogglePlayPause = onTogglePlayPause,
                            expanded = musicExpanded,
                            peek = musicPeek.value,
                            onExpandedChange = {
                                musicExpanded = it
                                musicPrefs.edit().putBoolean("expanded", it).apply()
                                if (it) musicPrefs.edit().putBoolean("hint_done", true).apply()
                            }
                        )
                    }
                }
            }
          }
        }

        if (nowPlaying != null && !uiState.settings.musicInPill) {
            val appGlow = Color(
                uiState.glowColorsByPackage[nowPlaying.packageName]
                    ?: BrandGlowColors.selectGlowColor(nowPlaying.packageName, emptyList())
            )
            // Glow follows the album art when there is some, else the player app's color.
            val mediaGlow = nowPlaying.artColor?.let { Color(it) } ?: appGlow
            val mediaContext = LocalContext.current
            val artBitmap = remember(nowPlaying.art) { nowPlaying.art?.asImageBitmap() }
            val appIcon = uiState.allApps.firstOrNull { it.packageName == nowPlaying.packageName }
            GlowFrostedPill(
                accentColor = mediaGlow,
                cornerRadius = 20.dp,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.fillMaxWidth(),
                onClick = { GlowNotificationService.openPlayer(mediaContext, nowPlaying.packageName) }
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(mediaGlow.copy(alpha = 0.85f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (artBitmap != null) {
                        androidx.compose.foundation.Image(
                            bitmap = artBitmap,
                            contentDescription = "Album art",
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.size(46.dp)
                        )
                    } else {
                        val icon = appIcon?.let { iconProviderForHeader(it.key) }
                        if (icon != null) {
                            androidx.compose.foundation.Image(bitmap = icon, contentDescription = null, modifier = Modifier.size(32.dp))
                        } else {
                            Text("♪", color = GlowTokens.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = nowPlaying.title,
                        color = GlowTokens.Ink,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(nowPlaying.artist.takeIf { it.isNotBlank() }, appIcon?.label).joinToString(" · "),
                        color = GlowTokens.Ink.copy(alpha = 0.75f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                MediaButton("⏮", small = true) { GlowNotificationService.skipPrevious() }
                MediaButton(if (nowPlaying.isPlaying) "❚❚" else "▶", small = false, onClick = onTogglePlayPause)
                MediaButton("⏭", small = true) { GlowNotificationService.skipNext() }
            }
        }
    }
}

/** One line the ticker pill can show. */
private sealed interface TickerItem {
    val key: String
    val glow: Color
    data class CatchUp(val text: String, override val glow: Color) : TickerItem {
        override val key = "catchup"
    }
    data class Game(val game: TeamGame, val text: String, override val glow: Color, val flash: Boolean = false) : TickerItem {
        override val key = "game_${game.team.league}_${game.team.teamId}"
    }
    data class Event(val event: CalendarEvent, val text: String, override val glow: Color, val soon: Boolean) : TickerItem {
        override val key = "event"
    }
    data class Rain(val text: String, override val glow: Color) : TickerItem {
        override val key = "rain"
    }
    data class Alarm(val text: String, override val glow: Color, val showIntent: android.app.PendingIntent?) : TickerItem {
        override val key = "alarm"
    }
    data class Delivery(val text: String, override val glow: Color, val packageName: String) : TickerItem {
        override val key = "delivery"
    }
}

/** Words that mark a shipping / delivery update. */
private val DeliveryWords = Regex(
    "out for delivery|arriving (today|tomorrow|soon|by)|was delivered|has been delivered|delivered\\b|on (its|the) way|shipped|in transit|driver is (nearby|on the way)|order is ready|ready for pickup",
    RegexOption.IGNORE_CASE
)

/**
 * The small glowing pill under the weather: rotates every few seconds through what needs
 * catching up on and favorite-team scores (live games first). Hidden when there is nothing.
 */
@Composable
private fun rememberTickerItems(
    uiState: LauncherUiState,
    games: List<TeamGame>
): List<TickerItem> {
    val summary = uiState.catchUpSummary
    val calendarEvents by CalendarRepository.eventsFlow.collectAsState()
    // Re-evaluated every 30s so "in 15 min" counts down.
    var minuteTick by remember { mutableStateOf(System.currentTimeMillis() / 30_000L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            minuteTick = System.currentTimeMillis() / 30_000L
        }
    }
    val ctx = LocalContext.current
    // Score flash: when a favorite team's score goes up in a live game, it jumps to the front
    // of the pill and flashes for a minute.
    val lastScores = remember { mutableMapOf<String, Int>() }
    val flashUntil = remember { mutableStateMapOf<String, Long>() }
    LaunchedEffect(games) {
        val now = System.currentTimeMillis()
        games.filter { it.state == GameState.LIVE }.forEach { g ->
            val score = g.teamScore.toIntOrNull() ?: return@forEach
            val before = lastScores[g.eventId]
            if (before != null && score > before) flashUntil[g.eventId] = now + 60_000L
            lastScores[g.eventId] = score
        }
    }
    val items: List<TickerItem> = remember(summary, games, uiState.settings.catchUpEnabled, uiState.glowColorsByPackage, calendarEvents, minuteTick, uiState.settings.showCalendar, uiState.weather.snapshot, uiState.catchUpItems, flashUntil.toMap()) {
        buildList {
            val nowEv = System.currentTimeMillis()
            // Live game that just scored goes first.
            games.filter { (flashUntil[it.eventId] ?: 0L) > nowEv }.forEach { game ->
                add(TickerItem.Game(game, EspnScores.formatPill(game, nowMs = nowEv), teamColor(game.team.colorHex), flash = true))
            }
            // Rain heads-up.
            uiState.weather.snapshot?.let { w ->
                val start = w.rainStartMs
                val end = w.rainEndMs
                if (start != null && start - nowEv <= 2 * 3_600_000L && nowEv - start < 15 * 60_000L) {
                    val mins = ((start - nowEv) / 60_000L).toInt()
                    add(TickerItem.Rain(if (mins <= 2) "Rain starting now" else "Rain in ${roundMins(mins)}", Color(0xFF60A5FA)))
                } else if (end != null && end > nowEv && end - nowEv <= 2 * 3_600_000L) {
                    add(TickerItem.Rain("Rain stops in ${roundMins(((end - nowEv) / 60_000L).toInt())}", Color(0xFF60A5FA)))
                }
            }
            // Next alarm, in the evening and overnight.
            runCatching {
                val am = ctx.getSystemService(android.app.AlarmManager::class.java)
                val next = am?.nextAlarmClock
                val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                if (next != null && next.triggerTime - nowEv in 0..14L * 3_600_000L && (hour >= 20 || hour < 5)) {
                    val t = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(next.triggerTime))
                    add(TickerItem.Alarm("Alarm $t", Color(0xFFFBBF24), next.showIntent))
                }
            }
            // Deliveries from recent notifications (last 12 hours).
            uiState.catchUpItems
                .filter { nowEv - it.timestampMs < 12 * 3_600_000L && DeliveryWords.containsMatchIn(it.title + " " + it.body) }
                .maxByOrNull { it.timestampMs }
                ?.let { d ->
                    val txt = d.title + " " + d.body
                    val status = when {
                        Regex("out for delivery|driver", RegexOption.IGNORE_CASE).containsMatchIn(txt) -> "Out for delivery"
                        Regex("delivered", RegexOption.IGNORE_CASE).containsMatchIn(txt) -> "Delivered"
                        Regex("ready for pickup|order is ready", RegexOption.IGNORE_CASE).containsMatchIn(txt) -> "Ready for pickup"
                        Regex("arriving today", RegexOption.IGNORE_CASE).containsMatchIn(txt) -> "Arriving today"
                        Regex("arriving tomorrow", RegexOption.IGNORE_CASE).containsMatchIn(txt) -> "Arriving tomorrow"
                        else -> "On the way"
                    }
                    if (!(status == "Delivered" && d.isCaughtUp)) {
                        add(TickerItem.Delivery("$status · ${d.appLabel}", Color(0xFFFB923C), d.packageName))
                    }
                }
            if (uiState.settings.showCalendar) {
                CalendarRepository.pillEvent(calendarEvents, nowEv)?.let { ev ->
                    val color = if (ev.colorArgb != 0) Color(ev.colorArgb or 0xFF000000.toInt()) else Color(0xFF38BDF8)
                    val soon = ev.startMs - nowEv <= 30L * 60_000L
                    add(TickerItem.Event(ev, CalendarRepository.formatPill(ev, nowEv), color, soon))
                }
            }
            if (uiState.settings.catchUpEnabled && summary.totalUnread > 0) {
                // Name the apps: "2 new from Teams", "5 new · Teams & Ring", "8 new · Teams +2".
                val byApp = uiState.catchUpItems.filter { !it.isCaughtUp }
                    .groupBy { it.appLabel }
                    .toList()
                    .sortedByDescending { (_, list) -> list.maxOf { it.timestampMs } }
                val total = summary.totalUnread
                val names = byApp.map { it.first }
                val catchText = when {
                    names.isEmpty() -> "$total new"
                    names.size == 1 -> if (total == 1) "New from ${names[0]}" else "$total new from ${names[0]}"
                    names.size == 2 -> "$total new · ${names[0]} & ${names[1]}"
                    else -> "$total new · ${names[0]} +${names.size - 1}"
                }
                val glow = Color(
                    summary.latestPackageName?.let { pkg ->
                        uiState.glowColorsByPackage[pkg] ?: BrandGlowColors.selectGlowColor(pkg, emptyList())
                    } ?: 0xFF818CF8.toInt()
                )
                add(TickerItem.CatchUp(catchText, glow))
            }
            val now = System.currentTimeMillis()
            // Only games that matter right now: live, starting within 24 hours, or just finished.
            games.filter { gameIsTimely(it, now) && (flashUntil[it.eventId] ?: 0L) <= now }.forEach { game ->
                // Always the team's own color (Cowboys blue, Chiefs red); the LIVE tag stays red.
                val glow = teamColor(game.team.colorHex)
                add(TickerItem.Game(game, EspnScores.formatPill(game, nowMs = now), glow))
            }
        }
    }
    return items
}

/** Live games, games starting in the next 24 hours, and finals from the last ~6 hours. */
private fun gameIsTimely(game: TeamGame, nowMs: Long): Boolean = when (game.state) {
    GameState.LIVE -> true
    GameState.UPCOMING -> game.startMs - nowMs in -3_600_000L..24L * 3_600_000L
    GameState.FINAL -> nowMs - game.startMs < 10L * 3_600_000L
}

/** Which timely item to show right now; null when there's nothing. */
@Composable
private fun rememberRotatingTicker(items: List<TickerItem>): TickerItem? {

    // Everything here is timely. A lone item just sits there; several rotate, with live
    // games and events starting soon held longer.
    var currentKey by remember { mutableStateOf(items.firstOrNull()?.key) }
    LaunchedEffect(items.map { it.key }) {
        if (items.isEmpty()) {
            currentKey = null
            return@LaunchedEffect
        }
        if (items.size == 1) {
            currentKey = items.first().key
            return@LaunchedEffect
        }
        while (true) {
            for (item in items) {
                currentKey = item.key
                val hold = (item is TickerItem.Game && (item.game.state == GameState.LIVE || item.flash)) ||
                    (item is TickerItem.Event && item.soon)
                delay(if (hold) 10_000 else 6_000)
            }
        }
    }
    if (items.isEmpty()) return null
    return items.firstOrNull { it.key == currentKey } ?: items.first()
}

/** The content of a ticker item: tag or dot plus text. */
@Composable
private fun TickerItemRow(item: TickerItem, textSize: androidx.compose.ui.unit.TextUnit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when (item) {
            is TickerItem.CatchUp -> {
                Box(Modifier.size(8.dp).clip(CircleShape).background(item.glow))
                Text(
                    text = item.text,
                    color = GlowTokens.Ink,
                    fontSize = textSize,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text("←", color = GlowTokens.Ink.copy(alpha = 0.7f), fontSize = textSize, fontWeight = FontWeight.Bold)
            }
            is TickerItem.Event -> {
                Text(
                    text = if (item.event.startMs <= System.currentTimeMillis()) "NOW" else "UP NEXT",
                    color = GlowTokens.Ink,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(item.glow.copy(alpha = if (item.soon) 0.75f else 0.35f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Text(
                    text = item.text,
                    color = GlowTokens.Ink,
                    fontSize = textSize,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 200.dp)
                )
            }
            is TickerItem.Rain, is TickerItem.Alarm, is TickerItem.Delivery -> {
                val (emoji, text) = when (item) {
                    is TickerItem.Rain -> "🌧" to item.text
                    is TickerItem.Alarm -> "⏰" to item.text
                    is TickerItem.Delivery -> "📦" to item.text
                    else -> "" to ""
                }
                Text(emoji, fontSize = textSize)
                Text(
                    text = text,
                    color = GlowTokens.Ink,
                    fontSize = textSize,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 220.dp)
                )
            }
            is TickerItem.Game -> {
                val live = item.game.state == GameState.LIVE
                val flashPulse = if (item.flash) {
                    val t = rememberInfiniteTransition(label = "scoreFlash")
                    t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "flash").value
                } else 1f
                Text(
                    text = if (item.flash) "SCORE!" else if (live) "LIVE" else SportsLeagues.labelFor(item.game.team.league),
                    color = if (live || item.flash) Color.White else GlowTokens.Ink.copy(alpha = 0.75f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (item.flash) item.glow.copy(alpha = flashPulse)
                            else if (live) Color(0xFFFF3B5C) else GlowTokens.Ink.copy(alpha = 0.14f)
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Text(
                    text = item.text,
                    color = GlowTokens.Ink,
                    fontSize = textSize,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * A team's color, brightened enough to glow: ESPN's colors are often near-black (Cowboys navy),
 * so dark ones keep their hue and get lifted. Grays and blacks fall back to soft white.
 */
internal fun teamColor(hex: String): Color = runCatching {
    val argb = android.graphics.Color.parseColor("#" + hex.removePrefix("#"))
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb, hsv)
    if (hsv[1] < 0.15f) return@runCatching Color(0xFFE2E8F0)
    hsv[1] = hsv[1].coerceAtLeast(0.65f)
    hsv[2] = hsv[2].coerceAtLeast(0.92f)
    Color(android.graphics.Color.HSVToColor(hsv))
}.getOrDefault(Color(0xFF818CF8))

@Composable
private fun HomeRightPage(
    pageIndex: Int,
    uiState: LauncherUiState,
    iconProvider: (String) -> ImageBitmap?,
    widgetHostManager: GlowWidgetHostManager?,
    activeDrag: ActiveDragSession?,
    hoveredTarget: DropTarget?,
    bottomPadding: Dp,
    onRegisterCellBounds: (Triple<Int, Int, Int>, Rect) -> Unit,
    onUnregisterCellBounds: (Triple<Int, Int, Int>) -> Unit,
    onLaunchApp: (String) -> Unit,
    onOpenFolder: (AppFolder) -> Unit,
    onStartDrag: (DragSource, AppEntry?, AppFolder?, Color, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onRefreshWeather: () -> Unit,
    onRequestAddWidget: () -> Unit,
    editMode: Boolean,
    onExitEditMode: () -> Unit,
    onResizeWidget: (Int, Int, Int) -> Unit,
    onRemoveWidget: (Int) -> Unit,
    onEnterEditMode: () -> Unit = {},
    onUpdateSettings: ((GlowSettings) -> GlowSettings) -> Unit = {}
) {
    val showWeather = pageIndex == 1 && uiState.settings.showPage2WeatherCard
    val pageWidgets = remember(uiState.layout.widgets, pageIndex) {
        uiState.layout.widgets.filter { it.page == pageIndex }
    }
    val hasTopContent = showWeather || pageWidgets.isNotEmpty()
    val rows = when {
        showWeather && pageWidgets.isNotEmpty() -> 2
        hasTopContent -> 3
        else -> 4
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Edit mode bar: fixed at the top of the page so it never runs into the app grid.
        AnimatedVisibility(visible = editMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlowFrostedPill(
                    accentColor = GlowTokens.AmbientDefaultAccent,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    onClick = onRequestAddWidget
                ) {
                    Text("+ Add widget", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                GlowFrostedPill(
                    accentColor = Color(0xFF4ADE80),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    onClick = onExitEditMode
                ) {
                    Text("Done", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // The scroll area spans the full width and insets its content, so card glows have room
        // to spread instead of being clipped into a box at the scroll edges.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = true)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 30.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (showWeather) {
                Box {
                    GlowWeatherCard(
                        weather = uiState.weather.snapshot,
                        unit = uiState.settings.tempUnit,
                        isLoading = uiState.weather.isLoading,
                        onRefresh = onRefreshWeather,
                        compact = uiState.settings.weatherCardCompact,
                        onLongPress = onEnterEditMode
                    )
                    // Long-press: resize (compact / full) or remove, right on the card.
                    if (editMode) {
                        val compact = uiState.settings.weatherCardCompact
                        CardEditOverlay(
                            sizeLabel = if (compact) "Compact" else "Full",
                            canShrink = !compact,
                            canGrow = compact,
                            onShrink = { onUpdateSettings { it.copy(weatherCardCompact = true) } },
                            onGrow = { onUpdateSettings { it.copy(weatherCardCompact = false) } },
                            onRemove = { onUpdateSettings { it.copy(showPage2WeatherCard = false) } }
                        )
                    }
                }
            }

            if (widgetHostManager != null) {
                pageWidgets.forEach { widget ->
                    key(widget.appWidgetId) {
                        val widgetAccent = Color(
                            uiState.glowColorsByPackage[widget.providerPackage]
                                ?: BrandGlowColors.selectGlowColor(widget.providerPackage, emptyList())
                        )
                        GlowWidgetCard(
                            widget = widget,
                            hostManager = widgetHostManager,
                            accentColor = widgetAccent,
                            editMode = editMode,
                            onResize = { sx, sy -> onResizeWidget(widget.appWidgetId, sx, sy) },
                            onRemove = { onRemoveWidget(widget.appWidgetId) }
                        )
                    }
                }
            }

            // Empty page: a quiet way in. Otherwise long-press for edit mode.
            if (!editMode && pageWidgets.isEmpty()) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    GlowFrostedPill(
                        accentColor = GlowTokens.AmbientDefaultAccent,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                        onClick = onRequestAddWidget
                    ) {
                        Text("+ Add widget", color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = bottomPadding)
        ) {
            GridMatrix(
                page = pageIndex,
                rows = rows,
                cols = 4,
                uiState = uiState,
                iconProvider = iconProvider,
                activeDrag = activeDrag,
                hoveredTarget = hoveredTarget,
                onRegisterCellBounds = onRegisterCellBounds,
                onUnregisterCellBounds = onUnregisterCellBounds,
                onLaunchApp = onLaunchApp,
                onOpenFolder = onOpenFolder,
                onStartDrag = onStartDrag,
                onDragMove = onDragMove,
                onDragEnd = onDragEnd,
                onDragCancel = onDragCancel
            )
        }
    }
}

@Composable
private fun GridMatrix(
    page: Int,
    rows: Int,
    cols: Int,
    uiState: LauncherUiState,
    iconProvider: (String) -> ImageBitmap?,
    activeDrag: ActiveDragSession?,
    hoveredTarget: DropTarget?,
    onRegisterCellBounds: (Triple<Int, Int, Int>, Rect) -> Unit,
    onUnregisterCellBounds: (Triple<Int, Int, Int>) -> Unit,
    onLaunchApp: (String) -> Unit,
    onOpenFolder: (AppFolder) -> Unit,
    onStartDrag: (DragSource, AppEntry?, AppFolder?, Color, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    val pageSlots = remember(uiState.layout.gridSlots, page) {
        uiState.layout.gridSlots
            .filter { it.page == page }
            .associateBy { it.col to it.row }
    }
    val pageFolders = remember(uiState.layout.folders, page) {
        uiState.layout.folders
            .filter { it.page == page }
            .associateBy { it.col to it.row }
    }
    val isDragging = activeDrag != null

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        for (row in 0 until rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (col in 0 until cols) {
                    DisposableEffect(page, col, row) {
                        onDispose { onUnregisterCellBounds(Triple(page, col, row)) }
                    }
                    val slot = pageSlots[col to row]
                    val folder = pageFolders[col to row]
                    val app = slot?.let { uiState.appsByKey[it.appKey] }
                    val isGridHover = hoveredTarget == DropTarget.Grid(page, col, row)
                    val isFolderMergeHover = (hoveredTarget is DropTarget.FolderMerge && hoveredTarget.targetSlot == slot && slot != null) ||
                        (hoveredTarget is DropTarget.Folder && hoveredTarget.folderId == folder?.id && folder != null)
                    val isSourceBeingDragged =
                        ((activeDrag?.source as? DragSource.Grid)?.slot == slot && slot != null) ||
                            ((activeDrag?.source as? DragSource.Folder)?.folder?.id == folder?.id && folder != null)
                    var cellOriginInRoot by remember { mutableStateOf(Offset.Zero) }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(80.dp)
                            .onGloballyPositioned { coords ->
                                cellOriginInRoot = coords.positionInRoot()
                                onRegisterCellBounds(Triple(page, col, row), coords.boundsInRoot())
                            }
                            .then(
                                when {
                                    isFolderMergeHover -> Modifier
                                        .clip(CircleShape)
                                        .background(Color(0xFF38BDF8).copy(alpha = 0.24f))
                                        .border(2.dp, Color.White.copy(alpha = 0.92f), CircleShape)
                                    isGridHover -> Modifier
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color.White.copy(alpha = 0.16f))
                                        .border(1.5.dp, Color.White.copy(alpha = 0.72f), RoundedCornerShape(18.dp))
                                    isDragging && app == null && folder == null -> Modifier
                                        .clip(RoundedCornerShape(18.dp))
                                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
                                    else -> Modifier
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (folder != null) {
                            val folderGlowColor = Color(
                                folder.glowColor
                                    ?: folder.appKeys.firstOrNull()?.let { uiState.glowColorsByKey[it] }
                                    ?: BrandGlowColors.DEFAULT_GLOW_ARGB
                            )
                            val folderUnread = folder.appKeys.sumOf { key ->
                                val pkg = uiState.appsByKey[key]?.packageName ?: key.substringBefore('/')
                                uiState.unreadCountsByPackage[pkg] ?: 0
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(if (isSourceBeingDragged) 0.22f else 1f)
                                    .pointerInput(folder.id) {
                                        detectTapGestures(onTap = { onOpenFolder(folder) })
                                    }
                                    .pointerInput(folder) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { localOffset ->
                                                onStartDrag(
                                                    DragSource.Folder(folder),
                                                    null,
                                                    folder,
                                                    folderGlowColor,
                                                    cellOriginInRoot + localOffset
                                                )
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                onDragMove(dragAmount)
                                            },
                                            onDragEnd = onDragEnd,
                                            onDragCancel = onDragCancel
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                GlowFolderTile(
                                    folder = folder,
                                    iconBitmaps = folder.appKeys.take(4).map { iconProvider(it) },
                                    glowColor = folderGlowColor,
                                    intensity = uiState.settings.haloIntensity,
                                    totalUnreadCount = folderUnread,
                                    unreadBoostEnabled = uiState.settings.unreadBoostEnabled,
                                    iconSize = 56.dp,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else if (app != null && slot != null) {
                            val glowColor = Color(
                                uiState.glowColorsByKey[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(if (isSourceBeingDragged) 0.22f else 1f)
                                    .pointerInput(app.key) {
                                        detectTapGestures(onTap = { onLaunchApp(app.key) })
                                    }
                                    .pointerInput(slot, app.key) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { localOffset ->
                                                onStartDrag(
                                                    DragSource.Grid(slot),
                                                    app,
                                                    null,
                                                    glowColor,
                                                    cellOriginInRoot + localOffset
                                                )
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                onDragMove(dragAmount)
                                            },
                                            onDragEnd = onDragEnd,
                                            onDragCancel = onDragCancel
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                GlowAppTile(
                                    app = app,
                                    iconBitmap = iconProvider(app.key),
                                    glowColor = glowColor,
                                    intensity = uiState.settings.haloIntensity,
                                    unreadCount = uiState.unreadCountsByPackage[app.packageName] ?: 0,
                                    unreadBoostEnabled = uiState.settings.unreadBoostEnabled,
                                    isFlaring = uiState.flareAppKey == app.key,
                                    showLabel = true,
                                    showPinDot = false,
                                    iconSize = 56.dp,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PersistentBottomDock(
    uiState: LauncherUiState,
    iconProvider: (String) -> ImageBitmap?,
    activeDrag: ActiveDragSession?,
    hoveredTarget: DropTarget?,
    onRegisterDockBounds: (Int, Rect) -> Unit,
    onUnregisterDockBounds: (Int) -> Unit,
    onLaunchApp: (String) -> Unit,
    onStartDrag: (DragSource, AppEntry, Color, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onTapAllAppsHandle: () -> Unit
) {
    val slotCount = uiState.settings.dockSlotCount.coerceIn(4, 5)
    val dockByIndex = remember(uiState.layout.dockSlots) {
        uiState.layout.dockSlots.associateBy { it.index }
    }
    val dockIconSize = if (slotCount == 5) 48.dp else 54.dp

    val dockRow: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (index in 0 until slotCount) {
                DisposableEffect(index) {
                    onDispose { onUnregisterDockBounds(index) }
                }
                val dockSlot: DockSlot? = dockByIndex[index]
                val app = dockSlot?.let { uiState.appsByKey[it.appKey] }
                val isHovered = hoveredTarget == DropTarget.Dock(index)
                val isSourceBeingDragged =
                    (activeDrag?.source as? DragSource.Dock)?.slot == dockSlot && dockSlot != null
                var slotOriginInRoot by remember { mutableStateOf(Offset.Zero) }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(if (uiState.settings.showDockLabels) 76.dp else 62.dp)
                        .onGloballyPositioned { coords ->
                            slotOriginInRoot = coords.positionInRoot()
                            onRegisterDockBounds(index, coords.boundsInRoot())
                        }
                        .then(
                            if (isHovered) {
                                Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White.copy(alpha = 0.18f))
                                    .border(1.5.dp, Color.White.copy(alpha = 0.78f), RoundedCornerShape(18.dp))
                            } else {
                                Modifier
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (app != null && dockSlot != null) {
                        val glowColor = Color(
                            uiState.glowColorsByKey[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(if (isSourceBeingDragged) 0.22f else 1f)
                                .pointerInput(app.key) {
                                    detectTapGestures(onTap = { onLaunchApp(app.key) })
                                }
                                .pointerInput(dockSlot, app.key) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { localOffset ->
                                            onStartDrag(
                                                DragSource.Dock(dockSlot),
                                                app,
                                                glowColor,
                                                slotOriginInRoot + localOffset
                                            )
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            onDragMove(dragAmount)
                                        },
                                        onDragEnd = onDragEnd,
                                        onDragCancel = onDragCancel
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            GlowAppTile(
                                app = app,
                                iconBitmap = iconProvider(app.key),
                                glowColor = glowColor,
                                intensity = uiState.settings.haloIntensity,
                                unreadCount = uiState.unreadCountsByPackage[app.packageName] ?: 0,
                                unreadBoostEnabled = uiState.settings.unreadBoostEnabled,
                                isFlaring = uiState.flareAppKey == app.key,
                                showLabel = uiState.settings.showDockLabels,
                                showPinDot = false,
                                iconSize = dockIconSize
                            )
                        }
                    } else {
                        Spacer(Modifier.size(dockIconSize))
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val battery by rememberBatteryState()
        val chargeModifier = Modifier.chargingGlow(battery, uiState.settings.chargingGlow, cornerRadius = 26.dp)
        if (uiState.settings.frostedDockPill) {
            GlowFrostedTray(
                cornerRadius = 26.dp,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                modifier = Modifier.fillMaxWidth().then(chargeModifier)
            ) {
                dockRow()
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(chargeModifier)
                    .padding(vertical = 4.dp)
            ) {
                dockRow()
            }
        }

        AnimatedVisibility(
            visible = uiState.settings.chargingGlow && battery.charging,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            // Pulses with the dock glow; shows when it'll be full rather than the % (already in the status bar).
            val pulse by rememberInfiniteTransition(label = "chargeText").animateFloat(
                0.55f, 1f, infiniteRepeatable(tween(1500), RepeatMode.Reverse), label = "p"
            )
            val full = battery.fullAtMs
            Text(
                text = when {
                    battery.level >= 0.995f -> "⚡ Fully charged"
                    full != null -> {
                        val mins = ((full - System.currentTimeMillis()) / 60_000L).toInt()
                        if (mins < 60) "⚡ Full in ${mins.coerceAtLeast(1)} min"
                        else "⚡ Full by ${java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(full))}"
                    }
                    else -> "⚡ Charging"
                },
                modifier = Modifier.graphicsLayer { alpha = pulse },
                color = chargeColor(battery.level),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.4.sp
            )
        }

        // No handle bar under the dock: it read as a second home bar. Swipe up opens the drawer.

    }
}

@Composable
private fun MediaButton(glyph: String, small: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(if (small) 30.dp else 36.dp)
            .clip(CircleShape)
            .background(GlowTokens.Ink.copy(alpha = if (small) 0.10f else 0.22f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(glyph, color = GlowTokens.Ink, fontSize = if (small) 11.sp else 12.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * The music section of the smart pill: glowing album art, song and artist, a glowing
 * progress bar, and big glowing controls, all tinted by the album art.
 */
@Composable
private fun MusicLine(
    np: NowPlayingState,
    glowIn: Color,
    appIcon: ImageBitmap?,
    appLabel: String?,
    onTogglePlayPause: () -> Unit,
    expanded: Boolean = true,
    peek: Float = 0f,
    onExpandedChange: (Boolean) -> Unit = {}
) {
    // Styled after Voice Glow's player: art-tinted wash, serif title, artist in the art's
    // color, a thick rounded progress bar, and a pastel play button with a dark glyph.
    val context = LocalContext.current
    val art = remember(np.art) { np.art?.asImageBitmap() }
    val noRipple = remember { MutableInteractionSource() }
    val openPlayer = { GlowNotificationService.openPlayer(context, np.packageName) }
    // Black-and-white art on day glass: silver would vanish, so controls go dark slate.
    val neutralOnDay = GlowTheme.isDay && run {
        val hsv = FloatArray(3); android.graphics.Color.colorToHSV(glowIn.toArgb(), hsv); hsv[1] < 0.2f
    }
    val glow = if (neutralOnDay) Color(0xFF334155) else glowIn
    val pastel = androidx.compose.ui.graphics.lerp(glow, Color.White, 0.42f)
    val deep = remember(glow) { shadeOf(glow, 0.28f) }
    val accent = if (GlowTheme.isDay) deep else pastel
    // Compact player is a stadium to match the pill; the opened one is a rounded card.
    val sectionShape = if (expanded) RoundedCornerShape(40.dp) else RoundedCornerShape(50)

    var nowTick by remember { mutableStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(np.isPlaying, np.positionAtMs) {
        while (np.isPlaying) {
            nowTick = android.os.SystemClock.elapsedRealtime()
            delay(1_000L)
        }
        nowTick = android.os.SystemClock.elapsedRealtime()
    }
    val pos = if (np.isPlaying) np.positionMs + ((nowTick - np.positionAtMs) * np.speed).toLong() else np.positionMs
    val fraction = if (np.durationMs > 0L) (pos.toFloat() / np.durationMs).coerceIn(0f, 1f) else 0f

    // Swipe down to expand into the full player, up to shrink back.
    val density = LocalDensity.current
    val dragModifier = Modifier.pointerInput(expanded) {
        var total = 0f
        val threshold = with(density) { 28.dp.toPx() }
        detectVerticalDragGestures(
            onDragStart = { total = 0f },
            onVerticalDrag = { change, amount ->
                change.consume()
                total += amount
                if (!expanded && total > threshold) { onExpandedChange(true); total = 0f }
                if (expanded && total < -threshold) { onExpandedChange(false); total = 0f }
            }
        )
    }

    // A solid, art-tinted card (like Voice Glow's player) instead of glass-on-glass.
    // Day: white frosted glass with a colored glow edge; Night: solid deep art tint.
    val isDay = GlowTheme.isDay
    val cardBrush = if (isDay)
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.80f), Color.White.copy(alpha = 0.62f)))
    else
        Brush.verticalGradient(listOf(shadeOf(glow, 0.30f), shadeOf(glow, 0.16f)))

    if (!expanded) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .softGlow(glow, corner = 40.dp, blur = 14.dp, alpha = 0.45f)
                .clip(sectionShape)
                .background(cardBrush)
                .then(if (isDay) Modifier.border(1.5.dp, glow.copy(alpha = 0.75f), sectionShape) else Modifier)
                .then(dragModifier)
                .padding(start = 7.dp, end = 7.dp, top = 7.dp, bottom = 7.dp + 16.dp * peek.coerceAtLeast(0f))
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.weight(1f).clickable(interactionSource = noRipple, indication = null, onClick = openPlayer),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .softGlow(glow, corner = 24.dp, blur = 12.dp, alpha = 0.6f)
                            .clip(CircleShape)
                            .background(glow.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            art != null -> androidx.compose.foundation.Image(
                                bitmap = art, contentDescription = "Album art",
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.size(48.dp)
                            )
                            appIcon != null -> androidx.compose.foundation.Image(bitmap = appIcon, contentDescription = null, modifier = Modifier.size(32.dp))
                            else -> Text("♪", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            np.title, color = GlowTokens.Ink, fontSize = 16.sp,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            np.artist.ifBlank { appLabel.orEmpty() }, color = accent, fontSize = 13.sp,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .softGlow(glow, corner = 22.dp, blur = 12.dp, alpha = 0.5f)
                        .clip(CircleShape)
                        .background(if (isDay) glow else pastel)
                        .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (np.isPlaying) "❚❚" else "▶", color = if (isDay) Color.White else deep, fontSize = 15.sp, fontWeight = FontWeight.Black)
                }
                GlassMediaButton("⏭", size = 38.dp) { GlowNotificationService.skipNext() }
            }
            if (np.durationMs > 0L) {
                WavyProgress(
                    fraction = fraction, playing = np.isPlaying, color = glow,
                    stroke = 3.dp, amplitude = 2.dp, wavelength = 18.dp,
                    modifier = Modifier.fillMaxWidth().padding(start = 30.dp, end = 30.dp, top = 2.dp).height(8.dp)
                )
            }
            if (peek > 0.05f) {
                Text(
                    "﹀", color = GlowTokens.Ink.copy(alpha = 0.55f * peek.coerceIn(0f, 1f)), fontSize = 11.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally).height(0.dp).wrapContentHeight(unbounded = true, align = Alignment.Top)
                )
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .softGlow(glow, corner = 40.dp, blur = 14.dp, alpha = 0.45f)
            .clip(sectionShape)
            .background(cardBrush)
                .then(if (isDay) Modifier.border(1.5.dp, glow.copy(alpha = 0.75f), sectionShape) else Modifier)
            .then(dragModifier)
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(interactionSource = noRipple, indication = null, onClick = openPlayer),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .softGlow(glow, corner = 14.dp, blur = 18.dp, alpha = 0.7f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(glow.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center
            ) {
                when {
                    art != null -> androidx.compose.foundation.Image(
                        bitmap = art, contentDescription = "Album art",
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.size(56.dp)
                    )
                    appIcon != null -> androidx.compose.foundation.Image(bitmap = appIcon, contentDescription = null, modifier = Modifier.size(44.dp))
                    else -> Text("♪", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    np.title, color = GlowTokens.Ink, fontSize = 18.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (np.artist.isNotBlank()) {
                    Text(
                        np.artist, color = accent, fontSize = 15.sp,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                if (appLabel != null) {
                    Text(appLabel, color = GlowTokens.Ink.copy(alpha = 0.5f), fontSize = 11.sp, maxLines = 1)
                }
            }
        }

        if (np.durationMs > 0L) {
            Spacer(Modifier.height(10.dp))
            WavyProgress(
                fraction = fraction, playing = np.isPlaying, color = glow,
                stroke = 5.dp, amplitude = 3.5.dp, wavelength = 26.dp, marker = pastel,
                modifier = Modifier.fillMaxWidth().height(18.dp)
            )
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTrackTime(pos), color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text("−" + formatTrackTime((np.durationMs - pos).coerceAtLeast(0L)), color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }

        Row(
            modifier = Modifier.padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            GlassMediaButton("⏮", size = 46.dp) { GlowNotificationService.skipPrevious() }
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .softGlow(glow, corner = 33.dp, blur = 18.dp, alpha = 0.55f)
                    .clip(CircleShape)
                    .background(if (isDay) glow else pastel)
                    .border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                    .clickable(onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center
            ) {
                Text(if (np.isPlaying) "❚❚" else "▶", color = if (isDay) Color.White else deep, fontSize = 22.sp, fontWeight = FontWeight.Black)
            }
            GlassMediaButton("⏭", size = 46.dp) { GlowNotificationService.skipNext() }
        }
        ExpandHandle(expanded = true, color = GlowTokens.Ink) { onExpandedChange(false) }
    }
}

/** Small grabber under the music section: shows which way a swipe goes; tap toggles. */
@Composable
private fun ExpandHandle(expanded: Boolean, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(16.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(if (expanded) "︿" else "﹀", color = color.copy(alpha = 0.45f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun GlassMediaButton(glyph: String, size: Dp, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(GlowTokens.Ink.copy(alpha = 0.10f))
            .border(1.dp, GlowTokens.Ink.copy(alpha = 0.22f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(glyph, color = GlowTokens.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

/** The same hue, much darker: glyphs on the pastel play button and day-mode accents. */
private fun shadeOf(c: Color, value: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.toArgb(), hsv)
    // Neutral (black-and-white art) stays neutral: charcoal, not a tinted hue.
    if (hsv[1] >= 0.2f) hsv[1] = hsv[1].coerceAtLeast(0.7f) else hsv[1] = hsv[1] * 0.5f
    hsv[2] = value
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** A blurred glow behind a rounded shape, in [color]. */
private fun Modifier.softGlow(color: Color, corner: Dp, blur: Dp, alpha: Float): Modifier = drawWithCache {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        maskFilter = android.graphics.BlurMaskFilter(blur.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
        this.color = color.copy(alpha = alpha).toArgb()
    }
    val r = corner.toPx()
    onDrawBehind {
        drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint) }
    }
}

private fun formatTrackTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600; val m = (total % 3600) / 60; val sec = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** "20 min", or rounded to the quarter hour past an hour ("1 hr 15 min"). */
private fun roundMins(mins: Int): String {
    val m = mins.coerceAtLeast(1)
    if (m < 60) return "$m min"
    val q = ((m + 7) / 15) * 15
    val h = q / 60; val r = q % 60
    return if (r == 0) "$h hr" else "$h hr $r min"
}


/**
 * Progress line whose played part is a travelling wave (like the system media player);
 * the wave flattens out when paused. The rest of the track stays a flat line.
 */
@Composable
private fun WavyProgress(
    fraction: Float,
    playing: Boolean,
    color: Color,
    stroke: Dp,
    amplitude: Dp,
    wavelength: Dp,
    modifier: Modifier = Modifier,
    marker: Color? = null
) {
    val amp by animateFloatAsState(if (playing) 1f else 0f, tween(500), label = "waveAmp")
    val shown by animateFloatAsState(fraction, tween(900, easing = LinearEasing), label = "waveFrac")
    val phase = rememberInfiniteTransition(label = "wave").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "phase"
    )
    val path = remember { androidx.compose.ui.graphics.Path() }
    Box(modifier.drawBehind {
        val sw = stroke.toPx()
        val y = size.height / 2f
        val end = (size.width * shown).coerceIn(sw / 2, size.width - sw / 2)
        drawLine(color.copy(alpha = 0.28f), Offset(end, y), Offset(size.width - sw / 2, y), sw * 0.8f, StrokeCap.Round)
        val a = amplitude.toPx() * amp
        val wl = wavelength.toPx()
        val ph = phase.value * wl
        path.reset()
        var x = sw / 2
        path.moveTo(x, y + a * kotlin.math.sin((x - ph) / wl * 2f * Math.PI.toFloat()))
        while (x < end) {
            x = (x + 2f).coerceAtMost(end)
            // Taper the wave into the play head so it meets the flat track cleanly.
            val taper = ((end - x) / (wl / 2)).coerceIn(0f, 1f)
            path.lineTo(x, y + a * taper * kotlin.math.sin((x - ph) / wl * 2f * Math.PI.toFloat()))
        }
        drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = StrokeCap.Round))
        if (marker != null) {
            val w = 4.dp.toPx()
            drawRoundRect(
                marker,
                topLeft = Offset(end - w / 2, 0f),
                size = androidx.compose.ui.geometry.Size(w, size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2, w / 2)
            )
        }
    })
}
