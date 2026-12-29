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
}
