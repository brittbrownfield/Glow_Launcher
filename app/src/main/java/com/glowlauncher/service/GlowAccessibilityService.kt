package com.glowlauncher.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

class GlowAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        _isEnabledFlow.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No window event scraping needed; service only expands the notification shade on user swipe.
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        instanceRef = null
        _isEnabledFlow.value = false
        return super.onUnbind(intent)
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

        fun isEnabled(context: Context): Boolean {
            if (instanceRef?.get() != null) return true
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            return enabled.contains(context.packageName)
        }
    }
}
