package com.glowlauncher.domain

import com.glowlauncher.data.prefs.GlowPreferencesSerializer
import com.glowlauncher.model.FavoriteTeam
import com.glowlauncher.model.GameState
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.IslandSettings
import com.glowlauncher.model.IslandWhere
import com.glowlauncher.model.TeamGame
import com.glowlauncher.model.WaitingAlert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandPolicyTest {

    private val on = IslandSettings(enabled = true)
    private val home = IslandScene(launcherVisible = true, homeVisible = true, foregroundPackage = "com.glowlauncher")
    private val drawer = home.copy(homeVisible = false)
    private val browsing = IslandScene(foregroundPackage = "com.android.chrome")

    @Test
    fun musicMovesBetweenHomeAndIsland() {
        assertFalse(IslandPolicy.showMusic(on, home, "spotify"))
        assertTrue(IslandPolicy.showMusic(on, drawer, "spotify"))
        assertTrue(IslandPolicy.showMusic(on, browsing, "spotify"))
        // The player's own screen already shows the song.
        assertFalse(IslandPolicy.showMusic(on, browsing.copy(foregroundPackage = "spotify"), "spotify"))
    }

    @Test
    fun musicChoiceIsExclusive() {
        val islandOnly = on.copy(musicWhere = IslandWhere.ISLAND)
        assertTrue(IslandPolicy.showMusic(islandOnly, home, "spotify"))
        assertFalse(IslandPolicy.homeShowsMusic(islandOnly, islandRunning = true))
        val homeOnly = on.copy(musicWhere = IslandWhere.HOME)
        assertFalse(IslandPolicy.showMusic(homeOnly, browsing, "spotify"))
        assertTrue(IslandPolicy.homeShowsMusic(homeOnly, islandRunning = true))
    }

    @Test
    fun homeKeepsItsPlayerWhenIslandCannotRun() {
        val islandOnly = on.copy(musicWhere = IslandWhere.ISLAND)
        assertTrue(IslandPolicy.homeShowsMusic(islandOnly, islandRunning = false))
        assertTrue(IslandPolicy.homeShowsMusic(islandOnly.copy(enabled = false), islandRunning = true))
    }

    @Test
    fun chargingYieldsToDockGlowOnlyWhenItIsOn() {
        assertFalse(IslandPolicy.showCharging(on, home, homeGlowOn = true))
        assertTrue(IslandPolicy.showCharging(on, home, homeGlowOn = false))
        assertTrue(IslandPolicy.showCharging(on, browsing, homeGlowOn = true))
    }

    @Test
    fun notificationsSkipLauncherOpenAppAndMutedApps() {
        assertFalse(IslandPolicy.showNotification(on, home, "msg"))
        assertFalse(IslandPolicy.showNotification(on, drawer, "msg"))
        assertTrue(IslandPolicy.showNotification(on, browsing, "msg"))
        assertFalse(IslandPolicy.showNotification(on, browsing.copy(foregroundPackage = "msg"), "msg"))
        assertFalse(IslandPolicy.showNotification(on.copy(mutedApps = setOf("msg")), browsing, "msg"))
    }

    @Test
    fun messagesAreBlueUnlessPickedByHand() {
        assertEquals(IslandSettings.DEFAULT_MESSAGE_COLOR, IslandPolicy.alertColor(on, "whatsapp", true, 7))
        assertEquals(7, IslandPolicy.alertColor(on, "gmail", false, 7))
        assertEquals(9, IslandPolicy.alertColor(on.copy(appColors = mapOf("whatsapp" to 9)), "whatsapp", true, 7))
    }

    @Test
    fun aodLightsForFreshMessagesOnly() {
        val mail = WaitingAlert("gmail", false, 2_000)
        val text = WaitingAlert("msg", true, 1_500)
        val old = WaitingAlert("msg", true, 500)
        assertEquals(text, IslandPolicy.aodAlert(on, listOf(mail, text, old), 1_000, 3_000, false))
        assertNull(IslandPolicy.aodAlert(on, listOf(mail, old), 1_000, 3_000, false))
        assertEquals(mail, IslandPolicy.aodAlert(on.copy(aodAllAlerts = true), listOf(mail, old), 1_000, 3_000, false))
        assertNull(IslandPolicy.aodAlert(on, listOf(text), 1_000, 3_000, true))
        assertNull(IslandPolicy.aodAlert(on.copy(enabled = false), listOf(text), 1_000, 3_000, false))
        assertNull(IslandPolicy.aodAlert(on.copy(aodMinutes = 30), listOf(text), 1_000, 1_500 + 30 * 60_000L, false))
    }

    @Test
    fun messageStaysForAsLongAsChosen() {
        val hour = 3_600_000L
        assertTrue(IslandPolicy.holdMessage(on, true, 0, hour))
        assertFalse(IslandPolicy.holdMessage(on, false, 0, 1))
        assertTrue(IslandPolicy.holdMessage(on.copy(messageMinutes = 5), true, 0, 4 * 60_000L))
        assertFalse(IslandPolicy.holdMessage(on.copy(messageMinutes = 5), true, 0, 5 * 60_000L))
        assertFalse(IslandPolicy.holdMessage(on.copy(messageMinutes = -1), true, 0, 1))
    }

    @Test
    fun liveGameStaysUntilItEndsOrIsSwipedAway() {
        val dal = game("7")
        val nyg = game("3").copy(eventId = "2")
        assertEquals(dal, IslandPolicy.liveGame(on, browsing, listOf(dal, nyg), emptySet(), null))
        assertEquals(nyg, IslandPolicy.liveGame(on, browsing, listOf(dal, nyg), emptySet(), "2"))
        assertNull(IslandPolicy.liveGame(on, home, listOf(dal), emptySet(), null))
        assertNull(IslandPolicy.liveGame(on.copy(liveScore = false), browsing, listOf(dal), emptySet(), null))
        assertNull(IslandPolicy.liveGame(on, browsing, listOf(dal.copy(state = GameState.FINAL)), emptySet(), null))
        val swiped = setOf(IslandPolicy.scoreKey(dal))
        assertNull(IslandPolicy.liveGame(on, browsing, listOf(dal), swiped, null))
        assertEquals("14", IslandPolicy.liveGame(on, browsing, listOf(game("14")), swiped, null)?.teamScore)
    }

    @Test
    fun scoreWatcherReportsOnlyNewPoints() {
        val watcher = ScoreWatcher()
        assertTrue(watcher.update(listOf(game("7")), 0).isEmpty())
        assertTrue(watcher.update(listOf(game("7")), 60_000).isEmpty())
        assertEquals(1, watcher.update(listOf(game("14")), 120_000).size)
        // The phone was asleep for an hour: catch up quietly.
        assertTrue(watcher.update(listOf(game("21")), 3_720_000).isEmpty())
    }

    @Test
    fun pollsOnlyAroundGames() {
        val kickoff = 1_000_000L
        val upcoming = game("0").copy(state = GameState.UPCOMING, startMs = kickoff)
        assertFalse(IslandPolicy.shouldPollScores(listOf(upcoming), kickoff - 1))
        assertTrue(IslandPolicy.shouldPollScores(listOf(upcoming), kickoff + 1))
        assertTrue(IslandPolicy.shouldPollScores(listOf(game("3")), 0))
        assertFalse(IslandPolicy.shouldPollScores(emptyList(), 0))
    }

    @Test
    fun islandSettingsSurviveSavingAndOldSettingsStillLoad() {
        val settings = GlowSettings(
            island = on.copy(musicWhere = IslandWhere.ISLAND, appColors = mapOf("a" to -1), mutedApps = setOf("b"), offsetYDp = -3)
        )
        assertEquals(settings, GlowPreferencesSerializer.decodeSettings(GlowPreferencesSerializer.encodeSettings(settings)))
        assertEquals(IslandSettings(), GlowPreferencesSerializer.decodeSettings("""{"dockSlotCount":5}""").island)
    }

    @Test
    fun volumePercentCountsFromTheQuietestStep() {
        assertEquals(0, IslandPolicy.volumePercent(0, 0, 25))
        assertEquals(48, IslandPolicy.volumePercent(12, 0, 25))
        assertEquals(100, IslandPolicy.volumePercent(25, 0, 25))
        assertEquals(0, IslandPolicy.volumePercent(1, 1, 7))
        assertEquals(0, IslandPolicy.volumePercent(3, 5, 5))
    }

    @Test
    fun volumeButtonsStayWithAndroidUnlessAskedAndSafe() {
        fun takes(s: IslandSettings, scene: IslandScene = browsing, visible: Boolean = true, call: Boolean = false, cast: Boolean = false) =
            IslandPolicy.takesVolumeKeys(s, scene, visible, call, cast)
        val replacing = on.copy(replaceVolumeSlider = true)
        assertFalse(takes(on))
        assertTrue(takes(replacing))
        assertTrue(takes(replacing, home))
        assertFalse(takes(replacing.copy(volume = false)))
        assertFalse(takes(replacing.copy(enabled = false)))
        assertFalse(takes(replacing, visible = false))
        assertFalse(takes(replacing, call = true))
        assertFalse(takes(replacing, cast = true))
        assertFalse(takes(replacing, browsing.copy(foregroundPackage = "com.google.android.GoogleCamera")))
    }

    private fun game(score: String) = TeamGame(
        team = FavoriteTeam("football/nfl", "6", "DAL", "Dallas Cowboys", "002a5c"),
        eventId = "1", teamScore = score, opponentAbbreviation = "PHI", opponentScore = "3",
        isHome = true, state = GameState.LIVE, statusDetail = "Q1", startMs = 0L, linkUrl = ""
    )
}
