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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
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
import com.glowlauncher.ui.components.GlowBottomSheetPanel
import com.glowlauncher.ui.home.LauncherUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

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
    val scope = rememberCoroutineScope()
    var activeLetter by remember { mutableStateOf<Char?>(null) }
    var scrubJob by remember { mutableStateOf<Job?>(null) }
    var isPullingDrawerDown by remember { mutableStateOf(false) }

    val borderGlow = Color(uiState.allAppsBorderColorArgb)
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
                if (isAtTop() && available.y > 0f && source == NestedScrollSource.UserInput) {
                    isPullingDrawerDown = true
                    onDrawerDragDelta(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (isPullingDrawerDown || (isAtTop() && available.y > 350f)) {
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

    // Full-width bottom sheet rising cleanly under the status bar (no harsh black box seam!)
    Box(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(top = 8.dp)
            .imePadding()
    ) {
        GlowBottomSheetPanel(
            glowColor = borderGlow,
            topCornerRadius = 32.dp,
            contentPadding = PaddingValues(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 0.dp),
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures(onTap = {}) }
        ) {
            // Top Drag Handle + Frosted Search Bar (tracks finger 1-to-1 with real VelocityTracker)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 4.dp)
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
                                text = "Search ${uiState.allApps.size} apps…",
                                color = Color.White.copy(alpha = 0.56f),
                                fontSize = 15.sp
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
                                .clickable {
                                    activeLetter = null
                                    onQueryChange("")
                                }
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    state = gridState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .nestedScroll(nestedScrollConnection),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)
                ) {
                    if (!isSearching && uiState.suggestedApps.isNotEmpty()) {
                        item(span = { GridItemSpan(4) }) {
                            Text(
                                text = "RECENTLY USED",
                                color = Color.White.copy(alpha = 0.58f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp
                            )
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
                                iconSize = 56.dp,
                                enableIdleHalo = false,
                                onClick = { onLaunchApp(app.key) },
                                onLongClick = {
                                    onFocusApp(app.key)
                                    onLongPressApp(app)
                                }
                            )
                        }

                        item(span = { GridItemSpan(4) }) {
                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.14f),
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
                                    "ALL APPS"
                                },
                                color = Color.White.copy(alpha = 0.58f),
                                fontSize = 11.sp,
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
                                iconSize = 56.dp,
                                dimmed = !isSearching && activeLetter != null && letter != activeLetter,
                                enableIdleHalo = false,
                                onClick = { onLaunchApp(app.key) },
                                onLongClick = {
                                    onFocusApp(app.key)
                                    onLongPressApp(app)
                                }
                            )
                        }
                    }
                }

                // Sleek Right-Edge A–Z Fast-Scrubber Rail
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
                            .padding(start = 2.dp, bottom = 12.dp)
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
                                    color = if (isSelected) Color(0xFF0A121A) else Color.White.copy(alpha = 0.56f),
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
