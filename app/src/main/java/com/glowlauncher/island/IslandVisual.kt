package com.glowlauncher.island

import android.graphics.Bitmap
import android.graphics.RectF
import com.glowlauncher.domain.LiveActivityRules
import com.glowlauncher.model.LiveClock
import com.glowlauncher.model.LiveKind
import com.glowlauncher.model.NowPlayingState

/** What the island is drawing. Black while it's one line, the launcher's glass when it opens into a card; [glow] colors the light around it. */
sealed interface IslandVisual {
    val glow: Int

    /** Opens into a glass card, rather than staying a black line. */
    val isCard: Boolean get() = false

    data class Music(val np: NowPlayingState, val expanded: Boolean, override val glow: Int, val appLabel: String = "") : IslandVisual {
        override val isCard: Boolean get() = expanded
    }
    data class Charging(val percent: Int, override val glow: Int) : IslandVisual
    data class Message(
        val title: String, val body: String, val icon: Bitmap?, override val glow: Int, val appLabel: String = "",
        /** The full card, or one line on the black island while it waits to be read. */
        val expanded: Boolean = true,
        /** How many are waiting. */
        val count: Int = 1
    ) : IslandVisual {
        override val isCard: Boolean get() = expanded
    }

    data class Score(
        val team: String, val teamScore: String, val opponent: String, val opponentScore: String,
        /** Where the game stands, e.g. "4:12 - 3rd"; may be empty. */
        val status: String, override val glow: Int,
        /** Opened up because someone scored, or the slim one that stays up during the game. */
        val expanded: Boolean = true
    ) : IslandVisual

    /** Something an app is doing right now: a call, directions, a timer, a download, a ride. */
    data class Live(
        val key: String,
        val kind: LiveKind,
        val title: String,
        val text: String,
        val value: String,
        val clock: LiveClock?,
        val progress: Float?,
        val icon: Bitmap?,
        override val glow: Int,
        val appLabel: String,
        val actions: List<String>,
        val expanded: Boolean
    ) : IslandVisual {
        override val isCard: Boolean get() = expanded

        /** The running time if there is one, or else whatever short text the app gave. */
        fun valueAt(nowMs: Long): String = clock?.let { LiveActivityRules.clockText(it.millis(nowMs)) } ?: value
    }

    data class Volume(val stream: VolumeStream, val percent: Int, override val glow: Int) : IslandVisual

    /** The volume bar opened up: a slider for every kind of sound. */
    data class Mixer(val levels: List<VolumeLevel>, val ringer: Ringer, override val glow: Int) : IslandVisual {
        override val isCard: Boolean get() = true
    }

    /** A Bluetooth speaker, headset or car coming or going. */
    data class Device(val name: String, val detail: String, override val glow: Int, val battery: Int? = null) : IslandVisual {
        override val isCard: Boolean get() = true
    }

    /** Nothing to say: a small, plain black island with no glow. */
    data object Resting : IslandVisual {
        override val glow: Int = 0
    }

    /** Shown while the size and position settings change: the island itself, or an empty [card]. */
    data class Outline(override val glow: Int, val card: Boolean = false) : IslandVisual {
        override val isCard: Boolean get() = card
    }

    /**
     * The solid always-on display light. Never animates. [onIsland] draws the black island inside it,
     * for the lit lock screen; asleep, the screen is black already.
     */
    data class Light(
        override val glow: Int, val brightness: Int, val shiftX: Float, val shiftY: Float, val onIsland: Boolean = false
    ) : IslandVisual
}

/** Where the camera is and how big the island may get, in screen pixels. */
data class IslandGeometry(
    val screenWidth: Int,
    val camera: RectF,
    val compactHeight: Float,
    val maxWidth: Float,
    val density: Float,
    /** The black island when nothing is going on. */
    val restWidth: Float = compactHeight * REST_SHAPE
) {
    val centerX: Float get() = camera.centerX()
    val top: Float get() = (camera.centerY() - compactHeight / 2f).coerceAtLeast(0f)

    companion object {
        /** The plain island's width for its height: narrow enough to stay clear of the status icons. */
        const val REST_SHAPE = 1.95f
    }
}

/** [canMute] is off where a stray tap could cost someone a wake-up or a call. */
enum class VolumeStream(val label: String, val color: Int, val canMute: Boolean = true) {
    MEDIA("Media", 0xFF38BDF8.toInt()),
    RING("Ring", 0xFFF59E0B.toInt()),
    NOTIFICATION("Notifications", 0xFF8B5CF6.toInt()),
    ALARM("Alarm", 0xFF2DD4BF.toInt(), canMute = false),
    CALL("Calls", 0xFF22C55E.toInt(), canMute = false)
}

/** [silent] when it makes no sound at all; some streams only go down to quiet. */
data class VolumeLevel(val stream: VolumeStream, val percent: Int, val silent: Boolean = false)

enum class IslandButton { PREVIOUS, PLAY_PAUSE, NEXT, SETTINGS, RING, VIBRATE, SILENT, ACTION_1, ACTION_2, ACTION_3, BODY }

/** In the order the switch shows them. */
enum class Ringer(val label: String, val button: IslandButton) {
    RING("Ring", IslandButton.RING), VIBRATE("Vibrate", IslandButton.VIBRATE), SILENT("Silent", IslandButton.SILENT)
}
