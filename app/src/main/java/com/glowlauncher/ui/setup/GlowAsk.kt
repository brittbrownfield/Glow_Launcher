package com.glowlauncher.ui.setup

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.ui.components.GlowOverlayPanel
import com.glowlauncher.ui.home.GlowGlyph
import com.glowlauncher.ui.home.GlowLineIcon
import com.glowlauncher.ui.theme.GlowTokens

/** What Glow says before it sends someone to switch on a sensitive kind of access. */
enum class Disclosure(
    val glyph: GlowGlyph,
    val glow: Color,
    val title: String,
    val intro: String,
    val uses: List<String>,
    val privacy: String,
    val next: String
) {
    NOTIFICATIONS(
        GlowGlyph.Light, Color(0xFFFF3FD0), "Notifications",
        "Glow reads your notifications to:",
        listOf(
            "Make apps glow when something is waiting",
            "Gather the last 24 hours in Catch Up",
            "Show messages, calls, timers and music"
        ),
        "They stay on your phone. Catch Up deletes them after 24 hours, and nothing is sent anywhere.",
        "On the next screen, tap Glow Unread & Now Playing and switch it on."
    ),
    ACCESSIBILITY(
        GlowGlyph.Island, Color(0xFF3B82F6), "Gestures and the island",
        "Glow uses Android's AccessibilityService API to:",
        listOf(
            "Open your notifications when you swipe down on Home",
            "Turn the screen off when you double-tap Home",
            "Draw the Glow island over your other apps",
            "Handle the volume buttons, only if you turn that on"
        ),
        "It sees which app is open, so the island doesn't repeat it. It doesn't read your screen or what you type, and nothing is saved or sent anywhere.",
        "On the next screen, tap Glow gestures & island and switch it on."
    ),
    USAGE(
        GlowGlyph.Sparkle, Color(0xFFA78BFA), "App suggestions",
        "Glow sees which apps you opened and when, to:",
        listOf(
            "Suggest the apps you're likely to want next",
            "Flash an app's glow when you come back Home from it"
        ),
        "This stays on your phone and is never sent anywhere.",
        "On the next screen, tap Glow Launcher and allow it."
    ),
    LOCATION(
        GlowGlyph.Weather, Color(0xFF7DD3FC), "Local weather",
        "Glow uses your approximate location to:",
        listOf("Show the weather where you are"),
        "Your approximate location is sent to Open-Meteo, a weather service, to get the forecast. Glow doesn't keep a history of it. You can pick a city instead in Settings.",
        "Android will ask you next."
    )
}

/** Title, reasons and privacy note. Shared by the pop-up and the setup pages, so both always say the same. */
@Composable
internal fun ColumnScope.DisclosureContent(disclosure: Disclosure, showNext: Boolean) {
    PageHeading(disclosure.glyph, disclosure.glow, disclosure.title)
    Text(disclosure.intro, color = GlowTokens.Ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
    disclosure.uses.forEach { Bullet(it, disclosure.glow) }
    Note("Your privacy", disclosure.privacy)
    if (showNext) Text(disclosure.next, color = GlowTokens.Ink.copy(alpha = 0.75f), fontSize = 13.sp, lineHeight = 18.sp)
}

@Composable
internal fun ColumnScope.PageHeading(glyph: GlowGlyph, glow: Color, title: String) {
    GlowLineIcon(glyph, glow, Modifier.align(Alignment.CenterHorizontally).size(72.dp))
    Text(
        title,
        color = GlowTokens.Ink, fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
internal fun Bullet(text: String, glow: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.padding(top = 6.dp).size(7.dp).clip(CircleShape).background(glow))
        Text(text, color = GlowTokens.Ink.copy(alpha = 0.9f), fontSize = 14.sp, lineHeight = 19.sp)
    }
}

@Composable
internal fun Note(title: String, body: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .background(GlowTokens.Ink.copy(alpha = 0.08f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(title, color = GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(body, color = GlowTokens.Ink.copy(alpha = 0.78f), fontSize = 13.sp, lineHeight = 18.sp)
    }
}

/** The one filled button on a page. */
@Composable
internal fun MainButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(GlowTokens.Ink)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = GlowTokens.InkInverse, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
}

@Composable
internal fun QuietButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(GlowTokens.Ink.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = GlowTokens.Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
}

/** A glass question over whatever was showing. Only its buttons or Back answer it: a stray tap isn't a choice. */
@Composable
internal fun GlowAsk(
    glow: Color,
    confirm: String,
    dismiss: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    BackHandler(onBack = onDismiss)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .pointerInput(Unit) { detectTapGestures { } }
            .systemBarsPadding()
            .padding(18.dp),
        contentAlignment = Alignment.Center
    ) {
        GlowOverlayPanel(glowColor = glow, contentPadding = PaddingValues(20.dp), modifier = Modifier.fillMaxWidth()) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(13.dp),
                content = content
            )
            Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                MainButton(confirm, onConfirm)
                QuietButton(dismiss, onDismiss)
            }
        }
    }
}

@Composable
fun DisclosureAsk(disclosure: Disclosure, onAgree: () -> Unit, onDismiss: () -> Unit) =
    GlowAsk(disclosure.glow, "Agree and continue", "Not now", onAgree, onDismiss) { DisclosureContent(disclosure, showNext = true) }
