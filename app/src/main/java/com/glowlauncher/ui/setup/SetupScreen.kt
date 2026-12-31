package com.glowlauncher.ui.setup

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.HaloIntensity
import com.glowlauncher.model.TempUnit
import com.glowlauncher.ui.components.GlowAppTile
import com.glowlauncher.ui.components.GlowOverlayPanel
import com.glowlauncher.ui.home.GlowGlyph
import com.glowlauncher.ui.home.LauncherUiState
import com.glowlauncher.ui.settings.RuntimePermissionRow
import com.glowlauncher.ui.settings.PermissionRow
import com.glowlauncher.ui.settings.SegmentedChip
import com.glowlauncher.ui.settings.ToggleRow
import com.glowlauncher.ui.theme.GlowTokens

private enum class Step(val glow: Color) {
    WELCOME(Color(0xFF38BDF8)),
    LOOK(Color(0xFFFFB86B)),
    NOTIFICATIONS(Disclosure.NOTIFICATIONS.glow),
    ISLAND(Disclosure.ACCESSIBILITY.glow),
    WEATHER(Disclosure.LOCATION.glow),
    EXTRAS(Color(0xFFA78BFA)),
    HOME(Color(0xFF34D399)),
    DONE(Color(0xFF38BDF8))
}

/** The first-run walkthrough. Every permission can be skipped, and all of it is in Settings later. */
@Composable
fun SetupScreen(
    uiState: LauncherUiState,
    blurEnabled: Boolean,
    iconProvider: (String) -> ImageBitmap?,
    /** Not from the Play Store, where Android can hold back sensitive access. */
    sideloaded: Boolean,
    /** Goes up when a backup is restored, which answers the look page. */
    restoredCount: Int,
    onUpdateSettings: ((GlowSettings) -> GlowSettings) -> Unit,
    /** The person has read this page's explanation and agreed to it. */
    onAgreed: (Disclosure) -> Unit,
    onOpenUsage: () -> Unit,
    onRequestHome: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onRestore: () -> Unit,
    onFinish: () -> Unit
) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    var seenRestores by rememberSaveable { mutableIntStateOf(restoredCount) }
    if (restoredCount != seenRestores) {
        seenRestores = restoredCount
        if (index < Step.NOTIFICATIONS.ordinal) index = Step.NOTIFICATIONS.ordinal
    }
    val step = Step.entries[index]
    val access = uiState.permissions
    fun next() { if (index < Step.entries.lastIndex) index++ else onFinish() }
    BackHandler { if (index > 0) index-- }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (blurEnabled) 0.42f else 0.76f))
            .pointerInput(Unit) { detectTapGestures { } }
            .systemBarsPadding()
            .padding(GlowTokens.OverlayInset)
    ) {
        GlowOverlayPanel(glowColor = step.glow, contentPadding = PaddingValues(20.dp), modifier = Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Step.entries.forEach {
                        val here = it == step
                        Box(
                            Modifier
                                .height(6.dp)
                                .width(if (here) 22.dp else 6.dp)
                                .clip(CircleShape)
                                .background(if (here) step.glow else GlowTokens.Ink.copy(alpha = if (it < step) 0.55f else 0.2f))
                        )
                    }
                }
                if (step != Step.DONE) Text(
                    "Skip setup",
                    color = GlowTokens.Ink.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onFinish).padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val way = if (targetState > initialState) 1 else -1
                    (slideInHorizontally { way * it / 6 } + fadeIn()) togetherWith (slideOutHorizontally { -way * it / 6 } + fadeOut())
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                label = "setup"
            ) { shown ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(15.dp)
                    ) {
                        when (shown) {
                            Step.WELCOME -> Welcome()
                            Step.LOOK -> Look(uiState, iconProvider, onUpdateSettings)
                            Step.NOTIFICATIONS -> Access(Disclosure.NOTIFICATIONS, access.notificationAccessEnabled, sideloaded, onOpenAppInfo)
                            Step.ISLAND -> {
                                Access(Disclosure.ACCESSIBILITY, access.accessibilityEnabled, sideloaded, onOpenAppInfo)
                                if (access.accessibilityEnabled) ToggleRow(
                                    "Show the Glow island",
                                    "A black island around the camera that glows when something happens",
                                    uiState.settings.island.enabled
                                ) { on -> onUpdateSettings { it.copy(island = it.island.copy(enabled = on)) } }
                            }
                            Step.WEATHER -> {
                                Access(Disclosure.LOCATION, access.locationGranted, sideloaded = false, onOpenAppInfo)
                                Choice(
                                    "Temperature", listOf(TempUnit.FAHRENHEIT to "°F", TempUnit.CELSIUS to "°C"), uiState.settings.tempUnit
                                ) { unit -> onUpdateSettings { it.copy(tempUnit = unit) } }
                            }
                            Step.EXTRAS -> Extras(access.usageAccessEnabled, onOpenUsage)
                            Step.HOME -> {
                                PageHeading(GlowGlyph.Pages, shown.glow, if (access.isDefaultHome) "Glow is your Home" else "Make Glow your Home")
                                Body(
                                    if (access.isDefaultHome) "The Home button and swipe now bring you to Glow."
                                    else "Then the Home button and swipe always bring you to Glow. You can switch back any time in Android's settings."
                                )
                            }
                            Step.DONE -> Done(shown.glow)
                        }
                    }
                }
            }

            Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                fun agree(disclosure: Disclosure): () -> Unit = { onAgreed(disclosure) }
                val (ask, action) = when (step) {
                    Step.NOTIFICATIONS -> (if (access.notificationAccessEnabled) null else "Agree and turn on") to agree(Disclosure.NOTIFICATIONS)
                    Step.ISLAND -> (if (access.accessibilityEnabled) null else "Agree and turn on") to agree(Disclosure.ACCESSIBILITY)
                    Step.WEATHER -> (if (access.locationGranted) null else "Agree and turn on") to agree(Disclosure.LOCATION)
                    Step.HOME -> (if (access.isDefaultHome) null else "Set as Home") to onRequestHome
                    else -> null to {}
                }
                if (ask != null) {
                    MainButton(ask, action)
                    QuietButton("Not now", ::next)
                } else {
                    MainButton(
                        when (step) {
                            Step.WELCOME -> "Get started"
                            Step.DONE -> "Start using Glow"
                            else -> "Continue"
                        },
                        ::next
                    )
                    if (step == Step.WELCOME) QuietButton("Restore a backup", onRestore)
                }
            }
        }
    }
}

@Composable
private fun Body(text: String) = Text(
    text,
    color = GlowTokens.Ink.copy(alpha = 0.8f), fontSize = 15.sp, lineHeight = 21.sp, textAlign = TextAlign.Center,
    modifier = Modifier.fillMaxWidth()
)

@Composable
private fun ColumnScope.Welcome() {
    PageHeading(GlowGlyph.Sparkle, Step.WELCOME.glow, "Welcome to Glow")
    Body("A home screen that lights up when something matters, and stays quiet when it doesn't.")
    Note("About two minutes", "We'll pick a look and turn on what you want. You can skip anything and change it later in Settings.")
}

@Composable
private fun ColumnScope.Look(
    uiState: LauncherUiState,
    iconProvider: (String) -> ImageBitmap?,
    onUpdateSettings: ((GlowSettings) -> GlowSettings) -> Unit
) {
    val settings = uiState.settings
    PageHeading(GlowGlyph.Palette, Step.LOOK.glow, "Pick your look")
    // Their own dock, so the choice shows on real icons.
    val apps = (uiState.layout.dockSlots.sortedBy { it.index }.mapNotNull { uiState.appsByKey[it.appKey] } + uiState.allApps).distinct().take(4)
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        apps.forEach { app ->
            GlowAppTile(
                app = app,
                iconBitmap = iconProvider(app.key),
                glowColor = Color(uiState.glowColorsByKey[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB),
                intensity = settings.haloIntensity,
                unreadCount = 0,
                unreadBoostEnabled = false,
                isFlaring = false,
                showLabel = false,
                showPinDot = false
            )
        }
    }
    Choice(
        "Glow around apps",
        listOf(HaloIntensity.SUBTLE to "Subtle", HaloIntensity.MEDIUM to "Medium", HaloIntensity.VIVID to "Vivid"),
        settings.haloIntensity
    ) { pick -> onUpdateSettings { it.copy(haloIntensity = pick) } }
    Choice("Day or night", listOf("auto" to "Match phone", "day" to "Day", "night" to "Night"), settings.themeMode) { pick ->
        onUpdateSettings { it.copy(themeMode = pick) }
    }
}

@Composable
private fun <T> Choice(title: String, options: List<Pair<T, String>>, picked: T, onPick: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = GlowTokens.Ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, label) ->
                SegmentedChip(label, value == picked, { onPick(value) }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ColumnScope.Access(disclosure: Disclosure, on: Boolean, sideloaded: Boolean, onOpenAppInfo: () -> Unit) {
    DisclosureContent(disclosure, showNext = !on)
    if (on) {
        Row(
            Modifier.align(Alignment.CenterHorizontally).clip(CircleShape).background(Color(0xFF22C55E).copy(alpha = 0.2f)).padding(horizontal = 14.dp, vertical = 7.dp)
        ) { Text("✓  Turned on", color = GlowTokens.accentText(Color(0xFF4ADE80)), fontSize = 13.sp, fontWeight = FontWeight.Bold) }
    } else if (sideloaded) {
        Text(
            "Android says it's restricted? Tap here, then ⋮ at the top right, then \"Allow restricted settings\".",
            color = GlowTokens.accentText(Color(0xFF7DD3FC)), fontSize = 12.5.sp, lineHeight = 17.sp,
            modifier = Modifier.clickable(onClick = onOpenAppInfo)
        )
    }
}

@Composable
private fun ColumnScope.Extras(usageOn: Boolean, onOpenUsage: () -> Unit) {
    PageHeading(GlowGlyph.Calendar, Step.EXTRAS.glow, "A few extras")
    Body("All optional, and all of it stays on your phone.")
    RuntimePermissionRow("Calendar", "Your next event on Home and in Catch Up", Manifest.permission.READ_CALENDAR)
    RuntimePermissionRow("Contacts", "Find people when you search", Manifest.permission.READ_CONTACTS)
    PermissionRow("App suggestions", "Better guesses at what you'll open next", usageOn, onOpenUsage)
}

@Composable
private fun ColumnScope.Done(glow: Color) {
    PageHeading(GlowGlyph.Gesture, glow, "You're all set")
    Body("Four moves worth knowing:")
    Bullet("Swipe up for all your apps and search", glow)
    Bullet("Swipe right for Catch Up: messages and news", glow)
    Bullet("Swipe down for notifications", glow)
    Bullet("Hold an empty spot for wallpaper, widgets and Settings", glow)
}
