package com.glowlauncher.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glowlauncher.model.HaloIntensity

data class HaloSpec(
    val outerBlurRadius: Dp,
    val outerSpread: Dp,
    val outerAlpha: Float,
    val innerBlurRadius: Dp,
    val innerAlpha: Float,
    val rimWidth: Dp = 0.dp,
    val rimAlpha: Float = 0f
)

object GlowTokens {
    const val OVERLAY_BORDER_ANIM_MS: Int = 450
    const val RETURN_FLARE_DURATION_MS: Long = 1_800L

    val OverlayCornerRadius: Dp = 28.dp
    val OverlayInset: Dp = 10.dp
    val PillBorderWidth: Dp = 1.25.dp
    val OverlayRimWidth: Dp = 1.6.dp

    val PillTopTint = Color.White.copy(alpha = 0.24f)
    val PillBottomTint = Color(0xFF0C1622).copy(alpha = 0.34f)
    val PillRimColor = Color.White.copy(alpha = 0.56f)
    val PillInnerHighlight = Color.White.copy(alpha = 0.48f)

    // True milky frosted-glass surface for floating All Apps & Settings panels
    val OverlayTopTint = Color(0xFF1A2A3A).copy(alpha = 0.62f)
    val OverlayMidTint = Color(0xFF101C28).copy(alpha = 0.68f)
    val OverlayBottomTint = Color(0xFF081018).copy(alpha = 0.78f)
    val OverlaySheenTop = Color.White.copy(alpha = 0.16f)
    val OverlayRimColor = Color.White.copy(alpha = 0.78f)

    val TrayTopTint = Color.White.copy(alpha = 0.16f)
    val TrayBottomTint = Color(0xFF081018).copy(alpha = 0.46f)
    val TrayRimColor = Color.White.copy(alpha = 0.32f)

    val AmbientDefaultAccent = Color(0xFF38BDF8)

    fun haloSpec(
        intensity: HaloIntensity,
        hasUnreadBoost: Boolean,
        isFlaring: Boolean
    ): HaloSpec {
        if (isFlaring) {
            return HaloSpec(
                outerBlurRadius = 26.dp,
                outerSpread = 8.dp,
                outerAlpha = 0.92f,
                innerBlurRadius = 10.dp,
                innerAlpha = 0.95f,
                rimWidth = 1.8.dp,
                rimAlpha = 0.95f
            )
        }
        return when (intensity) {
            HaloIntensity.SUBTLE -> if (hasUnreadBoost) {
                HaloSpec(
                    outerBlurRadius = 18.dp,
                    outerSpread = 5.dp,
                    outerAlpha = 0.78f,
                    innerBlurRadius = 7.dp,
                    innerAlpha = 0.85f,
                    rimWidth = 1.25.dp,
                    rimAlpha = 0.70f
                )
            } else {
                HaloSpec(
                    outerBlurRadius = 12.dp,
                    outerSpread = 3.dp,
                    outerAlpha = 0.52f,
                    innerBlurRadius = 5.dp,
                    innerAlpha = 0.62f
                )
            }

            HaloIntensity.MEDIUM -> if (hasUnreadBoost) {
                HaloSpec(
                    outerBlurRadius = 22.dp,
                    outerSpread = 7.dp,
                    outerAlpha = 0.90f,
                    innerBlurRadius = 9.dp,
                    innerAlpha = 0.92f,
                    rimWidth = 1.5.dp,
                    rimAlpha = 0.85f
                )
            } else {
                HaloSpec(
                    outerBlurRadius = 17.dp,
                    outerSpread = 5.dp,
                    outerAlpha = 0.72f,
                    innerBlurRadius = 7.dp,
                    innerAlpha = 0.80f
                )
            }

            HaloIntensity.VIVID -> if (hasUnreadBoost) {
                HaloSpec(
                    outerBlurRadius = 28.dp,
                    outerSpread = 9.dp,
                    outerAlpha = 0.98f,
                    innerBlurRadius = 11.dp,
                    innerAlpha = 1.0f,
                    rimWidth = 1.8.dp,
                    rimAlpha = 0.95f
                )
            } else {
                HaloSpec(
                    outerBlurRadius = 22.dp,
                    outerSpread = 7.dp,
                    outerAlpha = 0.88f,
                    innerBlurRadius = 9.dp,
                    innerAlpha = 0.92f,
                    rimWidth = 1.1.dp,
                    rimAlpha = 0.50f
                )
            }
        }
    }
}
