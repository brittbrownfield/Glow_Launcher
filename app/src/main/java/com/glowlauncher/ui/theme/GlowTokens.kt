package com.glowlauncher.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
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

/** Day / night appearance. Read in composition or draw, so a switch repaints everything. */
object GlowTheme {
    var isDay by mutableStateOf(false)
}

/** True for content drawn on glass (drawer, folders), where labels follow [GlowTokens.Ink]. */
val LocalOnGlass = staticCompositionLocalOf { false }

object GlowTokens {
    const val OVERLAY_BORDER_ANIM_MS: Int = 450
    const val RETURN_FLARE_DURATION_MS: Long = 1_800L

    val OverlayCornerRadius: Dp = 28.dp
    val OverlayInset: Dp = 10.dp
    val PillBorderWidth: Dp = 1.25.dp
    val OverlayRimWidth: Dp = 1.6.dp

    val PillTopTint: Color get() = if (GlowTheme.isDay) Color.White.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.24f)
    val PillBottomTint: Color get() = if (GlowTheme.isDay) Color(0xFFE2E8F0).copy(alpha = 0.55f) else Color(0xFF0C1622).copy(alpha = 0.34f)
    val PillRimColor: Color get() = if (GlowTheme.isDay) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.56f)
    val PillInnerHighlight: Color get() = if (GlowTheme.isDay) Color.White.copy(alpha = 0.95f) else Color.White.copy(alpha = 0.48f)

    // True milky frosted-glass surface for floating All Apps & Settings panels
    val OverlayTopTint: Color get() = if (GlowTheme.isDay) Color(0xFFF8FAFC).copy(alpha = 0.82f) else Color(0xFF1A2A3A).copy(alpha = 0.62f)
    val OverlayMidTint: Color get() = if (GlowTheme.isDay) Color(0xFFF1F5F9).copy(alpha = 0.85f) else Color(0xFF101C28).copy(alpha = 0.68f)
    val OverlayBottomTint: Color get() = if (GlowTheme.isDay) Color(0xFFE2E8F0).copy(alpha = 0.88f) else Color(0xFF081018).copy(alpha = 0.78f)
    val OverlaySheenTop: Color get() = if (GlowTheme.isDay) Color.White.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.16f)
    val OverlayRimColor: Color get() = if (GlowTheme.isDay) Color.White.copy(alpha = 0.95f) else Color.White.copy(alpha = 0.78f)

    val TrayTopTint: Color get() = if (GlowTheme.isDay) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.16f)
    val TrayBottomTint: Color get() = if (GlowTheme.isDay) Color(0xFFE2E8F0).copy(alpha = 0.45f) else Color(0xFF081018).copy(alpha = 0.46f)
    val TrayRimColor: Color get() = if (GlowTheme.isDay) Color.White.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.32f)

    val AmbientDefaultAccent = Color(0xFF38BDF8)

    /** Text and icon color on glass: white at night, deep slate on day glass. */
    val Ink: Color get() = if (GlowTheme.isDay) Color(0xFF0F172A) else Color.White

    /**
     * Pastel accent text (sky, mint, rose…) reads on dark glass but vanishes on day glass:
     * in Day mode keep the hue and darken it.
     */
    fun accentText(c: Color): Color {
        if (!GlowTheme.isDay) return c
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(android.graphics.Color.argb((c.alpha * 255).toInt(), (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()), hsv)
        hsv[1] = hsv[1].coerceAtLeast(0.75f)
        hsv[2] = hsv[2].coerceAtMost(0.52f)
        return Color(android.graphics.Color.HSVToColor((c.alpha * 255).toInt(), hsv))
    }

    /** Text on a solid Ink-colored chip (selected states). */
    val InkInverse: Color get() = if (GlowTheme.isDay) Color.White else Color(0xFF0A121A)

    /** Sheet (drawer, Catch Up, settings) glass. */
    val SheetTop: Color get() = if (GlowTheme.isDay) Color(0xFFF8FAFC).copy(alpha = 0.92f) else Color(0xFF1A2938).copy(alpha = 0.88f)
    val SheetMid: Color get() = if (GlowTheme.isDay) Color(0xFFF1F5F9).copy(alpha = 0.94f) else Color(0xFF0E1722).copy(alpha = 0.93f)
    val SheetBottom: Color get() = if (GlowTheme.isDay) Color(0xFFE2E8F0).copy(alpha = 0.96f) else Color(0xFF080E16).copy(alpha = 0.96f)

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
                    outerBlurRadius = 22.dp,
                    outerSpread = 7.dp,
                    outerAlpha = 0.95f,
                    innerBlurRadius = 8.dp,
                    innerAlpha = 0.95f,
                    rimWidth = 1.6.dp,
                    rimAlpha = 0.90f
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
