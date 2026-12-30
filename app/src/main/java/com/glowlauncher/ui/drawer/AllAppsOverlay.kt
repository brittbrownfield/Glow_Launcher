package com.glowlauncher.ui.drawer

import androidx.compose.animation.animateContentSize
import com.glowlauncher.ui.components.GlowFrostedPill
import androidx.compose.foundation.layout.wrapContentWidth
import com.glowlauncher.ui.theme.GlowTheme
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import com.glowlauncher.ui.theme.GlowTokens
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import com.glowlauncher.model.NewsArticle
import com.glowlauncher.model.CatchUpItem
import com.glowlauncher.domain.CatchUpClassifier
import com.glowlauncher.domain.QuickAnswers
import com.glowlauncher.data.search.DeviceSearch
import com.glowlauncher.data.calendar.CalendarRepository
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.content.Context
import android.Manifest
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
import androidx.compose.ui.layout.layout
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

@OptIn(ExperimentalLayoutApi::class)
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
    onOpenCatchUpItem: (CatchUpItem) -> Unit = {},
    onOpenArticle: (NewsArticle) -> Unit = {},
    onCloseDrawer: () -> Unit = {},
    isOpen: Boolean = false,
    modifier: Modifier = Modifier
) {
    val gridState = rememberLazyGridState()
    val density = LocalDensity.current
    var isPullingDrawerDown by remember { mutableStateOf(false) }

    val baseBorderGlow = Color(uiState.allAppsBorderColorArgb)
    val isSearching = uiState.searchQuery.isNotBlank()

    // Keyboard comes up as soon as the drawer finishes opening; dragging the list puts it away.
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    LaunchedEffect(isOpen, uiState.settings.drawerAutoKeyboard) {
        if (isOpen && uiState.settings.drawerAutoKeyboard) {
            delay(60)
            runCatching { searchFocus.requestFocus() }
            keyboard?.show()
        } else if (!isOpen) {
            keyboard?.hide()
            focusManager.clearFocus()
            // Always reopen at the top, on Suggested for you.
            runCatching { gridState.scrollToItem(0) }
        }
    }
    // Scrolling keeps the keyboard up (the list scrolls in the space above it). A pull-down at
    // the top of the list puts the keyboard away first; the next pull-down closes the drawer.
    val imeVisibleState = rememberUpdatedState(WindowInsets.isImeVisible)

    // ---- Search beyond apps: answers, shortcuts, contacts, settings (off the main thread)
    val context = LocalContext.current
    val searchPrefs = remember { context.getSharedPreferences("glow_search", Context.MODE_PRIVATE) }
    var contactsGranted by remember { mutableStateOf(DeviceSearch.hasContactsPermission(context)) }
    var contactsPromptHidden by remember { mutableStateOf(searchPrefs.getBoolean("hide_contacts_prompt", false)) }
    val contactsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        contactsGranted = granted
        if (!granted) {
            contactsPromptHidden = true
            searchPrefs.edit().putBoolean("hide_contacts_prompt", true).apply()
        }
    }
    var deviceResults by remember { mutableStateOf(DeviceResults()) }
    val labelByPackage = remember(uiState.allApps) { uiState.allApps.associate { it.packageName to it.label } }
    LaunchedEffect(uiState.searchQuery, contactsGranted) {
        val q = uiState.searchQuery
        if (q.isBlank()) {
            deviceResults = DeviceResults()
            return@LaunchedEffect
        }
        val answer = QuickAnswers.answer(q)
        deviceResults = deviceResults.copy(query = q, answer = answer, settings = DeviceSearch.matchSettings(q))
        delay(140)
        deviceResults = withContext(Dispatchers.IO) {
            val shortcuts = DeviceSearch.matchShortcuts(
                DeviceSearch.loadShortcuts(context) { pkg -> labelByPackage[pkg] ?: pkg },
                q
            )
            DeviceResults(
                query = q,
                answer = answer,
                shortcuts = shortcuts,
                contacts = if (contactsGranted) DeviceSearch.searchContacts(context, q) else emptyList(),
                settings = DeviceSearch.matchSettings(q)
            )
        }
    }
    val calendarEvents by CalendarRepository.eventsFlow.collectAsState()
    val q = uiState.searchQuery
    val eventMatches = remember(q, calendarEvents) { calendarEvents.filter { textMatches(it.title, q) || textMatches(it.location, q) }.take(3) }
    val catchUpMatches = remember(q, uiState.catchUpItems) {
        uiState.catchUpItems.filter { textMatches(it.title, q) || textMatches(it.body, q) || textMatches(it.appLabel, q) }
            .sortedByDescending { it.timestampMs }.take(4)
    }
    // Headlines match on title, summary or the topic they came from ("cowboy" finds the
    // Dallas Cowboys feed even when a headline only says "Dak").
    val newsMatches = remember(q, uiState.news.articles) {
        uiState.news.articles
            .filter { textMatches(it.title, q) || textMatches(it.summary, q) || textMatches(it.feedName, q) }
            .sortedWith(compareByDescending<NewsArticle> { textMatches(it.title, q) }.thenByDescending { it.publishedAtMs })
            .take(5)
    }
    val hasOtherResults = deviceResults.answer != null || deviceResults.shortcuts.isNotEmpty() ||
        deviceResults.contacts.isNotEmpty() || deviceResults.settings.isNotEmpty() ||
        eventMatches.isNotEmpty() || catchUpMatches.isNotEmpty() || newsMatches.isNotEmpty()

    fun isAtTop(): Boolean =
        gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0

    // Stock-Pixel style 1-to-1 pull-down dismissal from top of the app list
    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            var dismissingKeyboard = false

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
                    if (dismissingKeyboard || (!isPullingDrawerDown && imeVisibleState.value)) {
                        dismissingKeyboard = true
                        keyboard?.hide()
                        focusManager.clearFocus()
                        return Offset(0f, available.y)
                    }
                    isPullingDrawerDown = true
                    onDrawerDragDelta(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dismissingKeyboard) {
                    dismissingKeyboard = false
                    return available
                }
                if (available.y > 350f && isAtTop() && imeVisibleState.value && !isPullingDrawerDown) {
                    keyboard?.hide()
                    focusManager.clearFocus()
                    return available
                }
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

    // While the "Suggested for you" rows are still on top, the drawer takes the first
    // suggestion's colour (so it changes with your habits); once "All apps" scrolls up to the
    // focus line it hands over to the letter glows.
    val inSuggestionsState = remember(isSearching, uiState.suggestedApps, alphaStartOffset, gridState) {
        derivedStateOf {
            if (isSearching || uiState.suggestedApps.isEmpty()) return@derivedStateOf false
            val info = gridState.layoutInfo
            val header = info.visibleItemsInfo.firstOrNull { it.index == alphaStartOffset - 1 }
            val viewport = info.viewportEndOffset - info.viewportStartOffset
            when {
                header != null -> header.offset.y > (viewport * 0.24f)
                else -> gridState.firstVisibleItemIndex < alphaStartOffset - 1
            }
        }
    }

    val activeSheetGlowProvider: () -> Color = {
        if (isSearching) {
            baseBorderGlow
        } else if (inSuggestionsState.value) {
            val first = uiState.suggestedApps.first()
            Color(uiState.glowColorsByKey[first.key] ?: uiState.allAppsBorderColorArgb)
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
                            .background(GlowTokens.Ink.copy(alpha = 0.45f))
                    )
                }

                // Search lives in a smart-pill style glass pill: compact and centred, stretching
                // to full width once you start typing. Glows in the drawer's live colour.
                val pillExpanded = isSearching
                // About two-thirds wide at rest (like the home pill), most of the width while typing.
                // Gradient glow rim in the drawer's live colour; a little narrower at rest and
                // easing out to nearly full width once you type.
                val pillFraction by animateFloatAsState(
                    if (pillExpanded) 0.96f else 0.84f,
                    androidx.compose.animation.core.spring(dampingRatio = 0.82f, stiffness = 260f),
                    label = "pillWidth"
                )
                val rimAccent = activeSheetGlowProvider()
                val rimShape = CircleShape
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(pillFraction)
                            .drawBehind {
                                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                    maskFilter = android.graphics.BlurMaskFilter(12.dp.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
                                    color = rimAccent.copy(alpha = if (pillExpanded) 0.32f else 0.22f).toArgb()
                                }
                                val r = size.height / 2f
                                drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint) }
                            }
                            .clip(rimShape)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        rimAccent,
                                        rimAccent.copy(alpha = 0.55f),
                                        rimAccent.copy(alpha = 0.40f),
                                        rimAccent.copy(alpha = 0.85f)
                                    )
                                )
                            )
                            .padding(1.8.dp)
                            .clip(rimShape)
                            .background(if (GlowTheme.isDay) Color.White.copy(alpha = 0.72f) else Color(0xFF141826).copy(alpha = 0.62f))
                            .padding(horizontal = 16.dp, vertical = 11.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(11.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Search apps",
                                tint = GlowTokens.accentText(rimAccent),
                                modifier = Modifier.size(19.dp)
                            )
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (uiState.searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search apps, contacts, web",
                                        color = GlowTokens.Ink.copy(alpha = 0.48f),
                                        fontSize = 15.sp,
                                        maxLines = 1
                                    )
                                }
                                BasicTextField(
                                    value = uiState.searchQuery,
                                    onValueChange = onQueryChange,
                                    singleLine = true,
                                    cursorBrush = SolidColor(activeSheetGlowProvider()),
                                    textStyle = TextStyle(color = GlowTokens.Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                    keyboardActions = KeyboardActions(
                                        onGo = {
                                            val top = uiState.filteredAlphaApps.firstOrNull()
                                            if (top != null) onLaunchApp(top.key)
                                            else if (uiState.searchQuery.isNotBlank()) {
                                                DeviceSearch.webSearch(context, uiState.searchQuery)
                                                onCloseDrawer()
                                            }
                                        }
                                    ),
                                    // Can't take focus while the drawer is closed, so the keyboard never
                                    // pops up over the home screen.
                                    enabled = isOpen,
                                    modifier = Modifier.fillMaxWidth().focusRequester(searchFocus)
                                )
                            }
                            if (isSearching) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = GlowTokens.Ink.copy(alpha = 0.78f),
                                    modifier = Modifier
                                        .size(19.dp)
                                        .clickable { onQueryChange("") }
                                )
                            }
                        }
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
                        // Reach out over the sheet's left padding (content padded back in) so the
                        // left column's glow isn't cut off either.
                        .layout { measurable, constraints ->
                            val extra = 12.dp.roundToPx()
                            val w = constraints.maxWidth + extra
                            val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                            layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
                        }
                        // Rows scrolling up under the search bar fade out instead of leaving
                        // bare labels behind.
                        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    (28.dp.toPx() / size.height).coerceIn(0f, 1f) to Color.Black,
                                    startY = 0f, endY = size.height
                                ),
                                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                            )
                        }
                        .nestedScroll(nestedScrollConnection),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    // The grid runs under the A-Z rail (padding, not a narrower grid) so the
                    // right-hand column's glow isn't cut off at the edge.
                    contentPadding = PaddingValues(start = 12.dp, top = 14.dp, bottom = 72.dp, end = if (showScrubber) 30.dp else 0.dp)
                ) {
                    if (!isSearching && uiState.suggestedApps.isNotEmpty()) {
                        item(
                            key = "header_recent",
                            span = { GridItemSpan(4) },
                            contentType = "section_header"
                        ) {
                            Text(
                                text = "SUGGESTED FOR YOU",
                                color = GlowTokens.Ink.copy(alpha = 0.62f),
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
                                showPinDot = false,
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
                                color = GlowTokens.Ink.copy(alpha = 0.14f),
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }

                    deviceResults.answer?.takeIf { isSearching }?.let { answer ->
                        item(key = "search_answer", span = { GridItemSpan(4) }, contentType = "answer") {
                            AnswerCard(answer, accent = baseBorderGlow, context = context)
                        }
                    }

                    if (!(isSearching && uiState.filteredAlphaApps.isEmpty() && hasOtherResults)) item(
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
                            color = GlowTokens.Ink.copy(alpha = 0.58f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp
                        )
                    }

                    if (uiState.filteredAlphaApps.isEmpty()) {
                        if (!hasOtherResults) item(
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
                                    color = GlowTokens.Ink.copy(alpha = 0.65f),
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
                                showPinDot = false,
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

                    if (isSearching) {
                        val full: (androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope) -> GridItemSpan = { GridItemSpan(4) }

                        if (deviceResults.shortcuts.isNotEmpty()) {
                            item(key = "sec_shortcuts", span = full) { SearchSectionLabel("SHORTCUTS") }
                            items(deviceResults.shortcuts, key = { "sc_${it.id}" }, span = { GridItemSpan(4) }) { sc ->
                                val appIcon = uiState.allApps.firstOrNull { it.packageName == sc.packageName }?.let { iconProvider(it.key) }
                                SearchRow(
                                    title = sc.label,
                                    subtitle = sc.appLabel,
                                    icon = remember(sc.id) { DeviceSearch.shortcutIcon(context, sc) } ?: appIcon,
                                    onClick = {
                                        if (DeviceSearch.startShortcut(context, sc)) onCloseDrawer()
                                    }
                                )
                            }
                        }

                        if (q.trim().length >= 2 && (deviceResults.contacts.isNotEmpty() || (!contactsGranted && !contactsPromptHidden))) {
                            item(key = "sec_contacts", span = full) { SearchSectionLabel("CONTACTS") }
                            if (!contactsGranted) {
                                item(key = "contacts_allow", span = full) {
                                    SearchRow(
                                        title = "Search your contacts too",
                                        subtitle = "Call or text people right from here",
                                        glyph = "👤",
                                        onClick = { contactsPermission.launch(Manifest.permission.READ_CONTACTS) },
                                        trailing = {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                RowButton("Allow", Color(0xFF22C55E)) { contactsPermission.launch(Manifest.permission.READ_CONTACTS) }
                                                RowButton("✕", GlowTokens.Ink) {
                                                    contactsPromptHidden = true
                                                    searchPrefs.edit().putBoolean("hide_contacts_prompt", true).apply()
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                            items(deviceResults.contacts, key = { "ct_${it.contactId}" }, span = { GridItemSpan(4) }) { c ->
                                SearchRow(
                                    title = c.name,
                                    subtitle = c.phone,
                                    icon = remember(c.contactId) { DeviceSearch.contactPhoto(context, c) },
                                    glyph = initials(c.name),
                                    glyphColor = Color(0xFFA78BFA),
                                    onClick = { DeviceSearch.openContact(context, c); onCloseDrawer() },
                                    trailing = if (c.phone != null) {
                                        {
                                            val phone = c.phone
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                RowButton("Call", Color(0xFF22C55E)) { DeviceSearch.call(context, phone); onCloseDrawer() }
                                                RowButton("Text", Color(0xFF38BDF8)) { DeviceSearch.text(context, phone); onCloseDrawer() }
                                            }
                                        }
                                    } else null
                                )
                            }
                        }

                        if (deviceResults.settings.isNotEmpty()) {
                            item(key = "sec_settings", span = full) { SearchSectionLabel("SETTINGS") }
                            items(deviceResults.settings, key = { "st_${it.title}" }, span = { GridItemSpan(4) }) { st ->
                                SearchRow(
                                    title = st.title,
                                    subtitle = "Android settings",
                                    glyph = "⚙",
                                    glyphColor = Color(0xFF94A3B8),
                                    onClick = { DeviceSearch.openSettings(context, st); onCloseDrawer() }
                                )
                            }
                        }

                        if (eventMatches.isNotEmpty()) {
                            item(key = "sec_calendar", span = full) { SearchSectionLabel("CALENDAR") }
                            items(eventMatches, key = { "ev_${it.eventId}_${it.startMs}" }, span = { GridItemSpan(4) }) { ev ->
                                SearchRow(
                                    title = ev.title,
                                    subtitle = CalendarRepository.formatWhen(ev, System.currentTimeMillis()),
                                    glyph = "📅",
                                    glyphColor = eventColor(ev),
                                    onClick = {
                                        runCatching { context.startActivity(CalendarRepository.openIntent(ev)) }
                                        onCloseDrawer()
                                    }
                                )
                            }
                        }

                        if (catchUpMatches.isNotEmpty() || newsMatches.isNotEmpty()) {
                            item(key = "sec_catchup", span = full) { SearchSectionLabel("CATCH UP & NEWS") }
                            items(catchUpMatches, key = { "cu_${it.id}" }, span = { GridItemSpan(4) }) { item ->
                                val app = uiState.allApps.firstOrNull { it.packageName == item.packageName }
                                SearchRow(
                                    title = item.title,
                                    subtitle = "${item.appLabel} · ${CatchUpClassifier.cleanBody(item.body)}",
                                    icon = app?.let { iconProvider(it.key) },
                                    onClick = { onOpenCatchUpItem(item); onCloseDrawer() }
                                )
                            }
                            items(newsMatches, key = { "nw_${it.id}" }, span = { GridItemSpan(4) }) { a ->
                                SearchRow(
                                    title = a.title,
                                    subtitle = listOf(a.sourceName, a.feedName.takeIf { f -> f.isNotBlank() && f != a.sourceName })
                                        .filterNotNull().joinToString(" · ") + " · " +
                                        CatchUpClassifier.formatRelativeTime(a.publishedAtMs, System.currentTimeMillis()),
                                    glyph = "📰",
                                    glyphColor = Color(0xFF22C55E),
                                    onClick = { onOpenArticle(a); onCloseDrawer() }
                                )
                            }
                        }

                        item(key = "sec_web", span = full) { SearchSectionLabel("SEARCH ELSEWHERE") }
                        item(key = "web_google", span = full) {
                            SearchRow(
                                title = "Search Google for \"${q.trim()}\"",
                                subtitle = null,
                                glyph = "G",
                                glyphColor = Color(0xFF4285F4),
                                onClick = { DeviceSearch.webSearch(context, q); onCloseDrawer() }
                            )
                        }
                        item(key = "web_play", span = full) {
                            SearchRow(
                                title = "Search Play Store for \"${q.trim()}\"",
                                subtitle = null,
                                glyph = "▶",
                                glyphColor = Color(0xFF34A853),
                                onClick = { DeviceSearch.playStoreSearch(context, q); onCloseDrawer() }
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
            val bubbleSizeDp = 56.dp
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
                    .drawBehind {
                        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            maskFilter = android.graphics.BlurMaskFilter(16.dp.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
                            color = accentColorProvider().copy(alpha = 0.7f).toArgb()
                        }
                        drawIntoCanvas { it.nativeCanvas.drawCircle(center.x, center.y, size.minDimension / 2f, paint) }
                    }
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(accentColorProvider(), accentColorProvider().copy(alpha = 0.75f))))
                    .border(1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = activeScrub.toString(),
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Right-Edge A–Z Fast-Scrubber Rail (single gesture handler handles tap + drag at 0ms latency)
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(26.dp)
                .fillMaxHeight()
                .padding(bottom = 12.dp)
                .padding(vertical = 18.dp)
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
                val accent = accentColorProvider()
                val scrubbing = activeScrub != null
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        // Dragging along the rail: show every letter so you can aim.
                        scrubbing && !isSelected -> Text(
                            letter.toString(),
                            color = GlowTokens.Ink.copy(alpha = 0.55f),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        isSelected -> {
                            // Glowing dot, with its letter just to the left.
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .drawBehind {
                                        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                            maskFilter = android.graphics.BlurMaskFilter(6.dp.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
                                            color = accent.toArgb()
                                        }
                                        drawIntoCanvas { it.nativeCanvas.drawCircle(center.x, center.y, size.minDimension, paint) }
                                    }
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                            Text(
                                letter.toString(),
                                color = GlowTokens.accentText(accent),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                softWrap = false,
                                modifier = Modifier.wrapContentWidth(unbounded = true).offset(x = (-15).dp),
                                style = TextStyle(shadow = androidx.compose.ui.graphics.Shadow(accent.copy(alpha = 0.8f), Offset.Zero, 16f))
                            )
                        }
                        else -> Box(
                            Modifier.size(4.dp).clip(CircleShape).background(GlowTokens.Ink.copy(alpha = 0.30f))
                        )
                    }
                }
            }
        }
    }
}
