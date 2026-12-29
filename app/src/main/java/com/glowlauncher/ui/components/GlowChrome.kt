package com.glowlauncher.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glowlauncher.ui.theme.GlowTokens

@Composable
fun GlowFrostedPill(
    accentColor: Color,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 999.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit
) {
    val animatedAccent by animateColorAsState(
        targetValue = accentColor,
        animationSpec = tween(GlowTokens.OVERLAY_BORDER_ANIM_MS, easing = FastOutSlowInEasing),
        label = "pillAccent"
    )
    val shape = RoundedCornerShape(cornerRadius)

    val baseModifier = modifier
        .drawWithCache {
            val radiusPx = if (cornerRadius >= 500.dp) size.height / 2f else cornerRadius.toPx()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                maskFilter = BlurMaskFilter(18.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
            }
            onDrawBehind {
                paint.color = animatedAccent.copy(alpha = 0.48f).toArgb()
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawRoundRect(
                        0f, 0f, size.width, size.height,
                        radiusPx, radiusPx,
                        paint
                    )
                }
            }
        }
        .clip(shape)
        .background(
            Brush.verticalGradient(
                colors = listOf(
                    GlowTokens.PillTopTint,
                    animatedAccent.copy(alpha = 0.16f),
                    GlowTokens.PillBottomTint
                )
            )
        )
        .drawWithCache {
            val highlightStroke = 1.dp.toPx()
            onDrawWithContent {
                drawContent()
                drawLine(
                    color = GlowTokens.PillInnerHighlight,
                    start = Offset(size.width * 0.12f, highlightStroke),
                    end = Offset(size.width * 0.88f, highlightStroke),
                    strokeWidth = highlightStroke
                )
            }
        }
        .border(GlowTokens.PillBorderWidth, GlowTokens.PillRimColor, shape)

    val interactiveModifier = if (onClick != null) {
        baseModifier.clickable(onClick = onClick)
    } else {
        baseModifier
    }

    Row(
        modifier = interactiveModifier.padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
fun GlowOverlayPanel(
    glowColor: Color,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = GlowTokens.OverlayCornerRadius,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val animatedGlow by animateColorAsState(
        targetValue = glowColor,
        animationSpec = tween(GlowTokens.OVERLAY_BORDER_ANIM_MS, easing = FastOutSlowInEasing),
        label = "overlayGlow"
    )
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .drawWithCache {
                val radiusPx = cornerRadius.toPx()
                val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 12.dp.toPx()
                    maskFilter = BlurMaskFilter(34.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                }
                val midPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 5.dp.toPx()
                    maskFilter = BlurMaskFilter(14.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                }
                onDrawBehind {
                    outerPaint.color = animatedGlow.copy(alpha = 0.56f).toArgb()
                    midPaint.color = animatedGlow.copy(alpha = 0.92f).toArgb()
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawRoundRect(
                            0f, 0f, size.width, size.height,
                            radiusPx, radiusPx,
                            outerPaint
                        )
                        canvas.nativeCanvas.drawRoundRect(
                            0f, 0f, size.width, size.height,
                            radiusPx, radiusPx,
                            midPaint
                        )
                    }
                }
            }
            .clip(shape)
            // Rich frosted glass base + luminous top glass sheen
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        GlowTokens.OverlayTopTint,
                        GlowTokens.OverlayMidTint,
                        GlowTokens.OverlayBottomTint
                    )
                )
            )
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        GlowTokens.OverlaySheenTop,
                        animatedGlow.copy(alpha = 0.14f),
                        Color.Transparent
                    )
                )
            )
            .drawWithCache {
                val radiusPx = cornerRadius.toPx()
                val innerWashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 18.dp.toPx()
                    maskFilter = BlurMaskFilter(24.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                }
                onDrawWithContent {
                    drawContent()
                    innerWashPaint.color = animatedGlow.copy(alpha = 0.42f).toArgb()
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawRoundRect(
                            0f, 0f, size.width, size.height,
                            radiusPx, radiusPx,
                            innerWashPaint
                        )
                    }
                }
            }
            .border(GlowTokens.OverlayRimWidth, GlowTokens.OverlayRimColor, shape)
            .padding(contentPadding)
    ) {
        Column(content = content)
    }
}

@Composable
fun GlowFrostedTray(
    modifier: Modifier = Modifier,
    accentColor: Color = GlowTokens.AmbientDefaultAccent,
    cornerRadius: Dp = 26.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .drawWithCache {
                val radiusPx = cornerRadius.toPx()
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = accentColor.copy(alpha = 0.28f).toArgb()
                    maskFilter = BlurMaskFilter(18.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                }
                onDrawBehind {
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawRoundRect(
                            0f, 0f, size.width, size.height,
                            radiusPx, radiusPx,
                            paint
                        )
                    }
                }
            }
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(GlowTokens.TrayTopTint, GlowTokens.TrayBottomTint)
                )
            )
            .border(1.dp, GlowTokens.TrayRimColor, shape)
            .padding(contentPadding)
    ) {
        content()
    }
}

@Composable
fun GlowBottomSheetPanel(
    glowColorProvider: () -> Color,
    modifier: Modifier = Modifier,
    topCornerRadius: Dp = 32.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val sheetShape = RoundedCornerShape(topStart = topCornerRadius, topEnd = topCornerRadius)

    Box(modifier = modifier) {
        GlowBottomSheetBackdrop(
            glowColorProvider = glowColorProvider,
            topCornerRadius = topCornerRadius,
            sheetShape = sheetShape,
            modifier = Modifier.matchParentSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(sheetShape)
                .padding(contentPadding),
            content = content
        )
    }
}

@Composable
private fun GlowBottomSheetBackdrop(
    glowColorProvider: () -> Color,
    topCornerRadius: Dp,
    sheetShape: RoundedCornerShape,
    modifier: Modifier = Modifier
) {
    val animatedGlow by animateColorAsState(
        targetValue = glowColorProvider(),
        animationSpec = tween(GlowTokens.OVERLAY_BORDER_ANIM_MS, easing = FastOutSlowInEasing),
        label = "sheetGlow"
    )

    // Isolated sibling RenderNode for the frosted sheet & glowing top corners so
    // scrolling LazyVerticalGrid inside the foreground Column never re-runs BlurMaskFilter.
    Box(
        modifier = modifier
            .graphicsLayer { clip = false }
            .drawWithCache {
                val rPx = topCornerRadius.toPx().coerceAtMost(size.width / 2f)
                val capHeightPx = 140.dp.toPx().coerceAtMost(size.height)
                // Open top-cap path: left upper edge -> top-left arc -> top edge -> top-right arc -> right upper edge.
                // Covers only the top 140dp instead of the entire screen height (~20x faster BlurMaskFilter).
                val capPath = Path().apply {
                    moveTo(0f, capHeightPx)
                    lineTo(0f, rPx)
                    arcTo(0f, 0f, rPx * 2f, rPx * 2f, 180f, 90f, false)
                    lineTo(size.width - rPx, 0f)
                    arcTo(size.width - rPx * 2f, 0f, size.width, rPx * 2f, 270f, 90f, false)
                    lineTo(size.width, capHeightPx)
                }
                val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = 10.dp.toPx()
                    maskFilter = BlurMaskFilter(30.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                }
                val tightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = 4.dp.toPx()
                    maskFilter = BlurMaskFilter(12.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                }
                onDrawBehind {
                    outerPaint.color = animatedGlow.copy(alpha = 0.62f).toArgb()
                    tightPaint.color = animatedGlow.copy(alpha = 0.92f).toArgb()
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawPath(capPath, outerPaint)
                        canvas.nativeCanvas.drawPath(capPath, tightPaint)
                    }
                }
            }
            .clip(sheetShape)
            // Rich, high-legibility frosted glass base so nothing underneath bleeds through
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF1A2938).copy(alpha = 0.88f),
                        Color(0xFF0E1722).copy(alpha = 0.93f),
                        Color(0xFF080E16).copy(alpha = 0.96f)
                    )
                )
            )
            // Luminous top frosted glass sheen tinted with active glow color
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.14f),
                        animatedGlow.copy(alpha = 0.12f),
                        Color.Transparent
                    )
                )
            )
            .border(1.5.dp, Color.White.copy(alpha = 0.52f), sheetShape)
    )
}
