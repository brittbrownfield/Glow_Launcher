package com.glowlauncher.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.glowlauncher.model.NowPlayingState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class GlowNotificationService : NotificationListenerService() {

    private var mediaSessionManager: MediaSessionManager? = null
    private val trackedControllers = mutableListOf<Pair<MediaController, MediaController.Callback>>()

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        attachAllMediaControllers(controllers.orEmpty())
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnectedFlow.value = true
        refreshUnreadCounts()
        startMediaSessionTracking()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnectedFlow.value = false
        stopMediaSessionTracking()
        _unreadCountsFlow.value = emptyMap()
        _nowPlayingFlow.value = null
    }

    override fun onDestroy() {
        stopMediaSessionTracking()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshUnreadCounts()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshUnreadCounts()
    }

    private fun refreshUnreadCounts() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val counts = mutableMapOf<String, Int>()
        for (sbn in active) {
            if (sbn.isOngoing || !sbn.isClearable) continue
            val notification = sbn.notification ?: continue
            if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue
            if (notification.category == Notification.CATEGORY_TRANSPORT) continue
            val pkg = sbn.packageName ?: continue
            if (pkg == packageName) continue
            counts[pkg] = (counts[pkg] ?: 0) + 1
        }
        _unreadCountsFlow.value = counts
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
        _nowPlayingFlow.value = NowPlayingState(
            packageName = controller.packageName,
            title = title,
            artist = artist,
            isPlaying = isPlaying
        )
    }

    companion object {
        private val _unreadCountsFlow = MutableStateFlow<Map<String, Int>>(emptyMap())
        val unreadCountsFlow: StateFlow<Map<String, Int>> = _unreadCountsFlow.asStateFlow()

        private val _nowPlayingFlow = MutableStateFlow<NowPlayingState?>(null)
        val nowPlayingFlow: StateFlow<NowPlayingState?> = _nowPlayingFlow.asStateFlow()

        private val _isConnectedFlow = MutableStateFlow(false)
        val isConnectedFlow: StateFlow<Boolean> = _isConnectedFlow.asStateFlow()

        @Volatile
        private var currentControllerRef: MediaController? = null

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
