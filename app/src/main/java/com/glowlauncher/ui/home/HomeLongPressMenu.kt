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
import com.glowlauncher.ui.theme.GlowTheme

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
        val day = GlowTheme.isDay
        Column(
            modifier = Modifier
                .offset { IntOffset(x.toInt(), y.toInt()) }
                .width(menuW)
                .graphicsLayer { alpha = p; scaleX = 0.92f + 0.08f * p; scaleY = 0.92f + 0.08f * p }
                .drawBehind {
                    // Soft outer glow, like the pill and dock.
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        maskFilter = android.graphics.BlurMaskFilter(18.dp.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
                        color = rimGlow.copy(alpha = if (day) 0.35f else 0.45f).toArgb()
                    }
                    val r = 24.dp.toPx()
                    drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint) }
                }
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        if (day) listOf(Color.White.copy(alpha = 0.86f), Color.White.copy(alpha = 0.70f))
                        else listOf(Color(0xFF1B2547).copy(alpha = 0.90f), Color(0xFF0A0F24).copy(alpha = 0.94f))
                    )
                )
                .border(
                    if (day) 1.5.dp else 1.2.dp,
                    if (day) Brush.verticalGradient(listOf(rimGlow.copy(alpha = 0.75f), Color(0xFF3EE0FF).copy(alpha = 0.55f)))
                    else Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.14f))),
                    shape
                )
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(vertical = 6.dp)
        ) {
            MenuItem(GlowGlyph.Wallpaper, Color(0xFF3EE0FF), "Wallpaper & style") { onDismiss(); onWallpaper() }
            MenuItem(GlowGlyph.Widgets, Color(0xFFFF3FD0), "Widgets") { onDismiss(); onWidgets() }
            MenuItem(GlowGlyph.Sparkle, Color(0xFFA78BFA), "Glow settings") { onDismiss(); onSettings() }
        }
    }
}

@Composable
private fun MenuItem(glyph: GlowGlyph, glow: Color, label: String, onClick: () -> Unit) {
    val day = GlowTheme.isDay
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        GlowLineIcon(glyph, glow, Modifier.size(30.dp))
        Text(
            label,
            color = if (day) Color(0xFF0F172A) else Color.White.copy(alpha = 0.95f),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            style = androidx.compose.ui.text.TextStyle(
                shadow = if (day) null else androidx.compose.ui.graphics.Shadow(glow.copy(alpha = 0.6f), Offset.Zero, 14f)
            )
        )
    }
}

enum class GlowGlyph { Wallpaper, Widgets, Sparkle, Palette, Pill, Pages, News, Calendar, Weather, Gesture, Lock, Island, Volume, Light, Resize, Save, Restore, Shield }

/** Glow-style line icon: thin rounded strokes over a soft colored glow. Dark strokes by day. */
@Composable
fun GlowLineIcon(glyph: GlowGlyph, glow: Color, modifier: Modifier = Modifier) {
    val day = GlowTheme.isDay
    Canvas(modifier) {
        val glowPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            maskFilter = android.graphics.BlurMaskFilter(size.minDimension * 0.24f, android.graphics.BlurMaskFilter.Blur.NORMAL)
            color = glow.copy(alpha = if (day) 0.50f else 0.55f).toArgb()
        }
        drawIntoCanvas { it.nativeCanvas.drawCircle(center.x, center.y, size.minDimension * 0.34f, glowPaint) }
        val u = size.minDimension
        val st = Stroke(width = u * 0.06f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val c = if (day) Color(0xFF1E293B) else Color.White
        fun rr(x: Float, y: Float, w: Float, h: Float, r: Float) =
            drawRoundRect(c, Offset(u * x, u * y), Size(u * w, u * h), CornerRadius(u * r), style = st)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(c, Offset(u * x1, u * y1), Offset(u * x2, u * y2), strokeWidth = st.width, cap = StrokeCap.Round)
        when (glyph) {
            GlowGlyph.Wallpaper -> {
                rr(0.16f, 0.20f, 0.68f, 0.60f, 0.12f)
                drawPath(Path().apply {
                    moveTo(u * 0.24f, u * 0.70f); lineTo(u * 0.42f, u * 0.48f); lineTo(u * 0.54f, u * 0.60f)
                    lineTo(u * 0.62f, u * 0.52f); lineTo(u * 0.76f, u * 0.70f)
                }, c, style = st)
                drawCircle(c, u * 0.05f, Offset(u * 0.64f, u * 0.34f))
            }
            GlowGlyph.Widgets -> {
                val s2 = 0.27f; val g = 0.10f; val o = (1f - 2 * s2 - g) / 2f
                for (ix in 0..1) for (iy in 0..1) rr(o + ix * (s2 + g), o + iy * (s2 + g), s2, s2, 0.07f)
            }
            GlowGlyph.Sparkle -> {
                val cx = u / 2f; val cy = u / 2f; val r = u * 0.34f; val k = u * 0.07f
                drawPath(Path().apply {
                    moveTo(cx, cy - r); quadraticBezierTo(cx + k, cy - k, cx + r, cy)
                    quadraticBezierTo(cx + k, cy + k, cx, cy + r)
                    quadraticBezierTo(cx - k, cy + k, cx - r, cy)
                    quadraticBezierTo(cx - k, cy - k, cx, cy - r); close()
                }, c, style = st)
            }
            GlowGlyph.Palette -> {
                // Half sun, half moon: day & night.
                drawCircle(c, u * 0.28f, center, style = st)
                drawArc(c, 90f, 180f, true, Offset(u * 0.22f, u * 0.22f), Size(u * 0.56f, u * 0.56f))
            }
            GlowGlyph.Pill -> {
                rr(0.12f, 0.34f, 0.76f, 0.32f, 0.16f)
                line(0.30f, 0.50f, 0.56f, 0.50f)
                drawCircle(c, u * 0.035f, Offset(u * 0.68f, u * 0.50f))
            }
            GlowGlyph.Pages -> {
                rr(0.28f, 0.16f, 0.50f, 0.58f, 0.10f)
                drawPath(Path().apply {
                    moveTo(u * 0.20f, u * 0.32f); lineTo(u * 0.20f, u * 0.76f)
                    quadraticBezierTo(u * 0.20f, u * 0.84f, u * 0.28f, u * 0.84f); lineTo(u * 0.62f, u * 0.84f)
                }, c, style = st)
            }
            GlowGlyph.News -> {
                rr(0.16f, 0.20f, 0.68f, 0.60f, 0.10f)
                line(0.28f, 0.36f, 0.72f, 0.36f); line(0.28f, 0.50f, 0.72f, 0.50f); line(0.28f, 0.64f, 0.56f, 0.64f)
            }
            GlowGlyph.Calendar -> {
                rr(0.16f, 0.22f, 0.68f, 0.60f, 0.12f)
                line(0.16f, 0.40f, 0.84f, 0.40f); line(0.36f, 0.14f, 0.36f, 0.28f); line(0.64f, 0.14f, 0.64f, 0.28f)
                drawCircle(c, u * 0.045f, Offset(u * 0.62f, u * 0.62f))
            }
            GlowGlyph.Weather -> {
                drawPath(Path().apply {
                    moveTo(u * 0.30f, u * 0.72f); lineTo(u * 0.72f, u * 0.72f)
                    cubicTo(u * 0.90f, u * 0.72f, u * 0.90f, u * 0.46f, u * 0.72f, u * 0.48f)
                    cubicTo(u * 0.70f, u * 0.26f, u * 0.40f, u * 0.24f, u * 0.36f, u * 0.46f)
                    cubicTo(u * 0.14f, u * 0.44f, u * 0.12f, u * 0.72f, u * 0.30f, u * 0.72f); close()
                }, c, style = st)
            }
            GlowGlyph.Gesture -> {
                drawCircle(c, u * 0.08f, center)
                drawCircle(c, u * 0.20f, center, style = st)
                drawArc(c, 200f, 140f, false, Offset(u * 0.14f, u * 0.14f), Size(u * 0.72f, u * 0.72f), style = st)
            }
            GlowGlyph.Island -> {
                rr(0.14f, 0.34f, 0.72f, 0.32f, 0.16f)
                drawCircle(c, u * 0.07f, center)
            }
            GlowGlyph.Volume -> {
                drawPath(Path().apply {
                    moveTo(u * 0.18f, u * 0.41f); lineTo(u * 0.31f, u * 0.41f); lineTo(u * 0.48f, u * 0.26f)
                    lineTo(u * 0.48f, u * 0.74f); lineTo(u * 0.31f, u * 0.59f); lineTo(u * 0.18f, u * 0.59f); close()
                }, c, style = st)
                drawArc(c, -50f, 100f, false, Offset(u * 0.42f, u * 0.38f), Size(u * 0.24f, u * 0.24f), style = st)
                drawArc(c, -50f, 100f, false, Offset(u * 0.30f, u * 0.24f), Size(u * 0.52f, u * 0.52f), style = st)
            }
            GlowGlyph.Light -> {
                drawCircle(c, u * 0.15f, center, style = st)
                for (i in 0 until 8) {
                    val a = Math.PI * i / 4
                    val dx = kotlin.math.cos(a).toFloat(); val dy = kotlin.math.sin(a).toFloat()
                    line(0.5f + dx * 0.26f, 0.5f + dy * 0.26f, 0.5f + dx * 0.35f, 0.5f + dy * 0.35f)
                }
            }
            GlowGlyph.Resize -> {
                line(0.50f, 0.16f, 0.50f, 0.84f); line(0.16f, 0.50f, 0.84f, 0.50f)
                line(0.41f, 0.25f, 0.50f, 0.16f); line(0.59f, 0.25f, 0.50f, 0.16f)
                line(0.41f, 0.75f, 0.50f, 0.84f); line(0.59f, 0.75f, 0.50f, 0.84f)
                line(0.25f, 0.41f, 0.16f, 0.50f); line(0.25f, 0.59f, 0.16f, 0.50f)
                line(0.75f, 0.41f, 0.84f, 0.50f); line(0.75f, 0.59f, 0.84f, 0.50f)
            }
            GlowGlyph.Save, GlowGlyph.Restore -> {
                // A tray with an arrow going in, or coming back out.
                drawPath(Path().apply {
                    moveTo(u * 0.20f, u * 0.58f); lineTo(u * 0.20f, u * 0.80f); lineTo(u * 0.80f, u * 0.80f); lineTo(u * 0.80f, u * 0.58f)
                }, c, style = st)
                line(0.50f, 0.20f, 0.50f, 0.62f)
                val (tip, back) = if (glyph == GlowGlyph.Save) 0.62f to 0.48f else 0.20f to 0.34f
                line(0.36f, back, 0.50f, tip); line(0.64f, back, 0.50f, tip)
            }
            GlowGlyph.Shield -> {
                drawPath(Path().apply {
                    moveTo(u * 0.50f, u * 0.14f); lineTo(u * 0.80f, u * 0.26f); lineTo(u * 0.80f, u * 0.48f)
                    quadraticBezierTo(u * 0.78f, u * 0.74f, u * 0.50f, u * 0.86f)
                    quadraticBezierTo(u * 0.22f, u * 0.74f, u * 0.20f, u * 0.48f); lineTo(u * 0.20f, u * 0.26f); close()
                }, c, style = st)
                line(0.37f, 0.50f, 0.47f, 0.60f); line(0.47f, 0.60f, 0.64f, 0.40f)
            }
            GlowGlyph.Lock -> {
                rr(0.22f, 0.44f, 0.56f, 0.40f, 0.10f)
                drawArc(c, 180f, 180f, false, Offset(u * 0.32f, u * 0.18f), Size(u * 0.36f, u * 0.48f), style = st)
                line(0.32f, 0.42f, 0.32f, 0.44f); line(0.68f, 0.42f, 0.68f, 0.44f)
                line(0.50f, 0.58f, 0.50f, 0.68f)
            }
        }
    }
}
