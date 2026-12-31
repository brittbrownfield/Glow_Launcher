package com.glowlauncher.data

import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

private val Configuration.isDark get() = uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

/** Whether the phone's Dark theme is on, also while Glow is out of sight, so icons are ready on the way back. */
fun systemDarkFlow(context: Context): Flow<Boolean> = callbackFlow {
    val app = context.applicationContext
    val watcher = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) { trySend(newConfig.isDark) }
        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = Unit
    }
    app.registerComponentCallbacks(watcher)
    trySend(app.resources.configuration.isDark)
    awaitClose { app.unregisterComponentCallbacks(watcher) }
}.conflate().distinctUntilChanged()
