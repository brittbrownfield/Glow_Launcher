package com.glowlauncher.ui.settings

import com.glowlauncher.service.GlowNotificationService
import androidx.compose.ui.platform.LocalContext
import android.telecom.TelecomManager
import android.provider.Settings
import android.os.Build
import android.content.Intent
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import com.glowlauncher.ui.home.GlowGlyph
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.island.IslandHost
import com.glowlauncher.island.IslandPreview
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.IslandSettings
import com.glowlauncher.model.IslandWhere
import com.glowlauncher.service.GlowAccessibilityService
import com.glowlauncher.ui.home.LauncherUiState
import com.glowlauncher.ui.theme.GlowTokens

private val GlowSwatches = listOf(
    0xFF3B82F6, 0xFF38BDF8, 0xFF2DD4BF, 0xFF22C55E, 0xFFFBBF24, 0xFFFB923C, 0xFFEF4444, 0xFFF472B6, 0xFFA855F7, 0xFFF8FAFC
).map { it.toInt() }

private const val SHOWS = "island/shows"
private const val LIVE = "island/live"
private const val SOUND = "island/sound"
private const val LIGHT = "island/light"
private const val COLORS = "island/colors"
private const val SIZE = "island/size"
internal const val ISLAND_ADD_APP = "island/colors/add"

private val PageTitles = mapOf(
    SHOWS to "What it shows",
    LIVE to "Live activities",
    SOUND to "Volume & Bluetooth",
    LIGHT to "Always-on light",
    COLORS to "Colors & apps",
    SIZE to "Size & position",
    ISLAND_ADD_APP to "Add an app"
)

internal fun islandPageTitle(page: String?): String? = PageTitles[page]

/** The "Glow island" settings: a short front page, and one page for each part of it. */
@Composable
internal fun IslandSection(
    page: String,
    uiState: LauncherUiState,
    openApp: String?,
    onOpenApp: (String?) -> Unit,
    onOpenPage: (String) -> Unit,
    onUpdateSettings: ((GlowSettings) -> GlowSettings) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationAccess: () -> Unit
) {
    val island = uiState.settings.island
    fun update(change: (IslandSettings) -> IslandSettings) = onUpdateSettings { it.copy(island = change(it.island)) }
    when (page) {
        SHOWS -> ShowsPage(island, ::update)
        LIVE -> LivePage(island, ::update)
        SOUND -> SoundPage(island, ::update)
        LIGHT -> LightPage(island, ::update)
        COLORS -> ColorsPage(uiState, openApp, onOpenApp, onAdd = { onOpenPage(ISLAND_ADD_APP) }, ::update)
        SIZE -> SizePage(island, ::update)
        else -> FrontPage(uiState, onOpenPage, onOpenAccessibilitySettings, onOpenNotificationAccess, ::update)
    }
}

@Composable
private fun FrontPage(
    uiState: LauncherUiState,
    onOpenPage: (String) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    update: ((IslandSettings) -> IslandSettings) -> Unit
) {
    val island = uiState.settings.island
    ToggleRow(
        title = "Glow island",
        subtitle = "Black island around the camera that opens and glows when something happens",
        checked = island.enabled,
        onCheckedChange = { on -> update { it.copy(enabled = on) } }
    )
    if (!island.enabled) return

    if (!uiState.permissions.accessibilityEnabled) {
        PermissionRow(
            title = "Accessibility needed",
            subtitle = "Lets the island draw over other apps",
            active = false,
            onClick = onOpenAccessibilitySettings
        )
    }
    val running by GlowAccessibilityService.isEnabledFlow.collectAsState()
    val status by IslandHost.status.collectAsState()
    if (uiState.permissions.accessibilityEnabled && !running) {
        // Android leaves an accessibility service stopped after a crash until it's switched again.
        PermissionRow(
            title = "The island has stopped",
            subtitle = "Tap, then turn \"Glow gestures & island\" off and on again to restart it",
            active = false,
            onClick = onOpenAccessibilitySettings
        )
    } else if (running && status.isNotEmpty()) {
        Text("Status: $status", color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.5.sp)
    }
    if (!uiState.permissions.notificationAccessEnabled) {
        PermissionRow(
            title = "Notification access needed",
            subtitle = "For music, messages and the always-on light",
            active = false,
            onClick = onOpenNotificationAccess
        )
    }

    ToggleRow(
        title = "Keep island visible",
        subtitle = "Plain black island when nothing is going on",
        checked = island.keepVisible,
        onCheckedChange = { on -> update { it.copy(keepVisible = on) } }
    )

    PageRow(GlowGlyph.Island, Color(0xFF3B82F6), "What it shows", "Music, charging, alerts and scores") { onOpenPage(SHOWS) }
    PageRow(GlowGlyph.Pages, Color(0xFF22C55E), "Live activities", "Calls, directions, timers, downloads") { onOpenPage(LIVE) }
    PageRow(GlowGlyph.Volume, Color(0xFF38BDF8), "Volume & Bluetooth", "Volume buttons and headphones") { onOpenPage(SOUND) }
    PageRow(GlowGlyph.Light, Color(0xFFFBBF24), "Always-on light", if (island.aodLight) "On for ${if (island.aodAllAlerts) "all alerts" else "messages"}" else "Off") { onOpenPage(LIGHT) }
    PageRow(GlowGlyph.Palette, Color(0xFFF472B6), "Colors & apps", "Glow colors, and which apps can use it") { onOpenPage(COLORS) }
    PageRow(GlowGlyph.Resize, Color(0xFF34D399), "Size & position", "Line it up with the camera") { onOpenPage(SIZE) }
}

@Composable
private fun ShowsPage(island: IslandSettings, update: ((IslandSettings) -> IslandSettings) -> Unit) {
    TryIt(
        "Message" to IslandPreview.MESSAGE, "Score" to IslandPreview.SCORE,
        "Charging" to IslandPreview.CHARGING, "Music" to IslandPreview.MUSIC
    )
    Divider()
    Text(
        "Automatic shows each thing in one place: on Home while you're there, on the island in other apps.",
        color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.5.sp
    )
    WhereRow("Music", island.musicWhere) { where -> update { it.copy(musicWhere = where) } }
    WhereRow("Charging", island.chargingWhere) { where -> update { it.copy(chargingWhere = where) } }
    ToggleRow(
        title = "Notifications",
        subtitle = "A quick peek in other apps. Home keeps its badges and Catch Up",
        checked = island.notifications,
        onCheckedChange = { on -> update { it.copy(notifications = on) } }
    )
    if (island.notifications) {
        ToggleRow(
            title = "Show message text",
            subtitle = "Turn off to show only who it's from",
            checked = island.showMessageText,
            onCheckedChange = { on -> update { it.copy(showMessageText = on) } }
        )
        ChoiceRow(
            "Keep unread messages on the island",
            listOf(-1 to "Off", 1 to "1 min", 5 to "5 min", 0 to "Until read"), island.messageMinutes
        ) { v -> update { it.copy(messageMinutes = v) } }
    }
    ToggleRow(
        title = "Score flashes",
        subtitle = "Glows in your team's color when they score. Checks scores every minute during their games",
        checked = island.scores,
        onCheckedChange = { on -> update { it.copy(scores = on) } }
    )
    if (island.scores) {
        ToggleRow(
            title = "Live score during games",
            subtitle = "A small score stays on the island while your team plays. Swipe it up to hide it until the next score",
            checked = island.liveScore,
            onCheckedChange = { on -> update { it.copy(liveScore = on) } }
        )
    }
}

@Composable
private fun LivePage(island: IslandSettings, update: ((IslandSettings) -> IslandSettings) -> Unit) {
    TryIt(
        "Call" to IslandPreview.CALL, "Directions" to IslandPreview.NAVIGATION, "Timer" to IslandPreview.TIMER,
        "Download" to IslandPreview.PROGRESS, "Ride" to IslandPreview.RIDE
    )
    Divider()
    Text(
        "These stay on the island while they're going. Tap to open one, swipe up to put it away.",
        color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.5.sp
    )
    ToggleRow("Ongoing calls", "Call timer, with the buttons your phone app offers", island.liveCalls) { on -> update { it.copy(liveCalls = on) } }
    ToggleRow("Directions", "Your next turn and how far it is", island.liveNavigation) { on -> update { it.copy(liveNavigation = on) } }
    ToggleRow("Timers & stopwatch", "Counts along on the island", island.liveTimers) { on -> update { it.copy(liveTimers = on) } }
    ToggleRow("Downloads & progress", "Downloads, uploads, installs and backups", island.liveProgress) { on -> update { it.copy(liveProgress = on) } }
    ToggleRow("Other live updates", "Rides, deliveries, workouts and the rest", island.liveOther) { on -> update { it.copy(liveOther = on) } }
    if (Build.VERSION.SDK_INT >= 36) {
        Divider()
        AndroidBubbles()
    }
}

/** Glow can't remove Android's own live bubbles, but it can open the switch for each app. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AndroidBubbles() {
    val context = LocalContext.current
    val seen by GlowNotificationService.bubbleAppsFlow.collectAsState()
    val apps = remember(seen) {
        val pm = context.packageManager
        val phone = context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        (listOfNotNull("com.google.android.deskclock", "com.google.android.apps.maps", phone) + seen.sorted()).distinct()
            .mapNotNull { pkg -> runCatching { pkg to pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() }.getOrNull() }
    }
    SectionHeader("HIDE ANDROID'S BUBBLE")
    Text(
        "Android can show the same thing in its own bubble by the clock. Pick an app and turn off its live updates; the island keeps showing it.",
        color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.5.sp
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        apps.forEach { (pkg, label) ->
            SegmentedChip(label = label, selected = false, onClick = { openBubbleSettings(context, pkg) })
        }
    }
}

private fun openBubbleSettings(context: Context, packageName: String) {
    // Not every phone has the direct screen; the app's notification page leads there too.
    listOf("android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS", Settings.ACTION_APP_NOTIFICATION_SETTINGS).any { action ->
        runCatching {
            context.startActivity(
                Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
    }
}

@Composable
private fun SoundPage(island: IslandSettings, update: ((IslandSettings) -> IslandSettings) -> Unit) {
    TryIt("Volume" to IslandPreview.VOLUME, "Bluetooth" to IslandPreview.BLUETOOTH)
    Divider()
    ToggleRow(
        title = "Volume",
        subtitle = "Shows the level on the island when it changes. Tap it to open ring, alarm and the rest",
        checked = island.volume,
        onCheckedChange = { on -> update { it.copy(volume = on) } }
    )
    if (island.volume) {
        ToggleRow(
            title = "Replace Android's slider",
            subtitle = "The volume buttons change media volume and only the island shows. Android still handles calls, casting, the camera and the lock screen",
            checked = island.replaceVolumeSlider,
            onCheckedChange = { on -> update { it.copy(replaceVolumeSlider = on) } }
        )
    }
    ToggleRow(
        title = "Bluetooth audio",
        subtitle = "Headphones, speakers and cars connecting or disconnecting",
        checked = island.bluetooth,
        onCheckedChange = { on -> update { it.copy(bluetooth = on) } }
    )
    if (island.bluetooth) {
        RuntimePermissionRow(
            title = "Show battery level (optional)",
            subtitle = "Uses Nearby devices access to read your headphones' charge",
            permission = android.Manifest.permission.BLUETOOTH_CONNECT
        )
    }
}

@Composable
private fun LightPage(island: IslandSettings, update: ((IslandSettings) -> IslandSettings) -> Unit) {
    ToggleRow(
        title = "Light up when I have a message",
        subtitle = "Solid ring around the camera until you unlock. Needs Always-on display turned on; stays dark in Do Not Disturb",
        checked = island.aodLight,
        onCheckedChange = { on -> update { it.copy(aodLight = on) } }
    )
    if (island.aodLight) {
        ChoiceRow("Lights up for", listOf(false to "Messages", true to "All alerts"), island.aodAllAlerts) { v ->
            update { it.copy(aodAllAlerts = v) }
        }
        ChoiceRow("Brightness", listOf(0 to "Dim", 1 to "Medium", 2 to "Bright"), island.aodBrightness) { v ->
            update { it.copy(aodBrightness = v) }
        }
        ChoiceRow("Turns off after", listOf(30 to "30 min", 120 to "2 hours", 0 to "When read"), island.aodMinutes) { v ->
            update { it.copy(aodMinutes = v) }
        }
        TryIt("Show the light" to IslandPreview.LIGHT)
    }
}

@Composable
private fun SizePage(island: IslandSettings, update: ((IslandSettings) -> IslandSettings) -> Unit) {
    Text(
        "The island lights up at its real size while you adjust it.",
        color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.5.sp
    )
    StepRow("Left / right", island.offsetXDp, -40..40) { v -> update { it.copy(offsetXDp = v) } }
    StepRow("Up / down", island.offsetYDp, -20..20) { v -> update { it.copy(offsetYDp = v) } }
    StepRow("Height", island.heightAdjustDp, -10..16) { v -> update { it.copy(heightAdjustDp = v) } }
    StepRow("Island width", island.widthAdjustDp, -40..60, step = 4) { v -> update { it.copy(widthAdjustDp = v) } }
    Divider()
    Text(
        "How wide messages, music and volume open.",
        color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.5.sp
    )
    StepRow("Open card width", island.maxWidthPercent, 60..100, step = 2, unit = "%") { v -> update { it.copy(maxWidthPercent = v) } }
    val usual = IslandSettings()
    val reset = island.copy(
        offsetXDp = usual.offsetXDp, offsetYDp = usual.offsetYDp, heightAdjustDp = usual.heightAdjustDp,
        widthAdjustDp = usual.widthAdjustDp, maxWidthPercent = usual.maxWidthPercent
    )
    if (island != reset) SegmentedChip("Reset size & position", selected = false, onClick = { update { reset } })
}

/** Chips that make the island show a sample. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TryIt(vararg samples: Pair<String, IslandPreview>) {
    SectionHeader("TRY IT")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        samples.forEach { (label, kind) ->
            SegmentedChip(label = label, selected = false, onClick = { IslandHost.preview(kind) })
        }
    }
}

/** One list of glow colors. Only the row you tap opens its palette. */
@Composable
private fun ColorsPage(
    uiState: LauncherUiState,
    openApp: String?,
    onOpenApp: (String?) -> Unit,
    onAdd: () -> Unit,
    update: ((IslandSettings) -> IslandSettings) -> Unit
) {
    val island = uiState.settings.island
    fun toggle(key: String) = onOpenApp(if (openApp == key) null else key)
    Text(
        "Tap a row to change its color. Switch an app off to keep it from using the island and the light.",
        color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.5.sp
    )
    ColorRow(
        title = "All messages",
        subtitle = "Texts and chats, unless you pick a color for the app",
        color = island.messageColorArgb,
        open = openApp == ALL_MESSAGES,
        onClick = { toggle(ALL_MESSAGES) }
    ) {
        Swatches(selected = island.messageColorArgb) { argb -> update { it.copy(messageColorArgb = argb) } }
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SectionHeader("APPS") }
        SegmentedChip("+ Add app", selected = false, onClick = onAdd)
    }
    // Apps added by hand come first, then the ones that have sent alerts lately or been changed.
    val packages = remember(uiState.catchUpItems, island.addedApps, island.appColors, island.mutedApps) {
        listedApps(uiState)
    }
    val labels = remember(uiState.catchUpItems, uiState.allApps) {
        uiState.catchUpItems.associate { it.packageName to it.appLabel } +
            uiState.allApps.associate { it.packageName to it.label }
    }
    val sorted = packages.sortedWith(compareBy({ it !in island.addedApps }, { labels[it]?.lowercase() ?: it }))
    if (sorted.isEmpty()) {
        Text("Apps show up here once they send an alert, or add one yourself.", color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.5.sp)
    }
    sorted.forEach { pkg ->
        val picked = island.appColors[pkg]
        ColorRow(
            title = labels[pkg] ?: pkg,
            subtitle = if (picked != null) "Your color" else "Automatic color",
            color = picked ?: uiState.glowColorsByPackage[pkg] ?: BrandGlowColors.selectGlowColor(pkg, emptyList()),
            open = openApp == pkg,
            onClick = { toggle(pkg) },
            allowed = pkg !in island.mutedApps,
            onAllow = { on -> update { it.copy(mutedApps = if (on) it.mutedApps - pkg else it.mutedApps + pkg) } }
        ) {
            Swatches(selected = picked) { argb -> update { it.copy(appColors = it.appColors + (pkg to argb)) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (picked != null) SegmentedChip("Use automatic color", selected = false, onClick = {
                    update { it.copy(appColors = it.appColors - pkg) }
                })
                if (pkg in island.addedApps) SegmentedChip("Remove", selected = false, onClick = {
                    onOpenApp(null)
                    update { it.copy(addedApps = it.addedApps - pkg, appColors = it.appColors - pkg, mutedApps = it.mutedApps - pkg) }
                })
            }
        }
    }
}

private const val ALL_MESSAGES = "messages"

private fun listedApps(uiState: LauncherUiState): Set<String> {
    val island = uiState.settings.island
    return uiState.catchUpItems.map { it.packageName }.toSet() + island.addedApps + island.appColors.keys + island.mutedApps
}

@Composable
private fun ColorRow(
    title: String,
    subtitle: String,
    color: Int,
    open: Boolean,
    onClick: () -> Unit,
    allowed: Boolean = true,
    onAllow: ((Boolean) -> Unit)? = null,
    palette: @Composable () -> Unit
) {
    val edge = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(edge)
            .background(GlowTokens.Ink.copy(alpha = 0.06f))
            .border(1.dp, GlowTokens.Ink.copy(alpha = 0.10f), edge)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(Color(color)))
            Box(Modifier.weight(1f)) {
                if (onAllow != null) ToggleRow(title, subtitle, allowed, onAllow)
                else Column(Modifier.padding(vertical = 6.dp)) {
                    Text(title, color = GlowTokens.Ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    Text(subtitle, color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.5.sp, lineHeight = 15.sp)
                }
            }
        }
        if (open) palette()
    }
}

/** Every installed app that isn't on the colors page yet, with a search box. */
@Composable
internal fun IslandAppPicker(
    uiState: LauncherUiState,
    iconProvider: (String) -> ImageBitmap?,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    val choices = remember(uiState.allApps, uiState.catchUpItems, uiState.settings.island) {
        val listed = listedApps(uiState)
        uiState.allApps.filter { it.packageName !in listed }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }
    val shown = remember(choices, query) { choices.filter { it.label.contains(query.trim(), ignoreCase = true) } }
    Column(modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val edge = RoundedCornerShape(14.dp)
        Box(
            Modifier.fillMaxWidth().clip(edge)
                .background(GlowTokens.Ink.copy(alpha = 0.12f))
                .border(1.dp, GlowTokens.Ink.copy(alpha = 0.3f), edge)
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            if (query.isEmpty()) Text("Search apps…", color = GlowTokens.Ink.copy(alpha = 0.5f), fontSize = 14.sp)
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                cursorBrush = SolidColor(Color(0xFF38BDF8)),
                textStyle = TextStyle(color = GlowTokens.Ink, fontSize = 14.sp),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (shown.isEmpty()) {
            Text("No other apps found", color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 13.sp)
        }
        LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.packageName }) { app ->
                Row(
                    Modifier.fillMaxWidth().clip(edge).clickable { onPick(app.packageName) }.padding(horizontal = 6.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val icon = iconProvider(app.key)
                    if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(36.dp))
                    else Box(Modifier.size(36.dp).clip(CircleShape).background(GlowTokens.Ink.copy(alpha = 0.12f)))
                    Text(app.label, color = GlowTokens.Ink, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                    Text("+", color = GlowTokens.Ink.copy(alpha = 0.6f), fontSize = 20.sp)
                }
            }
        }
    }
}

@Composable
private fun Divider() = HorizontalDivider(color = GlowTokens.Ink.copy(alpha = 0.14f))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Swatches(selected: Int?, onPick: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GlowSwatches.forEach { argb ->
            Box(
                Modifier
                    .size(32.dp)
                    .border(2.dp, if (selected == argb) GlowTokens.Ink else Color.Transparent, CircleShape)
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .clickable { onPick(argb) }
            )
        }
    }
}

@Composable
private fun WhereRow(title: String, selected: IslandWhere, onPick: (IslandWhere) -> Unit) = ChoiceRow(
    title,
    listOf(IslandWhere.AUTO to "Automatic", IslandWhere.ISLAND to "Island only", IslandWhere.HOME to "Home only"),
    selected,
    onPick
)

@Composable
private fun <T> ChoiceRow(title: String, options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, label) ->
                SegmentedChip(label, selected = value == selected, onClick = { onPick(value) },
                    // With four to a row, a longer label needs the wider share.
                    modifier = Modifier.weight(if (options.size > 3) maxOf(5, label.length).toFloat() else 1f))
            }
        }
    }
}

@Composable
private fun StepRow(
    title: String,
    value: Int,
    range: IntRange,
    step: Int = 1,
    unit: String = "",
    onChange: (Int) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Row(
            Modifier.clip(RoundedCornerShape(999.dp)).background(GlowTokens.Ink.copy(alpha = 0.10f)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StepButton("−") { onChange((value - step).coerceIn(range)) }
            Text("$value$unit", color = GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            StepButton("+") { onChange((value + step).coerceIn(range)) }
        }
    }
}

@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, color = GlowTokens.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}
