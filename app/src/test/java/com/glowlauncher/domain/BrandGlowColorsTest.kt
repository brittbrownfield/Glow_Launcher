package com.glowlauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class BrandGlowColorsTest {

    @Test
    fun curatedOverrideWinsOverPaletteSwatches() {
        assertEquals(
            0xFFFF1F2D.toInt(),
            BrandGlowColors.selectGlowColor("com.google.android.youtube", listOf(0xFFFFFFFF.toInt()))
        )
        assertEquals(0xFFEA4335.toInt(), BrandGlowColors.selectGlowColor("com.google.android.gm", emptyList()))
        assertEquals(0xFFFF1F2D.toInt(), BrandGlowColors.selectGlowColor("com.netflix.mediaclient", emptyList()))
        assertEquals(0xFF1CE783.toInt(), BrandGlowColors.selectGlowColor("com.hulu.plus", emptyList()))
        assertEquals(0xFF818CF8.toInt(), BrandGlowColors.selectGlowColor("com.microsoft.teams", emptyList()))
        assertEquals(0xFF1ED760.toInt(), BrandGlowColors.selectGlowColor("com.spotify.music", emptyList()))
        assertEquals(0xFF3F8BFF.toInt(), BrandGlowColors.selectGlowColor("com.disney.disneyplus", emptyList()))
        assertEquals(0xFFE5A00D.toInt(), BrandGlowColors.selectGlowColor("com.plexapp.android", emptyList()))
        assertEquals(0xFFF43F5E.toInt(), BrandGlowColors.selectGlowColor("com.instagram.android", emptyList()))
        assertEquals(0xFF38BDF8.toInt(), BrandGlowColors.selectGlowColor("com.android.chrome", emptyList()))
        assertEquals(0xFF3B82F6.toInt(), BrandGlowColors.selectGlowColor("com.google.android.apps.messaging", emptyList()))
        assertEquals(0xFF60A5FA.toInt(), BrandGlowColors.selectGlowColor("com.google.android.dialer", emptyList()))
    }

    @Test
    fun rejectsNearWhiteNearBlackAndGraySwatches() {
        val white = 0xFFFAFAFA.toInt()
        val black = 0xFF0A0A0A.toInt()
        val gray = 0xFF808080.toInt()
        val teal = 0xFF14B8A6.toInt()
        assertEquals(
            teal,
            BrandGlowColors.selectGlowColor("com.example.custom", listOf(white, black, gray, teal))
        )
        assertEquals(
            BrandGlowColors.DEFAULT_GLOW_ARGB,
            BrandGlowColors.selectGlowColor("com.example.mono", listOf(white, black, gray))
        )
    }

    @Test
    fun emptySwatchesFallsBackToDefaultGlow() {
        assertEquals(
            BrandGlowColors.DEFAULT_GLOW_ARGB,
            BrandGlowColors.selectGlowColor("com.example.unknown", emptyList())
        )
    }
}
