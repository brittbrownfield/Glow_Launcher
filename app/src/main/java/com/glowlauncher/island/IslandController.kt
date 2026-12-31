package com.glowlauncher.island

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Telephony
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import com.glowlauncher.data.prefs.GlowPreferencesRepository
import com.glowlauncher.data.sports.EspnScores
import com.glowlauncher.data.apps.IconPacks
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.domain.IslandPolicy
import com.glowlauncher.domain.IslandScene
import com.glowlauncher.domain.ScoreWatcher
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.IncomingAlert
import com.glowlauncher.model.IslandSettings
import com.glowlauncher.model.LiveAction
import com.glowlauncher.model.LiveActivity
import com.glowlauncher.model.LiveClock
import com.glowlauncher.model.LiveKind
import com.glowlauncher.model.NowPlayingState
import com.glowlauncher.model.TeamGame
import com.glowlauncher.model.WaitingAlert
import com.glowlauncher.service.GlowAccessibilityService
import com.glowlauncher.service.GlowNotificationService
import com.glowlauncher.ui.components.chargeColor
import com.glowlauncher.ui.home.teamColor
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs the island for as long as the accessibility service is on: listens for news, asks
 * [IslandPolicy] whether Home is already showing it, and hands [IslandWindow] one thing to draw.
 * Everything here runs on the main thread.
 */
class IslandController(private val service: AccessibilityService) {

    /** A short-lived item: shown for [durationMs], then gone. */
    private class Moment(
        val visual: IslandVisual,
        val durationMs: Long,
        /** Checked again on every scene change, so going Home mid-peek hides it. */
        val allowed: (IslandScene) -> Boolean,
        val onTap: () -> Unit = {}
    )

    /** A message whose card has closed but which hasn't been read. */
    private class Held(
        val visual: IslandVisual.Message,
        val packageName: String,
        /** On the clock that never jumps, [SystemClock.elapsedRealtime]. */
        val arrivedAtMs: Long,
        val open: () -> Unit,
        /** A sample from Settings: gone after a few seconds, whatever is in front. */
        val sample: Boolean = false
    ) {
        /** Seen among the phone's unread alerts, so its absence later means it was read. */
        var wasWaiting = false
    }

    private data class AppLook(val icon: Bitmap?, val glow: Int, val label: String)

    /** A fault in one alert shouldn't take the launcher and this service down with it. */
    private val onFault = CoroutineExceptionHandler { _, e ->
        Log.e("GlowIsland", "Island fault", e)
        IslandHost.setStatus("Problem: ${e.javaClass.simpleName} ${e.message.orEmpty()}".take(140))
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + onFault)
    private val power = service.getSystemService(PowerManager::class.java)
    private val keyguard = service.getSystemService(KeyguardManager::class.java)
    private val notifications = service.getSystemService(NotificationManager::class.java)
    private val alarms = service.getSystemService(AlarmManager::class.java)
    private val window = IslandWindow(service, ::onTap, ::onSwipeUp, ::onSwipeDown, ::onSlide, ::onMute, ::onTouchOutside)
    private val scores = ScoreWatcher()
    private val audio = IslandAudio(service, scope, ::onVolume, ::onRinger, ::onDevice)
    private val looks = mutableMapOf<String, AppLook>()

    private var settings = GlowSettings()
    private var loaded = false
    private var scene = IslandScene()
    private var waiting: List<WaitingAlert> = emptyList()

    private var interactive = power.isInteractive
    private var locked = keyguard.isKeyguardLocked
    private var usedSinceScreenOff = !locked
    private var unlockWatch: Job? = null
    private var awaySinceMs = System.currentTimeMillis()

    private val queue = ArrayDeque<Moment>()
    private var current: Moment? = null
    private var currentShownAt = 0L
    private var momentJob: Job? = null

    /** Unread messages by notification, newest last. */
    private val held = LinkedHashMap<String, Held>()
    private var heldJob: Job? = null

    /** Games swiped away, by [IslandPolicy.scoreKey], so the next score brings one back. */
    private val hiddenGames = mutableSetOf<String>()
    private var latestGame: String? = null
    private var sampleScore: IslandVisual.Score? = null
    private var sampleJob: Job? = null
    private var scoreJob: Job? = null
    private var lastScoreRefresh = 0L

    private var live: List<LiveActivity> = emptyList()
    /** Swiped away by hand; forgotten when the activity ends. */
    private val hiddenLive = mutableSetOf<String>()
    private var sampleLive: LiveActivity? = null

    private var music: NowPlayingState? = null
    private var pausedAt = 0L
    private var musicExpanded = false
    private var musicDismissed: String? = null
    private var collapseJob: Job? = null
    private var pauseJob: Job? = null

    private var shiftStep = 0
    private var lightAlarmAt = 0L
    private val lightAlarm = AlarmManager.OnAlarmListener { lightAlarmAt = 0L; render() }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    // Glancing at the lock screen isn't reading: keep counting from the last real use.
                    if (usedSinceScreenOff) awaySinceMs = System.currentTimeMillis()
                    usedSinceScreenOff = false
                    clearMoments()
                    musicExpanded = false
                }
                Intent.ACTION_USER_PRESENT -> restartScores()
                Intent.ACTION_TIME_TICK -> shiftStep++
                Intent.ACTION_POWER_CONNECTED -> onPlugged()
            }
            render()
        }
    }

    fun start() {
        service.registerReceiver(
            receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            },
            Context.RECEIVER_NOT_EXPORTED
        )
        scope.launch { GlowPreferencesRepository(service).settingsFlow.collect(::onSettings) }
        scope.launch { IslandHost.scene.collect { scene = it; render() } }
        scope.launch { IslandHost.previews.collect(::onPreview) }
        scope.launch { GlowNotificationService.nowPlayingFlow.collect(::onMusic) }
        scope.launch { GlowNotificationService.incomingFlow.collect(::onIncoming) }
        scope.launch {
            GlowNotificationService.waitingFlow.collect {
                waiting = it
                dropReadMessages()
                it.forEach { alert -> look(alert.packageName) }
                // The phone may be about to doze again: stay awake long enough to draw the light.
                if (!interactive && settings.island.enabled && settings.island.aodLight) holdAwakeBriefly()
                render()
            }
        }
        scope.launch { GlowNotificationService.liveFlow.collect(::onLive) }
        scope.launch { EspnScores.gamesFlow.collect(::onGames) }
        scope.launch {
            IconPacks.looks.drop(1).collect {
                val known = looks.keys.toList()
                looks.clear()
                known.forEach { look(it) }
                render()
            }
        }
        restartScores()
        audio.start()
    }

    fun stop() {
        runCatching { service.unregisterReceiver(receiver) }
        alarms.cancel(lightAlarm)
        audio.stop()
        scope.cancel()
        window.destroy()
    }

    fun onConfigurationChanged() = render()

    /** Notes which app is in front. Dialogs, keyboards and popups aren't activities, so they're skipped. */
    fun onWindowChanged(packageName: String, className: String) {
        if (!settings.island.enabled) return
        val isActivity = runCatching {
            service.packageManager.getActivityInfo(ComponentName(packageName, className), 0)
        }.isSuccess
        if (isActivity) IslandHost.setForeground(packageName)
    }

    // ---------- news ----------

    private fun onSettings(next: GlowSettings) {
        val before = settings.island
        val after = next.island
        settings = next
        val cardResized = before.maxWidthPercent != after.maxWidthPercent
        val moved = before.offsetXDp != after.offsetXDp || before.offsetYDp != after.offsetYDp ||
            before.heightAdjustDp != after.heightAdjustDp || before.widthAdjustDp != after.widthAdjustDp
        val switchedOn = !before.enabled && after.enabled
        if (switchedOn) window.reset()
        listenForVolumeKeys(after.enabled && after.volume && after.replaceVolumeSlider)
        if (!after.enabled) clearMoments()
        else if (loaded && (moved || cardResized || switchedOn)) {
            clearMoments()
            push(Moment(IslandVisual.Outline(after.messageColorArgb, card = cardResized && !moved), 2_500L, { true }))
        }
        loaded = true
        render()
    }

    private suspend fun onIncoming(alert: IncomingAlert) {
        val pkg = alert.item.packageName
        if (!canPeek() || !IslandPolicy.showNotification(settings.island, scene, pkg)) return
        val look = look(pkg)
        val island = settings.island
        val visual = IslandVisual.Message(
            title = alert.item.title,
            body = if (island.showMessageText) alert.item.body else "New from ${alert.item.appLabel}",
            icon = look.icon,
            glow = IslandPolicy.alertColor(island, pkg, alert.isMessage, look.glow),
            appLabel = look.label.ifEmpty { alert.item.appLabel }
        )
        val key = alert.item.notificationKey.orEmpty()
        val open = {
            held.remove(key)
            render()
            val opened = GlowNotificationService.openItemOrFallback(service, alert.item, ::launchPackage)
            if (opened) GlowNotificationService.markCaughtUp(alert.item.id)
        }
        val now = SystemClock.elapsedRealtime()
        if (key.isNotEmpty() && IslandPolicy.holdMessage(island, alert.isMessage, now, now)) hold(key, Held(visual, pkg, now, open))
        push(Moment(visual, 5_000L, { IslandPolicy.showNotification(settings.island, it, pkg) }, open))
    }

    // ---------- messages waiting to be read ----------

    private fun hold(key: String, message: Held) {
        // Back in as the newest.
        held.remove(key)
        held[key] = message
        while (held.size > 9) held.remove(held.keys.first())
        message.wasWaiting = waiting.any { it.key == key }
    }

    private fun dropReadMessages() {
        val unread = waiting.mapTo(HashSet()) { it.key }
        held.entries.removeAll { (key, message) ->
            if (key in unread) message.wasWaiting = true
            message.wasWaiting && key !in unread
        }
    }

    /** The messages that may show right now, newest last. */
    private fun heldNow(): List<Map.Entry<String, Held>> {
        val now = SystemClock.elapsedRealtime()
        held.entries.removeAll { (_, message) ->
            if (message.sample) now - message.arrivedAtMs >= SAMPLE_MS
            else !IslandPolicy.holdMessage(settings.island, true, message.arrivedAtMs, now)
        }
        return held.entries.filter { (_, message) ->
            message.sample || IslandPolicy.showNotification(settings.island, scene, message.packageName)
        }
    }

    private fun heldVisual(): IslandVisual? {
        val showing = heldNow()
        val newest = showing.lastOrNull()?.value ?: return null
        watchHeld()
        return newest.visual.copy(expanded = false, count = showing.size)
    }

    /** Looks again when the next one is due to go. */
    private fun watchHeld() {
        if (heldJob?.isActive == true) return
        val now = SystemClock.elapsedRealtime()
        val minutes = settings.island.messageMinutes
        val due = held.values.mapNotNull {
            when {
                it.sample -> it.arrivedAtMs + SAMPLE_MS
                minutes > 0 -> it.arrivedAtMs + minutes * 60_000L
                else -> null
            }
        }.minOrNull() ?: return
        heldJob = scope.launch { delay((due - now).coerceAtLeast(0L) + 100L); heldJob = null; render() }
    }

    /** Opens the waiting message's card again. */
    private fun reopenHeld(): Boolean {
        val message = heldNow().lastOrNull()?.value ?: return false
        pushNow(
            Moment(
                message.visual, 6_000L,
                { message.sample || IslandPolicy.showNotification(settings.island, it, message.packageName) },
                message.open
            )
        )
        return true
    }

    // ---------- calls, directions, timers, downloads ----------

    private suspend fun onLive(next: List<LiveActivity>) {
        val keys = next.mapTo(HashSet()) { it.key }
        hiddenLive.retainAll(keys)
        next.forEach { look(it.packageName) }
        live = next
        // The open card's call ended or timer finished.
        val open = current?.visual as? IslandVisual.Live
        if (open != null && open.key != SAMPLE && open.key !in keys) next() else render()
    }

    private fun liveNow(vararg kinds: LiveKind): LiveActivity? {
        sampleLive?.let { return it.takeIf { sample -> sample.kind in kinds } }
        return live.firstOrNull {
            it.kind in kinds && it.key !in hiddenLive && IslandPolicy.showLive(settings.island, scene, it.kind, it.packageName)
        }
    }

    private fun liveByKey(key: String): LiveActivity? = if (key == SAMPLE) sampleLive else live.firstOrNull { it.key == key }

    private fun liveVisual(activity: LiveActivity, expanded: Boolean): IslandVisual.Live {
        val look = looks[activity.packageName]
        val own = when (activity.kind) {
            LiveKind.CALL -> 0xFF22C55E.toInt()
            LiveKind.NAVIGATION -> 0xFF4285F4.toInt()
            LiveKind.TIMER -> 0xFFFBBF24.toInt()
            LiveKind.PROGRESS -> VOLUME_GLOW
            LiveKind.OTHER -> look?.glow ?: VOLUME_GLOW
        }
        return IslandVisual.Live(
            key = activity.key,
            kind = activity.kind,
            title = activity.title,
            text = activity.text,
            value = activity.value,
            clock = activity.clock,
            progress = activity.progress,
            icon = activity.icon ?: look?.icon?.takeIf { activity.kind == LiveKind.OTHER },
            glow = IslandPolicy.alertColor(settings.island, activity.packageName, false, own),
            appLabel = look?.label.orEmpty().ifEmpty { if (activity.key == SAMPLE) "Sample" else "" },
            actions = activity.actions.map { it.label },
            expanded = expanded
        )
    }

    private fun openLive(key: String) {
        val activity = liveByKey(key) ?: return
        pushNow(
            Moment(
                liveVisual(activity, expanded = true), 7_000L,
                { key == SAMPLE || IslandPolicy.showLive(settings.island, it, activity.kind, activity.packageName) }
            )
        )
    }

    private fun onLiveTap(key: String, button: IslandButton) {
        val activity = liveByKey(key)
        val action = when (button) {
            IslandButton.ACTION_1 -> activity?.actions?.getOrNull(0)
            IslandButton.ACTION_2 -> activity?.actions?.getOrNull(1)
            IslandButton.ACTION_3 -> activity?.actions?.getOrNull(2)
            else -> null
        }
        if (action != null) {
            action.intent?.let { GlowNotificationService.sendIntent(service, it) }
            // Stay open to show what the button changed.
            openLive(key)
            return
        }
        next()
        if (activity == null || key == SAMPLE) return
        val opened = activity.open?.let { GlowNotificationService.sendIntent(service, it) } == true
        if (!opened) launchPackage(activity.packageName)
    }

    private fun sampleOf(kind: IslandPreview): LiveActivity? {
        val now = SystemClock.elapsedRealtime()
        fun buttons(vararg labels: String) = labels.map { LiveAction(it, null) }
        return when (kind) {
            IslandPreview.CALL -> LiveActivity(SAMPLE, "", LiveKind.CALL, "Alex", "Ongoing call", clock = LiveClock(now - 83_000L, false), actions = buttons("Mute", "Speaker", "Hang up"))
            IslandPreview.NAVIGATION -> LiveActivity(SAMPLE, "", LiveKind.NAVIGATION, "0.2 mi", "Turn right onto Main St", value = "0.2 mi", actions = buttons("Exit navigation"))
            IslandPreview.TIMER -> LiveActivity(SAMPLE, "", LiveKind.TIMER, "Timer", "", clock = LiveClock(now + 299_000L, true), actions = buttons("Pause", "Add 1 min"))
            IslandPreview.PROGRESS -> LiveActivity(SAMPLE, "", LiveKind.PROGRESS, "Vacation video.mp4", "Downloading", value = "64%", progress = 0.64f, actions = buttons("Cancel"))
            IslandPreview.RIDE -> LiveActivity(SAMPLE, "", LiveKind.OTHER, "Your driver is 4 min away", "White Toyota Camry", value = "4 min", progress = 0.6f)
            else -> null
        }
    }

    // ---------- what the island settles on ----------

    /** The slim item the island goes back to between alerts, most pressing first. */
    private fun settled(): IslandVisual? {
        if (musicExpanded) return null
        return liveNow(LiveKind.CALL, LiveKind.NAVIGATION)?.let { liveVisual(it, expanded = false) }
            ?: heldVisual()
            ?: liveNow(LiveKind.TIMER)?.let { liveVisual(it, expanded = false) }
            ?: sampleScore?.copy(expanded = false, status = "")
            ?: liveGame()?.let { scoreVisual(it, expanded = false) }
            ?: liveNow(LiveKind.OTHER, LiveKind.PROGRESS)?.let { liveVisual(it, expanded = false) }
    }

    /** [settled], but only while nothing is showing in front of it. */
    private fun inView(): IslandVisual? = if (current?.takeIf { it.allowed(scene) } != null) null else settled()

    /** Opens the slim item up. False when there isn't one. */
    private fun openSettled(): Boolean {
        when (val visual = inView()) {
            is IslandVisual.Message -> reopenHeld()
            is IslandVisual.Score -> openScore()
            is IslandVisual.Live -> openLive(visual.key)
            else -> return false
        }
        return true
    }

    /** Puts the slim item away, to show whatever is behind it. False when there isn't one. */
    private fun dismissSettled(): Boolean {
        when (val visual = inView()) {
            is IslandVisual.Message -> { heldNow().map { it.key }.forEach(held::remove); render() }
            is IslandVisual.Score -> hideScore()
            is IslandVisual.Live -> {
                if (visual.key == SAMPLE) sampleLive = null else hiddenLive += visual.key
                render()
            }
            else -> return false
        }
        return true
    }

    private fun onPlugged() {
        val homeGlow = settings.chargingGlow
        if (!canPeek() || !IslandPolicy.showCharging(settings.island, scene, homeGlow)) return
        push(
            Moment(chargingVisual(), 4_000L, { IslandPolicy.showCharging(settings.island, it, homeGlow) })
        )
    }

    private fun chargingVisual(): IslandVisual.Charging {
        val percent = service.getSystemService(BatteryManager::class.java)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: 0
        return IslandVisual.Charging(percent, chargeColor(percent / 100f).toArgb())
    }

    private fun onGames(games: List<TeamGame>) {
        val scored = scores.update(games, System.currentTimeMillis())
        scored.lastOrNull()?.let { latestGame = it.eventId }
        if (canPeek() && IslandPolicy.showScore(settings.island, scene)) scored.forEach { game ->
            push(Moment(scoreVisual(game, expanded = true), 7_000L, { IslandPolicy.showScore(settings.island, it) }, { openGame(game) }))
        }
        render()
    }

    private fun scoreVisual(game: TeamGame, expanded: Boolean) = IslandVisual.Score(
        team = game.team.abbreviation.ifEmpty { game.team.name },
        teamScore = game.teamScore,
        opponent = game.opponentAbbreviation,
        opponentScore = game.opponentScore,
        status = if (expanded) game.statusDetail else "",
        glow = teamColor(game.team.colorHex).toArgb(),
        expanded = expanded
    )

    private fun openGame(game: TeamGame) = openUrl(game.linkUrl.ifEmpty { "https://www.espn.com/" })

    private fun liveGame(): TeamGame? =
        IslandPolicy.liveGame(settings.island, scene, EspnScores.gamesFlow.value, hiddenGames, latestGame)

    /** Opens the slim score up to see the clock; another tap goes to the game. */
    private fun openScore() {
        val sample = sampleScore
        if (sample != null) {
            pushNow(Moment(sample, 5_000L, { true }))
            return
        }
        val game = liveGame() ?: return
        pushNow(Moment(scoreVisual(game, expanded = true), 6_000L, { IslandPolicy.showScore(settings.island, it) }, { openGame(game) }))
    }

    private fun hideScore() {
        if (sampleScore != null) sampleScore = null
        else liveGame()?.let { hiddenGames += IslandPolicy.scoreKey(it) }
        render()
    }

    /** Checks scores now instead of at the next half minute: after an unlock they may be old. */
    private fun restartScores() {
        scoreJob?.cancel()
        scoreJob = scope.launch { pollScores() }
    }

    /**
     * The launcher refreshes scores while it's open. Behind other apps this takes over, every
     * minute during a favorite team's game and otherwise just often enough to know when one starts.
     */
    private suspend fun pollScores() {
        while (true) {
            val island = settings.island
            if (island.enabled && island.scores && settings.favoriteTeams.isNotEmpty() && interactive && !locked) {
                val gap = if (IslandPolicy.shouldPollScores(EspnScores.gamesFlow.value, System.currentTimeMillis())) 60_000L
                else 45 * 60_000L
                val now = SystemClock.elapsedRealtime()
                if (!scene.launcherVisible && (lastScoreRefresh == 0L || now - lastScoreRefresh >= gap)) {
                    lastScoreRefresh = now
                    runCatching { EspnScores.refresh(settings.favoriteTeams) }
                }
                onGames(EspnScores.gamesFlow.value)
            }
            delay(30_000L)
        }
    }

    private fun onVolume(stream: VolumeStream, percent: Int) {
        if (current?.visual is IslandVisual.Mixer) {
            refreshMixer()
            return
        }
        // Notifications follow the ringer around; only the open card needs to know.
        if (stream == VolumeStream.NOTIFICATION || !canPeek() || !settings.island.volume) return
        // The bar moves in place while it's up, and cuts in front of anything else.
        pushNow(Moment(IslandVisual.Volume(stream, percent, if (stream == VolumeStream.MEDIA) volumeGlow() else VOLUME_GLOW), 2_500L, { settings.island.volume }))
    }

    private fun onDevice(name: String, connected: Boolean, battery: Int?) {
        if (!canPeek() || !settings.island.bluetooth) return
        val detail = if (connected) "Connected" else "Disconnected"
        val moment = Moment(
            IslandVisual.Device(name, detail, if (connected) BLUETOOTH_GLOW else 0xFF94A3B8.toInt(), battery.takeIf { connected }),
            if (connected) 4_000L else 2_500L,
            { settings.island.bluetooth }
        )
        val showing = current?.visual
        if (showing is IslandVisual.Volume || (showing is IslandVisual.Device && showing.name == name)) {
            current = null
            pushNow(moment)
        } else push(moment)
    }

    /** Returns true when the island dealt with the button and Android shouldn't. */
    fun onKey(event: KeyEvent): Boolean = audio.onKey(event) {
        IslandPolicy.takesVolumeKeys(
            settings.island, scene,
            islandVisible = canPeek() && window.isPortrait,
            inCall = audio.inCall,
            casting = GlowNotificationService.isCasting()
        )
    }

    /** Buttons are only routed here while the slider replacement is on. */
    private fun listenForVolumeKeys(on: Boolean) {
        val info = service.serviceInfo ?: return
        val flag = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        val flags = if (on) info.flags or flag else info.flags and flag.inv()
        if (flags != info.flags) {
            info.flags = flags
            service.serviceInfo = info
        }
    }

    private suspend fun onMusic(next: NowPlayingState?) {
        val before = music
        music = next
        if (next?.title != before?.title) musicDismissed = null
        if (next == null) musicExpanded = false
        if (next != null && !next.isPlaying && before?.isPlaying == true) {
            // Leave a moment to press play again before it slips away.
            pausedAt = SystemClock.elapsedRealtime()
            pauseJob?.cancel()
            pauseJob = scope.launch { delay(PAUSED_LINGER_MS + 100L); render() }
        }
        render()
        if (next != null && next.packageName !in looks) {
            look(next.packageName)
            render()
        }
    }

    private suspend fun onPreview(kind: IslandPreview) {
        if (!settings.island.enabled) return
        val island = settings.island
        val visual = when (kind) {
            IslandPreview.MESSAGE -> {
                val app = Telephony.Sms.getDefaultSmsPackage(service)?.let { look(it) }
                IslandVisual.Message(
                    title = "Alex",
                    body = if (island.showMessageText) "On my way, see you in ten! Want me to pick anything up?" else "New from Messages",
                    icon = app?.icon, glow = island.messageColorArgb, appLabel = app?.label ?: "Messages"
                )
            }
            IslandPreview.SCORE -> {
                val team = settings.favoriteTeams.firstOrNull()
                IslandVisual.Score(
                    team?.abbreviation?.ifEmpty { null } ?: "HOME", "21", "PHI", "17", "4:12 - 3rd",
                    teamColor(team?.colorHex ?: "2563EB").toArgb()
                )
            }
            IslandPreview.CHARGING -> chargingVisual()
            IslandPreview.MUSIC -> {
                val np = music ?: NowPlayingState("", "Song title", "Artist", isPlaying = true, positionAtMs = SystemClock.elapsedRealtime())
                IslandVisual.Music(np, expanded = true, glow = np.artColor ?: 0xFF8B5CFF.toInt(), looks[np.packageName]?.label.orEmpty())
            }
            IslandPreview.VOLUME -> IslandVisual.Volume(VolumeStream.MEDIA, audio.mediaPercent(), volumeGlow())
            IslandPreview.BLUETOOTH -> IslandVisual.Device("Headphones", "Connected", BLUETOOTH_GLOW, battery = 80)
            IslandPreview.LIGHT -> light(island.messageColorArgb)
            IslandPreview.CALL, IslandPreview.NAVIGATION, IslandPreview.TIMER, IslandPreview.PROGRESS, IslandPreview.RIDE -> null
        }
        clearMoments()
        held.remove(SAMPLE)
        sampleJob?.cancel()
        sampleScore = (visual as? IslandVisual.Score)?.takeIf { island.liveScore }
        sampleLive = sampleOf(kind)
        if (sampleScore != null || sampleLive != null) sampleJob = scope.launch {
            delay(SAMPLE_MS)
            sampleScore = null
            sampleLive = null
            render()
        }
        if (visual == null) {
            render()
            return
        }
        if (visual is IslandVisual.Message && island.messageMinutes >= 0) {
            hold(SAMPLE, Held(visual, "", SystemClock.elapsedRealtime(), { held.remove(SAMPLE); render() }, sample = true))
        }
        push(Moment(visual, 4_500L, { true }, onTap = {
            if (kind == IslandPreview.MUSIC && music != null) expandMusic()
            if (held.remove(SAMPLE) != null) render()
        }))
    }

    // ---------- queue ----------

    private fun canPeek(): Boolean {
        readPhoneState()
        return settings.island.enabled && interactive && !locked
    }

    /**
     * Asks the phone directly instead of trusting broadcasts: with a fingerprint unlock,
     * "unlocked" can arrive before "screen on" and while the lock screen is still going away.
     */
    private fun readPhoneState() {
        interactive = power.isInteractive
        locked = keyguard.isKeyguardLocked
        if (interactive && !locked) usedSinceScreenOff = true
        if (interactive && locked && unlockWatch?.isActive != true) {
            unlockWatch = scope.launch {
                while (interactive && locked) {
                    delay(500L)
                    interactive = power.isInteractive
                    locked = keyguard.isKeyguardLocked
                }
                unlockWatch = null
                render()
            }
        }
    }

    private fun push(moment: Moment) {
        queue.addLast(moment)
        while (queue.size > 3) queue.removeFirst()
        val showing = current
        if (showing == null) next()
        // News waits while someone is setting the volume.
        else if (showing.visual !is IslandVisual.Mixer) {
            // Give what's up a fair look before the next one takes over.
            val left = currentShownAt + 1_800L - SystemClock.elapsedRealtime()
            scheduleNext(left.coerceIn(0L, showing.durationMs))
        }
    }

    /** Shows [moment] at once. Same kind: updates in place. Otherwise what was up waits its turn. */
    private fun pushNow(moment: Moment) {
        val showing = current
        if (showing != null && showing.visual::class != moment.visual::class) queue.addFirst(showing)
        current = moment
        currentShownAt = SystemClock.elapsedRealtime()
        scheduleNext(moment.durationMs)
        render()
    }

    private fun next() {
        momentJob?.cancel()
        current = queue.removeFirstOrNull()
        currentShownAt = SystemClock.elapsedRealtime()
        current?.let { scheduleNext(if (queue.isEmpty()) it.durationMs else 1_800L) }
        render()
    }

    private fun scheduleNext(delayMs: Long) {
        momentJob?.cancel()
        momentJob = scope.launch { delay(delayMs); momentJob = null; next() }
    }

    private fun clearMoments() {
        momentJob?.cancel()
        momentJob = null
        queue.clear()
        current = null
    }

    // ---------- touch ----------

    private fun onTap(button: IslandButton) {
        val moment = current?.takeIf { it.allowed(scene) }
        if (moment?.visual is IslandVisual.Volume) {
            openMixer()
            return
        }
        if (moment?.visual is IslandVisual.Mixer) {
            // A near miss between sliders shouldn't shut the card; tapping outside it does.
            when (button) {
                IslandButton.SETTINGS -> {
                    next()
                    audio.openSoundSettings()
                }
                IslandButton.RING -> onRingerPicked(Ringer.RING)
                IslandButton.VIBRATE -> onRingerPicked(Ringer.VIBRATE)
                IslandButton.SILENT -> onRingerPicked(Ringer.SILENT)
                else -> refreshMixer()
            }
            return
        }
        (moment?.visual as? IslandVisual.Live)?.let {
            onLiveTap(it.key, button)
            return
        }
        if (moment != null) {
            clearMoments()
            render()
            moment.onTap()
            return
        }
        if (openSettled()) return
        val np = music ?: return
        if (!musicExpanded) {
            expandMusic()
            return
        }
        when (button) {
            IslandButton.PREVIOUS -> GlowNotificationService.skipPrevious()
            IslandButton.NEXT -> GlowNotificationService.skipNext()
            IslandButton.PLAY_PAUSE -> GlowNotificationService.togglePlayPause()
            else -> {
                musicExpanded = false
                render()
                GlowNotificationService.openPlayer(service, np.packageName)
                return
            }
        }
        expandMusic()
    }

    /** Every volume on one card. Anything the volume bar interrupted still gets its turn after. */
    private fun openMixer() {
        current = null
        refreshMixer()
    }

    /** Shows the levels as they really are, and keeps the card up a while longer. */
    private fun refreshMixer() =
        pushNow(Moment(IslandVisual.Mixer(audio.levels(), audio.ringer(), volumeGlow()), 6_000L, { true }))

    /** The album's color while something plays, like the player; the launcher's blue otherwise. */
    private fun volumeGlow(): Int = music?.takeIf { it.isPlaying }?.artColor ?: VOLUME_GLOW

    private fun onSlide(stream: VolumeStream, fraction: Float, finished: Boolean) {
        if (current?.visual !is IslandVisual.Mixer) return
        audio.setLevel(stream, fraction, finished)
        refreshMixer()
    }

    private fun onMute(stream: VolumeStream) {
        if (current?.visual !is IslandVisual.Mixer) return
        audio.toggleMute(stream)
        refreshMixer()
    }

    private fun onRinger() {
        if (current?.visual is IslandVisual.Mixer) refreshMixer()
    }

    private fun onRingerPicked(to: Ringer) {
        if (to == audio.ringer() || audio.setRinger(to)) {
            refreshMixer()
            return
        }
        next()
        audio.showSystemSlider()
        Toast.makeText(service, "Tap the bell on Android's slider", Toast.LENGTH_SHORT).show()
    }

    private fun onTouchOutside() {
        if (current?.visual is IslandVisual.Mixer) next()
        else if (current == null && musicExpanded) {
            musicExpanded = false
            render()
        }
    }

    private fun expandMusic() {
        musicExpanded = true
        collapseJob?.cancel()
        collapseJob = scope.launch { delay(6_000L); musicExpanded = false; render() }
        render()
    }

    private fun onSwipeUp() {
        when {
            // A message card tucks into the island first; the next swipe puts the message away.
            current != null -> next()
            musicExpanded -> { musicExpanded = false; render() }
            dismissSettled() -> Unit
            else -> { musicDismissed = music?.title; render() }
        }
    }

    private fun onSwipeDown() {
        if (current?.visual is IslandVisual.Mixer) return
        if (current?.visual is IslandVisual.Volume) openMixer()
        else if (openSettled()) return
        else if (current == null && music != null && !musicExpanded) expandMusic()
        else GlowAccessibilityService.expandNotificationShade()
    }

    // ---------- drawing ----------

    private fun render() {
        readPhoneState()
        val visual = pickVisual()
        scheduleLightTimeout(visual)
        window.show(visual, settings.island)
        IslandHost.setStatus(
            when {
                !settings.island.enabled -> "Off"
                !window.isShowing && visual != null -> "Android wouldn't let the island draw"
                !interactive || locked -> "Phone is locked"
                !window.isPortrait -> "Hidden while the phone is sideways"
                visual == null -> "Hidden until something happens"
                visual is IslandVisual.Resting -> "Running"
                else -> "Showing something now"
            }
        )
    }

    private fun pickVisual(): IslandVisual? {
        val island = settings.island
        if (!island.enabled) return null
        // Asleep or locked, the phone shows its own alerts and player; the island is only a light.
        if (!interactive || locked) {
            val alert = IslandPolicy.aodAlert(island, waiting, awaySinceMs, System.currentTimeMillis(), doNotDisturb())
                // The lit lock screen keeps the plain island; a dark screen has no use for one.
                ?: return if (interactive && island.keepVisible && window.isPortrait) IslandVisual.Resting else null
            val glow = looks[alert.packageName]?.glow ?: BrandGlowColors.selectGlowColor(alert.packageName, emptyList())
            return light(IslandPolicy.alertColor(island, alert.packageName, alert.isMessage, glow))
        }
        if (!window.isPortrait) return null
        return activeVisual(island) ?: if (island.keepVisible) IslandVisual.Resting else null
    }

    private fun activeVisual(island: IslandSettings): IslandVisual? {
        current?.takeIf { it.allowed(scene) }?.let { moment ->
            // An open live card keeps up with its app.
            val open = moment.visual as? IslandVisual.Live ?: return moment.visual
            return liveByKey(open.key)?.let { liveVisual(it, expanded = true) } ?: open
        }
        settled()?.let { return it }

        val np = music ?: return null
        val lingering = np.isPlaying || musicExpanded || SystemClock.elapsedRealtime() - pausedAt < PAUSED_LINGER_MS
        if (!lingering || musicDismissed == np.title) return null
        if (!IslandPolicy.showMusic(island, scene, np.packageName)) return null
        val glow = np.artColor ?: BrandGlowColors.selectGlowColor(np.packageName, emptyList())
        return IslandVisual.Music(np, musicExpanded, glow, looks[np.packageName]?.label.orEmpty())
    }

    private fun light(glow: Int): IslandVisual.Light {
        // Creep a pixel or two around a small square each minute so the ring can't burn in.
        val step = 1.5f * service.resources.displayMetrics.density
        val phase = if (interactive) 0 else shiftStep % 4
        return IslandVisual.Light(
            glow = glow,
            brightness = settings.island.aodBrightness,
            shiftX = if (phase == 1 || phase == 2) step else 0f,
            shiftY = if (phase >= 2) step else 0f,
            onIsland = interactive
        )
    }

    private fun doNotDisturb(): Boolean = when (notifications.currentInterruptionFilter) {
        NotificationManager.INTERRUPTION_FILTER_ALL, NotificationManager.INTERRUPTION_FILTER_UNKNOWN -> false
        NotificationManager.INTERRUPTION_FILTER_PRIORITY -> !IslandHost.silencedHere
        else -> true
    }

    /** Wakes just long enough to switch the light off when it has a time limit. */
    private fun scheduleLightTimeout(visual: IslandVisual?) {
        val minutes = settings.island.aodMinutes
        val newest = waiting.maxOfOrNull { it.postedAtMs }
        val at = if (visual is IslandVisual.Light && !interactive && minutes > 0 && newest != null)
            newest + minutes * 60_000L + 1_000L else 0L
        if (at == lightAlarmAt) return
        alarms.cancel(lightAlarm)
        lightAlarmAt = at
        if (at > System.currentTimeMillis()) {
            alarms.setWindow(AlarmManager.RTC_WAKEUP, at, 60_000L, "GlowIslandLight", lightAlarm, null)
        }
    }

    private fun holdAwakeBriefly() {
        runCatching {
            power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GlowLauncher:island").acquire(2_000L)
        }
    }

    // ---------- apps ----------

    private suspend fun look(packageName: String): AppLook = looks[packageName] ?: withContext(Dispatchers.Default) {
        val changed = IconPacks.looks.value[packageName]
        val icon = changed?.icon ?: runCatching {
            service.packageManager.getApplicationIcon(packageName).toBitmap(120, 120)
        }.getOrNull()
        val swatches = icon?.takeIf { changed == null }?.let { bitmap ->
            runCatching {
                val palette = Palette.from(bitmap).maximumColorCount(12).generate()
                listOfNotNull(
                    palette.vibrantSwatch?.rgb,
                    palette.lightVibrantSwatch?.rgb,
                    palette.dominantSwatch?.rgb,
                    palette.darkVibrantSwatch?.rgb,
                    palette.mutedSwatch?.rgb
                )
            }.getOrNull()
        }.orEmpty()
        val label = runCatching {
            val pm = service.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
        }.getOrDefault("")
        AppLook(icon, changed?.glow ?: BrandGlowColors.selectGlowColor(packageName, swatches), label)
    }.also { looks[packageName] = it }

    private fun launchPackage(packageName: String): Boolean = runCatching {
        val intent = service.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    private fun openUrl(url: String) {
        runCatching {
            service.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private companion object {
        const val SAMPLE = "sample"
        const val SAMPLE_MS = 14_000L
        const val PAUSED_LINGER_MS = 8_000L
        val VOLUME_GLOW = 0xFF38BDF8.toInt()
        val BLUETOOTH_GLOW = 0xFF60A5FA.toInt()
    }
}
