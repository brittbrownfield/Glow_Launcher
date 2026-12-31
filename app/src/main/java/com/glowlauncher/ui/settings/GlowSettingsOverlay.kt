package com.glowlauncher.ui.settings

import com.glowlauncher.ui.home.GlowGlyph
import com.glowlauncher.ui.home.GlowLineIcon
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.data.weather.CityMatch
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.HaloIntensity
import com.glowlauncher.model.iconStyle
import com.glowlauncher.model.TempUnit
import com.glowlauncher.ui.components.GlowOverlayPanel
import com.glowlauncher.ui.home.LauncherUiState
import com.glowlauncher.ui.theme.GlowTokens

@Composable
fun GlowSettingsOverlay(
    uiState: LauncherUiState,
    blurEnabled: Boolean,
    onUpdateSettings: ((GlowSettings) -> GlowSettings) -> Unit,
    onSearchCity: (String) -> Unit,
    onSelectCity: (CityMatch) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onOpenDefaultHomeSettings: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onOpenOwnAppInfo: () -> Unit,
    onToggleRssFeed: (String) -> Unit,
    onAddCustomRssFeed: (String, String) -> Unit,
    onRemoveRssFeed: (String) -> Unit,
    onOpenWidgetPicker: () -> Unit,
    iconProvider: (String) -> ImageBitmap?,
    /** Not from the Play Store, where Android can hold back sensitive access. */
    sideloaded: Boolean,
    onSaveBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onReplaySetup: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = uiState.settings
    var cityInput by remember(settings.manualCity) { mutableStateOf(settings.manualCity) }
    var customFeedName by remember { mutableStateOf("") }
    var customFeedUrl by remember { mutableStateOf("") }
    val scrimAlpha = if (blurEnabled) 0.42f else 0.76f
    // null = category list; otherwise the open category, with any page inside it after a slash.
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    // The app whose colors are open on the island's colors page.
    var islandApp by rememberSaveable { mutableStateOf<String?>(null) }
    fun back() { page = page?.substringBeforeLast('/', "")?.ifEmpty { null } }
    BackHandler(enabled = page != null) { back() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = scrimAlpha))
            // Consume backdrop touches/drags so nothing leaks through to HomeScreen
            .pointerInput(Unit) { detectTapGestures(onTap = {}) }
            .pointerInput(Unit) { detectVerticalDragGestures { _, _ -> } }
            .systemBarsPadding()
            .imePadding()
            .padding(GlowTokens.OverlayInset)
    ) {
        GlowOverlayPanel(
            glowColor = Color(0xFF38BDF8),
            contentPadding = PaddingValues(18.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (page != null) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(GlowTokens.Ink.copy(alpha = 0.12f))
                                .clickable { back() },
                            contentAlignment = Alignment.Center
                        ) { Text("‹", color = GlowTokens.Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                    }
                    Text(
                        text = SettingsCategories.firstOrNull { it.key == page }?.title ?: islandPageTitle(page) ?: if (page == ICON_PACKS) "Icons" else "Settings",
                        color = GlowTokens.Ink,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(GlowTokens.Ink.copy(alpha = 0.16f))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text("Done", color = GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = GlowTokens.Ink.copy(alpha = 0.16f))

            if (page == ISLAND_ADD_APP) {
                IslandAppPicker(
                    uiState = uiState,
                    iconProvider = iconProvider,
                    onPick = { pkg ->
                        onUpdateSettings { it.copy(island = it.island.copy(addedApps = it.island.addedApps + pkg)) }
                        islandApp = pkg
                        back()
                    },
                    modifier = Modifier.weight(1f)
                )
            } else Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(key(page) { rememberScrollState() })
                    .padding(top = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (page == null) {
                    SettingsCategories.forEach { cat ->
                        CategoryRow(cat) { page = cat.key }
                    }
                }

                if (page == ICON_PACKS) IconPackPage(uiState, onUpdateSettings)

                if (page == "look") {
                    PageRow(GlowGlyph.Widgets, Color(0xFFFF3FD0), "Icons", iconPackSummary(settings.iconStyle)) { page = ICON_PACKS }

                    SectionHeader("APPEARANCE")
                    Text(
                        "Day uses lighter glass with dark text. Match phone follows your phone's Dark theme, including its sunset schedule.",
                        color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.5.sp
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("auto" to "Match phone", "day" to "Day", "night" to "Night").forEach { (value, label) ->
                            val selected = settings.themeMode == value
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) GlowTokens.Ink else GlowTokens.Ink.copy(alpha = 0.10f))
                                    .clickable { onUpdateSettings { it.copy(themeMode = value) } }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(label, color = if (selected) GlowTokens.InkInverse else GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    HorizontalDivider(color = GlowTokens.Ink.copy(alpha = 0.14f))

                    SectionHeader("APPEARANCE & HALOS")

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Halo intensity", color = GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                HaloIntensity.SUBTLE to "Subtle",
                                HaloIntensity.MEDIUM to "Medium",
                                HaloIntensity.VIVID to "Vivid"
                            ).forEach { (preset, label) ->
                                SegmentedChip(
                                    label = label,
                                    selected = settings.haloIntensity == preset,
                                    onClick = { onUpdateSettings { it.copy(haloIntensity = preset) } },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    ToggleRow(
                        title = "Unread notification boost",
                        subtitle = "Brighter halo + count badge on apps with unread alerts",
                        checked = settings.unreadBoostEnabled,
                        onCheckedChange = { enabled -> onUpdateSettings { it.copy(unreadBoostEnabled = enabled) } }
                    )
                    ToggleRow(
                        title = "Frosted dock pill",
                        subtitle = "Wrap the bottom dock in matching frosted glass",
                        checked = settings.frostedDockPill,
                        onCheckedChange = { enabled -> onUpdateSettings { it.copy(frostedDockPill = enabled) } }
                    )
                    ToggleRow(
                        title = "Frosted Home grid tray",
                        subtitle = "Add a subtle glass container behind the 4×4 Home icons",
                        checked = settings.frostedGridTray,
                        onCheckedChange = { enabled -> onUpdateSettings { it.copy(frostedGridTray = enabled) } }
                    )
                    ToggleRow(
                        title = "Show dock app labels",
                        subtitle = "Display app names underneath dock icons",
                        checked = settings.showDockLabels,
                        onCheckedChange = { enabled -> onUpdateSettings { it.copy(showDockLabels = enabled) } }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Dock slots", color = GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(4, 5).forEach { count ->
                                SegmentedChip(
                                    label = "$count icons",
                                    selected = settings.dockSlotCount == count,
                                    onClick = { onUpdateSettings { it.copy(dockSlotCount = count) } }
                                )
                            }
                        }
                    }
                }

                if (page == "pill") {
                    SectionHeader("HOME PILL")
                    Text(
                        "When a meeting is close, a game is live or messages are waiting, the pill shows it and glows in its color.",
                        color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.5.sp
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("swap" to "Swap date", "grow" to "Grow a line").forEach { (value, label) ->
                            val selected = settings.smartPillStyle == value
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) GlowTokens.Ink else GlowTokens.Ink.copy(alpha = 0.10f))
                                    .clickable { onUpdateSettings { it.copy(smartPillStyle = value) } }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(label, color = if (selected) GlowTokens.InkInverse else GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    ToggleRow(
                        title = "Music in the pill",
                        subtitle = "Song, album art and controls inside the pill instead of a separate card",
                        checked = settings.musicInPill,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(musicInPill = v) } }
                    )

                    HorizontalDivider(color = GlowTokens.Ink.copy(alpha = 0.14f))

                    SectionHeader("SPORTS SCORES (HOME PILL)")

                    SportsTeamsSection(settings = settings, onUpdateSettings = onUpdateSettings)
                }

                if (page?.substringBefore('/') == "island") {
                    IslandSection(
                        page = page.orEmpty(),
                        uiState = uiState,
                        openApp = islandApp,
                        onOpenApp = { islandApp = it },
                        onOpenPage = { page = it },
                        onUpdateSettings = onUpdateSettings,
                        onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                        onOpenNotificationAccess = onOpenNotificationAccess
                    )
                }

                if (page == "pages") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Extra pages to the right", color = GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0, 1, 2, 3).forEach { count ->
                                SegmentedChip(
                                    label = "$count",
                                    selected = settings.rightPageCount == count,
                                    onClick = { onUpdateSettings { it.copy(rightPageCount = count) } }
                                )
                            }
                        }
                    }

                    ToggleRow(
                        title = "Page 2 Glow Weather card",
                        subtitle = "Show built-in frosted weather card on first right page",
                        checked = settings.showPage2WeatherCard,
                        onCheckedChange = { enabled -> onUpdateSettings { it.copy(showPage2WeatherCard = enabled) } }
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(GlowTokens.Ink.copy(alpha = 0.09f))
                            .clickable(onClick = onOpenWidgetPicker)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Add Android Widget", color = GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("Place live Android widgets on Right Pages", color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.sp)
                        }
                        Text("+ Add", color = GlowTokens.accentText(Color(0xFF38BDF8)), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (page == "catchup") {
                    ToggleRow(
                        title = "Left-swipe Catch Up panel",
                        subtitle = "Rolling 24h digest for Teams, Email, Social + RSS News",
                        checked = settings.catchUpEnabled,
                        onCheckedChange = { enabled -> onUpdateSettings { it.copy(catchUpEnabled = enabled) } }
                    )

                    if (settings.catchUpEnabled) {
                        ToggleRow(
                            title = "Hide promos, deals & weather",
                            subtitle = "Skips ads, point boosts, shopping deals and status alerts. Order and delivery updates still show.",
                            checked = settings.hideCatchUpNoise,
                            onCheckedChange = { on -> onUpdateSettings { it.copy(hideCatchUpNoise = on) } }
                        )
                        Text("NEWS TOPICS", color = GlowTokens.accentText(Color(0xFFBAE6FD)), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp)
                        NewsTopicsSection(settings = settings, onUpdateSettings = onUpdateSettings)
                        Text("YOUR RSS FEEDS", color = GlowTokens.accentText(Color(0xFFBAE6FD)), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp)
                        settings.rssFeeds.forEach { feed ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(GlowTokens.Ink.copy(alpha = 0.07f))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(feed.name, color = GlowTokens.Ink, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                    Text(feed.url, color = GlowTokens.Ink.copy(alpha = 0.5f), fontSize = 10.5.sp, maxLines = 1)
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (feed.id.startsWith("custom_")) {
                                        Text(
                                            text = "✕",
                                            color = GlowTokens.accentText(Color(0xFFFCA5A5)),
                                            fontSize = 12.sp,
                                            modifier = Modifier
                                                .clickable { onRemoveRssFeed(feed.id) }
                                                .padding(4.dp)
                                        )
                                    }
                                    Switch(
                                        checked = feed.enabled,
                                        onCheckedChange = { onToggleRssFeed(feed.id) },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = GlowTokens.Ink,
                                            checkedTrackColor = Color(0xFF22C55E),
                                            uncheckedThumbColor = GlowTokens.Ink.copy(alpha = 0.8f),
                                            uncheckedTrackColor = GlowTokens.Ink.copy(alpha = 0.2f)
                                        )
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(GlowTokens.Ink.copy(alpha = 0.07f))
                                .border(1.dp, GlowTokens.Ink.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Add custom RSS / Atom feed", color = GlowTokens.Ink.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            BasicTextField(
                                value = customFeedName,
                                onValueChange = { customFeedName = it },
                                singleLine = true,
                                cursorBrush = SolidColor(Color(0xFF22C55E)),
                                textStyle = TextStyle(color = GlowTokens.Ink, fontSize = 12.5.sp),
                                decorationBox = { inner ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(GlowTokens.Ink.copy(alpha = 0.08f))
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        if (customFeedName.isEmpty()) {
                                            Text("Feed name (optional)", color = GlowTokens.Ink.copy(alpha = 0.45f), fontSize = 12.5.sp)
                                        }
                                        inner()
                                    }
                                }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BasicTextField(
                                    value = customFeedUrl,
                                    onValueChange = { customFeedUrl = it },
                                    singleLine = true,
                                    cursorBrush = SolidColor(Color(0xFF22C55E)),
                                    textStyle = TextStyle(color = GlowTokens.Ink, fontSize = 12.5.sp),
                                    modifier = Modifier.weight(1f),
                                    decorationBox = { inner ->
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(GlowTokens.Ink.copy(alpha = 0.08f))
                                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                        ) {
                                            if (customFeedUrl.isEmpty()) {
                                                Text("https://example.com/rss.xml", color = GlowTokens.Ink.copy(alpha = 0.45f), fontSize = 12.5.sp)
                                            }
                                            inner()
                                        }
                                    }
                                )
                                Text(
                                    text = "Add",
                                    color = GlowTokens.accentText(Color(0xFF4ADE80)),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color(0xFF22C55E).copy(alpha = 0.22f))
                                        .clickable {
                                            if (customFeedUrl.isNotBlank()) {
                                                onAddCustomRssFeed(customFeedName, customFeedUrl)
                                                customFeedName = ""
                                                customFeedUrl = ""
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                if (page == "calendar") {
                    ToggleRow(
                        title = "Show my calendar",
                        subtitle = "Up next on the home pill (\"Standup in 15 min\") and today's events at the top of Catch Up",
                        checked = settings.showCalendar,
                        onCheckedChange = { on -> onUpdateSettings { it.copy(showCalendar = on) } }
                    )
                    RuntimePermissionRow(
                        title = "Calendar access",
                        subtitle = "Reads events from Google Calendar and accounts synced to it (like Outlook)",
                        permission = android.Manifest.permission.READ_CALENDAR
                    )
                }

                if (page == "weather") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Temperature unit", color = GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SegmentedChip(
                                label = "°F",
                                selected = settings.tempUnit == TempUnit.FAHRENHEIT,
                                onClick = { onUpdateSettings { it.copy(tempUnit = TempUnit.FAHRENHEIT) } }
                            )
                            SegmentedChip(
                                label = "°C",
                                selected = settings.tempUnit == TempUnit.CELSIUS,
                                onClick = { onUpdateSettings { it.copy(tempUnit = TempUnit.CELSIUS) } }
                            )
                        }
                    }

                    ToggleRow(
                        title = "Auto location",
                        subtitle = "Use device coarse location; turn off to pick a city",
                        checked = settings.useAutoLocation,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(useAutoLocation = enabled) }
                            if (enabled && !uiState.permissions.locationGranted) {
                                onRequestLocationPermission()
                            }
                        }
                    )

                    if (!settings.useAutoLocation) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(GlowTokens.Ink.copy(alpha = 0.12f))
                                .border(1.dp, GlowTokens.Ink.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (cityInput.isEmpty()) {
                                    Text("Type city name (e.g. Seattle)…", color = GlowTokens.Ink.copy(alpha = 0.5f), fontSize = 13.sp)
                                }
                                BasicTextField(
                                    value = cityInput,
                                    onValueChange = { cityInput = it },
                                    singleLine = true,
                                    cursorBrush = SolidColor(Color(0xFF38BDF8)),
                                    textStyle = TextStyle(color = GlowTokens.Ink, fontSize = 13.sp),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { onSearchCity(cityInput) }),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Text(
                                text = if (uiState.isSearchingCity) "…" else "Search",
                                color = GlowTokens.accentText(Color(0xFF38BDF8)),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable(enabled = !uiState.isSearchingCity) { onSearchCity(cityInput) }
                                    .padding(start = 10.dp)
                            )
                        }

                        if (uiState.citySearchError != null) {
                            Text(
                                text = uiState.citySearchError,
                                color = GlowTokens.accentText(Color(0xFFFCA5A5)),
                                fontSize = 11.5.sp
                            )
                        } else if (uiState.citySearchPerformed && !uiState.isSearchingCity && uiState.citySearchResults.isEmpty()) {
                            Text(
                                text = "No matching cities found.",
                                color = GlowTokens.Ink.copy(alpha = 0.65f),
                                fontSize = 11.5.sp
                            )
                        }

                        uiState.citySearchResults.forEach { city ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(GlowTokens.Ink.copy(alpha = 0.09f))
                                    .clickable { onSelectCity(city) }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(city.displayName, color = GlowTokens.Ink, fontSize = 12.5.sp)
                                Text("Select", color = GlowTokens.accentText(Color(0xFF38BDF8)), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                if (page == "gestures") {
                    ToggleRow(
                        title = "Double-tap to sleep",
                        subtitle = if (uiState.permissions.accessibilityEnabled) "Double-tap empty Home space to turn the screen off"
                        else "Needs Glow's accessibility service (Permissions below)",
                        checked = settings.doubleTapToSleep,
                        onCheckedChange = { on -> onUpdateSettings { it.copy(doubleTapToSleep = on) } }
                    )
                    ToggleRow(
                        title = "Swipe down for notifications",
                        subtitle = "Always on: swipe down anywhere on empty Home space",
                        checked = uiState.permissions.accessibilityEnabled,
                        onCheckedChange = { onOpenAccessibilitySettings() }
                    )
                    ToggleRow(
                        title = "Keyboard opens with app drawer",
                        subtitle = "Start typing right away. Pull down at the top of the list to put the keyboard away",
                        checked = settings.drawerAutoKeyboard,
                        onCheckedChange = { on -> onUpdateSettings { it.copy(drawerAutoKeyboard = on) } }
                    )
                    ToggleRow(
                        title = "Charging glow",
                        subtitle = "Dock glows and fills with your battery level while plugged in",
                        checked = settings.chargingGlow,
                        onCheckedChange = { on -> onUpdateSettings { it.copy(chargingGlow = on) } }
                    )
                }

                if (page == "backup") BackupPage(onSaveBackup, onRestoreBackup)
                if (page == "privacy") PrivacyPage()

                if (page == "perms") {
                    PageRow(GlowGlyph.Sparkle, Color(0xFF38BDF8), "Run setup again", "The walkthrough from when Glow was new", onReplaySetup)
                    PermissionRow(
                        title = "Default Home app",
                        subtitle = "Make Glow Launcher your system home screen",
                        active = uiState.permissions.isDefaultHome,
                        onClick = onOpenDefaultHomeSettings
                    )
                    PermissionRow(
                        title = "Location (Coarse)",
                        subtitle = "For automatic local weather in the frosted pill",
                        active = uiState.permissions.locationGranted,
                        onClick = onRequestLocationPermission
                    )
                    PermissionRow(
                        title = "Notification Access",
                        subtitle = "Powers Unread Boost halos and Now Playing pill",
                        active = uiState.permissions.notificationAccessEnabled,
                        onClick = onOpenNotificationAccess
                    )
                    PermissionRow(
                        title = "Gestures (Accessibility)",
                        subtitle = "Swipe down for notifications, double-tap to sleep and the Glow island",
                        active = uiState.permissions.accessibilityEnabled,
                        onClick = onOpenAccessibilitySettings
                    )
                    RuntimePermissionRow(
                        title = "Contacts (Search)",
                        subtitle = "Find, call and text people from the app drawer search",
                        permission = android.Manifest.permission.READ_CONTACTS
                    )
                    PermissionRow(
                        title = "Usage Access (Optional)",
                        subtitle = "Improves 8 Suggested apps & cross-app Return-Home Flare",
                        active = uiState.permissions.usageAccessEnabled,
                        onClick = onOpenUsageAccess
                    )

                    if (sideloaded) Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF38BDF8).copy(alpha = 0.14f))
                            .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenOwnAppInfo)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Sideloaded APK? Restricted setting blocked?",
                            color = GlowTokens.Ink,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Tap here to open Glow's App Info → tap ⋮ (top-right) → \"Allow restricted settings\", then return to enable Notification Access or Glow gestures & island.",
                            color = GlowTokens.Ink.copy(alpha = 0.78f),
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
internal fun SectionHeader(title: String) {
    Text(
        text = title,
        color = GlowTokens.accentText(Color(0xFFBAE6FD)),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.9.sp
    )
}

@Composable
internal fun SegmentedChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) GlowTokens.Ink else GlowTokens.Ink.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) GlowTokens.InkInverse else GlowTokens.Ink.copy(alpha = 0.88f),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
internal fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = GlowTokens.Ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.5.sp, lineHeight = 15.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = GlowTokens.Ink,
                checkedTrackColor = Color(0xFF38BDF8),
                uncheckedThumbColor = GlowTokens.Ink.copy(alpha = 0.8f),
                uncheckedTrackColor = GlowTokens.Ink.copy(alpha = 0.2f)
            )
        )
    }
}

@Composable
internal fun PermissionRow(
    title: String,
    subtitle: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(GlowTokens.Ink.copy(alpha = 0.09f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.sp, lineHeight = 15.sp)
        }
        Text(
            text = if (active) "Active" else "Enable",
            color = GlowTokens.accentText(if (active) Color(0xFF4ADE80) else Color(0xFF38BDF8)),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/** A permission row for normal runtime permissions (calendar, contacts): asks in place. */
@Composable
internal fun RuntimePermissionRow(title: String, subtitle: String, permission: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var granted by remember {
        mutableStateOf(
            androidx.core.content.ContextCompat.checkSelfPermission(context, permission) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }
    var denials by remember { mutableStateOf(0) }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { ok ->
        granted = ok
        if (!ok) denials++
        if (!ok && denials >= 2) {
            // Denied twice: Android stops asking, so send them to app settings instead.
            runCatching {
                context.startActivity(
                    android.content.Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.fromParts("package", context.packageName, null)
                    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
    PermissionRow(
        title = title,
        subtitle = subtitle,
        active = granted,
        onClick = { if (!granted) launcher.launch(permission) }
    )
}

private data class SettingsCategory(val key: String, val emoji: String, val title: String, val summary: String)

private val CategoryIcons = mapOf(
    "look" to (GlowGlyph.Palette to Color(0xFFFFB86B)),
    "pill" to (GlowGlyph.Pill to Color(0xFF3EE0FF)),
    "island" to (GlowGlyph.Island to Color(0xFF3B82F6)),
    "pages" to (GlowGlyph.Pages to Color(0xFF8B5CFF)),
    "catchup" to (GlowGlyph.News to Color(0xFFFF3FD0)),
    "calendar" to (GlowGlyph.Calendar to Color(0xFF60A5FA)),
    "weather" to (GlowGlyph.Weather to Color(0xFF7DD3FC)),
    "gestures" to (GlowGlyph.Gesture to Color(0xFF34D399)),
    "backup" to (GlowGlyph.Save to Color(0xFF34D399)),
    "privacy" to (GlowGlyph.Shield to Color(0xFF38BDF8)),
    "perms" to (GlowGlyph.Lock to Color(0xFFA78BFA))
)

private val SettingsCategories = listOf(
    SettingsCategory("look", "🎨", "Look & feel", "Icons, day and night, halos, dock"),
    SettingsCategory("pill", "✨", "Home pill", "Pill style, music, sports scores"),
    SettingsCategory("island", "💊", "Glow island", "Camera island and always-on message light"),
    SettingsCategory("pages", "🗂️", "Home pages", "Weather card and widget pages"),
    SettingsCategory("catchup", "📰", "Catch Up & news", "Digest, news topics, RSS feeds"),
    SettingsCategory("calendar", "📅", "Calendar", "Events on the pill and in Catch Up"),
    SettingsCategory("weather", "🌤️", "Weather", "Location, city and units"),
    SettingsCategory("gestures", "👆", "Gestures & charging", "Double-tap, swipe down, keyboard, charging glow"),
    SettingsCategory("perms", "🔐", "Permissions & setup", "Default home, notifications, access"),
    SettingsCategory("backup", "💾", "Backup & restore", "Save your setup or bring it back"),
    SettingsCategory("privacy", "🛡️", "Privacy", "What Glow uses and where it stays")
)

@Composable
private fun CategoryRow(cat: SettingsCategory, onClick: () -> Unit) {
    val (glyph, glow) = CategoryIcons[cat.key] ?: (GlowGlyph.Sparkle to Color(0xFFA78BFA))
    PageRow(glyph, glow, cat.title, cat.summary, onClick)
}

/** A row that opens another page. */
@Composable
internal fun PageRow(glyph: GlowGlyph, glow: Color, title: String, summary: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GlowTokens.Ink.copy(alpha = 0.06f))
            .border(1.dp, GlowTokens.Ink.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        GlowLineIcon(glyph, glow, Modifier.size(34.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = GlowTokens.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(summary, color = GlowTokens.Ink.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Text("›", color = GlowTokens.Ink.copy(alpha = 0.5f), fontSize = 22.sp)
    }
}
