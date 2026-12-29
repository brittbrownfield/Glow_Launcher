package com.glowlauncher.domain

import com.glowlauncher.model.AppEntry

object AppDrawerFilter {

    fun filterAlphabetical(apps: List<AppEntry>, query: String): List<AppEntry> {
        val trimmed = query.trim()
        val filtered = if (trimmed.isEmpty()) {
            apps
        } else {
            apps.filter { it.label.contains(trimmed, ignoreCase = true) }
        }
        return filtered.sortedWith(
            compareBy<AppEntry> { it.label.lowercase() }.thenBy { it.packageName }
        )
    }

    fun indexLetterFor(label: String): Char {
        val first = label.trim().firstOrNull()?.uppercaseChar() ?: return '#'
        return if (first in 'A'..'Z') first else '#'
    }

    fun extractIndexLetters(apps: List<AppEntry>): List<Char> {
        val unique = apps.map { indexLetterFor(it.label) }.toSet()
        val hasHash = '#' in unique
        val alpha = unique.filter { it != '#' }.sorted()
        return if (hasHash) listOf('#') + alpha else alpha
    }

    fun buildLetterIndexMap(sortedApps: List<AppEntry>): Map<Char, Int> {
        if (sortedApps.isEmpty()) return emptyMap()
        val result = LinkedHashMap<Char, Int>(28)
        sortedApps.forEachIndexed { index, app ->
            val letter = indexLetterFor(app.label)
            if (letter !in result) {
                result[letter] = index
            }
        }
        return result
    }

    fun buildFirstAppKeyByLetter(sortedApps: List<AppEntry>): Map<Char, String> {
        if (sortedApps.isEmpty()) return emptyMap()
        val result = LinkedHashMap<Char, String>(28)
        for (app in sortedApps) {
            val letter = indexLetterFor(app.label)
            if (letter !in result) {
                result[letter] = app.key
            }
        }
        return result
    }

    data class VisibleGridItem(
        val gridIndex: Int,
        val topPx: Int,
        val heightPx: Int
    )

    fun resolveVisibleLetter(
        sortedApps: List<AppEntry>,
        alphaStartOffset: Int,
        firstVisibleGridIndex: Int,
        visibleGridIndices: List<Int>
    ): Char? {
        if (sortedApps.isEmpty()) return null
        val firstAlphaGridIndex = visibleGridIndices.firstOrNull { it >= alphaStartOffset }
            ?: firstVisibleGridIndex.coerceAtLeast(alphaStartOffset)
        val alphaIdx = (firstAlphaGridIndex - alphaStartOffset).coerceIn(0, sortedApps.lastIndex)
        return indexLetterFor(sortedApps[alphaIdx].label)
    }

    /**
     * Resolves the active alphabet letter at the user's comfortable reading focal line (Row 2,
     * ~22% down the grid viewport) so first-of-letter apps like Best Buy, Disney+, or ParkWhiz
     * light up while 100% visible — never clipped off the top edge — even when they start in
     * column 2, 3, or 4 of a 4-column row.
     */
    fun resolveFocalLetter(
        sortedApps: List<AppEntry>,
        firstAppKeys: Set<String>,
        alphaStartOffset: Int,
        firstVisibleGridIndex: Int,
        visibleItems: List<VisibleGridItem>,
        focusYPx: Int
    ): Char? {
        if (sortedApps.isEmpty()) return null
        val visibleAlpha = visibleItems.filter { item ->
            val alphaIdx = item.gridIndex - alphaStartOffset
            alphaIdx in sortedApps.indices && (item.topPx + item.heightPx) > 0
        }
        if (visibleAlpha.isEmpty()) {
            val fallbackIdx = (firstVisibleGridIndex - alphaStartOffset).coerceIn(0, sortedApps.lastIndex)
            return indexLetterFor(sortedApps[fallbackIdx].label)
        }

        // Find the visible alpha row whose vertical center is closest to focusYPx
        val closestItem = visibleAlpha.minBy { item ->
            val centerY = item.topPx + item.heightPx / 2
            kotlin.math.abs(centerY - focusYPx)
        }
        val focalRowItems = visibleAlpha
            .filter { kotlin.math.abs(it.topPx - closestItem.topPx) <= 6 }
            .sortedBy { it.gridIndex }

        // If any app on this focal row starts a new alphabet section (even in col 2/3/4, like
        // Best Buy or Disney+), activate that letter immediately while it sits cleanly in view!
        val anchorItem = focalRowItems.firstOrNull { item ->
            sortedApps[item.gridIndex - alphaStartOffset].key in firstAppKeys
        }
        val chosenIndex = (anchorItem ?: focalRowItems.first()).gridIndex - alphaStartOffset
        return indexLetterFor(sortedApps[chosenIndex].label)
    }

    fun resolveBorderColor(
        query: String,
        filteredApps: List<AppEntry>,
        focusedAppKey: String?,
        suggestedApps: List<AppEntry>,
        colorLookup: (String) -> Int
    ): Int {
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            filteredApps.firstOrNull()?.let { return colorLookup(it.key) }
        }
        if (focusedAppKey != null) {
            return colorLookup(focusedAppKey)
        }
        suggestedApps.firstOrNull()?.let { return colorLookup(it.key) }
        return BrandGlowColors.DEFAULT_GLOW_ARGB
    }
}
