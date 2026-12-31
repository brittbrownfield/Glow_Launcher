package com.glowlauncher.domain

import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.LauncherLayoutState
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Everything a backup file holds: how Glow is set up, never what it has seen. */
@Serializable
data class GlowBackup(
    /** Blank unless it really came from [BackupCodec.encode]. */
    val kind: String = "",
    val version: Int = 0,
    val savedAtMs: Long = 0L,
    val settings: GlowSettings = GlowSettings(),
    val layout: LauncherLayoutState = LauncherLayoutState()
)

object BackupCodec {
    /** Far beyond any real backup; keeps a wrongly picked video from being read into memory. */
    const val MAX_BYTES = 2_000_000

    private const val KIND = "glow-launcher-backup"
    private const val VERSION = 1

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
        prettyPrint = true
    }

    fun encode(settings: GlowSettings, layout: LauncherLayoutState, nowMs: Long): String =
        json.encodeToString(GlowBackup(KIND, VERSION, nowMs, settings, layout))

    /** Null for anything that isn't a Glow backup this version can read. */
    fun decode(raw: String): GlowBackup? {
        val backup = runCatching { json.decodeFromString<GlowBackup>(raw) }.getOrNull() ?: return null
        if (backup.kind != KIND || backup.version !in 1..VERSION) return null
        return backup.copy(settings = tidy(backup.settings), layout = tidy(backup.layout))
    }

    /** "24 apps, 2 folders, 1 widget" */
    fun summary(layout: LauncherLayoutState): String {
        val apps = layout.gridSlots.size + layout.dockSlots.size + layout.folders.sumOf { it.appKeys.size }
        return listOf(apps to "app", layout.folders.size to "folder", layout.widgets.size to "widget")
            .filter { it.first > 0 }
            .joinToString(", ") { (n, word) -> if (n == 1) "1 $word" else "$n ${word}s" }
            .ifEmpty { "Settings only" }
    }

    // The file can be edited by hand, so nothing in it may put the launcher in a state its own settings can't.
    private fun tidy(s: GlowSettings) = s.copy(
        dockSlotCount = s.dockSlotCount.coerceIn(4, 5),
        rightPageCount = s.rightPageCount.coerceIn(0, 3),
        island = s.island.copy(
            aodBrightness = s.island.aodBrightness.coerceIn(0, 2),
            aodMinutes = s.island.aodMinutes.coerceAtLeast(0),
            offsetXDp = s.island.offsetXDp.coerceIn(-40, 40),
            offsetYDp = s.island.offsetYDp.coerceIn(-20, 20),
            heightAdjustDp = s.island.heightAdjustDp.coerceIn(-10, 16),
            widthAdjustDp = s.island.widthAdjustDp.coerceIn(-40, 60),
            maxWidthPercent = s.island.maxWidthPercent.coerceIn(60, 100)
        )
    )

    private fun tidy(l: LauncherLayoutState) = l.copy(
        gridSlots = l.gridSlots.filter { it.page in 0..3 && it.col in 0..3 && it.row in 0..9 },
        dockSlots = l.dockSlots.filter { it.index in 0..4 }.distinctBy { it.index },
        folders = l.folders.filter { it.page in 0..3 && it.col in 0..3 && it.row in 0..9 }.distinctBy { it.id },
        widgets = l.widgets.filter { it.page in 0..3 }.distinctBy { it.appWidgetId }
    )
}
