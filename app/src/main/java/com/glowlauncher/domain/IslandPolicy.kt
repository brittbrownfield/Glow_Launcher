package com.glowlauncher.domain

import com.glowlauncher.model.GameState
import com.glowlauncher.model.IslandSettings
import com.glowlauncher.model.IslandWhere
import com.glowlauncher.model.LiveKind
import com.glowlauncher.model.TeamGame
import com.glowlauncher.model.WaitingAlert
import kotlin.math.roundToInt

/** What's on screen right now, as far as the island cares. */
data class IslandScene(
    /** The launcher is in front (any page, drawer or panel). */
    val launcherVisible: Boolean = false,
    /** The Home page itself is showing, with its pill and dock uncovered. */
    val homeVisible: Boolean = false,
    /** The app in front, when known. */
    val foregroundPackage: String? = null
)

/**
 * Decides who shows what, so the same thing is never on Home and the island at once.
 */
object IslandPolicy {

    fun showMusic(settings: IslandSettings, scene: IslandScene, playerPackage: String): Boolean =
        when (settings.musicWhere) {
            IslandWhere.HOME -> false
            IslandWhere.ISLAND -> !isInFront(scene, playerPackage)
            IslandWhere.AUTO -> !scene.homeVisible && !isInFront(scene, playerPackage)
        }

    /** [homeGlowOn] is the dock's own charging glow; with that off, Home has nothing to compete with. */
    fun showCharging(settings: IslandSettings, scene: IslandScene, homeGlowOn: Boolean): Boolean =
        when (settings.chargingWhere) {
            IslandWhere.HOME -> false
            IslandWhere.ISLAND -> true
            IslandWhere.AUTO -> !(scene.homeVisible && homeGlowOn)
        }

    /** The launcher already has badges and Catch Up, and an open app shows its own messages. */
    fun showNotification(settings: IslandSettings, scene: IslandScene, packageName: String): Boolean =
        settings.notifications && packageName !in settings.mutedApps &&
            !scene.launcherVisible && !isInFront(scene, packageName)

    /** Whether an unread message stays on the island once its card has closed. */
    fun holdMessage(settings: IslandSettings, isMessage: Boolean, arrivedAtMs: Long, nowMs: Long): Boolean =
        isMessage && settings.messageMinutes >= 0 &&
            (settings.messageMinutes == 0 || nowMs - arrivedAtMs < settings.messageMinutes * 60_000L)

    /** The Home pill flashes scores itself. */
    fun showScore(settings: IslandSettings, scene: IslandScene): Boolean =
        settings.scores && !scene.homeVisible

    /**
     * The game to keep on the island: a live one that hasn't been swiped away at its current score,
     * preferring [latest], the one that last had a score.
     */
    fun liveGame(settings: IslandSettings, scene: IslandScene, games: List<TeamGame>, hidden: Set<String>, latest: String?): TeamGame? {
        if (!settings.liveScore || !showScore(settings, scene)) return null
        val live = games.filter { it.state == GameState.LIVE && scoreKey(it) !in hidden }
        return live.firstOrNull { it.eventId == latest } ?: live.firstOrNull()
    }

    fun scoreKey(game: TeamGame): String = "${game.eventId} ${game.teamScore}-${game.opponentScore}"

    /** 0-100 for a volume step, counting from the stream's quietest setting. */
    fun volumePercent(level: Int, min: Int, max: Int): Int =
        if (max <= min) 0 else ((level - min) * 100f / (max - min)).roundToInt().coerceIn(0, 100)

    /**
     * Whether a volume button press is the island's to handle. Anything out of the ordinary goes
     * to Android untouched: calls, casting, the camera's shutter, or when the island can't be seen.
     */
    fun takesVolumeKeys(
        settings: IslandSettings,
        scene: IslandScene,
        islandVisible: Boolean,
        inCall: Boolean,
        casting: Boolean
    ): Boolean = settings.enabled && settings.volume && settings.replaceVolumeSlider &&
        islandVisible && !inCall && !casting &&
        (scene.launcherVisible || scene.foregroundPackage?.contains("camera", ignoreCase = true) != true)

    private fun isInFront(scene: IslandScene, packageName: String): Boolean =
        !scene.launcherVisible && scene.foregroundPackage == packageName

    /** Home's own player steps aside only when the island is really there to show it. */
    fun homeShowsMusic(settings: IslandSettings, islandRunning: Boolean): Boolean =
        !(settings.enabled && islandRunning && settings.musicWhere == IslandWhere.ISLAND)

    fun homeShowsCharging(settings: IslandSettings, islandRunning: Boolean): Boolean =
        !(settings.enabled && islandRunning && settings.chargingWhere == IslandWhere.ISLAND)

    /** Home shows none of these itself, so they stay up there too; only the app's own screen replaces them. */
    fun showLive(settings: IslandSettings, scene: IslandScene, kind: LiveKind, packageName: String): Boolean =
        packageName !in settings.mutedApps && !isInFront(scene, packageName) && when (kind) {
            LiveKind.CALL -> settings.liveCalls
            LiveKind.NAVIGATION -> settings.liveNavigation
            LiveKind.TIMER -> settings.liveTimers
            LiveKind.PROGRESS -> settings.liveProgress
            LiveKind.OTHER -> settings.liveOther
        }

    /** Hand-picked color first, then the one message color, then the app's own glow. */
    fun alertColor(settings: IslandSettings, packageName: String, isMessage: Boolean, appGlow: Int): Int =
        settings.appColors[packageName] ?: if (isMessage) settings.messageColorArgb else appGlow

    /**
     * The alert the always-on light stands for, or null for no light. Only things that arrived
     * since the phone was last in use count, so old unread mail doesn't keep it lit forever.
     */
    fun aodAlert(
        settings: IslandSettings,
        waiting: List<WaitingAlert>,
        awaySinceMs: Long,
        nowMs: Long,
        doNotDisturb: Boolean
    ): WaitingAlert? {
        if (!settings.enabled || !settings.aodLight || doNotDisturb) return null
        val fresh = waiting.filter { alert ->
            alert.packageName !in settings.mutedApps &&
                (alert.isMessage || settings.aodAllAlerts) &&
                alert.postedAtMs >= awaySinceMs &&
                (settings.aodMinutes <= 0 || nowMs - alert.postedAtMs < settings.aodMinutes * 60_000L)
        }
        // A message outranks anything else that is waiting.
        return fresh.filter { it.isMessage }.maxByOrNull { it.postedAtMs } ?: fresh.maxByOrNull { it.postedAtMs }
    }

    /** True while a favorite team is playing, or should have kicked off by now. */
    fun shouldPollScores(games: List<TeamGame>, nowMs: Long): Boolean = games.any {
        it.state == GameState.LIVE ||
            (it.state == GameState.UPCOMING && nowMs - it.startMs in 0L..5L * 3_600_000L)
    }
}

/** Remembers live scores and reports the games where a favorite team just scored. */
class ScoreWatcher {
    private data class Seen(val score: Int, val atMs: Long)

    private val last = mutableMapOf<String, Seen>()

    fun update(games: List<TeamGame>, nowMs: Long): List<TeamGame> {
        val scored = mutableListOf<TeamGame>()
        for (game in games) {
            if (game.state != GameState.LIVE) continue
            val score = game.teamScore.toIntOrNull() ?: continue
            val key = "${game.eventId}_${game.team.teamId}"
            val before = last[key]
            // After a long gap the points are old news, not a play that just happened.
            if (before != null && score > before.score && nowMs - before.atMs < STALE_MS) scored += game
            last[key] = Seen(score, nowMs)
        }
        return scored
    }

    private companion object {
        const val STALE_MS = 5 * 60_000L
    }
}
