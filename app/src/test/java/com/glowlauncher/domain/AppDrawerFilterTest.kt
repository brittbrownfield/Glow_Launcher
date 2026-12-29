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

    @Test
    fun buildsLetterIndexMapAndTracksVisibleLetterWhileScrolling() {
        val sorted = AppDrawerFilter.filterAlphabetical(
            apps + listOf(
                AppEntry("com.example.beta1", "Main", "Bank"),
                AppEntry("com.example.beta2", "Main", "Bluesky"),
                AppEntry("com.example.gmail", "Main", "Gmail")
            ),
            ""
        )
        // Sorted order: 0:1Password(#), 1:Bank(B), 2:Bluesky(B), 3:Chrome(C), 4:Gmail(G), 5:Hulu(H), 6:Spotify(S)
        val map = AppDrawerFilter.buildLetterIndexMap(sorted)
        assertEquals(0, map['#'])
        assertEquals(1, map['B'])
        assertEquals(3, map['C'])
        assertEquals(4, map['G'])
        assertEquals(6, map['S'])

        // While viewing RECENTLY USED header (indices < alphaStartOffset=5), clamps to first alpha letter '#'
        assertEquals(
            '#',
            AppDrawerFilter.resolveVisibleLetter(sorted, alphaStartOffset = 5, firstVisibleGridIndex = 0, visibleGridIndices = listOf(0, 1, 2, 3, 4))
        )

        // Scrolling into the B's highlights 'B'
        assertEquals(
            'B',
            AppDrawerFilter.resolveVisibleLetter(sorted, alphaStartOffset = 5, firstVisibleGridIndex = 6, visibleGridIndices = listOf(6, 7, 8))
        )

        // Scrolling further into the G's moves highlight to 'G'
        assertEquals(
            'G',
            AppDrawerFilter.resolveVisibleLetter(sorted, alphaStartOffset = 5, firstVisibleGridIndex = 9, visibleGridIndices = listOf(9, 10, 11))
        )

        // Empty list returns null safely
        assertEquals(
            null,
            AppDrawerFilter.resolveVisibleLetter(emptyList(), alphaStartOffset = 1, firstVisibleGridIndex = 0, visibleGridIndices = emptyList())
        )

        // First app per letter maps cleanly (e.g., B -> Bank, not Bluesky)
        val anchors = AppDrawerFilter.buildFirstAppKeyByLetter(sorted)
        assertEquals("com.example.one/Main", anchors['#'])
        assertEquals("com.example.beta1/Main", anchors['B'])
        assertEquals("com.android.chrome/Main", anchors['C'])
        assertEquals("com.example.gmail/Main", anchors['G'])
        assertEquals(emptyMap<Char, String>(), AppDrawerFilter.buildFirstAppKeyByLetter(emptyList()))
    }

    @Test
    fun resolvesFocalRowAnchorEvenWhenNewLetterStartsInColumnFour() {
        val rowApps = listOf(
            AppEntry("c1", "Main", "Company Portal"),
            AppEntry("c2", "Main", "Contacts"),
            AppEntry("c3", "Main", "Copilot"),
            AppEntry("d1", "Main", "Disney+"),
            AppEntry("d2", "Main", "Docs"),
            AppEntry("d3", "Main", "Domino's"),
            AppEntry("d4", "Main", "DREO"),
            AppEntry("p1", "Main", "ParkWhiz")
        )
        val anchorKeys = AppDrawerFilter.buildFirstAppKeyByLetter(rowApps).values.toSet()

        // Row 1 at top (y=20), Row 2 at focal zone (y=280, height=220 -> center=390), focusY=360
        // Row 1 has C,C,C,D (Disney+ in col 4). When Row 1 is in the focal zone (y=260), D triggers immediately!
        val itemsWhenDisneyInRow2 = listOf(
            AppDrawerFilter.VisibleGridItem(gridIndex = 1, topPx = 260, heightPx = 220),
            AppDrawerFilter.VisibleGridItem(gridIndex = 2, topPx = 260, heightPx = 220),
            AppDrawerFilter.VisibleGridItem(gridIndex = 3, topPx = 260, heightPx = 220),
            AppDrawerFilter.VisibleGridItem(gridIndex = 4, topPx = 260, heightPx = 220),
            AppDrawerFilter.VisibleGridItem(gridIndex = 5, topPx = 500, heightPx = 220),
            AppDrawerFilter.VisibleGridItem(gridIndex = 6, topPx = 500, heightPx = 220),
            AppDrawerFilter.VisibleGridItem(gridIndex = 7, topPx = 500, heightPx = 220),
            AppDrawerFilter.VisibleGridItem(gridIndex = 8, topPx = 500, heightPx = 220)
        )
        assertEquals(
            'D',
            AppDrawerFilter.resolveFocalLetter(
                sortedApps = rowApps,
                firstAppKeys = anchorKeys,
                alphaStartOffset = 1,
                firstVisibleGridIndex = 1,
                visibleItems = itemsWhenDisneyInRow2,
                focusYPx = 360
            )
        )

        // When scrolling further so ParkWhiz's row enters the focal zone (y=260), P triggers immediately!
        val itemsWhenParkWhizInRow2 = listOf(
            AppDrawerFilter.VisibleGridItem(gridIndex = 5, topPx = 260, heightPx = 220),
            AppDrawerFilter.VisibleGridItem(gridIndex = 6, topPx = 260, heightPx = 220),
            AppDrawerFilter.VisibleGridItem(gridIndex = 7, topPx = 260, heightPx = 220),
            AppDrawerFilter.VisibleGridItem(gridIndex = 8, topPx = 260, heightPx = 220)
        )
        assertEquals(
            'P',
            AppDrawerFilter.resolveFocalLetter(
                sortedApps = rowApps,
                firstAppKeys = anchorKeys,
                alphaStartOffset = 1,
                firstVisibleGridIndex = 5,
                visibleItems = itemsWhenParkWhizInRow2,
                focusYPx = 360
            )
        )
    }
}

