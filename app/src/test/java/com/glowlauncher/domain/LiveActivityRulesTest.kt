package com.glowlauncher.domain

import com.glowlauncher.model.IslandSettings
import com.glowlauncher.model.LiveClock
import com.glowlauncher.model.LiveKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveActivityRulesTest {

    private fun kind(
        pkg: String = "app", category: String? = null, style: String = "", callType: Int = 0,
        clock: Boolean = false, progress: Boolean = false, promoted: Boolean = false
    ) = LiveActivityRules.kindOf(LiveFacts(pkg, category, style, callType, clock, progress, promoted))

    @Test
    fun sortsOngoingNotifications() {
        val call = "android.app.Notification\$CallStyle"
        assertEquals(LiveKind.CALL, kind(category = "call", style = call, callType = 2, clock = true))
        assertNull("Android rings on its own", kind(category = "call", style = call, callType = 1))
        assertEquals(LiveKind.NAVIGATION, kind(category = "navigation", promoted = true))
        assertEquals(LiveKind.TIMER, kind(pkg = "com.google.android.deskclock", clock = true, promoted = true))
        assertEquals("time unreadable, but still worth showing", LiveKind.TIMER, kind(pkg = "com.google.android.deskclock", promoted = true))
        assertNull("upcoming alarm", kind(pkg = "com.google.android.deskclock"))
        assertEquals(LiveKind.PROGRESS, kind(category = "progress", progress = true))
        assertEquals(LiveKind.OTHER, kind(progress = true, promoted = true))
    }

    @Test
    fun leavesHousekeepingAlone() {
        assertNull("VPN key", kind(pkg = "com.vpn", category = "service"))
        assertNull("music has its own pill", kind(category = "transport", progress = true))
        assertNull(kind())
    }

    @Test
    fun readsDistancesAndTimes() {
        assertEquals("0.2 mi", LiveActivityRules.distanceIn("0.2 mi", "Turn right"))
        assertEquals("300 ft", LiveActivityRules.distanceIn("Turn right onto 5th St", "in 300 ft"))
        assertEquals("", LiveActivityRules.distanceIn("Arriving", "10 min"))
        assertEquals(272_000L, LiveActivityRules.timeIn("Paused", "4:32"))
        assertEquals(3_725_000L, LiveActivityRules.timeIn("1:02:05"))
    }

    @Test
    fun clocksRunAndStop() {
        assertEquals("1:05", LiveActivityRules.clockText(LiveClock(1_000, false).millis(66_500)))
        assertEquals("4:59", LiveActivityRules.clockText(LiveClock(300_000, true).millis(500)))
        assertEquals("−0:03", LiveActivityRules.clockText(-3_200))
        assertEquals("1:00:00", LiveActivityRules.clockText(3_600_000))
        assertEquals(42L, LiveClock(0, true, frozenMs = 42).millis(999_999))
    }

    @Test
    fun eachKindHasItsSwitchAndHidesInItsOwnApp() {
        val on = IslandSettings(enabled = true)
        val maps = IslandScene(foregroundPackage = "maps")
        assertFalse(IslandPolicy.showLive(on, maps, LiveKind.NAVIGATION, "maps"))
        assertTrue(IslandPolicy.showLive(on, IslandScene(launcherVisible = true, homeVisible = true), LiveKind.NAVIGATION, "maps"))
        assertFalse(IslandPolicy.showLive(on.copy(liveTimers = false), maps, LiveKind.TIMER, "clock"))
        assertFalse(IslandPolicy.showLive(on.copy(mutedApps = setOf("dl")), maps, LiveKind.PROGRESS, "dl"))
    }
}
