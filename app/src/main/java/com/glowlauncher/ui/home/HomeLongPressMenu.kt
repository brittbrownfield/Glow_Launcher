package com.glowlauncher.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.ui.theme.GlowTokens

/**
 * Pixel-style menu for a long press on empty Home space: Wallpaper & style, Widgets, Glow settings.
 * Shown next to the finger, kept on screen.
 */
@Composable
fun HomeLongPressMenu(
    anchor: Offset,
    onWallpaper: () -> Unit,
    onWidgets: () -> Unit,
    onSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val p by animateFloatAsState(if (shown) 1f else 0f, tween(160), label = "menuIn")
    val density = LocalDensity.current

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }, onLongPress = { onDismiss() }) }
    ) {
        val menuW = 236.dp
        val menuH = 3 * 52.dp + 12.dp
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val mw = with(density) { menuW.toPx() }
        val mh = with(density) { menuH.toPx() }
        val margin = with(density) { 12.dp.toPx() }
        val x = (anchor.x - mw / 2f).coerceIn(margin, wPx - mw - margin)
        // Above the finger when there's room, else below.
        val y = (if (anchor.y - mh - margin > margin) anchor.y - mh - margin else anchor.y + margin)
            .coerceIn(margin, hPx - mh - margin)
        val shape = RoundedCornerShape(22.dp)
        Column(
            modifier = Modifier
                .offset { IntOffset(x.toInt(), y.toInt()) }
                .width(menuW)
                .graphicsLayer { alpha = p; scaleX = 0.92f + 0.08f * p; scaleY = 0.92f + 0.08f * p }
                .clip(shape)
                .background(Brush.verticalGradient(listOf(GlowTokens.SheetTop, GlowTokens.SheetBottom)))
                .border(1.dp, GlowTokens.Ink.copy(alpha = 0.16f), shape)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(vertical = 6.dp)
        ) {
            MenuItem("🖼️", "Wallpaper & style") { onDismiss(); onWallpaper() }
            MenuItem("🧩", "Widgets") { onDismiss(); onWidgets() }
            MenuItem("⚙️", "Glow settings") { onDismiss(); onSettings() }
        }
    }
}

@Composable
private fun MenuItem(emoji: String, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(emoji, fontSize = 17.sp)
        Text(label, color = GlowTokens.Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}
