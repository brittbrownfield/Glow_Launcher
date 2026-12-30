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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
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
        val menuH = 160.dp
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val mw = with(density) { menuW.toPx() }
        val mh = with(density) { menuH.toPx() }
        val margin = with(density) { 12.dp.toPx() }
        val x = (anchor.x - mw / 2f).coerceIn(margin, wPx - mw - margin)
        // Above the finger when there's room, else below.
        val y = (if (anchor.y - mh - margin > margin) anchor.y - mh - margin else anchor.y + margin)
            .coerceIn(margin, hPx - mh - margin)
        val shape = RoundedCornerShape(24.dp)
        val rimGlow = Color(0xFF8B5CFF)
        Column(
            modifier = Modifier
                .offset { IntOffset(x.toInt(), y.toInt()) }
                .width(menuW)
                .graphicsLayer { alpha = p; scaleX = 0.92f + 0.08f * p; scaleY = 0.92f + 0.08f * p }
                .drawBehind {
                    // Soft outer glow, like the pill and dock.
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        maskFilter = android.graphics.BlurMaskFilter(18.dp.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
                        color = rimGlow.copy(alpha = 0.45f).toArgb()
                    }
                    val r = 24.dp.toPx()
                    drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint) }
                }
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF1B2547).copy(alpha = 0.90f), Color(0xFF0A0F24).copy(alpha = 0.94f))
                    )
                )
                .border(
                    1.2.dp,
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.14f))),
                    shape
                )
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(vertical = 6.dp)
        ) {
            MenuItem(MenuGlyph.Wallpaper, Color(0xFF3EE0FF), "Wallpaper & style") { onDismiss(); onWallpaper() }
            MenuItem(MenuGlyph.Widgets, Color(0xFFFF3FD0), "Widgets") { onDismiss(); onWidgets() }
            MenuItem(MenuGlyph.Settings, Color(0xFFA78BFA), "Glow settings") { onDismiss(); onSettings() }
        }
    }
}

private enum class MenuGlyph { Wallpaper, Widgets, Settings }

@Composable
private fun MenuItem(glyph: MenuGlyph, glow: Color, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Canvas(Modifier.size(30.dp)) {
            val glowPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                maskFilter = android.graphics.BlurMaskFilter(7.dp.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
                color = glow.copy(alpha = 0.55f).toArgb()
            }
            drawIntoCanvas { it.nativeCanvas.drawCircle(center.x, center.y, size.minDimension * 0.34f, glowPaint) }
            val w = 1.8.dp.toPx()
            val st = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val c = Color.White
            val u = size.minDimension
            when (glyph) {
                MenuGlyph.Wallpaper -> {
                    drawRoundRect(c, Offset(u * 0.16f, u * 0.20f), Size(u * 0.68f, u * 0.60f), CornerRadius(u * 0.12f), style = st)
                    val path = Path().apply {
                        moveTo(u * 0.24f, u * 0.70f); lineTo(u * 0.42f, u * 0.48f); lineTo(u * 0.54f, u * 0.60f)
                        lineTo(u * 0.62f, u * 0.52f); lineTo(u * 0.76f, u * 0.70f)
                    }
                    drawPath(path, c, style = st)
                    drawCircle(c, u * 0.05f, Offset(u * 0.64f, u * 0.34f))
                }
                MenuGlyph.Widgets -> {
                    val s2 = u * 0.27f; val g = u * 0.10f; val o = (u - 2 * s2 - g) / 2f
                    for (ix in 0..1) for (iy in 0..1) {
                        drawRoundRect(c, Offset(o + ix * (s2 + g), o + iy * (s2 + g)), Size(s2, s2), CornerRadius(u * 0.07f), style = st)
                    }
                }
                MenuGlyph.Settings -> {
                    // Sparkle: the Glow mark.
                    val cx = u / 2f; val cy = u / 2f; val r = u * 0.34f; val k = u * 0.07f
                    val path = Path().apply {
                        moveTo(cx, cy - r); quadraticBezierTo(cx + k, cy - k, cx + r, cy)
                        quadraticBezierTo(cx + k, cy + k, cx, cy + r)
                        quadraticBezierTo(cx - k, cy + k, cx - r, cy)
                        quadraticBezierTo(cx - k, cy - k, cx, cy - r); close()
                    }
                    drawPath(path, c, style = st)
                }
            }
        }
        Text(
            label,
            color = Color.White.copy(alpha = 0.95f),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            style = androidx.compose.ui.text.TextStyle(
                shadow = androidx.compose.ui.graphics.Shadow(glow.copy(alpha = 0.6f), Offset.Zero, 14f)
            )
        )
    }
}
