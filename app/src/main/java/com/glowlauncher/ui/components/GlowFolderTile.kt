package com.glowlauncher.ui.components

import androidx.compose.foundation.layout.fillMaxSize
import com.glowlauncher.ui.theme.GlowTokens
import com.glowlauncher.ui.theme.LocalOnGlass
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.model.AppFolder
import com.glowlauncher.model.HaloIntensity

@Composable
fun GlowFolderTile(
    folder: AppFolder,
    iconBitmaps: List<ImageBitmap?>,
    glowColor: Color,
    intensity: HaloIntensity,
    totalUnreadCount: Int,
    unreadBoostEnabled: Boolean,
    modifier: Modifier = Modifier,
    iconSize: Dp = 56.dp
) {
    val haloAlpha = when (intensity) {
        HaloIntensity.SUBTLE -> 0.42f
        HaloIntensity.MEDIUM -> 0.62f
        HaloIntensity.VIVID -> 0.84f
    }
    val cornerFraction = folderCornerFraction(folder.shape)
    val folderShape = RoundedCornerShape(percent = (cornerFraction * 100).toInt())
    // App icon images carry a little transparent margin and sit slightly high, so the folder
    // is drawn ~5% smaller and 2dp up to line up with the icons beside it.
    val inset = iconSize * 0.025f

    Column(
        modifier = modifier.padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(iconSize)
                .offset(y = (-2).dp)
                .padding(inset)
                .drawWithCache {
                    // Same blurred halo as app icons, shaped like the folder (a plain gradient
                    // was hidden under the folder's own glass).
                    val outerPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        maskFilter = android.graphics.BlurMaskFilter(14.dp.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
                        color = glowColor.copy(alpha = haloAlpha).toArgb()
                    }
                    val rimPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        style = android.graphics.Paint.Style.STROKE
                        strokeWidth = 3.dp.toPx()
                        maskFilter = android.graphics.BlurMaskFilter(4.dp.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
                        color = glowColor.copy(alpha = (haloAlpha + 0.2f).coerceAtMost(1f)).toArgb()
                    }
                    val spread = 4.dp.toPx()
                    val corner = size.minDimension * cornerFraction
                    onDrawBehind {
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawRoundRect(-spread, -spread, size.width + spread, size.height + spread, corner + spread, corner + spread, outerPaint)
                            canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, corner, corner, rimPaint)
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(folderShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF1F3042).copy(alpha = 0.72f),
                                Color(0xFF0C1420).copy(alpha = 0.82f)
                            )
                        )
                    )
                    .border(1.25.dp, Color.White.copy(alpha = 0.48f), folderShape)
                    .padding(5.dp),
                contentAlignment = Alignment.Center
            ) {
                val preview = iconBitmaps.take(4)
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    for (r in 0..1) {
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            for (c in 0..1) {
                                val idx = r * 2 + c
                                val bmp = preview.getOrNull(idx)
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (idx < folder.appKeys.size) {
                                                    glowColor.copy(alpha = 0.45f)
                                                } else {
                                                    Color.White.copy(alpha = 0.08f)
                                                }
                                            )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (totalUnreadCount > 0 && unreadBoostEnabled) {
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
                        text = if (totalUnreadCount > 99) "99+" else totalUnreadCount.toString(),
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        Text(
            text = folder.name,
            color = (if (LocalOnGlass.current) GlowTokens.Ink else Color.White).copy(alpha = 0.94f),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = TextStyle(
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.88f),
                    offset = Offset(0f, 1.5f),
                    blurRadius = 6f
                )
            )
        )
    }
}

/** Corner radius as a fraction of the folder's size, per shape. */
fun folderCornerFraction(shape: String): Float = when (shape) {
    "circle" -> 0.5f
    "squircle" -> 0.40f
    "square" -> 0.16f
    else -> 0.32f
}
