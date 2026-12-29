package com.glowlauncher.model

import kotlinx.serialization.Serializable

/** A league on ESPN's public scoreboard, addressed by its "sport/league" path. */
data class SportsLeague(val path: String, val label: String)

object SportsLeagues {
    val all: List<SportsLeague> = listOf(
        SportsLeague("football/nfl", "NFL"),
        SportsLeague("basketball/nba", "NBA"),
        SportsLeague("baseball/mlb", "MLB"),
        SportsLeague("hockey/nhl", "NHL"),
        SportsLeague("football/college-football", "College FB"),
        SportsLeague("basketball/mens-college-basketball", "College BB"),
        SportsLeague("basketball/wnba", "WNBA"),
        SportsLeague("soccer/usa.1", "MLS")
    )

    fun labelFor(path: String): String = all.firstOrNull { it.path == path }?.label ?: path
}

@Serializable
data class FavoriteTeam(
    val league: String,
    val teamId: String,
    val abbreviation: String,
    val name: String,
    val colorHex: String = ""
)

enum class GameState { UPCOMING, LIVE, FINAL }

data class TeamGame(
    val team: FavoriteTeam,
    val eventId: String,
    val teamScore: String,
    val opponentAbbreviation: String,
    val opponentScore: String,
    val isHome: Boolean,
    val state: GameState,
    /** ESPN's own short status, e.g. "Q3 4:12", "Final", "Final/OT". */
    val statusDetail: String,
    val startMs: Long,
    val linkUrl: String
)
