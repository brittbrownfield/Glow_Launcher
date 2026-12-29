package com.glowlauncher.ui.home

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.data.weather.OpenMeteoClient
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.GridSlot
import com.glowlauncher.model.NowPlayingState
import com.glowlauncher.ui.components.GlowAppTile
import com.glowlauncher.ui.components.GlowFrostedPill
import com.glowlauncher.ui.components.GlowFrostedTray
import com.glowlauncher.ui.components.GlowWeatherCard
import com.glowlauncher.ui.theme.GlowTokens
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HomeScreen(
    uiState: LauncherUiState,
    iconProvider: (String) -> Drawable?,
    pagerState: PagerState,
    onLaunchApp: (String) -> Unit,
    onLongPressHomeApp: (AppEntry, GridSlot) -> Unit,
    onLongPressDockApp: (AppEntry) -> Unit,
    onSelectSwapTarget: (Int, Int, Int) -> Unit,
    onCancelSwap: () -> Unit,
    onSwipeUpAllApps: () -> Unit,
    onSwipeDownShade: () -> Unit,
    onLongPressWallpaper: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onWeatherClick: () -> Unit,
    onRefreshWeather: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Live minute clock ticker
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

    var verticalDragTotal by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                if (flareAlpha > 0.01f) {
                    drawIntoCanvas { canvas ->
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = flareColor.copy(alpha = flareAlpha).toArgb()
                            style = Paint.Style.STROKE
                            strokeWidth = 22.dp.toPx()
                            maskFilter = BlurMaskFilter(36.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                        }
                        canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = { onLongPressWallpaper() }
                )
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { verticalDragTotal = 0f },
                    onVerticalDrag = { _, dragAmount -> verticalDragTotal += dragAmount },
                    onDragEnd = {
                        val thresholdPx = 150f
                        when {
                            verticalDragTotal < -thresholdPx -> onSwipeUpAllApps()
                            verticalDragTotal > thresholdPx -> onSwipeDownShade()
                        }
                        verticalDragTotal = 0f
                    }
                )
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Swap mode banner when active
            AnimatedVisibility(
                visible = uiState.swapSourceSlot != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                val sourceApp = uiState.swapSourceSlot?.let { uiState.appsByKey[it.appKey] }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    GlowFrostedPill(
                        accentColor = Color(0xFF38BDF8),
                        onClick = onCancelSwap
                    ) {
                        Text(
                            text = "Tap any slot to move ${sourceApp?.label ?: "app"} · Tap here to cancel",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // Horizontal Pager: Page 0 (Home) + Pages 1..N (Optional Right Pages)
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { pageIndex ->
                if (pageIndex == 0) {
                    HomePrimaryPage(
                        uiState = uiState,
                        clockTick = clockTick,
                        iconProvider = iconProvider,
                        onLaunchApp = onLaunchApp,
                        onLongPressHomeApp = onLongPressHomeApp,
                        onSelectSwapTarget = onSelectSwapTarget,
                        onTogglePlayPause = onTogglePlayPause,
                        onWeatherClick = onWeatherClick
                    )
                } else {
                    HomeRightPage(
                        pageIndex = pageIndex,
                        uiState = uiState,
                        iconProvider = iconProvider,
                        onLaunchApp = onLaunchApp,
                        onLongPressHomeApp = onLongPressHomeApp,
                        onSelectSwapTarget = onSelectSwapTarget,
                        onRefreshWeather = onRefreshWeather
                    )
                }
            }

            // Page Indicator Dots (when extra right pages exist)
            if (uiState.settings.rightPageCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val totalPages = 1 + uiState.settings.rightPageCount
                    for (i in 0 until totalPages) {
                        val active = pagerState.currentPage == i
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .height(6.dp)
                                .width(if (active) 18.dp else 6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) Color.White else Color.White.copy(alpha = 0.40f)
                                )
                        )
                    }
                }
            }

            // Persistent Bottom Dock (Phone, Messages, Browser, Camera, etc.)
            PersistentBottomDock(
                uiState = uiState,
                iconProvider = iconProvider,
                onLaunchApp = onLaunchApp,
                onLongPressDockApp = onLongPressDockApp,
                onSwipeUpAllApps = onSwipeUpAllApps
            )
        }
    }
}

@Composable
private fun HomePrimaryPage(
    uiState: LauncherUiState,
    clockTick: Long,
    iconProvider: (String) -> Drawable?,
    onLaunchApp: (String) -> Unit,
    onLongPressHomeApp: (AppEntry, GridSlot) -> Unit,
    onSelectSwapTarget: (Int, Int, Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onWeatherClick: () -> Unit
) {
    val now = remember(clockTick) { LocalDateTime.now() }
    val timeText = remember(now) { now.format(DateTimeFormatter.ofPattern("h:mm", Locale.getDefault())) }
    val dateText = remember(now) { now.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Adaptive Frosted Pill (No TV quick settings or All Apps pills)
        AdaptiveTopHeader(
            uiState = uiState,
            timeText = timeText,
            dateText = dateText,
            onWeatherClick = onWeatherClick,
            onTogglePlayPause = onTogglePlayPause
        )

        // Open middle wallpaper breathing room
        Spacer(modifier = Modifier.weight(1f))

        // Bottom 4x4 Home Grid
        val gridContent: @Composable () -> Unit = {
            GridMatrix(
                page = 0,
                rows = 4,
                cols = 4,
                uiState = uiState,
                iconProvider = iconProvider,
                onLaunchApp = onLaunchApp,
                onLongPressHomeApp = onLongPressHomeApp,
                onSelectSwapTarget = onSelectSwapTarget
            )
        }

        if (uiState.settings.frostedGridTray) {
            GlowFrostedTray(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                gridContent()
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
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
    onTogglePlayPause: () -> Unit
) {
    val snapshot = uiState.weather.snapshot
    val weatherAccent = when {
        snapshot == null -> GlowTokens.AmbientDefaultAccent
        snapshot.isNight -> Color(0xFF38BDF8)
        else -> Color(0xFFF59E0B)
    }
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
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (nowPlaying != null) {
            // Compact Weather + Clock row above stacked glowing Now Playing pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlowFrostedPill(
                    accentColor = weatherAccent,
                    onClick = onWeatherClick
                ) {
                    Text(
                        text = weatherLabel,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "|",
                        color = Color.White.copy(alpha = 0.4f),
                        fontSize = 13.sp
                    )
                    Text(
                        text = timeText,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Text(
                    text = dateText,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    style = TextStyle(
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.7f),
                            offset = Offset(0f, 1f),
                            blurRadius = 6f
                        )
                    )
                )
            }

            val mediaGlow = Color(
                uiState.glowColorsByPackage[nowPlaying.packageName]
                    ?: BrandGlowColors.selectGlowColor(nowPlaying.packageName, emptyList())
            )
            GlowFrostedPill(
                accentColor = mediaGlow,
                cornerRadius = 20.dp,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(mediaGlow.copy(alpha = 0.85f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = nowPlaying.title,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (nowPlaying.artist.isNotBlank()) {
                        Text(
                            text = nowPlaying.artist,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.20f))
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (nowPlaying.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (nowPlaying.isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else {
            // Calm State: Frosted Weather + Date Pill above 44sp Light Clock
            GlowFrostedPill(
                accentColor = weatherAccent,
                onClick = onWeatherClick
            ) {
                Text(
                    text = weatherLabel,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "|",
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 13.sp
                )
                Text(
                    text = dateText,
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Text(
                text = timeText,
                color = Color.White,
                fontSize = 44.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = (-1).sp,
                modifier = Modifier.padding(start = 4.dp),
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.55f),
                        offset = Offset(0f, 4f),
                        blurRadius = 18f
                    )
                )
            )
        }
    }
}

@Composable
private fun HomeRightPage(
    pageIndex: Int,
    uiState: LauncherUiState,
    iconProvider: (String) -> Drawable?,
    onLaunchApp: (String) -> Unit,
    onLongPressHomeApp: (AppEntry, GridSlot) -> Unit,
    onSelectSwapTarget: (Int, Int, Int) -> Unit,
    onRefreshWeather: () -> Unit
) {
    val showWeather = pageIndex == 1 && uiState.settings.showPage2WeatherCard
    val rows = if (showWeather) 2 else 4

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        if (showWeather) {
            GlowWeatherCard(
                weather = uiState.weather.snapshot,
                unit = uiState.settings.tempUnit,
                isLoading = uiState.weather.isLoading,
                onRefresh = onRefreshWeather,
                modifier = Modifier.padding(top = 12.dp)
            )
        } else {
            Spacer(Modifier.height(12.dp))
        }

        Spacer(Modifier.weight(1f))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        ) {
            GridMatrix(
                page = pageIndex,
                rows = rows,
                cols = 4,
                uiState = uiState,
                iconProvider = iconProvider,
                onLaunchApp = onLaunchApp,
                onLongPressHomeApp = onLongPressHomeApp,
                onSelectSwapTarget = onSelectSwapTarget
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
    iconProvider: (String) -> Drawable?,
    onLaunchApp: (String) -> Unit,
    onLongPressHomeApp: (AppEntry, GridSlot) -> Unit,
    onSelectSwapTarget: (Int, Int, Int) -> Unit
) {
    val pageSlots = remember(uiState.layout.gridSlots, page) {
        uiState.layout.gridSlots
            .filter { it.page == page }
            .associateBy { it.col to it.row }
    }
    val inSwapMode = uiState.swapSourceSlot != null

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
                    val slot = pageSlots[col to row]
                    val app = slot?.let { uiState.appsByKey[it.appKey] }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(78.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (app != null && slot != null) {
                            val glowColor = Color(
                                uiState.glowColorsByKey[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB
                            )
                            val isSwapSource = uiState.swapSourceSlot == slot
                            GlowAppTile(
                                app = app,
                                iconDrawable = iconProvider(app.key),
                                glowColor = glowColor,
                                intensity = uiState.settings.haloIntensity,
                                unreadCount = uiState.unreadCountsByPackage[app.packageName] ?: 0,
                                unreadBoostEnabled = uiState.settings.unreadBoostEnabled,
                                isFlaring = uiState.flareAppKey == app.key || isSwapSource,
                                showLabel = true,
                                showPinDot = false,
                                onClick = {
                                    if (inSwapMode) {
                                        onSelectSwapTarget(page, col, row)
                                    } else {
                                        onLaunchApp(app.key)
                                    }
                                },
                                onLongClick = { onLongPressHomeApp(app, slot) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else if (inSwapMode) {
                            // Highlight empty drop target during swap mode
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .border(
                                        1.2.dp,
                                        Color.White.copy(alpha = 0.45f),
                                        RoundedCornerShape(16.dp)
                                    )
                                    .clickable { onSelectSwapTarget(page, col, row) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("+", color = Color.White.copy(alpha = 0.75f), fontSize = 18.sp)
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
    iconProvider: (String) -> Drawable?,
    onLaunchApp: (String) -> Unit,
    onLongPressDockApp: (AppEntry) -> Unit,
    onSwipeUpAllApps: () -> Unit
) {
    val slotCount = uiState.settings.dockSlotCount.coerceIn(4, 5)
    val dockByIndex = remember(uiState.layout.dockSlots) {
        uiState.layout.dockSlots.associateBy { it.index }
    }

    val dockRow: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (index in 0 until slotCount) {
                val app = dockByIndex[index]?.let { uiState.appsByKey[it.appKey] }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    if (app != null) {
                        val glowColor = Color(
                            uiState.glowColorsByKey[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB
                        )
                        GlowAppTile(
                            app = app,
                            iconDrawable = iconProvider(app.key),
                            glowColor = glowColor,
                            intensity = uiState.settings.haloIntensity,
                            unreadCount = uiState.unreadCountsByPackage[app.packageName] ?: 0,
                            unreadBoostEnabled = uiState.settings.unreadBoostEnabled,
                            isFlaring = uiState.flareAppKey == app.key,
                            showLabel = uiState.settings.showDockLabels,
                            showPinDot = false,
                            iconSize = if (slotCount == 5) 48.dp else 52.dp,
                            onClick = { onLaunchApp(app.key) },
                            onLongClick = { onLongPressDockApp(app) }
                        )
                    } else {
                        Spacer(Modifier.size(52.dp))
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
        if (uiState.settings.frostedDockPill) {
            GlowFrostedTray(
                cornerRadius = 26.dp,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                dockRow()
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
            ) {
                dockRow()
            }
        }

        // Subtle swipe-up pill handle to open All Apps on tap too
        Box(
            modifier = Modifier
                .width(64.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.50f))
                .clickable(onClick = onSwipeUpAllApps)
        )
    }
}
