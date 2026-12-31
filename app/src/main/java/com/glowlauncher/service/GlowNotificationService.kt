package com.glowlauncher.service

import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.glowlauncher.data.catchup.CatchUpDigestStore
import com.glowlauncher.domain.CatchUpClassifier
import com.glowlauncher.model.CatchUpCategory
import com.glowlauncher.model.CatchUpItem
import com.glowlauncher.model.IncomingAlert
import com.glowlauncher.model.LiveActivity
import com.glowlauncher.model.WaitingAlert
import com.glowlauncher.model.NowPlayingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class GlowNotificationService : NotificationListenerService() {

    private val liveReader by lazy { LiveActivityReader(this) }
    private var mediaSessionManager: MediaSessionManager? = null
    /** Keys in the shade as of the last refresh, to tell new alerts from updates. */
    @Volatile private var activeKeys: Set<String> = emptySet()
    private val trackedControllers = mutableListOf<Pair<MediaController, MediaController.Callback>>()

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        attachAllMediaControllers(controllers.orEmpty())
    }

    override fun onCreate() {
        super.onCreate()
        ensureStoreInitialized(applicationContext)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        ensureStoreInitialized(applicationContext)
        _isConnectedFlow.value = true
        serviceRef = java.lang.ref.WeakReference(this)
        refreshActiveNotifications()
        startMediaSessionTracking()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnectedFlow.value = false
        stopMediaSessionTracking()
        _unreadCountsFlow.value = emptyMap()
        _waitingFlow.value = emptyList()
        _liveFlow.value = emptyList()
        _nowPlayingFlow.value = null
    }

    override fun onDestroy() {
        stopMediaSessionTracking()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null) {
            ingestStatusBarNotification(sbn)
            publishIncoming(sbn)
        }
        refreshUnreadCounts()
        refreshLive()
    }

    /** Tells the island about a new alert, unless it's silent, noise, or just an update. */
    private fun publishIncoming(sbn: StatusBarNotification) {
        if (!isEligibleNotification(sbn)) return
        val notification = sbn.notification ?: return
        val key = sbn.key ?: return
        val quietUpdate = key in activeKeys && (notification.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0
        if (quietUpdate) return
        val r = NotificationListenerService.Ranking()
        val ranking = runCatching { currentRanking }.getOrNull()
        if (ranking != null && ranking.getRanking(key, r)) {
            if (r.isAmbient || r.importance <= android.app.NotificationManager.IMPORTANCE_LOW) return
            // Do Not Disturb is holding this one back.
            if (!r.matchesInterruptionFilter() && !com.glowlauncher.island.IslandHost.silencedHere) return
        }
        // Replying from the shade re-posts the chat with your own message last.
        val style = messagingStyle(notification)
        if (style != null && style.messages.lastOrNull()?.let { it.person == null } == true) return
        val item = _catchUpItemsFlow.value.lastOrNull { it.notificationKey == key && it.timestampMs == sbn.postTime } ?: return
        if (item.isNoise || item.isCaughtUp) return
        _incomingFlow.tryEmit(IncomingAlert(item, isMessage(notification)))
    }

    private fun messagingStyle(notification: Notification): NotificationCompat.MessagingStyle? = runCatching {
        NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
    }.getOrNull()

    private fun isMessage(notification: Notification): Boolean =
        notification.category == Notification.CATEGORY_MESSAGE || messagingStyle(notification) != null

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshUnreadCounts()
        refreshLive()
        sbn?.key?.let { key ->
            pendingIntents.remove(key)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?, reason: Int) {
        onNotificationRemoved(sbn)
        // Swiped away, tapped, "Clear all", or the app withdrew it because it was read there:
        // either way it's handled, so it shouldn't sit in Catch Up as new.
        val handled = reason == REASON_CANCEL || reason == REASON_CANCEL_ALL || reason == REASON_CLICK ||
            reason == REASON_APP_CANCEL || reason == REASON_APP_CANCEL_ALL || reason == REASON_GROUP_SUMMARY_CANCELED
        val key = sbn?.key ?: return
        if (handled) markReadByNotificationKey(key)
    }

    private fun refreshActiveNotifications() {
        val active = runCatching { activeNotifications }.getOrNull().orEmpty()
        for (sbn in active) {
            ingestStatusBarNotification(sbn)
        }
        refreshUnreadCounts()
        refreshLive()
    }

    private fun refreshLive() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        _liveFlow.value = liveReader.read(active)
        _bubbleAppsFlow.value = liveReader.bubbleApps.toSet()
    }

    internal fun refreshUnreadCounts() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val ranking = runCatching { currentRanking }.getOrNull()
        val items = _catchUpItemsFlow.value.associateBy { it.id }
        val counts = mutableMapOf<String, Int>()
        val r = NotificationListenerService.Ranking()
        activeKeys = active.mapNotNull { it.key }.toSet()
        val waiting = mutableListOf<WaitingAlert>()
        for (sbn in active) {
            if (!isEligibleNotification(sbn)) continue
            val pkg = sbn.packageName ?: continue
            // Badges match Catch Up: skip silent/minimized notifications, apps with dots
            // turned off, and anything read, dismissed or treated as noise in Catch Up.
            if (ranking != null && ranking.getRanking(sbn.key, r)) {
                if (!r.canShowBadge() || r.isAmbient || r.importance <= android.app.NotificationManager.IMPORTANCE_LOW) continue
            }
            val id = "${sbn.key ?: "${pkg}_${sbn.id}"}_${sbn.postTime}"
            if (isDismissed(id)) continue
            val item = items[id]
            if (item != null && (item.isCaughtUp || item.isNoise)) continue
            counts[pkg] = (counts[pkg] ?: 0) + 1
            waiting += WaitingAlert(pkg, sbn.notification?.let(::isMessage) == true, sbn.postTime, sbn.key.orEmpty())
        }
        _unreadCountsFlow.value = counts
        _waitingFlow.value = waiting
    }

    private fun isEligibleNotification(sbn: StatusBarNotification): Boolean {
        if (sbn.isOngoing || !sbn.isClearable) return false
        val notification = sbn.notification ?: return false
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return false
        if (notification.category == Notification.CATEGORY_TRANSPORT) return false
        val pkg = sbn.packageName ?: return false
        if (pkg == packageName) return false
        return true
    }

    private fun ingestStatusBarNotification(sbn: StatusBarNotification) {
        if (!isEligibleNotification(sbn)) return
        val notification = sbn.notification ?: return
        val pkg = sbn.packageName ?: return
        val extras = notification.extras ?: return

        val title = (
            extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
                ?: extras.getCharSequence(Notification.EXTRA_TITLE)
                ?: ""
            ).toString().trim().take(160)

        // Chat apps (Teams, Messages, WhatsApp) keep the real text in MessagingStyle; their plain
        // text is often filler such as "Card" or "Online".
        val lastMessage = runCatching {
            NotificationCompat.MessagingStyle
                .extractMessagingStyleFromNotification(notification)
                ?.messages
                ?.lastOrNull()
        }.getOrNull()
        val sender = lastMessage?.person?.name?.toString()?.trim().orEmpty()
        val messageText = lastMessage?.text?.toString()?.trim().orEmpty()

        val plainBody = CatchUpClassifier.cleanBody(
            (
                extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                    ?: extras.getCharSequence(Notification.EXTRA_TEXT)
                    ?: extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
                    ?: ""
                ).toString()
        )
        val chatBody = CatchUpClassifier.cleanBody(messageText)
        val body = when {
            chatBody.isNotEmpty() && sender.isNotEmpty() && !title.equals(sender, ignoreCase = true) ->
                "$sender: $chatBody"
            chatBody.isNotEmpty() -> chatBody
            plainBody.isNotEmpty() -> plainBody
            sender.isNotEmpty() && !title.equals(sender, ignoreCase = true) -> "From $sender"
            else -> ""
        }.take(400)

        if (title.isEmpty() && body.isEmpty()) return

        val appLabel = resolveAppLabel(pkg)
        val notifKey = sbn.key ?: "${pkg}_${sbn.id}"

        val nowMs = System.currentTimeMillis()
        val postedAt = sbn.postTime.takeIf { it > 0L } ?: nowMs
        val category = CatchUpClassifier.classify(pkg, categoryOverridesRef)
        if (isDismissed("${notifKey}_${postedAt}")) return
        val item = CatchUpItem(
            id = "${notifKey}_${postedAt}",
            notificationKey = notifKey,
            packageName = pkg,
            appLabel = appLabel,
            title = title.ifEmpty { appLabel },
            body = body,
            timestampMs = postedAt,
            category = category,
            isCaughtUp = false,
            isNoise = CatchUpClassifier.isNoise(
                packageName = pkg,
                title = title,
                body = body,
                androidCategory = notification.category,
                channelId = notification.channelId
            )
        )

        synchronized(digestLock) {
            val next = CatchUpClassifier.upsertAndPrune(
                existing = _catchUpItemsFlow.value,
                incoming = item,
                nowMs = nowMs
            )
            _catchUpItemsFlow.value = next

            notification.contentIntent?.let { pi ->
                pendingIntents[notifKey] = pi
                if (pendingIntents.size > 120) {
                    val activeKeys = next.map { it.notificationKey }.toSet()
                    pendingIntents.keys.retainAll(activeKeys)
                }
            }
        }
        requestPersist()
    }

    private fun resolveAppLabel(pkg: String): String {
        return appLabelCache.getOrPut(pkg) {
            runCatching {
                val appInfo = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(appInfo).toString().trim()
            }.getOrNull().orEmpty().ifEmpty { pkg.substringAfterLast('.') }
        }
    }

    private fun startMediaSessionTracking() {
        runCatching {
            val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
            mediaSessionManager = manager
            val component = ComponentName(this, GlowNotificationService::class.java)
            manager.addOnActiveSessionsChangedListener(sessionsListener, component)
            attachAllMediaControllers(manager.getActiveSessions(component))
        }
    }

    private fun stopMediaSessionTracking() {
        runCatching {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
            trackedControllers.forEach { (controller, callback) ->
                runCatching { controller.unregisterCallback(callback) }
            }
        }
        trackedControllers.clear()
        currentControllerRef = null
    }

    private fun attachAllMediaControllers(controllers: List<MediaController>) {
        trackedControllers.forEach { (controller, callback) ->
            runCatching { controller.unregisterCallback(callback) }
        }
        trackedControllers.clear()

        for (controller in controllers) {
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = selectAndPublishPrimary()
                override fun onMetadataChanged(metadata: MediaMetadata?) = selectAndPublishPrimary()
            }
            runCatching {
                controller.registerCallback(cb)
                trackedControllers += controller to cb
            }
        }
        selectAndPublishPrimary()
    }

    private fun selectAndPublishPrimary() {
        val controllers = trackedControllers.map { it.first }
        val primary = controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PAUSED
        }
        currentControllerRef = primary
        publishNowPlaying(primary)
    }

    private fun publishNowPlaying(controller: MediaController?) {
        if (controller == null) {
            _nowPlayingFlow.value = null
            return
        }
        val state = controller.playbackState?.state
        val isPlaying = state == PlaybackState.STATE_PLAYING
        val isPaused = state == PlaybackState.STATE_PAUSED
        if (!isPlaying && !isPaused) {
            _nowPlayingFlow.value = null
            return
        }
        val metadata = controller.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.trim().orEmpty()
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty().trim()
        if (title.isEmpty()) {
            _nowPlayingFlow.value = null
            return
        }
        val previous = _nowPlayingFlow.value
        // Re-use the decoded art when only play/pause changed.
        val sameTrack = previous != null && previous.packageName == controller.packageName &&
            previous.title == title && previous.artist == artist
        val art = if (sameTrack && previous?.art != null) previous.art else loadArt(metadata)
        _nowPlayingFlow.value = NowPlayingState(
            packageName = controller.packageName,
            title = title,
            artist = artist,
            isPlaying = isPlaying,
            art = art,
            artColor = if (sameTrack && previous?.art === art) previous?.artColor else art?.let(::vividColor),
            durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L,
            positionMs = controller.playbackState?.position?.coerceAtLeast(0L) ?: 0L,
            positionAtMs = controller.playbackState?.lastPositionUpdateTime ?: android.os.SystemClock.elapsedRealtime(),
            speed = controller.playbackState?.playbackSpeed?.takeIf { it > 0f } ?: 1f
        )
    }

    /** Art straight from the session, or from a local content:// URI the app points to. */
    private fun loadArt(metadata: MediaMetadata?): Bitmap? {
        if (metadata == null) return null
        val direct = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val bitmap = direct ?: listOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
            MediaMetadata.METADATA_KEY_ART_URI,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI
        ).firstNotNullOfOrNull { key ->
            val uri = metadata.getString(key)?.takeIf { it.startsWith("content://") || it.startsWith("android.resource://") }
                ?: return@firstNotNullOfOrNull null
            runCatching {
                contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        } ?: return null
        return runCatching {
            val max = 192
            if (bitmap.width <= max && bitmap.height <= max) bitmap.copy(Bitmap.Config.ARGB_8888, false)
            else {
                val scale = max.toFloat() / maxOf(bitmap.width, bitmap.height)
                Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
            }
        }.getOrNull()
    }

    /**
     * The art's dominant color: hues are bucketed and weighted by how much of the cover they
     * fill (and how vivid they are), so a tiny bright spot can't win. Mostly black-and-white
     * covers get a neutral silver instead of borrowing the player app's color.
     */
    private fun vividColor(bitmap: Bitmap): Int? = runCatching {
        val small = Bitmap.createScaledBitmap(bitmap, 32, 32, true)
        val hsv = FloatArray(3)
        val weights = FloatArray(24)
        val satSum = FloatArray(24)
        val valSum = FloatArray(24)
        var colorful = 0
        val total = small.width * small.height
        for (x in 0 until small.width) for (y in 0 until small.height) {
            android.graphics.Color.colorToHSV(small.getPixel(x, y), hsv)
            if (hsv[1] < 0.22f || hsv[2] < 0.18f) continue
            colorful++
            val bucket = ((hsv[0] / 15f).toInt()).coerceIn(0, 23)
            val w = hsv[1] * (0.4f + hsv[2])
            weights[bucket] += w
            satSum[bucket] += hsv[1] * w
            valSum[bucket] += hsv[2] * w
        }
        if (colorful < total * 0.08f) return@runCatching NEUTRAL_ART_GLOW
        val best = weights.indices.maxBy { weights[it] }
        val w = weights[best].coerceAtLeast(0.0001f)
        val out = floatArrayOf(best * 15f + 7.5f, (satSum[best] / w).coerceAtLeast(0.6f), (valSum[best] / w).coerceAtLeast(0.88f))
        android.graphics.Color.HSVToColor(out)
    }.getOrNull()

    companion object {
        /** Glow for black-and-white album art. */
        const val NEUTRAL_ART_GLOW: Int = 0xFFCBD5E1.toInt()

        private val _unreadCountsFlow = MutableStateFlow<Map<String, Int>>(emptyMap())
        val unreadCountsFlow: StateFlow<Map<String, Int>> = _unreadCountsFlow.asStateFlow()

        /** Unread, non-silent alerts, for the always-on light. */
        private val _waitingFlow = MutableStateFlow<List<WaitingAlert>>(emptyList())
        val waitingFlow: StateFlow<List<WaitingAlert>> = _waitingFlow.asStateFlow()

        /** Calls, directions, timers and the like, most pressing first. */
        private val _liveFlow = MutableStateFlow<List<LiveActivity>>(emptyList())
        val liveFlow: StateFlow<List<LiveActivity>> = _liveFlow.asStateFlow()

        /** Apps seen putting their own live bubble in the status bar. */
        private val _bubbleAppsFlow = MutableStateFlow<Set<String>>(emptySet())
        val bubbleAppsFlow: StateFlow<Set<String>> = _bubbleAppsFlow.asStateFlow()

        private val _incomingFlow = MutableSharedFlow<IncomingAlert>(extraBufferCapacity = 8)
        val incomingFlow: SharedFlow<IncomingAlert> = _incomingFlow.asSharedFlow()

        private val _nowPlayingFlow = MutableStateFlow<NowPlayingState?>(null)
        val nowPlayingFlow: StateFlow<NowPlayingState?> = _nowPlayingFlow.asStateFlow()

        private val _catchUpItemsFlow = MutableStateFlow<List<CatchUpItem>>(emptyList())
        val catchUpItemsFlow: StateFlow<List<CatchUpItem>> = _catchUpItemsFlow.asStateFlow()

        private val _isConnectedFlow = MutableStateFlow(false)
        val isConnectedFlow: StateFlow<Boolean> = _isConnectedFlow.asStateFlow()

        private val digestLock = Any()
        private val pendingIntents = ConcurrentHashMap<String, PendingIntent>()
        private val appLabelCache = ConcurrentHashMap<String, String>()

        // Single serialized conflated writer ensures disk writes never race or overwrite newer state
        private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val persistTrigger = Channel<Unit>(Channel.CONFLATED)

        @Volatile
        private var currentControllerRef: MediaController? = null
        private var serviceRef: java.lang.ref.WeakReference<GlowNotificationService>? = null

        @Volatile
        private var digestStoreRef: CatchUpDigestStore? = null

        @Volatile
        private var categoryOverridesRef: Map<String, CatchUpCategory> = emptyMap()

        init {
            persistScope.launch {
                for (signal in persistTrigger) {
                    val store = digestStoreRef ?: continue
                    val snapshot = synchronized(digestLock) { _catchUpItemsFlow.value }
                    store.save(snapshot, System.currentTimeMillis())
                }
            }
        }

        private fun requestPersist() {
            persistTrigger.trySend(Unit)
            // Read / dismissed changes clear the matching badges right away.
            serviceRef?.get()?.let { svc -> runCatching { svc.refreshUnreadCounts() } }
        }

        // Items removed from Catch Up, so re-reading the shade doesn't bring them back.
        private val dismissedIds = LinkedHashSet<String>()
        @Volatile private var dismissedPrefs: android.content.SharedPreferences? = null

        private fun loadDismissed(context: Context) {
            if (dismissedPrefs != null) return
            val prefs = context.applicationContext.getSharedPreferences("glow_catchup_dismissed", Context.MODE_PRIVATE)
            synchronized(dismissedIds) {
                dismissedIds.addAll(prefs.getString("ids", "").orEmpty().split('\n').filter { it.isNotBlank() })
            }
            dismissedPrefs = prefs
        }

        private fun isDismissed(id: String): Boolean = synchronized(dismissedIds) { id in dismissedIds }

        private fun rememberDismissed(ids: Collection<String>) {
            val snapshot = synchronized(dismissedIds) {
                dismissedIds.addAll(ids)
                while (dismissedIds.size > 600) dismissedIds.remove(dismissedIds.first())
                dismissedIds.joinToString("\n")
            }
            dismissedPrefs?.edit()?.putString("ids", snapshot)?.apply()
        }

        /** Removes items from Catch Up for good (swipe away, Clear all). */
        fun dismiss(ids: Collection<String>) {
            if (ids.isEmpty()) return
            val set = ids.toSet()
            rememberDismissed(set)
            synchronized(digestLock) {
                _catchUpItemsFlow.value = _catchUpItemsFlow.value.filterNot { it.id in set }
            }
            requestPersist()
        }

        fun markReadByNotificationKey(key: String) {
            var changed = false
            synchronized(digestLock) {
                _catchUpItemsFlow.value = _catchUpItemsFlow.value.map {
                    if (it.notificationKey == key && !it.isCaughtUp) { changed = true; it.copy(isCaughtUp = true) } else it
                }
            }
            if (changed) requestPersist()
        }

        fun ensureStoreInitialized(context: Context) {
            loadDismissed(context)
            if (digestStoreRef != null) return
            synchronized(digestLock) {
                if (digestStoreRef != null) return
                val store = CatchUpDigestStore(context.applicationContext)
                digestStoreRef = store
                persistScope.launch {
                    val loaded = store.load(System.currentTimeMillis())
                    if (loaded.isNotEmpty()) {
                        synchronized(digestLock) {
                            var merged = loaded
                            for (live in _catchUpItemsFlow.value) {
                                merged = CatchUpClassifier.upsertAndPrune(merged, live, System.currentTimeMillis())
                            }
                            _catchUpItemsFlow.value = merged
                        }
                    }
                }
            }
        }

        fun updateCategoryOverrides(overrides: Map<String, CatchUpCategory>) {
            categoryOverridesRef = overrides
            synchronized(digestLock) {
                val reclassified = _catchUpItemsFlow.value.map { item ->
                    item.copy(category = CatchUpClassifier.classify(item.packageName, overrides))
                }
                _catchUpItemsFlow.value = reclassified
            }
            requestPersist()
        }

        fun markCaughtUp(itemId: String) {
            synchronized(digestLock) {
                val next = CatchUpClassifier.markCaughtUp(_catchUpItemsFlow.value, itemId)
                _catchUpItemsFlow.value = next
            }
            requestPersist()
        }

        fun markAllCaughtUp(category: CatchUpCategory = CatchUpCategory.ALL) {
            synchronized(digestLock) {
                val next = CatchUpClassifier.markAllCaughtUp(_catchUpItemsFlow.value, category)
                _catchUpItemsFlow.value = next
            }
            requestPersist()
        }

        fun openItemOrFallback(
            context: Context,
            item: CatchUpItem,
            launchPackageFallback: (String) -> Boolean
        ): Boolean {
            val pi = pendingIntents[item.notificationKey]
            val openedViaIntent = if (pi != null) {
                runCatching {
                    val options = ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        )
                        .toBundle()
                    pi.send(context, 0, null, null, null, null, options)
                    true
                }.getOrDefault(false)
            } else {
                false
            }
            if (!openedViaIntent) {
                pendingIntents.remove(item.notificationKey)
                return launchPackageFallback(item.packageName)
            }
            return true
        }

        /** Runs a notification's own button or opens its screen, as a tap in the shade would. */
        fun sendIntent(context: Context, intent: PendingIntent): Boolean = runCatching {
            val options = ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle()
            intent.send(context, 0, null, null, null, null, options)
            true
        }.getOrDefault(false)

        /** Playing on another device (Cast), where the volume buttons mean that device. */
        fun isCasting(): Boolean = runCatching {
            currentControllerRef?.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE
        }.getOrDefault(false)

        fun skipNext() { runCatching { currentControllerRef?.transportControls?.skipToNext() } }

        fun skipPrevious() { runCatching { currentControllerRef?.transportControls?.skipToPrevious() } }

        /** Opens the player: the session's own screen if it offers one, else the app. */
        fun openPlayer(context: Context, packageName: String) {
            val pi = currentControllerRef?.sessionActivity
            val sent = pi != null && runCatching {
                val options = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle()
                pi.send(context, 0, null, null, null, null, options)
                true
            }.getOrDefault(false)
            if (!sent) {
                context.packageManager.getLaunchIntentForPackage(packageName)?.let {
                    runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
        }

        fun togglePlayPause() {
            val controller = currentControllerRef ?: return
            runCatching {
                val state = controller.playbackState?.state
                if (state == PlaybackState.STATE_PLAYING) {
                    controller.transportControls.pause()
                } else {
                    controller.transportControls.play()
                }
            }
        }

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            )
            return ServiceComponentMatcher.containsPackage(flat, context.packageName)
        }
    }
}
