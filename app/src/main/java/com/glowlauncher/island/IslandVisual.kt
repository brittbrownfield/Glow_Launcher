package com.glowlauncher.island

import android.graphics.Bitmap
import android.graphics.RectF
import com.glowlauncher.model.NowPlayingState

/** What the island is drawing. Always black inside; [glow] colors the light around it. */
sealed interface IslandVisual {
    val glow: Int

    data class Music(val np: NowPlayingState, val expanded: Boolean, override val glow: Int, val appLabel: String = "") : IslandVisual
    data class Charging(val percent: Int, override val glow: Int) : IslandVisual
    data class Message(val title: String, val body: String, val icon: Bitmap?, override val glow: Int) : IslandVisual
    data class Score(val left: String, val right: String, override val glow: Int) : IslandVisual

    data class Volume(val stream: VolumeStream, val percent: Int, override val glow: Int) : IslandVisual

    /** The volume bar opened up: a slider for every kind of sound. */
    data class Mixer(val levels: List<VolumeLevel>, override val glow: Int) : IslandVisual

    /** A Bluetooth speaker, headset or car coming or going. */
    data class Device(val name: String, val detail: String, override val glow: Int) : IslandVisual

    /** Nothing to say: a small, plain black island with no glow. */
    data object Resting : IslandVisual {
        override val glow: Int = 0
    }

    /** Outline used while the position sliders move. */
    data class Outline(override val glow: Int) : IslandVisual

    /** The solid always-on display light. Never animates. */
    data class Light(override val glow: Int, val brightness: Int, val shiftX: Float, val shiftY: Float) : IslandVisual
}

/** Where the camera is and how big the island may get, in screen pixels. */
data class IslandGeometry(
    val screenWidth: Int,
    val camera: RectF,
    val compactHeight: Float,
    val maxWidth: Float,
    val density: Float
) {
    val centerX: Float get() = camera.centerX()
    val top: Float get() = (camera.centerY() - compactHeight / 2f).coerceAtLeast(0f)
}

enum class VolumeStream(val label: String) {
    MEDIA("Media"), RING("Ring"), NOTIFICATION("Notifications"), ALARM("Alarm"), CALL("Calls")
}

/** [locked] when Android won't let it change right now, like notifications while the ringer is muted. */
data class VolumeLevel(val stream: VolumeStream, val percent: Int, val locked: Boolean = false)

enum class IslandButton { PREVIOUS, PLAY_PAUSE, NEXT, SETTINGS, BODY }
