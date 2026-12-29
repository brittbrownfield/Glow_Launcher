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

    /** Trimmed from a real ESPN team schedule: scores are objects, upcoming scores are null. */
    @Test
    fun parsesTeamScheduleShape() {
        val schedule = """{"events":[
          {"id":"401873154","date":"2026-12-28T01:20Z","links":[{"href":"https://www.espn.com/nfl/game/_/gameId/401873154/jaguars-cowboys"}],
           "competitions":[{"status":{"type":{"state":"post","shortDetail":"Final"}},"competitors":[
             {"id":"6","homeAway":"home","team":{"id":"6","abbreviation":"DAL"},"score":{"value":24.0,"displayValue":"24"}},
             {"id":"30","homeAway":"away","team":{"id":"30","abbreviation":"JAX"},"score":{"value":30.0,"displayValue":"30"}}]}]},
          {"id":"401873165","date":"2027-01-03T18:00Z",
           "competitions":[{"status":{"type":{"state":"pre","shortDetail":"1/3 - 1:00 PM EST"}},"competitors":[
             {"id":"6","homeAway":"home","team":{"id":"6","abbreviation":"DAL"},"score":null},
             {"id":"19","homeAway":"away","team":{"id":"19","abbreviation":"NYG"},"score":null}]}]},
          {"id":"401873175","date":"2027-01-10T05:00Z",
           "competitions":[{"status":{"type":{"state":"pre","shortDetail":"TBD"}},"competitors":[
             {"id":"28","homeAway":"home","team":{"id":"28","abbreviation":"WSH"}},
             {"id":"6","homeAway":"away","team":{"id":"6","abbreviation":"DAL"}}]}]}
        ]}"""
        val games = EspnScores.parseScoreboard(schedule, listOf(dal))
        assertEquals(3, games.size)
        val final = games.first { it.eventId == "401873154" }
        assertEquals("24", final.teamScore)
        assertEquals("30", final.opponentScore)
        // Two days later the final has aged out, so the next game shows.
        val now = final.startMs + 44L * 3_600_000L
        val pick = EspnScores.pickHeadline(games, now).single()
        assertEquals("401873165", pick.eventId)
        assertEquals("", pick.teamScore)
        assertEquals("DAL vs NYG · Sun 6:00 PM", EspnScores.formatPill(pick, ZoneOffset.UTC, now))
        val tbd = games.first { it.eventId == "401873175" }
        assertTrue(EspnScores.formatPill(tbd, ZoneOffset.UTC, now).endsWith("TBD"))
    }
}
