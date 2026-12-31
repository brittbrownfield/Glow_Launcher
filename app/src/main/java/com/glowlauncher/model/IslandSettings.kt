package com.glowlauncher.model

import kotlinx.serialization.Serializable

/** Where something that both the Home screen and the island can show should appear. */
@Serializable
enum class IslandWhere {
    /** Home shows it while Home is on screen; the island takes over everywhere else. */
    AUTO,
    ISLAND,
    HOME
}

@Serializable
data class IslandSettings(
    val enabled: Boolean = false,
    /** Keep a plain black island around the camera even when there's nothing to show. */
    val keepVisible: Boolean = true,
    val musicWhere: IslandWhere = IslandWhere.AUTO,
    val chargingWhere: IslandWhere = IslandWhere.AUTO,
    val notifications: Boolean = true,
    /** Show what a message says, or only who it's from. */
    val showMessageText: Boolean = true,
    /** Minutes an unread message stays on the island after its card closes: 0 until read, -1 not at all. */
    val messageMinutes: Int = 0,
    val scores: Boolean = true,
    /** Keep a small score on the island for as long as a favorite team is playing. */
    val liveScore: Boolean = true,
    /** What apps are doing right now, each kind on its own switch. */
    val liveCalls: Boolean = true,
    val liveNavigation: Boolean = true,
    val liveTimers: Boolean = true,
    val liveProgress: Boolean = true,
    val liveOther: Boolean = true,
    val volume: Boolean = true,
    /** Take over the volume buttons so Android's own slider doesn't show as well. */
    val replaceVolumeSlider: Boolean = false,
    val bluetooth: Boolean = true,
    /** Solid light around the camera on the always-on display. */
    val aodLight: Boolean = true,
    /** Light up for every alert, or only for messages. */
    val aodAllAlerts: Boolean = false,
    /** 0 dim, 1 medium, 2 bright. */
    val aodBrightness: Int = 1,
    /** Minutes before the light gives up; 0 keeps it on until the alert is read. */
    val aodMinutes: Int = 0,
    val messageColorArgb: Int = DEFAULT_MESSAGE_COLOR,
    /** Glow colors picked by hand, by package. */
    val appColors: Map<String, Int> = emptyMap(),
    /** Apps put on the colors list by hand, before they've sent anything. */
    val addedApps: Set<String> = emptySet(),
    /** Apps that never use the island or the light. */
    val mutedApps: Set<String> = emptySet(),
    val offsetXDp: Int = 0,
    val offsetYDp: Int = 0,
    val heightAdjustDp: Int = 0,
    /** Added to the black island's own width. */
    val widthAdjustDp: Int = 0,
    /** Widest the cards may open, as a percent of the screen. */
    val maxWidthPercent: Int = 94
) {
    companion object {
        const val DEFAULT_MESSAGE_COLOR: Int = 0xFF3B82F6.toInt()
    }
}

/** An unread alert that could keep the always-on light lit. */
data class WaitingAlert(
    val packageName: String,
    val isMessage: Boolean,
    val postedAtMs: Long,
    /** Which notification it is; a chat keeps its key as new messages arrive. */
    val key: String = ""
)

/** A notification that just arrived and is worth a peek. */
data class IncomingAlert(
    val item: CatchUpItem,
    val isMessage: Boolean
)
