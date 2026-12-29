package com.glowlauncher.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.drawable.Drawable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.HaloIntensity
import com.glowlauncher.ui.theme.GlowTokens

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlowAppTile(
    app: AppEntry,
    iconDrawable: Drawable?,
    glowColor: Color,
    intensity: HaloIntensity,
    unreadCount: Int,
    unreadBoostEnabled: Boolean,
    isFlaring: Boolean,
    showLabel: Boolean,
    showPinDot: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 54.dp,
    dimmed: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val effectiveFlare = isFlaring || isPressed
    val hasUnreadBoost = unreadBoostEnabled && unreadCount > 0
    val halo = GlowTokens.haloSpec(
        intensity = intensity,
        hasUnreadBoost = hasUnreadBoost,
        isFlaring = effectiveFlare
    )

    val scale by animateFloatAsState(
        targetValue = if (effectiveFlare) 1.09f else 1f,
        animationSpec = tween(durationMillis = 180),
        label = "tileScale"
    )
    val haloAlpha by animateFloatAsState(
        targetValue = if (dimmed) halo.alpha * 0.35f else halo.alpha,
        animationSpec = tween(durationMillis = 260),
        label = "haloAlpha"
    )

    val iconBitmap: ImageBitmap? = remember(app.key, app.versionCode, iconDrawable) {
        iconDrawable?.let { drawable ->
            runCatching { drawable.toBitmap(width = 144, height = 144).asImageBitmap() }.getOrNull()
        }
    }

    val iconShape = RoundedCornerShape(16.dp)

    Column(
        modifier = modifier
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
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
                .scale(scale)
                .drawBehind {
                    val blurPx = halo.blurRadius.toPx().coerceAtLeast(1f)
                    val cornerPx = 16.dp.toPx()
                    drawIntoCanvas { canvas ->
                        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = glowColor.copy(alpha = haloAlpha).toArgb()
                            maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
                        }
                        canvas.nativeCanvas.drawRoundRect(
                            2f, 2f, size.width - 2f, size.height - 2f,
                            cornerPx, cornerPx,
                            glowPaint
                        )
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(iconSize)
                    .then(
                        if (halo.rimWidth > 0.dp) {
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
                        .offset(x = 4.dp, y = (-4).dp)
                        .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                        .drawBehind {
                            drawIntoCanvas { canvas ->
                                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                    color = glowColor.copy(alpha = 0.85f).toArgb()
                                    maskFilter = BlurMaskFilter(8.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                                }
                                canvas.nativeCanvas.drawCircle(
                                    size.width / 2f,
                                    size.height / 2f,
                                    size.minDimension / 2f,
                                    paint
                                )
                            }
                        }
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
                text = if (showPinDot) "• ${app.label}" else app.label,
                color = Color.White.copy(alpha = if (dimmed) 0.42f else 0.92f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.85f),
                        offset = Offset(0f, 1.5f),
                        blurRadius = 6f
                    )
                )
            )
        }
    }
}
