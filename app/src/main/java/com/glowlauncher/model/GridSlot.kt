package com.glowlauncher.model

import kotlinx.serialization.Serializable

@Serializable
data class GridSlot(
    val page: Int,
    val col: Int,
    val row: Int,
    val spanX: Int = 1,
    val spanY: Int = 1,
    val appKey: String
)

@Serializable
data class DockSlot(
    val index: Int,
    val appKey: String
)

@Serializable
data class AppFolder(
    val id: String,
    val name: String,
    val page: Int,
    val col: Int,
    val row: Int,
    val appKeys: List<String>,
    /** Custom glow color (ARGB); null means follow the first app's color. */
    val glowColor: Int? = null,
    /** "rounded", "squircle", "circle" or "square". */
    val shape: String = "rounded"
)

@Serializable
data class WidgetSlot(
    val appWidgetId: Int,
    val providerPackage: String,
    val providerClass: String,
    val page: Int,
    val col: Int = 0,
    val row: Int = 0,
    val spanX: Int = 4,
    val spanY: Int = 2
)

@Serializable
data class LauncherLayoutState(
    val gridSlots: List<GridSlot> = emptyList(),
    val dockSlots: List<DockSlot> = emptyList(),
    val folders: List<AppFolder> = emptyList(),
    val widgets: List<WidgetSlot> = emptyList()
)
