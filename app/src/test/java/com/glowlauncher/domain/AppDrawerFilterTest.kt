package com.glowlauncher.domain

import com.glowlauncher.model.AppEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class AppDrawerFilterTest {

    private val apps = listOf(
        AppEntry("com.spotify.music", "Main", "Spotify"),
        AppEntry("com.hulu.plus", "Main", "Hulu"),
        AppEntry("com.example.one", "Main", "1Password"),
        AppEntry("com.android.chrome", "Main", "Chrome")
    )

    @Test
    fun trimsWhitespaceCaseFoldsAndSortsAlphabetically() {
        val filtered = AppDrawerFilter.filterAlphabetical(apps, "  SpO ")
        assertEquals(listOf("Spotify"), filtered.map { it.label })

        val allSorted = AppDrawerFilter.filterAlphabetical(apps, "   ")
        assertEquals(listOf("1Password", "Chrome", "Hulu", "Spotify"), allSorted.map { it.label })
    }

    @Test
    fun extractsSortedIndexLettersWithHashForDigits() {
        val letters = AppDrawerFilter.extractIndexLetters(apps)
        assertEquals(listOf('#', 'C', 'H', 'S'), letters)
    }

    @Test
    fun resolvesBorderColorSafelyForSearchMatchesZeroMatchesAndFallbacks() {
        val colors = mapOf(
            "com.spotify.music/Main" to 0xFF1ED760.toInt(),
            "com.hulu.plus/Main" to 0xFF1CE783.toInt()
        )
        val lookup: (String) -> Int = { colors[it] ?: BrandGlowColors.DEFAULT_GLOW_ARGB }

        // Top search match wins over focused app
        val searchMatches = AppDrawerFilter.filterAlphabetical(apps, "spo")
        assertEquals(
            0xFF1ED760.toInt(),
            AppDrawerFilter.resolveBorderColor("spo", searchMatches, "com.hulu.plus/Main", apps, lookup)
        )

        // Zero matches falls back safely without IndexOutOfBounds
        val emptyMatches = AppDrawerFilter.filterAlphabetical(apps, "zzzzzz")
        assertEquals(emptyList<AppEntry>(), emptyMatches)
        assertEquals(
            0xFF1CE783.toInt(),
            AppDrawerFilter.resolveBorderColor("zzzzzz", emptyMatches, "com.hulu.plus/Main", apps, lookup)
        )

        // No focus and no suggestions falls back to default
        assertEquals(
            BrandGlowColors.DEFAULT_GLOW_ARGB,
            AppDrawerFilter.resolveBorderColor("", emptyList(), null, emptyList(), lookup)
        )
    }
}
