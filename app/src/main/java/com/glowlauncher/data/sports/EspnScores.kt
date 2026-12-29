package com.glowlauncher.data.sports

import com.glowlauncher.model.FavoriteTeam
import com.glowlauncher.model.GameState
import com.glowlauncher.model.TeamGame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

/**
 * Scores for favorite teams from ESPN's free public scoreboard JSON (no key, no account).
 * Parsing is pure Kotlin so it runs in JVM unit tests.
 */
object EspnScores {

    private const val BASE = "https://site.api.espn.com/apis/site/v2/sports"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val _gamesFlow = MutableStateFlow<List<TeamGame>>(emptyList())
    val gamesFlow: StateFlow<List<TeamGame>> = _gamesFlow.asStateFlow()

    private val teamCache = ConcurrentHashMap<String, List<FavoriteTeam>>()

    // ---------- parsing ----------

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
    private fun JsonObject.str(key: String): String =
        runCatching { this[key]?.jsonPrimitive?.content }.getOrNull().orEmpty()

    /** Scoreboards give the score as "21"; team schedules give {"value":21,"displayValue":"21"}. */
    private fun JsonObject.score(): String {
        val raw = this["score"] ?: return ""
        if (raw is kotlinx.serialization.json.JsonNull) return ""
        (raw as? JsonObject)?.let { o -> return o.str("displayValue").ifEmpty { o.str("value").substringBefore(".0") } }
        return runCatching { raw.jsonPrimitive.content }.getOrDefault("")
    }

    /** Competitor's team id: under "team" on scoreboards, sometimes also directly as "id". */
    private fun JsonObject.teamId(): String = this["team"].obj()?.str("id")?.ifEmpty { null } ?: str("id")

    /** Teams list from `/{league}/teams`. */
    fun parseTeams(body: String, league: String): List<FavoriteTeam> = runCatching {
        val root = json.parseToJsonElement(body).obj() ?: return emptyList()
        val leagues = root["sports"].arr()?.firstOrNull().obj()?.get("leagues").arr()
        val teams = leagues?.firstOrNull().obj()?.get("teams").arr() ?: return emptyList()
        teams.mapNotNull { entry ->
            val t = entry.obj()?.get("team").obj() ?: return@mapNotNull null
            val id = t.str("id").ifEmpty { return@mapNotNull null }
            FavoriteTeam(
                league = league,
                teamId = id,
                abbreviation = t.str("abbreviation"),
                name = t.str("displayName").ifEmpty { t.str("name") },
                colorHex = t.str("color")
            )
        }.sortedBy { it.name }
    }.getOrDefault(emptyList())

    /** Every game in a scoreboard response that involves one of [favorites]. */
    fun parseScoreboard(body: String, favorites: List<FavoriteTeam>): List<TeamGame> = runCatching {
        val root = json.parseToJsonElement(body).obj() ?: return emptyList()
        val events = root["events"].arr() ?: return emptyList()
        val byId = favorites.associateBy { it.teamId }
        events.flatMap { ev ->
            val event = ev.obj() ?: return@flatMap emptyList()
            val comp = event["competitions"].arr()?.firstOrNull().obj() ?: return@flatMap emptyList()
            val competitors = comp["competitors"].arr()?.mapNotNull { it.obj() }.orEmpty()
            if (competitors.size < 2) return@flatMap emptyList()
            val statusType = (comp["status"].obj() ?: event["status"].obj())?.get("type").obj()
            val state = when (statusType?.str("state")) {
                "in" -> GameState.LIVE
                "post" -> GameState.FINAL
                else -> GameState.UPCOMING
            }
            val detail = statusType?.str("shortDetail").orEmpty()
            val startMs = parseTime(event.str("date"))
            val link = event["links"].arr()?.firstOrNull().obj()?.str("href").orEmpty()
            competitors.mapNotNull { mine ->
                val fav = byId[mine.teamId()] ?: return@mapNotNull null
                val other = competitors.firstOrNull { it !== mine } ?: return@mapNotNull null
                // Teams saved before colors were stored (or added any other way) still get
                // their real color: the scoreboard carries it for every team.
                val liveColor = mine["team"].obj()?.str("color").orEmpty()
                TeamGame(
                    team = if (fav.colorHex.isBlank() && liveColor.isNotBlank()) fav.copy(colorHex = liveColor) else fav,
                    eventId = event.str("id"),
                    teamScore = mine.score(),
                    opponentAbbreviation = other["team"].obj()?.str("abbreviation").orEmpty(),
                    opponentScore = other.score(),
                    isHome = mine.str("homeAway") == "home",
                    state = state,
                    statusDetail = detail,
                    startMs = startMs,
                    linkUrl = link
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun parseTime(raw: String): Long = runCatching {
        // ESPN uses "2026-12-28T18:00Z" (no seconds) as well as full ISO times.
        val fixed = if (Regex("T\\d{2}:\\d{2}Z$").containsMatchIn(raw)) raw.replace("Z", ":00Z") else raw
        OffsetDateTime.parse(fixed).toInstant().toEpochMilli()
    }.getOrElse { runCatching { Instant.parse(raw).toEpochMilli() }.getOrDefault(0L) }

    /**
     * One game per team, the one worth showing: live first, then a final from the last 36 hours,
     * then the next game coming up.
     */
    fun pickHeadline(games: List<TeamGame>, nowMs: Long): List<TeamGame> {
        val recentCutoff = nowMs - 36L * 3_600_000L
        return games.groupBy { it.team.league to it.team.teamId }.values.mapNotNull { teamGames ->
            teamGames.firstOrNull { it.state == GameState.LIVE }
                ?: teamGames.filter { it.state == GameState.FINAL && it.startMs >= recentCutoff }.maxByOrNull { it.startMs }
                ?: teamGames.filter { it.state == GameState.UPCOMING && it.startMs >= nowMs - 3_600_000L }.minByOrNull { it.startMs }
        }.sortedWith(compareBy<TeamGame> { it.state != GameState.LIVE }.thenBy { kotlin.math.abs(it.startMs - nowMs) })
    }

    /** Short pill text: "DAL 24 – 20 PHI · Final", "DAL 14 – 10 NYG · Q2 3:10", "DAL vs PHI · Sun 3:25 PM". */
    fun formatPill(game: TeamGame, zone: ZoneId = ZoneId.systemDefault(), nowMs: Long = System.currentTimeMillis()): String {
        val me = game.team.abbreviation.ifEmpty { game.team.name }
        val them = game.opponentAbbreviation
        return when (game.state) {
            GameState.LIVE, GameState.FINAL ->
                "$me ${game.teamScore} – ${game.opponentScore} $them · ${game.statusDetail.ifEmpty { if (game.state == GameState.FINAL) "Final" else "Live" }}"
            GameState.UPCOMING -> {
                val sep = if (game.isHome) "vs" else "@"
                val start = Instant.ofEpochMilli(game.startMs).atZone(zone)
                val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
                val day = when (start.toLocalDate()) {
                    today -> "Today"
                    today.plusDays(1) -> "Tomorrow"
                    else -> start.format(DateTimeFormatter.ofPattern("EEE"))
                }
                val time = if (game.statusDetail.contains("TBD", ignoreCase = true)) "TBD"
                else start.format(DateTimeFormatter.ofPattern("h:mm a"))
                "$me $sep $them · $day $time"
            }
        }
    }

    // ---------- network ----------

    private fun get(url: String): String? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", "GlowLauncher (Android)")
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    suspend fun loadTeams(league: String): List<FavoriteTeam> {
        teamCache[league]?.let { return it }
        val teams = withContext(Dispatchers.IO) {
            get("$BASE/$league/teams?limit=1000")?.let { parseTeams(it, league) }.orEmpty()
        }
        if (teams.isNotEmpty()) teamCache[league] = teams
        return teams
    }

    /**
     * For each league with a favorite: the current scoreboard (this week for football, today for
     * other sports) plus yesterday's for late finals. Any team still missing a game gets its own
     * season schedule, which always lists the next game.
     */
    suspend fun refresh(favorites: List<FavoriteTeam>, nowMs: Long = System.currentTimeMillis()) {
        if (favorites.isEmpty()) {
            _gamesFlow.value = emptyList()
            return
        }
        val yesterday = LocalDate.now().minusDays(1).format(DateTimeFormatter.BASIC_ISO_DATE)
        val games = withContext(Dispatchers.IO) {
            coroutineScope {
                val boards = favorites.groupBy { it.league }.map { (league, teams) ->
                    async {
                        val college = league.contains("college")
                        // College boards list only ranked games unless asked for every group.
                        val groups = if (college) "groups=${if (league.contains("football")) "80" else "50"}&limit=400" else "limit=400"
                        listOf(
                            "$BASE/$league/scoreboard?$groups",
                            "$BASE/$league/scoreboard?$groups&dates=$yesterday"
                        ).flatMap { url -> get(url)?.let { parseScoreboard(it, teams) }.orEmpty() }
                    }
                }.awaitAll().flatten()

                val covered = pickHeadline(boards, nowMs).map { it.team.league to it.team.teamId }.toSet()
                val fromSchedules = favorites
                    .filter { (it.league to it.teamId) !in covered }
                    .map { team ->
                        async {
                            get("$BASE/${team.league}/teams/${team.teamId}/schedule")
                                ?.let { parseScoreboard(it, listOf(team)) }
                                .orEmpty()
                        }
                    }.awaitAll().flatten()

                (boards + fromSchedules).distinctBy { Triple(it.team.league, it.team.teamId, it.eventId) }
            }
        }
        // Keep the last good scores if the network failed this time.
        if (games.isNotEmpty() || _gamesFlow.value.isEmpty()) {
            _gamesFlow.value = pickHeadline(games, nowMs)
        }
    }
}
