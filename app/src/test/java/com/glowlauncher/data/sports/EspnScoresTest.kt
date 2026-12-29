package com.glowlauncher.data.sports

import com.glowlauncher.model.FavoriteTeam
import com.glowlauncher.model.GameState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class EspnScoresTest {

    private val dal = FavoriteTeam("football/nfl", "6", "DAL", "Dallas Cowboys", "002a5c")

    private val board = """
        {"events":[
          {"id":"1","date":"2026-12-28T18:00Z","links":[{"href":"https://www.espn.com/nfl/game/_/gameId/1"}],
           "competitions":[{"status":{"type":{"state":"in","shortDetail":"Q3 4:12"}},
             "competitors":[
               {"homeAway":"home","score":"21","team":{"id":"6","abbreviation":"DAL"}},
               {"homeAway":"away","score":"17","team":{"id":"21","abbreviation":"PHI"}}]}]},
          {"id":"2","date":"2027-01-04T21:25Z",
           "competitions":[{"status":{"type":{"state":"pre","shortDetail":"1/4 - 3:25 PM"}},
             "competitors":[
               {"homeAway":"home","score":"0","team":{"id":"19","abbreviation":"NYG"}},
               {"homeAway":"away","score":"0","team":{"id":"6","abbreviation":"DAL"}}]}]},
          {"id":"3","date":"2026-12-28T18:00Z",
           "competitions":[{"status":{"type":{"state":"post","shortDetail":"Final"}},
             "competitors":[
               {"homeAway":"home","score":"10","team":{"id":"1","abbreviation":"ATL"}},
               {"homeAway":"away","score":"3","team":{"id":"2","abbreviation":"BUF"}}]}]}
        ]}
    """.trimIndent()

    @Test
    fun parsesOnlyFavoriteTeamGames() {
        val games = EspnScores.parseScoreboard(board, listOf(dal))
        assertEquals(2, games.size)
        val live = games.first { it.eventId == "1" }
        assertEquals(GameState.LIVE, live.state)
        assertEquals("21", live.teamScore)
        assertEquals("PHI", live.opponentAbbreviation)
        assertTrue(live.isHome)
        assertEquals("https://www.espn.com/nfl/game/_/gameId/1", live.linkUrl)
    }

    @Test
    fun headlinePrefersLiveAndFormatsPill() {
        val games = EspnScores.parseScoreboard(board, listOf(dal))
        val now = games.first { it.eventId == "1" }.startMs + 3_600_000L
        val picked = EspnScores.pickHeadline(games, now)
        assertEquals(1, picked.size)
        assertEquals("1", picked.single().eventId)
        assertEquals("DAL 21 – 17 PHI · Q3 4:12", EspnScores.formatPill(picked.single(), ZoneOffset.UTC, now))
    }

    @Test
    fun upcomingPillShowsOpponentAndDay() {
        val games = EspnScores.parseScoreboard(board, listOf(dal))
        val next = games.first { it.eventId == "2" }
        val text = EspnScores.formatPill(next, ZoneOffset.UTC, next.startMs - 10L * 86_400_000L)
        assertEquals("DAL @ NYG · Mon 9:25 PM", text)
    }

    @Test
    fun badJsonIsEmpty() {
        assertTrue(EspnScores.parseScoreboard("not json", listOf(dal)).isEmpty())
        assertTrue(EspnScores.parseTeams("{}", "football/nfl").isEmpty())
    }

    @Test
    fun parsesTeams() {
        val body = """{"sports":[{"leagues":[{"teams":[
            {"team":{"id":"6","abbreviation":"DAL","displayName":"Dallas Cowboys","color":"002a5c"}},
            {"team":{"id":"21","abbreviation":"PHI","displayName":"Philadelphia Eagles","color":"06424d"}}]}]}]}"""
        val teams = EspnScores.parseTeams(body, "football/nfl")
        assertEquals(listOf("Dallas Cowboys", "Philadelphia Eagles"), teams.map { it.name })
    }
}
