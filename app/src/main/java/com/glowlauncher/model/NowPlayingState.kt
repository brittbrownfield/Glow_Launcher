package com.glowlauncher.model

data class NowPlayingState(
    val packageName: String,
    val title: String,
    val artist: String,
    val isPlaying: Boolean
)
