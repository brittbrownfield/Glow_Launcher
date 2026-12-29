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
