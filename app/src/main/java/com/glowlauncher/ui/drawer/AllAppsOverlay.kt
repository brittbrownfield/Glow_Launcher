package com.glowlauncher.ui.drawer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.domain.AppDrawerFilter
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.model.AppEntry
import com.glowlauncher.ui.components.DrawerAppTile
import com.glowlauncher.ui.components.GlowBottomSheetPanel
import com.glowlauncher.ui.home.LauncherUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun AllAppsOverlay(
    uiState: LauncherUiState,
    iconProvider: (String) -> ImageBitmap?,
    onQueryChange: (String) -> Unit,
    onFocusApp: (String) -> Unit,
    onLaunchApp: (String) -> Unit,
    onLongPressApp: (AppEntry) -> Unit,
    onDrawerDragDelta: (Float) -> Unit,
    onDrawerDragEnd: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val gridState = rememberLazyGridState()
    val density = LocalDensity.current
    var isPullingDrawerDown by remember { mutableStateOf(false) }

    val baseBorderGlow = Color(uiState.allAppsBorderColorArgb)
    val isSearching = uiState.searchQuery.isNotBlank()

    fun isAtTop(): Boolean =
        gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0

    // Stock-Pixel style 1-to-1 pull-down dismissal from top of the app list
    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (isPullingDrawerDown && source == NestedScrollSource.UserInput) {
                    onDrawerDragDelta(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (available.y > 0f && source == NestedScrollSource.UserInput && isAtTop()) {
                    isPullingDrawerDown = true
                    onDrawerDragDelta(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (isPullingDrawerDown || (available.y > 350f && isAtTop())) {
                    isPullingDrawerDown = false
                    onDrawerDragEnd(available.y)
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (isPullingDrawerDown) {
                    isPullingDrawerDown = false
                    onDrawerDragEnd(available.y)
                }
                return Velocity.Zero
            }
        }
    }

    val alphaStartOffset = remember(isSearching, uiState.suggestedApps.size) {
        if (isSearching || uiState.suggestedApps.isEmpty()) {
            1
        } else {
            1 + uiState.suggestedApps.size + 2
        }
    }

    val letterIndexMap = remember(uiState.filteredAlphaApps) {
        AppDrawerFilter.buildLetterIndexMap(uiState.filteredAlphaApps)
    }

    val firstAppKeyByLetter = remember(uiState.filteredAlphaApps) {
        AppDrawerFilter.buildFirstAppKeyByLetter(uiState.filteredAlphaApps)
    }

    val firstAppKeys = remember(firstAppKeyByLetter) {
        firstAppKeyByLetter.values.toSet()
    }

    // Held as State objects (NOT delegated here) so changes NEVER recompose AllAppsOverlay or the grid!
    val scrubbingLetterState = remember { mutableStateOf<Char?>(null) }
    val tappedLetterState = remember { mutableStateOf<Char?>(null) }
    val fallbackFocusYPx = with(density) { 150.dp.roundToPx() }

    val highlightedLetterState = remember(
        isSearching,
        gridState,
        uiState.filteredAlphaApps,
        firstAppKeys,
        alphaStartOffset,
        fallbackFocusYPx,
        letterIndexMap
    ) {
        derivedStateOf {
            if (isSearching) return@derivedStateOf null
            scrubbingLetterState.value ?: tappedLetterState.value ?: run {
                // At the very bottom the last letters can never reach the focus line,
                // so the rail would stick on W. Light up the final letter instead.
                if (!gridState.canScrollForward && gridState.canScrollBackward) {
                    letterIndexMap.maxByOrNull { it.value }?.key?.let { return@derivedStateOf it }
                }
                val layoutInfo = gridState.layoutInfo
                val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
                val focusYPx = if (viewportHeight > 0) {
                    (viewportHeight * 0.24f).roundToInt()
                } else {
                    fallbackFocusYPx
                }
                val visibleItems = layoutInfo.visibleItemsInfo.map { item ->
                    AppDrawerFilter.VisibleGridItem(
                        gridIndex = item.index,
                        topPx = item.offset.y,
                        heightPx = item.size.height
                    )
                }
                AppDrawerFilter.resolveFocalLetter(
                    sortedApps = uiState.filteredAlphaApps,
                    firstAppKeys = firstAppKeys,
                    alphaStartOffset = alphaStartOffset,
                    firstVisibleGridIndex = gridState.firstVisibleItemIndex,
                    visibleItems = visibleItems,
                    focusYPx = focusYPx
                )
            }
        }
    }

    val activeAnchorKeyState = remember(highlightedLetterState, firstAppKeyByLetter) {
        derivedStateOf {
            val letter = highlightedLetterState.value ?: return@derivedStateOf null
            firstAppKeyByLetter[letter]
        }
    }

    val activeSheetGlowProvider: () -> Color = {
        if (isSearching) {
            baseBorderGlow
        } else {
            val anchorKey = activeAnchorKeyState.value
            val argb = anchorKey?.let { uiState.glowColorsByKey[it] } ?: uiState.allAppsBorderColorArgb
            Color(argb)
        }
    }

    // Floating frosted glass panel with full-perimeter OLED glow around all 4 rounded corners
    Box(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .imePadding()
    ) {
        GlowBottomSheetPanel(
            glowColorProvider = activeSheetGlowProvider,
            topCornerRadius = 30.dp,
            contentPadding = PaddingValues(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 6.dp),
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures(onTap = {}) }
        ) {
            // Top Drag Handle + Frosted Search Bar (tracks finger 1-to-1 with real VelocityTracker)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 6.dp)
                    .pointerInput(Unit) {
                        val tracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = { tracker.resetTracking() },
                            onDragCancel = { onDrawerDragEnd(0f) },
                            onVerticalDrag = { change, dy ->
                                tracker.addPosition(change.uptimeMillis, change.position)
                                onDrawerDragDelta(dy)
                            },
                            onDragEnd = {
                                val vy = runCatching { tracker.calculateVelocity().y }.getOrDefault(0f)
                                onDrawerDragEnd(vy)
                            }
                        )
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.45f))
                    )
                }

                // Sleek Frosted Search Pill
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search apps",
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(19.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (uiState.searchQuery.isEmpty()) {
                            Text(
                                text = "Search",
                                color = Color.White.copy(alpha = 0.56f),
                                fontSize = 15.sp
                            )
                        }
                        BasicTextField(
                            value = uiState.searchQuery,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            cursorBrush = SolidColor(baseBorderGlow),
                            textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    uiState.filteredAlphaApps.firstOrNull()?.let { onLaunchApp(it.key) }
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (isSearching) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = Color.White.copy(alpha = 0.78f),
                            modifier = Modifier
                                .size(19.dp)
                                .clickable { onQueryChange("") }
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val showScrubber = !isSearching && uiState.indexLetters.isNotEmpty()

                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    state = gridState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(end = if (showScrubber) 26.dp else 0.dp)
                        .nestedScroll(nestedScrollConnection),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 72.dp)
                ) {
                    if (!isSearching && uiState.suggestedApps.isNotEmpty()) {
                        item(
                            key = "header_recent",
                            span = { GridItemSpan(4) },
                            contentType = "section_header"
                        ) {
                            Text(
                                text = "SUGGESTED FOR YOU",
                                color = Color.White.copy(alpha = 0.62f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp
                            )
                        }

                        // Featured Recently Used tiles: larger 64dp icons with soft ambient OLED halo
                        items(
                            items = uiState.suggestedApps,
                            key = { "suggested_${it.key}" },
                            contentType = { "recent_app_tile" }
                        ) { app ->
                            val glowColor = Color(
                                uiState.glowColorsByKey[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB
                            )
                            DrawerAppTile(
                                app = app,
                                iconBitmap = iconProvider(app.key),
                                glowColor = glowColor,
                                unreadCount = uiState.unreadCountsByPackage[app.packageName] ?: 0,
                                unreadBoostEnabled = uiState.settings.unreadBoostEnabled,
                                showPinDot = app.key in uiState.pinnedKeys,
                                isHighlighted = false,
                                iconSize = 64.dp,
                                labelFontSize = 12.sp,
                                ambientHalo = true,
                                onClick = { onLaunchApp(app.key) },
                                onLongClick = {
                                    onFocusApp(app.key)
                                    onLongPressApp(app)
                                }
                            )
                        }

                        item(
                            key = "divider_recent",
                            span = { GridItemSpan(4) },
                            contentType = "divider"
                        ) {
                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }

                    item(
                        key = "header_all_apps",
                        span = { GridItemSpan(4) },
                        contentType = "section_header"
                    ) {
                        Text(
                            text = if (isSearching) {
                                "MATCHES (${uiState.filteredAlphaApps.size})"
                            } else {
                                "ALL APPS"
                            },
                            color = Color.White.copy(alpha = 0.58f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp
                        )
                    }

                    if (uiState.filteredAlphaApps.isEmpty()) {
                        item(
                            key = "empty_search",
                            span = { GridItemSpan(4) },
                            contentType = "empty_state"
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No apps match \"${uiState.searchQuery.trim()}\"",
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = 13.sp
                                )
                            }
                        }
                    } else {
                        val topMatchKey = if (isSearching) uiState.filteredAlphaApps.firstOrNull()?.key else null
                        items(
                            items = uiState.filteredAlphaApps,
                            key = { "alpha_${it.key}" },
                            contentType = { "app_tile" }
                        ) { app ->
                            val glowColor = Color(
                                uiState.glowColorsByKey[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB
                            )
                            val isFirstOfLetter = !isSearching && app.key in firstAppKeys
                            DrawerAppTile(
                                app = app,
                                iconBitmap = iconProvider(app.key),
                                glowColor = glowColor,
                                unreadCount = uiState.unreadCountsByPackage[app.packageName] ?: 0,
                                unreadBoostEnabled = uiState.settings.unreadBoostEnabled,
                                showPinDot = app.key in uiState.pinnedKeys,
                                isHighlighted = topMatchKey == app.key,
                                iconSize = 54.dp,
                                labelFontSize = 11.5.sp,
                                ambientHalo = false,
                                activeAnchorProvider = if (isFirstOfLetter) {
                                    { activeAnchorKeyState.value == app.key }
                                } else {
                                    null
                                },
                                onClick = { onLaunchApp(app.key) },
                                onLongClick = {
                                    onFocusApp(app.key)
                                    onLongPressApp(app)
                                }
                            )
                        }
                    }
                }

                // Isolated Right-Edge A–Z Scrubber: tracks scroll live (O -> P -> ...) and triggers
                // the first app of each active alphabet section (e.g. ParkWhiz for P) to glow!
                if (showScrubber) {
                    AlphabetScrubberRail(
                        letters = uiState.indexLetters,
                        letterIndexMap = letterIndexMap,
                        alphaStartOffset = alphaStartOffset,
                        gridState = gridState,
                        highlightedLetterState = highlightedLetterState,
                        scrubbingLetterState = scrubbingLetterState,
                        tappedLetterState = tappedLetterState,
                        accentColorProvider = activeSheetGlowProvider,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun AlphabetScrubberRail(
    letters: List<Char>,
    letterIndexMap: Map<Char, Int>,
    alphaStartOffset: Int,
    gridState: LazyGridState,
    highlightedLetterState: State<Char?>,
    scrubbingLetterState: MutableState<Char?>,
    tappedLetterState: MutableState<Char?>,
    accentColorProvider: () -> Color,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    var railHeightPx by remember { mutableIntStateOf(1) }
    var isProgrammaticJump by remember { mutableStateOf(false) }
    var scrubJob by remember { mutableStateOf<Job?>(null) }

    // The instant the user scrolls the grid manually, release any tapped letter so the highlight
    // immediately tracks whichever section (B's, G's, P's, etc.) they scroll into!
    LaunchedEffect(gridState.isScrollInProgress) {
        if (gridState.isScrollInProgress && scrubbingLetterState.value == null && !isProgrammaticJump) {
            tappedLetterState.value = null
        }
    }

    val highlightedLetter = highlightedLetterState.value
    val activeScrub = scrubbingLetterState.value

    val fallbackJumpOffsetPx = with(density) { 116.dp.roundToPx() }

    fun jumpToLetter(letter: Char) {
        val firstIdx = letterIndexMap[letter] ?: return
        scrubJob?.cancel()
        scrubJob = scope.launch {
            isProgrammaticJump = true
            try {
                val layoutInfo = gridState.layoutInfo
                val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
                val jumpOffsetPx = if (firstIdx == 0) {
                    0
                } else if (viewportHeight > 0) {
                    (viewportHeight * 0.19f).roundToInt()
                } else {
                    fallbackJumpOffsetPx
                }
                gridState.scrollToItem(
                    index = alphaStartOffset + firstIdx,
                    scrollOffset = -jumpOffsetPx
                )
            } finally {
                isProgrammaticJump = false
            }
        }
    }

    fun letterAtY(yPx: Float): Char? {
        if (letters.isEmpty()) return null
        val idx = ((yPx / railHeightPx.coerceAtLeast(1)) * letters.size)
            .toInt()
            .coerceIn(0, letters.lastIndex)
        return letters[idx]
    }

    Box(modifier = modifier) {
        // Floating glowing letter bubble while scrubbing along the alphabet rail
        if (activeScrub != null) {
            val activeIdx = letters.indexOf(activeScrub).coerceAtLeast(0)
            val bubbleSizeDp = 50.dp
            val bubbleSizePx = with(density) { bubbleSizeDp.roundToPx() }
            val rightMarginPx = with(density) { 34.dp.roundToPx() }
            val centerY = ((activeIdx + 0.5f) / letters.size.coerceAtLeast(1)) * railHeightPx
            val topYPx = (centerY - bubbleSizePx / 2f)
                .roundToInt()
                .coerceIn(0, (railHeightPx - bubbleSizePx).coerceAtLeast(0))

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(-rightMarginPx, topYPx) }
                    .size(bubbleSizeDp)
                    .clip(CircleShape)
                    .background(Color(0xFF101C28).copy(alpha = 0.94f))
                    .border(1.5.dp, accentColorProvider().copy(alpha = 0.92f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = activeScrub.toString(),
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Right-Edge A–Z Fast-Scrubber Rail (single gesture handler handles tap + drag at 0ms latency)
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(24.dp)
                .fillMaxHeight()
                .padding(bottom = 12.dp)
                .onSizeChanged { railHeightPx = it.height.coerceAtLeast(1) }
                .pointerInput(letters, letterIndexMap, alphaStartOffset) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        var lastLetter = letterAtY(down.position.y)
                        if (lastLetter != null) {
                            scrubbingLetterState.value = lastLetter
                            tappedLetterState.value = lastLetter
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            jumpToLetter(lastLetter)
                        }
                        drag(down.id) { change ->
                            change.consume()
                            val nextLetter = letterAtY(change.position.y)
                            if (nextLetter != null && nextLetter != lastLetter) {
                                lastLetter = nextLetter
                                scrubbingLetterState.value = nextLetter
                                tappedLetterState.value = nextLetter
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                jumpToLetter(nextLetter)
                            }
                        }
                        scrubbingLetterState.value = null
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            letters.forEach { letter ->
                val isSelected = highlightedLetter == letter
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) Color.White else Color.Transparent),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = letter.toString(),
                        color = if (isSelected) Color(0xFF0A121A) else Color.White.copy(alpha = 0.56f),
                        fontSize = if (isSelected) 10.sp else 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
