package com.glowlauncher.ui.components

import com.glowlauncher.ui.theme.GlowTheme
import com.glowlauncher.ui.theme.LocalOnGlass
import androidx.compose.runtime.State
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.FastOutSlowInEasing
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.HaloIntensity
import com.glowlauncher.ui.theme.GlowTokens

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlowAppTile(
    app: AppEntry,
    iconBitmap: ImageBitmap?,
    glowColor: Color,
    intensity: HaloIntensity,
    unreadCount: Int,
    unreadBoostEnabled: Boolean,
    isFlaring: Boolean,
    showLabel: Boolean,
    showPinDot: Boolean,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    iconSize: Dp = 56.dp,
    dimmed: Boolean = false,
    enableIdleHalo: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val effectiveFlare = isFlaring || isPressed
    val hasUnreadBoost = unreadBoostEnabled && unreadCount > 0
    val shouldDrawHalo = enableIdleHalo || effectiveFlare || hasUnreadBoost

    val halo = GlowTokens.haloSpec(
        intensity = intensity,
        hasUnreadBoost = hasUnreadBoost,
        isFlaring = effectiveFlare
    )

    val scale by animateFloatAsState(
        targetValue = if (effectiveFlare) 1.09f else 1f,
        animationSpec = tween(durationMillis = 160),
        label = "tileScale"
    )
    val outerAlpha by animateFloatAsState(
        targetValue = when {
            !shouldDrawHalo -> 0f
            dimmed -> halo.outerAlpha * 0.25f
            else -> halo.outerAlpha
        },
        animationSpec = tween(durationMillis = 200),
        label = "outerAlpha"
    )
    val innerAlpha by animateFloatAsState(
        targetValue = when {
            !shouldDrawHalo -> 0f
            dimmed -> halo.innerAlpha * 0.25f
            else -> halo.innerAlpha
        },
        animationSpec = tween(durationMillis = 200),
        label = "innerAlpha"
    )

    // Unread apps breathe: the halo swells and brightens on a slow loop.
    // Kept as a State and read only while drawing, so it repaints without recomposing.
    val breathState: State<Float>? = if (hasUnreadBoost && !dimmed) {
        rememberInfiniteTransition(label = "unreadBreath").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "breath"
        )
    } else {
        null
    }

    val iconShape = CircleShape

    val clickModifier = if (onClick != null || onLongClick != null) {
        modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = { onClick?.invoke() },
            onLongClick = { onLongClick?.invoke() }
        )
    } else {
        modifier
    }

    Column(
        modifier = clickModifier.padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(iconSize)
                .scale(scale)
                .then(
                    if (shouldDrawHalo) {
                        Modifier.drawWithCache {
                            val outerBlurPx = halo.outerBlurRadius.toPx().coerceAtLeast(1f)
                            val innerBlurPx = halo.innerBlurRadius.toPx().coerceAtLeast(1f)
                            val spreadPx = halo.outerSpread.toPx()

                            val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                maskFilter = BlurMaskFilter(outerBlurPx, BlurMaskFilter.Blur.NORMAL)
                            }
                            val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                style = Paint.Style.STROKE
                                strokeWidth = 3.5.dp.toPx()
                                maskFilter = BlurMaskFilter(innerBlurPx, BlurMaskFilter.Blur.NORMAL)
                            }

                            onDrawBehind {
                                if (outerAlpha > 0.01f || innerAlpha > 0.01f) {
                                    val cx = size.width / 2f
                                    val cy = size.height / 2f
                                    val baseRadius = size.minDimension / 2f

                                    val breath = breathState?.value
                                    val outerA = if (breath != null) (outerAlpha * (0.55f + 0.45f * breath)).coerceIn(0f, 1f) else outerAlpha
                                    val swellPx = if (breath != null) breath * 5.dp.toPx() else 0f
                                    outerPaint.color = glowColor.copy(alpha = outerA).toArgb()
                                    innerPaint.color = glowColor.copy(alpha = innerAlpha).toArgb()

                                    drawIntoCanvas { canvas ->
                                        canvas.nativeCanvas.drawCircle(cx, cy, baseRadius + spreadPx + swellPx, outerPaint)
                                        canvas.nativeCanvas.drawCircle(cx, cy, baseRadius + 1.5f, innerPaint)
                                    }
                                }
                            }
                        }
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(iconSize)
                    .then(
                        if (halo.rimWidth > 0.dp && shouldDrawHalo) {
                            Modifier.border(
                                width = halo.rimWidth,
                                color = Color.White.copy(alpha = halo.rimAlpha),
                                shape = iconShape
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clip(iconShape),
                contentAlignment = Alignment.Center
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = app.label,
                        contentScale = ContentScale.Crop,
                        alpha = if (dimmed) 0.4f else 1f,
                        modifier = Modifier.size(iconSize)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(iconSize)
                            .background(glowColor.copy(alpha = 0.65f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = app.label.take(1).uppercase(),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        )
                    }
                }
            }

            if (unreadCount > 0 && unreadBoostEnabled) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-3).dp)
                        .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                        .clip(CircleShape)
                        .background(glowColor)
                        .border(1.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        if (showLabel) {
            Text(
                text = app.label,
                color = (if (LocalOnGlass.current) GlowTokens.Ink else Color.White).copy(alpha = if (dimmed) 0.42f else 0.94f),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = if (LocalOnGlass.current && GlowTheme.isDay) 0f else 0.88f),
                        offset = Offset(0f, 1.5f),
                        blurRadius = 6f
                    )
                )
            )
        }
    }
}

/**
 * Lightweight 120Hz app tile for the scrolling All Apps grid:
 * - Standard non-anchor tiles run ZERO animation coroutines and ZERO BlurMaskFilters.
 * - Recently Used tiles (ambientHalo = true) render a soft GPU-native radialGradient halo.
 * - First-of-letter anchor tiles (activeAnchorProvider != null — only 2–3 visible on screen)
 *   smoothly flare with a vibrant OLED radial halo + glowing rim + gentle scale pop when their
 *   alphabet section becomes active during scroll or A–Z scrubbing.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DrawerAppTile(
    app: AppEntry,
    iconBitmap: ImageBitmap?,
    glowColor: Color,
    unreadCount: Int,
    unreadBoostEnabled: Boolean,
    showPinDot: Boolean,
    isHighlighted: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 54.dp,
    labelFontSize: TextUnit = 11.5.sp,
    ambientHalo: Boolean = false,
    activeAnchorProvider: (() -> Boolean)? = null
) {
    val labelText = app.label

    // Only the ~2-3 visible first-of-letter anchor tiles read activeAnchorProvider & animate.
    val flareStrength: Float = if (activeAnchorProvider != null) {
        val isActiveAnchor = activeAnchorProvider()
        val animated by animateFloatAsState(
            targetValue = if (isActiveAnchor || isHighlighted) 1f else 0f,
            animationSpec = tween(durationMillis = 180),
            label = "anchorGlow"
        )
        animated
    } else if (isHighlighted) {
        1f
    } else {
        0f
    }

    val drawGlow = ambientHalo || flareStrength > 0.01f

    Column(
        modifier = modifier
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(iconSize)
                .then(
                    if (flareStrength > 0.01f) {
                        Modifier.graphicsLayer {
                            val s = 1f + 0.07f * flareStrength
                            scaleX = s
                            scaleY = s
                        }
                    } else {
                        Modifier
                    }
                )
                .then(
                    if (drawGlow) {
                        Modifier.drawBehind {
                            val baseRadius = size.minDimension / 2f
                            if (flareStrength > 0.01f) {
                                val haloRadius = baseRadius * (1.42f + 0.24f * flareStrength)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        0.0f to glowColor.copy(alpha = 0.85f * flareStrength),
                                        0.56f to glowColor.copy(alpha = 0.72f * flareStrength),
                                        0.78f to glowColor.copy(alpha = 0.34f * flareStrength),
                                        1.0f to Color.Transparent,
                                        center = center,
                                        radius = haloRadius
                                    ),
                                    radius = haloRadius,
                                    center = center
                                )
                            } else if (ambientHalo) {
                                val haloRadius = baseRadius * 1.44f
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        0.0f to glowColor.copy(alpha = 0.44f),
                                        0.58f to glowColor.copy(alpha = 0.34f),
                                        0.80f to glowColor.copy(alpha = 0.14f),
                                        1.0f to Color.Transparent,
                                        center = center,
                                        radius = haloRadius
                                    ),
                                    radius = haloRadius,
                                    center = center
                                )
                            }
                        }
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(iconSize)
                    .then(
                        if (flareStrength > 0.05f) {
                            Modifier.border(
                                width = 2.dp,
                                color = glowColor.copy(alpha = 0.95f * flareStrength),
                                shape = CircleShape
                            )
                        } else if (ambientHalo) {
                            Modifier.border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.28f),
                                shape = CircleShape
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clip(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = app.label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(iconSize)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(iconSize)
                            .background(glowColor.copy(alpha = 0.65f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = app.label.take(1).uppercase(),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        )
                    }
                }
            }

            if (unreadCount > 0 && unreadBoostEnabled) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-3).dp)
                        .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                        .clip(CircleShape)
                        .background(glowColor)
                        .border(1.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        Text(
            text = labelText,
            color = (if (LocalOnGlass.current) GlowTokens.Ink else Color.White).copy(alpha = if (flareStrength > 0.35f) 1f else 0.94f),
            fontSize = labelFontSize,
            fontWeight = if (flareStrength > 0.35f || ambientHalo) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )

        // "Already on your home screen": a small glowing dot under the name (space kept for all
        // tiles so rows stay aligned).
        Box(
            modifier = Modifier
                .padding(top = 3.dp)
                .size(5.dp)
                .then(
                    if (showPinDot) {
                        Modifier
                            .clip(CircleShape)
                            .background(glowColor)
                            .border(0.5.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                    } else {
                        Modifier
                    }
                )
        )
    }
}

