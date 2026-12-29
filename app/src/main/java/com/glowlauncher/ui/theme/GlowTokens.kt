package com.glowlauncher.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glowlauncher.model.HaloIntensity

data class HaloSpec(
    val blurRadius: Dp,
    val alpha: Float,
    val rimWidth: Dp = 0.dp,
    val rimAlpha: Float = 0f
)

object GlowTokens {
    const val OVERLAY_BORDER_ANIM_MS: Int = 450
    const val RETURN_FLARE_DURATION_MS: Long = 1_800L

    val OverlayCornerRadius: Dp = 26.dp
    val OverlayInset: Dp = 12.dp
    val PillBorderWidth: Dp = 1.25.dp
    val OverlayRimWidth: Dp = 1.5.dp

    val PillTopTint = Color.White.copy(alpha = 0.21f)
    val PillBottomTint = Color.White.copy(alpha = 0.08f)
    val PillRimColor = Color.White.copy(alpha = 0.52f)
    val PillInnerHighlight = Color.White.copy(alpha = 0.45f)

    val OverlayTopTint = Color.White.copy(alpha = 0.14f)
    val OverlayBottomTint = Color(0xFF0A121A).copy(alpha = 0.52f)
    val OverlayRimColor = Color.White.copy(alpha = 0.74f)

    val TrayTopTint = Color.White.copy(alpha = 0.12f)
    val TrayBottomTint = Color(0xFF080E14).copy(alpha = 0.40f)
    val TrayRimColor = Color.White.copy(alpha = 0.28f)

    val SubCardFill = Color.White.copy(alpha = 0.11f)
    val SubCardBorder = Color.White.copy(alpha = 0.22f)

    val AmbientDefaultAccent = Color(0xFF38BDF8)

    fun haloSpec(
        intensity: HaloIntensity,
        hasUnreadBoost: Boolean,
        isFlaring: Boolean
    ): HaloSpec {
        if (isFlaring) {
            return HaloSpec(
                blurRadius = 24.dp,
                alpha = 0.90f,
                rimWidth = 1.5.dp,
                rimAlpha = 0.92f
            )
        }
        return when (intensity) {
            HaloIntensity.SUBTLE -> if (hasUnreadBoost) {
                HaloSpec(blurRadius = 14.dp, alpha = 0.72f, rimWidth = 1.25.dp, rimAlpha = 0.65f)
            } else {
                HaloSpec(blurRadius = 7.dp, alpha = 0.36f)
            }

            HaloIntensity.MEDIUM -> if (hasUnreadBoost) {
                HaloSpec(blurRadius = 18.dp, alpha = 0.86f, rimWidth = 1.4.dp, rimAlpha = 0.80f)
            } else {
                HaloSpec(blurRadius = 12.dp, alpha = 0.56f)
            }

            HaloIntensity.VIVID -> if (hasUnreadBoost) {
                HaloSpec(blurRadius = 22.dp, alpha = 0.95f, rimWidth = 1.5.dp, rimAlpha = 0.92f)
            } else {
                HaloSpec(blurRadius = 16.dp, alpha = 0.76f)
            }
        }
    }
}
