package com.glowlauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ReturnHomeFlarePolicyTest {

    @Test
    fun returnsIconAndEdgeWhenPinnedOnCurrentPageAndFresh() {
        val now = 10_000_000L
        val outcome = ReturnHomeFlarePolicy.evaluateOnResume(
            lastLaunchedAppKey = "com.spotify.music/Main",
            lastLaunchedAtMs = now - 60_000L,
            nowMs = now,
            screenTurnedOffSinceLaunch = false,
            currentPageAppKeys = setOf("com.spotify.music/Main")
        )
        assertEquals(
            ReturnHomeFlarePolicy.FlareOutcome.IconAndEdge("com.spotify.music/Main", "com.spotify.music"),
            outcome
        )
    }

    @Test
    fun returnsEdgeTintOnlyWhenAppNotOnCurrentPage() {
        val now = 10_000_000L
        val outcome = ReturnHomeFlarePolicy.evaluateOnResume(
            lastLaunchedAppKey = "com.hulu.plus/Main",
            lastLaunchedAtMs = now - 15_000L,
            nowMs = now,
            screenTurnedOffSinceLaunch = false,
            currentPageAppKeys = setOf("com.spotify.music/Main")
        )
        assertEquals(
            ReturnHomeFlarePolicy.FlareOutcome.EdgeTintOnly("com.hulu.plus"),
            outcome
        )
    }

    @Test
    fun suppressesFlareOnScreenOffSelfPackageSystemUiOrStaleLaunch() {
        val now = 10_000_000L
        val pinned = setOf("com.spotify.music/Main", "com.glowlauncher/Main")

        // Screen turned off -> unlock must not flare
        assertEquals(
            ReturnHomeFlarePolicy.FlareOutcome.None,
            ReturnHomeFlarePolicy.evaluateOnResume("com.spotify.music/Main", now - 5_000L, now, true, pinned)
        )

        // Launcher itself ignored
        assertEquals(
            ReturnHomeFlarePolicy.FlareOutcome.None,
            ReturnHomeFlarePolicy.evaluateOnResume("com.glowlauncher/Main", now - 5_000L, now, false, pinned)
        )

        // SystemUI ignored
        assertEquals(
            ReturnHomeFlarePolicy.FlareOutcome.None,
            ReturnHomeFlarePolicy.evaluateOnResume("com.android.systemui/Recents", now - 5_000L, now, false, pinned)
        )

        // Stale (> 30 min) ignored
        assertEquals(
            ReturnHomeFlarePolicy.FlareOutcome.None,
            ReturnHomeFlarePolicy.evaluateOnResume("com.spotify.music/Main", now - 31 * 60_000L, now, false, pinned)
        )
    }
}
