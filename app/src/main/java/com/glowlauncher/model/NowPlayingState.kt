package com.glowlauncher.model

import android.graphics.Bitmap

data class NowPlayingState(
    val packageName: String,
    val title: String,
    val artist: String,
    val isPlaying: Boolean,
    /** Album art from the media session, scaled down; null when the app doesn't share it. */
    val art: Bitmap? = null,
    /** A vivid color pulled from the art, for the card's glow. */
    val artColor: Int? = null,
    /** Track length; 0 when the app doesn't say. */
    val durationMs: Long = 0L,
    /** Position at [positionAtMs] (elapsed-realtime clock), advancing at [speed] while playing. */
    val positionMs: Long = 0L,
    val positionAtMs: Long = 0L,
    val speed: Float = 1f
)
