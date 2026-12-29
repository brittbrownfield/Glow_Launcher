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
