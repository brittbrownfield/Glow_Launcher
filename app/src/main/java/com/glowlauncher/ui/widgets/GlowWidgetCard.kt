package com.glowlauncher.ui.widgets

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.BoxScope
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
    editMode: Boolean = false,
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

    val showEditControls = editMode
    var measuredWidthDp by remember(widget.appWidgetId) { mutableFloatStateOf(0f) }
    val cardHeight = (widget.spanY.coerceIn(1, 4) * 86).dp
    val cardShape = RoundedCornerShape(24.dp)
    val density = LocalDensity.current

    // Only notify AppWidgetHostView size when measured width or height genuinely changes
    LaunchedEffect(widget.appWidgetId, hostView, measuredWidthDp, cardHeight) {
        if (hostView != null && measuredWidthDp > 0f) {
            runCatching {
                val size = SizeF(measuredWidthDp, cardHeight.value)
                hostView.updateAppWidgetSize(Bundle.EMPTY, listOf(size))
                hostManager.rememberSize(widget.appWidgetId, size)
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
                .border(
                    width = if (editMode) 1.5.dp else 0.dp,
                    color = accentColor.copy(alpha = if (editMode) 0.75f else 0f),
                    shape = cardShape
                )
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
                                // No extra inset: the widget draws its own rounded surface edge to edge.
                                hostView.setPadding(0, 0, 0, 0)
                                addView(
                                    hostView,
                                    FrameLayout.LayoutParams(
                                        FrameLayout.LayoutParams.MATCH_PARENT,
                                        FrameLayout.LayoutParams.MATCH_PARENT
                                    )
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = 0.08f))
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

            if (showEditControls) {
                CardEditOverlay(
                    sizeLabel = "${widget.spanY}",
                    canShrink = widget.spanY > 1,
                    canGrow = widget.spanY < 4,
                    onShrink = { onResize(widget.spanX, widget.spanY - 1) },
                    onGrow = { onResize(widget.spanX, widget.spanY + 1) },
                    onRemove = onRemove
                )
            }
        }

    }
}

/**
 * Edit controls that sit on top of a card instead of under it: a ✕ in the corner and a small
 * − size + pill along the bottom edge. Nothing is added below the card, so the page layout
 * doesn't shift into the app grid.
 */
@Composable
fun BoxScope.CardEditOverlay(
    sizeLabel: String,
    canShrink: Boolean,
    canGrow: Boolean,
    onShrink: () -> Unit,
    onGrow: () -> Unit,
    onRemove: () -> Unit
) {
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(8.dp)
            .size(30.dp)
            .clip(CircleShape)
            .background(Color(0xFF0B1220).copy(alpha = 0.82f))
            .border(1.dp, Color(0xFFFCA5A5).copy(alpha = 0.6f), CircleShape)
            .clickable(onClick = onRemove),
        contentAlignment = Alignment.Center
    ) {
        Text("✕", color = Color(0xFFFCA5A5), fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
    Row(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 8.dp)
            .clip(CircleShape)
            .background(Color(0xFF0B1220).copy(alpha = 0.82f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            .padding(horizontal = 4.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        EditStep("−", canShrink, onShrink)
        Text(sizeLabel, color = Color.White.copy(alpha = 0.8f), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 6.dp))
        EditStep("+", canGrow, onGrow)
    }
}

@Composable
private fun EditStep(glyph: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (enabled) 0.16f else 0.05f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(glyph, color = Color.White.copy(alpha = if (enabled) 1f else 0.35f), fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}
