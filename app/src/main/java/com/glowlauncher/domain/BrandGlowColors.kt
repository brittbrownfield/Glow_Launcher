package com.glowlauncher.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object BrandGlowColors {

    const val DEFAULT_GLOW_ARGB: Int = 0xFF3F8BFF.toInt()

    private val curatedPackageColors: Map<String, Int> = mapOf(
        "com.google.android.youtube" to 0xFFFF1F2D.toInt(),
        "com.google.android.gm" to 0xFFEA4335.toInt(),
        "com.netflix.mediaclient" to 0xFFFF1F2D.toInt(),
        "com.hulu.plus" to 0xFF1CE783.toInt(),
        "com.microsoft.teams" to 0xFF818CF8.toInt(),
        "com.spotify.music" to 0xFF1ED760.toInt(),
        "com.disney.disneyplus" to 0xFF3F8BFF.toInt(),
        "com.plexapp.android" to 0xFFE5A00D.toInt(),
        "com.instagram.android" to 0xFFF43F5E.toInt(),
        "com.android.chrome" to 0xFF38BDF8.toInt(),
        "com.google.android.apps.messaging" to 0xFF3B82F6.toInt(),
        "com.android.mms" to 0xFF3B82F6.toInt(),
        "com.google.android.dialer" to 0xFF60A5FA.toInt(), // Pixel Phone icon is blue now
        "com.android.dialer" to 0xFF60A5FA.toInt(),
        "com.microsoft.office.outlook" to 0xFF0078D4.toInt(),
        "com.google.android.apps.youtube.music" to 0xFFFF1F2D.toInt(),
        "com.facebook.katana" to 0xFF1877F2.toInt(),
        "com.microsoft.xboxone.smartglass" to 0xFF107C10.toInt(),
        "com.amazon.mShop.android.shopping" to 0xFFFF9900.toInt(),
        "com.ringapp" to 0xFF1C96E8.toInt()
    )

    fun selectGlowColor(
        packageName: String,
        candidateColors: List<Int>,
        fallbackArgb: Int = DEFAULT_GLOW_ARGB
    ): Int {
        curatedPackageColors[packageName]?.let { return it }

        return firstUsable(candidateColors) ?: fallbackArgb
    }

    /** The first color lively enough to glow, or null for a gray or one-tone picture. */
    fun firstUsable(candidateColors: List<Int>): Int? =
        candidateColors.firstOrNull(::isUsableGlowColor)?.let { (0xFF shl 24) or (it and 0x00FFFFFF) }

    internal fun isUsableGlowColor(argb: Int): Boolean {
        val alpha = (argb ushr 24) and 0xFF
        if (alpha < 128) return false

        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val maxChannel = max(r, max(g, b))
        val minChannel = min(r, min(g, b))
        val delta = maxChannel - minChannel
        val lightness = (maxChannel + minChannel) / 2f

        val saturation = if (delta == 0f) {
            0f
        } else {
            delta / (1f - abs(2f * lightness - 1f))
        }

        return saturation >= 0.25f && lightness in 0.16f..0.84f
    }
}
