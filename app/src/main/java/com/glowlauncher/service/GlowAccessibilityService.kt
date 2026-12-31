package com.glowlauncher.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.glowlauncher.island.IslandController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

class GlowAccessibilityService : AccessibilityService() {

    private var island: IslandController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        island?.stop()
        island = IslandController(this).also { it.start() }
        instanceRef = WeakReference(this)
        _isEnabledFlow.value = true
    }

    /** Only asks which app came to the front, so the island doesn't repeat what it's showing. */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: return
        island?.onWindowChanged(pkg, cls)
    }

    /** Volume buttons only, and only while "Replace Android's slider" is on. */
    override fun onKeyEvent(event: KeyEvent?): Boolean = event != null && island?.onKey(event) == true

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        island?.onConfigurationChanged()
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        instanceRef = null
        _isEnabledFlow.value = false
        stopIsland()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopIsland()
        super.onDestroy()
    }

    private fun stopIsland() {
        island?.stop()
        island = null
    }

    companion object {
        @Volatile
        private var instanceRef: WeakReference<GlowAccessibilityService>? = null

        private val _isEnabledFlow = MutableStateFlow(false)
        val isEnabledFlow: StateFlow<Boolean> = _isEnabledFlow.asStateFlow()

        fun expandNotificationShade(): Boolean {
            val service = instanceRef?.get() ?: return false
            return service.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        }

        /** Turns the screen off like the power button. Returns false if the service isn't on. */
        fun lockScreen(): Boolean {
            val service = instanceRef?.get() ?: return false
            return service.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        }

        fun isEnabled(context: Context): Boolean {
            if (instanceRef?.get() != null) return true
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
            return ServiceComponentMatcher.containsPackage(enabled, context.packageName)
        }
    }
}
