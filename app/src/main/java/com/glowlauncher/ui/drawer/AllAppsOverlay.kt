package com.glowlauncher.ui.drawer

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.domain.AppDrawerFilter
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.model.AppEntry
import com.glowlauncher.ui.components.GlowAppTile
import com.glowlauncher.ui.components.GlowOverlayPanel
import com.glowlauncher.ui.home.LauncherUiState
import com.glowlauncher.ui.theme.GlowTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun AllAppsOverlay(
    uiState: LauncherUiState,
    iconProvider: (String) -> ImageBitmap?,
    blurEnabled: Boolean,
    onQueryChange: (String) -> Unit,
    onFocusApp: (String) -> Unit,
    onLaunchApp: (String) -> Unit,
    onLongPressApp: (AppEntry) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    var activeLetter by remember { mutableStateOf<Char?>(null) }
    var scrubJob by remember { mutableStateOf<Job?>(null) }

    val borderGlow = Color(uiState.allAppsBorderColorArgb)
    val isSearching = uiState.searchQuery.isNotBlank()
    val dismissPullThresholdPx = with(LocalDensity.current) { 48.dp.toPx() }
    var pullDownOffsetPx by remember { mutableFloatStateOf(0f) }

    fun isAtTop(): Boolean =
        gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0

    // Native-feeling swipe-down-to-close from anywhere when at the top of the app list
    val nestedScrollConnection = remember(dismissPullThresholdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // If user already started pulling down to dismiss and reverses upward, reclaim offset first
                if (pullDownOffsetPx > 0f && available.y < 0f) {
                    val consumedY = maxOf(available.y, -pullDownOffsetPx)
                    pullDownOffsetPx += consumedY
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (isAtTop() && available.y > 0f && source == NestedScrollSource.UserInput) {
                    pullDownOffsetPx = (pullDownOffsetPx + available.y * 0.65f).coerceAtMost(260f)
                    if (pullDownOffsetPx >= dismissPullThresholdPx) {
                        pullDownOffsetPx = 0f
                        onDismiss()
                    }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (isAtTop() && (available.y > 320f || pullDownOffsetPx >= dismissPullThresholdPx * 0.65f)) {
                    pullDownOffsetPx = 0f
                    onDismiss()
                    return available
                }
                pullDownOffsetPx = 0f
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (isAtTop() && available.y > 320f) {
                    pullDownOffsetPx = 0f
                    onDismiss()
                } else {
                    pullDownOffsetPx = 0f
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

    val scrimAlpha = if (blurEnabled) 0.42f else 0.78f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = scrimAlpha))
            // Consume taps/long-presses so HomeScreen underneath cannot receive them
            .pointerInput(Unit) { detectTapGestures(onTap = {}) }
            .systemBarsPadding()
            .imePadding()
            .padding(GlowTokens.OverlayInset)
    ) {
        GlowOverlayPanel(
            glowColor = borderGlow,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = pullDownOffsetPx
                }
        ) {
            // Top Header + Drag Handle (swiping down anywhere on header/search closes immediately)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(dismissPullThresholdPx) {
                        var dragSum = 0f
                        detectVerticalDragGestures(
                            onDragStart = { dragSum = 0f },
                            onDragCancel = {
                                dragSum = 0f
                                pullDownOffsetPx = 0f
                            },
                            onVerticalDrag = { _, dy ->
                                if (dy > 0f || dragSum > 0f) {
                                    dragSum = (dragSum + dy).coerceAtLeast(0f)
                                    pullDownOffsetPx = (dragSum * 0.65f).coerceAtMost(240f)
                                }
                            },
                            onDragEnd = {
                                if (dragSum >= dismissPullThresholdPx * 0.75f) {
                                    pullDownOffsetPx = 0f
                                    onDismiss()
                                } else {
                                    pullDownOffsetPx = 0f
                                }
                                dragSum = 0f
                            }
                        )
                    }
            ) {
                // Visual swipe-down pill handle
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.45f))
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.14f))
                                .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Apps,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "All apps · ${uiState.allApps.size}",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "HOLD TO PIN · SWIPE DOWN TO CLOSE",
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 9.5.sp,
                                letterSpacing = 0.7.sp
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Close", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Frosted Search Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.38f), CircleShape)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search apps",
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(18.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (uiState.searchQuery.isEmpty()) {
                            Text(
                                text = "Search apps…",
                                color = Color.White.copy(alpha = 0.58f),
                                fontSize = 14.sp
                            )
                        }
                        BasicTextField(
                            value = uiState.searchQuery,
                            onValueChange = {
                                activeLetter = null
                                onQueryChange(it)
                            },
                            singleLine = true,
                            cursorBrush = SolidColor(borderGlow),
                            textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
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
                                .size(18.dp)
                                .clickable {
                                    activeLetter = null
                                    onQueryChange("")
                                }
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    state = gridState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .nestedScroll(nestedScrollConnection),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp)
                ) {
                    if (!isSearching && uiState.suggestedApps.isNotEmpty()) {
                        item(span = { GridItemSpan(4) }) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "SUGGESTED · RECENTLY USED",
                                    color = Color.White.copy(alpha = 0.76f),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.8.sp
                                )
                                Text(
                                    text = "${uiState.suggestedApps.size}",
                                    color = Color.White.copy(alpha = 0.52f),
                                    fontSize = 10.5.sp
                                )
                            }
                        }

                        items(
                            items = uiState.suggestedApps,
                            key = { "suggested_${it.key}" }
                        ) { app ->
                            val glowColor = Color(
                                uiState.glowColorsByKey[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB
                            )
                            GlowAppTile(
                                app = app,
                                iconBitmap = iconProvider(app.key),
                                glowColor = glowColor,
                                intensity = uiState.settings.haloIntensity,
                                unreadCount = uiState.unreadCountsByPackage[app.packageName] ?: 0,
                                unreadBoostEnabled = uiState.settings.unreadBoostEnabled,
                                isFlaring = uiState.drawerFocusedAppKey == app.key,
                                showLabel = true,
                                showPinDot = app.key in uiState.pinnedKeys,
                                iconSize = 58.dp,
                                onClick = { onLaunchApp(app.key) },
                                onLongClick = {
                                    onFocusApp(app.key)
                                    onLongPressApp(app)
                                }
                            )
                        }

                        item(span = { GridItemSpan(4) }) {
                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.18f),
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }

                    item(span = { GridItemSpan(4) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isSearching) {
                                    "MATCHES (${uiState.filteredAlphaApps.size})"
                                } else {
                                    "ALL APPS · A–Z"
                                },
                                color = Color.White.copy(alpha = 0.76f),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp
                            )
                            if (activeLetter != null && !isSearching) {
                                Text(
                                    text = "$activeLetter  ✕",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.18f))
                                        .clickable { activeLetter = null }
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    if (uiState.filteredAlphaApps.isEmpty()) {
                        item(span = { GridItemSpan(4) }) {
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
                        items(
                            items = uiState.filteredAlphaApps,
                            key = { "alpha_${it.key}" }
                        ) { app ->
                            val glowColor = Color(
                                uiState.glowColorsByKey[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB
                            )
                            val letter = AppDrawerFilter.indexLetterFor(app.label)
                            val isTopSearchMatch = isSearching && uiState.filteredAlphaApps.firstOrNull()?.key == app.key
                            GlowAppTile(
                                app = app,
                                iconBitmap = iconProvider(app.key),
                                glowColor = glowColor,
                                intensity = uiState.settings.haloIntensity,
                                unreadCount = uiState.unreadCountsByPackage[app.packageName] ?: 0,
                                unreadBoostEnabled = uiState.settings.unreadBoostEnabled,
                                isFlaring = isTopSearchMatch || uiState.drawerFocusedAppKey == app.key,
                                showLabel = true,
                                showPinDot = app.key in uiState.pinnedKeys,
                                iconSize = 58.dp,
                                dimmed = !isSearching && activeLetter != null && letter != activeLetter,
                                onClick = { onLaunchApp(app.key) },
                                onLongClick = {
                                    onFocusApp(app.key)
                                    onLongPressApp(app)
                                }
                            )
                        }
                    }
                }

                // Responsive Right-Edge A–Z Fast-Scrubber Rail
                if (!isSearching && uiState.indexLetters.isNotEmpty()) {
                    var railHeightPx by remember { mutableIntStateOf(1) }

                    fun jumpToLetter(letter: Char) {
                        activeLetter = letter
                        val firstIdx = uiState.filteredAlphaApps.indexOfFirst {
                            AppDrawerFilter.indexLetterFor(it.label) == letter
                        }
                        if (firstIdx >= 0) {
                            onFocusApp(uiState.filteredAlphaApps[firstIdx].key)
                            scrubJob?.cancel()
                            scrubJob = scope.launch {
                                gridState.scrollToItem(alphaStartOffset + firstIdx)
                            }
                        }
                    }

                    fun selectLetterAtFraction(yPx: Float) {
                        val letters = uiState.indexLetters
                        if (letters.isEmpty()) return
                        val idx = ((yPx / railHeightPx.coerceAtLeast(1)) * letters.size)
                            .toInt()
                            .coerceIn(0, letters.lastIndex)
                        jumpToLetter(letters[idx])
                    }

                    Column(
                        modifier = Modifier
                            .width(20.dp)
                            .fillMaxHeight()
                            .padding(start = 2.dp)
                            .onSizeChanged { railHeightPx = it.height }
                            .pointerInput(uiState.indexLetters, uiState.filteredAlphaApps) {
                                detectVerticalDragGestures(
                                    onDragStart = { offset -> selectLetterAtFraction(offset.y) },
                                    onVerticalDrag = { change, _ -> selectLetterAtFraction(change.position.y) }
                                )
                            },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        uiState.indexLetters.forEach { letter ->
                            val isSelected = activeLetter == letter
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .clip(CircleShape)
                                    .background(if (isSelected) Color.White else Color.Transparent)
                                    .clickable {
                                        if (activeLetter == letter) {
                                            activeLetter = null
                                        } else {
                                            jumpToLetter(letter)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = letter.toString(),
                                    color = if (isSelected) Color(0xFF0A121A) else Color.White.copy(alpha = 0.65f),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
