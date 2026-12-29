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
data class LauncherLayoutState(
    val gridSlots: List<GridSlot> = emptyList(),
    val dockSlots: List<DockSlot> = emptyList()
)
