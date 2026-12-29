package com.glowlauncher.ui.widgets

import android.appwidget.AppWidgetHostView
import android.os.Bundle
import android.util.SizeF
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.glowlauncher.data.widgets.GlowWidgetHostManager
import com.glowlauncher.model.WidgetSlot

@Composable
fun GlowWidgetCard(
    widget: WidgetSlot,
    hostManager: GlowWidgetHostManager,
    accentColor: Color,
    onResize: (spanX: Int, spanY: Int) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val providerInfo = remember(widget.appWidgetId, widget.providerPackage, widget.providerClass) {
        hostManager.getAppWidgetInfo(widget.appWidgetId)
    }
    val hostView: AppWidgetHostView? = remember(widget.appWidgetId, providerInfo) {
        if (providerInfo != null) {
            hostManager.createOrReuseHostView(context, widget.appWidgetId, providerInfo)
        } else {
            null
        }
    }

    var showEditControls by remember(widget.appWidgetId) { mutableStateOf(false) }
    var measuredWidthDp by remember(widget.appWidgetId) { mutableFloatStateOf(0f) }
    val cardHeight = (widget.spanY.coerceIn(1, 4) * 86).dp
    val cardShape = RoundedCornerShape(24.dp)
    val density = LocalDensity.current

    // Only notify AppWidgetHostView size when measured width or height genuinely changes
    LaunchedEffect(widget.appWidgetId, hostView, measuredWidthDp, cardHeight) {
        if (hostView != null && measuredWidthDp > 0f) {
            runCatching {
                hostView.updateAppWidgetSize(Bundle.EMPTY, listOf(SizeF(measuredWidthDp, cardHeight.value)))
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(cardHeight)
                .clip(cardShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF1A2838).copy(alpha = 0.62f),
                            Color(0xFF0A111B).copy(alpha = 0.72f)
                        )
                    )
                )
                .border(1.dp, accentColor.copy(alpha = 0.42f), cardShape)
                .onSizeChanged { sizePx ->
                    if (sizePx.width > 0) {
                        measuredWidthDp = with(density) { sizePx.width.toDp().value }.coerceAtLeast(160f)
                    }
                }
        ) {
            if (hostView != null) {
                key(widget.appWidgetId) {
                    AndroidView(
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                (hostView.parent as? android.view.ViewGroup)?.removeView(hostView)
                                addView(
                                    hostView,
                                    FrameLayout.LayoutParams(
                                        FrameLayout.LayoutParams.MATCH_PARENT,
                                        FrameLayout.LayoutParams.MATCH_PARENT
                                    )
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Widget unavailable",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Remove",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444).copy(alpha = 0.45f))
                                .clickable(onClick = onRemove)
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Compact subtle edit handle in top-right corner
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.42f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.30f), CircleShape)
                    .clickable { showEditControls = !showEditControls }
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (showEditControls) "Done" else "⋯",
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (showEditControls) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(Color(0xFF0E1724).copy(alpha = 0.88f))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Height (${widget.spanY})",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 11.5.sp
                    )
                    Text(
                        text = "−",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable { onResize(widget.spanX, (widget.spanY - 1).coerceAtLeast(1)) }
                            .padding(horizontal = 10.dp, vertical = 2.dp)
                    )
                    Text(
                        text = "+",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable { onResize(widget.spanX, (widget.spanY + 1).coerceAtMost(4)) }
                            .padding(horizontal = 10.dp, vertical = 2.dp)
                    )
                }

                Text(
                    text = "Remove",
                    color = Color(0xFFFCA5A5),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xFFEF4444).copy(alpha = 0.24f))
                        .clickable(onClick = onRemove)
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
        }
    }
}
