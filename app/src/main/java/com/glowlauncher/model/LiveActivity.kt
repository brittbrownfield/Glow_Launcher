package com.glowlauncher.model

import android.app.PendingIntent
import android.graphics.Bitmap

/** In the order they claim the island. */
enum class LiveKind { CALL, NAVIGATION, TIMER, OTHER, PROGRESS }

/** A running clock, on [android.os.SystemClock.elapsedRealtime]. */
data class LiveClock(val baseMs: Long, val countDown: Boolean, /** What a paused clock stopped at. */ val frozenMs: Long? = null) {
    val isRunning: Boolean get() = frozenMs == null

    fun millis(nowMs: Long): Long = frozenMs ?: if (countDown) baseMs - nowMs else nowMs - baseMs
}

data class LiveAction(val label: String, val intent: PendingIntent?)

/** Something an app is doing right now, read from its ongoing notification. */
data class LiveActivity(
    val key: String,
    val packageName: String,
    val kind: LiveKind,
    val title: String,
    val text: String,
    /** A few characters for the slim island: a distance, a percentage, an arrival time. */
    val value: String = "",
    val clock: LiveClock? = null,
    /** 0 to 1, or null when the app doesn't say how far along it is. */
    val progress: Float? = null,
    val icon: Bitmap? = null,
    val actions: List<LiveAction> = emptyList(),
    val open: PendingIntent? = null
)
