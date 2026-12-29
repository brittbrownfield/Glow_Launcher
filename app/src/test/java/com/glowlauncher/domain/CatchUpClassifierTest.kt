package com.glowlauncher.domain

import com.glowlauncher.model.CatchUpCategory
import com.glowlauncher.model.CatchUpItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatchUpClassifierTest {

    @Test
    fun classifiesWorkSocialOtherAndRespectsUserOverrides() {
        assertEquals(CatchUpCategory.WORK, CatchUpClassifier.classify("com.microsoft.teams"))
        assertEquals(CatchUpCategory.WORK, CatchUpClassifier.classify("com.microsoft.office.outlook"))
        assertEquals(CatchUpCategory.WORK, CatchUpClassifier.classify("com.google.android.gm"))
        assertEquals(CatchUpCategory.SOCIAL, CatchUpClassifier.classify("com.instagram.android"))
        assertEquals(CatchUpCategory.SOCIAL, CatchUpClassifier.classify("com.reddit.frontpage"))
        assertEquals(CatchUpCategory.SOCIAL, CatchUpClassifier.classify("com.google.android.apps.messaging"))
        assertEquals(CatchUpCategory.OTHER, CatchUpClassifier.classify("com.example.utility"))

        // User override takes precedence
        val overrides = mapOf("com.example.utility" to CatchUpCategory.WORK)
        assertEquals(CatchUpCategory.WORK, CatchUpClassifier.classify("com.example.utility", overrides))
    }

    @Test
    fun upsertsDeduplicatesPrunesOlderThan24HoursAndSummarizesUnread() {
        val now = 2_000_000_000L
        val oldItem = CatchUpItem(
            id = "old",
            notificationKey = "k_old",
            packageName = "com.microsoft.teams",
            appLabel = "Teams",
            title = "Yesterday",
            body = "Expired message",
            timestampMs = now - CatchUpClassifier.DEFAULT_RETENTION_MS - 1_000L,
            category = CatchUpCategory.WORK
        )
        val firstTeams = CatchUpItem(
            id = "t1",
            notificationKey = "k_teams",
            packageName = "com.microsoft.teams",
            appLabel = "Teams",
            title = "Alex",
            body = "Hey",
            timestampMs = now - 300_000L,
            category = CatchUpCategory.WORK
        )
        val updatedTeams = firstTeams.copy(
            id = "t2",
            body = "Hey — are we on for 2pm?",
            timestampMs = now - 60_000L
        )
        val insta = CatchUpItem(
            id = "i1",
            notificationKey = "k_insta",
            packageName = "com.instagram.android",
            appLabel = "Instagram",
            title = "Sam",
            body = "Sent a reel",
            timestampMs = now - 120_000L,
            category = CatchUpCategory.SOCIAL
        )

        var list = CatchUpClassifier.upsertAndPrune(listOf(oldItem, firstTeams), updatedTeams, nowMs = now)
        assertEquals(1, list.size)
        assertEquals("t2", list.first().id)

        list = CatchUpClassifier.upsertAndPrune(list, insta, nowMs = now)
        assertEquals(listOf("t2", "i1"), list.map { it.id })

        val summary = CatchUpClassifier.summarizeUnread(list)
        assertEquals(1, summary.workUnread)
        assertEquals(1, summary.socialUnread)
        assertEquals(2, summary.totalUnread)
        assertEquals("com.microsoft.teams", summary.latestPackageName)

        // Mark only WORK caught up -> SOCIAL stays unread
        val afterWorkClear = CatchUpClassifier.markAllCaughtUp(list, CatchUpCategory.WORK)
        val afterSummary = CatchUpClassifier.summarizeUnread(afterWorkClear)
        assertEquals(0, afterSummary.workUnread)
        assertEquals(1, afterSummary.socialUnread)

        // Mark remaining item caught up individually
        val allDone = CatchUpClassifier.markCaughtUp(afterWorkClear, "i1")
        assertTrue(CatchUpClassifier.summarizeUnread(allDone).totalUnread == 0)
    }

    @Test
    fun formatsRelativeTimeCleanly() {
        val now = 1_000_000_000L
        assertEquals("Just now", CatchUpClassifier.formatRelativeTime(now - 20_000L, now))
        assertEquals("5m ago", CatchUpClassifier.formatRelativeTime(now - 300_000L, now))
        assertEquals("3h ago", CatchUpClassifier.formatRelativeTime(now - 3 * 3_600_000L, now))
    }

    @Test
    fun preservesCaughtUpOnReconnectButUnmarksNewerNotification() {
        val now = 2_000_000_000L
        val original = CatchUpItem(
            id = "t1",
            notificationKey = "k_teams",
            packageName = "com.microsoft.teams",
            appLabel = "Teams",
            title = "Alex",
            body = "Standup at 9",
            timestampMs = now - 300_000L,
            category = CatchUpCategory.WORK,
            isCaughtUp = true
        )
        // Re-ingesting the same or older active notification on listener reconnect must stay caught up
        val reconnected = original.copy(id = "t1_rebind", isCaughtUp = false)
        val afterRebind = CatchUpClassifier.upsertAndPrune(listOf(original), reconnected, nowMs = now)
        assertEquals(1, afterRebind.size)
        assertTrue(afterRebind.single().isCaughtUp)

        // Genuinely newer notification with the same key must become unread again
        val newer = original.copy(
            id = "t2",
            body = "Standup moved to 9:30",
            timestampMs = now - 30_000L,
            isCaughtUp = false
        )
        val afterNewer = CatchUpClassifier.upsertAndPrune(afterRebind, newer, nowMs = now)
        assertEquals(1, afterNewer.size)
        assertEquals(false, afterNewer.single().isCaughtUp)
        assertEquals("Standup moved to 9:30", afterNewer.single().body)
    }

    @Test
    fun noiseFilterHidesPromosWeatherAndStatus() {
        // Play Store point boosts, weather lines, shopping deals and status-category alerts
        assertTrue(CatchUpClassifier.isNoise("com.android.vending", "More points, more fun", "Start a 5X Play Points boost"))
        assertTrue(CatchUpClassifier.isNoise("com.google.android.googlequicksearchbox", "55° in Dallas", "Cloudy · See full forecast"))
        assertTrue(CatchUpClassifier.isNoise("com.amazon.mShop.android.shopping", "Premium self-care under \$20", "Shop now"))
        assertTrue(CatchUpClassifier.isNoise("com.example.app", "Hello", "World", androidCategory = "promo"))
        assertTrue(CatchUpClassifier.isNoise("com.example.app", "Big sale", "40% off today"))
    }

    @Test
    fun noiseFilterKeepsRealUpdates() {
        assertFalse(CatchUpClassifier.isNoise("com.amazon.mShop.android.shopping", "Delivered", "Your package was delivered"))
        assertFalse(CatchUpClassifier.isNoise("com.microsoft.teams", "SD General", "Can you take a look?"))
        assertFalse(CatchUpClassifier.isNoise("com.microsoft.office.outlook", "Job offer", "Here is the offer letter"))
        assertFalse(CatchUpClassifier.isNoise("com.github.android", "Sudo Mode Request", "Verify your identity"))
        assertFalse(CatchUpClassifier.isNoise("com.example.app", "Hi", "There", androidCategory = "msg"))
    }

    @Test
    fun cleanBodyDropsFillerPreviews() {
        assertEquals("", CatchUpClassifier.cleanBody("Card"))
        assertEquals("", CatchUpClassifier.cleanBody("Preview unavailable"))
        assertEquals("", CatchUpClassifier.cleanBody(" Online "))
        assertEquals("BRB", CatchUpClassifier.cleanBody("BRB"))
    }

    @Test
    fun groupsStackByAppWithUnreadFirst() {
        fun item(id: String, pkg: String, ts: Long, read: Boolean = false) = CatchUpItem(
            id = id, notificationKey = id, packageName = pkg, appLabel = pkg, title = id, body = "",
            timestampMs = ts, category = CatchUpCategory.WORK, isCaughtUp = read
        )
        val groups = CatchUpClassifier.groupByApp(
            listOf(
                item("t1", "teams", 100, read = true),
                item("r1", "ring", 300),
                item("t2", "teams", 200),
                item("t3", "teams", 400, read = true),
                item("g1", "github", 500, read = true)
            )
        )
        assertEquals(listOf("ring", "teams", "github"), groups.map { it.first().packageName })
        assertEquals(listOf("t2", "t3", "t1"), groups[1].map { it.id })
    }

    @Test
    fun systemHousekeepingIsNoise() {
        assertTrue(CatchUpClassifier.isNoise("android", "Connect to open Wi-Fi network", "EOC Solstice 3"))
        assertTrue(CatchUpClassifier.isNoise("com.google.android.permissioncontroller", "Review app with full device access", ""))
    }
}
