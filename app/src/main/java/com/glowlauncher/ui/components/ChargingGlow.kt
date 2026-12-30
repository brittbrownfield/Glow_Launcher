package com.glowlauncher.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.RectF
import android.os.BatteryManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

data class BatteryState(
    val charging: Boolean = false,
    val level: Float = 0f,
    /** When Android expects the battery to be full (epoch ms), if it has an estimate. */
    val fullAtMs: Long? = null
)

/** Live battery level and charging state from the sticky ACTION_BATTERY_CHANGED broadcast. */
@Composable
fun rememberBatteryState(): State<BatteryState> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(BatteryState()) }
    DisposableEffect(context) {
        fun read(intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            val charging = plugged != 0 &&
                (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
            val remaining = if (charging) runCatching {
                context.getSystemService(BatteryManager::class.java)?.computeChargeTimeRemaining() ?: -1L
            }.getOrDefault(-1L) else -1L
            state.value = BatteryState(
                charging,
                if (level >= 0) level / scale.toFloat() else 0f,
                if (remaining > 0) System.currentTimeMillis() + remaining else null
            )
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) = read(intent)
        }
        val sticky = runCatching {
            ContextCompat.registerReceiver(
                context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }.getOrNull()
        read(sticky)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return state
}

fun chargeColor(level: Float): Color = when {
    level < 0.2f -> Color(0xFFF97316)
    level < 0.8f -> Color(0xFF22C55E)
    else -> Color(0xFF2DD4BF)
}

/**
 * While charging: a breathing glow around the dock, a fill line along its top edge that grows
 * from the middle with the battery level, and a bright flash when the cable goes in.
 * All animation is read in the draw phase, so nothing recomposes per frame.
 */
@Composable
fun Modifier.chargingGlow(battery: BatteryState, enabled: Boolean, cornerRadius: Dp): Modifier {
    val active = enabled && battery.charging
    val appear by animateFloatAsState(if (active) 1f else 0f, tween(600), label = "chargeAppear")
    val level by animateFloatAsState(battery.level, tween(900), label = "chargeLevel")
    val breath: State<Float>? = if (active) {
        rememberInfiniteTransition(label = "chargeBreath").animateFloat(
            0f, 1f,
            infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "b"
        )
    } else null
    val flash = remember { Animatable(0f) }
    LaunchedEffect(active) {
        if (active) {
            flash.snapTo(1f)
            flash.animateTo(0f, tween(1500, easing = FastOutSlowInEasing))
        }
    }
    val color = chargeColor(battery.level)
    val glowPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE } }
    val linePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND } }
    val lineGlowPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND } }

    return this.drawWithContent {
        if (appear <= 0.01f) {
            drawContent()
            return@drawWithContent
        }
        val b = breath?.value ?: 0f
        val f = flash.value
        val r = cornerRadius.toPx()
        val blur = (14.dp.toPx() + f * 18.dp.toPx()).coerceAtLeast(1f)
        glowPaint.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
        glowPaint.strokeWidth = 6.dp.toPx() + f * 8.dp.toPx()
        glowPaint.color = color.copy(alpha = (appear * (0.22f + 0.48f * b + 0.4f * f)).coerceIn(0f, 1f)).toArgb()

        val inset = 1.dp.toPx()
        val w = size.width
        val half = ((w - 2 * r) * level.coerceIn(0f, 1f)) / 2f
        val cx = w / 2f
        linePaint.strokeWidth = 2.5.dp.toPx()
        linePaint.color = color.copy(alpha = appear * 0.95f).toArgb()
        lineGlowPaint.strokeWidth = 7.dp.toPx()
        lineGlowPaint.maskFilter = BlurMaskFilter(6.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
        lineGlowPaint.color = color.copy(alpha = appear * (0.35f + 0.65f * b)).toArgb()

        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRoundRect(RectF(inset, inset, w - inset, size.height - inset), r, r, glowPaint)
        }
        // Glow sits behind the dock; the fill line sits on top of its glass.
        drawContent()
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            if (half > 1f) {
                nc.drawLine(cx - half, inset, cx + half, inset, lineGlowPaint)
                nc.drawLine(cx - half, inset, cx + half, inset, linePaint)
            }
        }
    }
}
