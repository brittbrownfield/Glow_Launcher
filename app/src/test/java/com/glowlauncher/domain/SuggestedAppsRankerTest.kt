package com.glowlauncher.domain

import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.LaunchRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestedAppsRankerTest {

    @Test
    fun ranksByRecencyAndFrequencyUpTo8AndDropsUninstalled() {
        val now = 1_000_000_000L
        val apps = (1..10).map { AppEntry("pkg.$it", "Main", "App $it") }
        val records = mapOf(
            "pkg.1/Main" to LaunchRecord(lastLaunchedMs = now - 60_000L, launchCount = 2),
            "pkg.2/Main" to LaunchRecord(lastLaunchedMs = now - 120_000L, launchCount = 40),
            "pkg.removed/Main" to LaunchRecord(lastLaunchedMs = now - 1_000L, launchCount = 99)
        )
        val ranked = SuggestedAppsRanker.rankSuggestedApps(apps, records, nowMs = now, limit = 8)
        assertEquals(8, ranked.size)
        assertTrue(ranked.none { it.packageName == "pkg.removed" })
        assertTrue(ranked.take(2).map { it.packageName }.containsAll(listOf("pkg.1", "pkg.2")))
    }

    @Test
    fun returnsAllAvailableWhenFewerThanLimit() {
        val apps = listOf(AppEntry("a", "Main", "Alpha"), AppEntry("b", "Main", "Beta"))
        val ranked = SuggestedAppsRanker.rankSuggestedApps(apps, emptyMap(), nowMs = 10_000L, limit = 8)
        assertEquals(listOf("Alpha", "Beta"), ranked.map { it.label })
    }

    @Test
    fun tieBreaksAlphabeticallyWhenNoLaunchRecordsExist() {
        val apps = listOf(
            AppEntry("z", "Main", "Zeta"),
            AppEntry("a", "Main", "alpha"),
            AppEntry("m", "Main", "Mid")
        )
        val ranked = SuggestedAppsRanker.rankSuggestedApps(apps, emptyMap(), nowMs = 10_000L, limit = 8)
        assertEquals(listOf("alpha", "Mid", "Zeta"), ranked.map { it.label })
    }

    @Test
    fun timeOfDayPatternWinsAtItsHour() {
        val now = 1_000_000_000L
        val apps = listOf(
            com.glowlauncher.model.AppEntry(packageName = "pkg.morning", activityName = "Main", label = "Morning"),
            com.glowlauncher.model.AppEntry(packageName = "pkg.night", activityName = "Main", label = "Night")
        )
        val morning = MutableList(24) { 0 }.also { it[8] = 20 }
        val night = MutableList(24) { 0 }.also { it[22] = 20 }
        val records = mapOf(
            "pkg.morning/Main" to LaunchRecord(now - 3_600_000L, 20, morning),
            "pkg.night/Main" to LaunchRecord(now - 3_600_000L, 20, night)
        )
        val at8 = SuggestedAppsRanker.rankSuggestedApps(apps, records, now, hourOfDay = 8)
        val at22 = SuggestedAppsRanker.rankSuggestedApps(apps, records, now, hourOfDay = 22)
        assertEquals("Morning", at8.first().label)
        assertEquals("Night", at22.first().label)
    }
}
