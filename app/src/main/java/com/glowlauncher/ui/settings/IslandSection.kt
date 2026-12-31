package com.glowlauncher.ui.settings

import androidx.compose.foundation.background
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

/** The "Glow island" settings page. */
@Composable
internal fun IslandSection(
    uiState: LauncherUiState,
    onUpdateSettings: ((GlowSettings) -> GlowSettings) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationAccess: () -> Unit
) {
    val island = uiState.settings.island
    fun update(change: (IslandSettings) -> IslandSettings) = onUpdateSettings { it.copy(island = change(it.island)) }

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
        subtitle = "Plain black island when nothing is going on. Turn off to hide it until something happens",
        checked = island.keepVisible,
        onCheckedChange = { on -> update { it.copy(keepVisible = on) } }
    )

    Divider()
    SectionHeader("TRY IT")
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            "Message" to IslandPreview.MESSAGE,
            "Score" to IslandPreview.SCORE,
            "Charging" to IslandPreview.CHARGING,
            "Music" to IslandPreview.MUSIC,
            "Volume" to IslandPreview.VOLUME,
            "Bluetooth" to IslandPreview.BLUETOOTH,
            "Always-on light" to IslandPreview.LIGHT
        ).forEach { (label, kind) ->
            SegmentedChip(label = label, selected = false, onClick = { IslandHost.preview(kind) })
        }
    }

    Divider()
    SectionHeader("WHERE THINGS SHOW")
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
    }
    ToggleRow(
        title = "Score flashes",
        subtitle = "Glows in your team's color when they score. Checks scores every minute during their games",
        checked = island.scores,
        onCheckedChange = { on -> update { it.copy(scores = on) } }
    )

    Divider()
    SectionHeader("VOLUME & BLUETOOTH")
    ToggleRow(
        title = "Volume",
        subtitle = "Shows the level on the island when it changes. Tap it for all of Android's volume sliders",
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

    Divider()
    SectionHeader("ALWAYS-ON DISPLAY LIGHT")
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
    }

    Divider()
    SectionHeader("GLOW COLORS")
    Text("Messages", color = GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    Swatches(selected = island.messageColorArgb) { argb -> update { it.copy(messageColorArgb = argb) } }
    AppRows(uiState, island, ::update)

    Divider()
    SectionHeader("SIZE & POSITION")
    Text(
        "The outline shows while you adjust, so you can line it up with the camera.",
        color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.5.sp
    )
    StepRow("Left / right", island.offsetXDp, -40..40) { v -> update { it.copy(offsetXDp = v) } }
    StepRow("Up / down", island.offsetYDp, -20..20) { v -> update { it.copy(offsetYDp = v) } }
    StepRow("Height", island.heightAdjustDp, -10..16) { v -> update { it.copy(heightAdjustDp = v) } }
    StepRow("Widest", island.maxWidthPercent, 60..100, step = 2, unit = "%") { v -> update { it.copy(maxWidthPercent = v) } }
}

/** Apps that have sent alerts lately, plus any already customized. Tap one to pick its color. */
@Composable
private fun AppRows(
    uiState: LauncherUiState,
    island: IslandSettings,
    update: ((IslandSettings) -> IslandSettings) -> Unit
) {
    val packages = remember(uiState.catchUpItems, island.appColors, island.mutedApps) {
        (uiState.catchUpItems.map { it.packageName } + island.appColors.keys + island.mutedApps).distinct()
    }
    val labels = remember(uiState.catchUpItems, uiState.allApps) {
        uiState.catchUpItems.associate { it.packageName to it.appLabel } +
            uiState.allApps.associate { it.packageName to it.label }
    }
    if (packages.isEmpty()) return
    var open by remember { mutableStateOf<String?>(null) }
    Text(
        "Other apps use their own color. Tap one to change it, or switch it off for the island and the light.",
        color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 11.5.sp
    )
    packages.sortedBy { labels[it]?.lowercase() ?: it }.forEach { pkg ->
        val picked = island.appColors[pkg]
        val color = picked ?: uiState.glowColorsByPackage[pkg] ?: BrandGlowColors.selectGlowColor(pkg, emptyList())
        Row(
            modifier = Modifier.fillMaxWidth().clickable { open = if (open == pkg) null else pkg },
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(16.dp).clip(CircleShape).background(Color(color)))
            Box(Modifier.weight(1f)) {
                ToggleRow(
                    title = labels[pkg] ?: pkg,
                    subtitle = if (picked != null) "Your color" else "Automatic color",
                    checked = pkg !in island.mutedApps,
                    onCheckedChange = { on ->
                        update { it.copy(mutedApps = if (on) it.mutedApps - pkg else it.mutedApps + pkg) }
                    }
                )
            }
        }
        if (open == pkg) {
            Swatches(selected = picked) { argb -> update { it.copy(appColors = it.appColors + (pkg to argb)) } }
            if (picked != null) {
                SegmentedChip("Use automatic color", selected = false, onClick = {
                    update { it.copy(appColors = it.appColors - pkg) }
                })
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
                SegmentedChip(label, selected = value == selected, onClick = { onPick(value) }, modifier = Modifier.weight(1f))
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
