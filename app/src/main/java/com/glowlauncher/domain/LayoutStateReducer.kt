package com.glowlauncher.domain

import com.glowlauncher.model.DockSlot
import com.glowlauncher.model.GridSlot
import com.glowlauncher.model.LauncherLayoutState

sealed interface DragSource {
    data class Grid(val slot: GridSlot) : DragSource
    data class Dock(val slot: DockSlot) : DragSource
}

sealed interface DropTarget {
    data class Grid(val page: Int, val col: Int, val row: Int) : DropTarget
    data class Dock(val index: Int) : DropTarget
}

object LayoutStateReducer {

    fun pinToHome(
        state: LauncherLayoutState,
        appKey: String,
        page: Int = 0,
        cols: Int = 4,
        rows: Int = 4
    ): LauncherLayoutState {
        if (state.gridSlots.any { it.page == page && it.appKey == appKey }) return state

        val occupied = state.gridSlots
            .filter { it.page == page }
            .map { it.col to it.row }
            .toSet()

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if ((c to r) !in occupied) {
                    val newSlot = GridSlot(page = page, col = c, row = r, appKey = appKey)
                    return state.copy(gridSlots = state.gridSlots + newSlot)
                }
            }
        }
        return state
    }

    fun unpinFromHome(state: LauncherLayoutState, appKey: String): LauncherLayoutState {
        return state.copy(gridSlots = state.gridSlots.filterNot { it.appKey == appKey })
    }

    fun pinToDock(
        state: LauncherLayoutState,
        appKey: String,
        maxDockSlots: Int
    ): LauncherLayoutState {
        if (maxDockSlots <= 0) return state
        if (state.dockSlots.any { it.appKey == appKey }) return state

        val usedIndices = state.dockSlots.map { it.index }.toSet()
        val nextFree = (0 until maxDockSlots).firstOrNull { it !in usedIndices }
        return if (nextFree != null) {
            state.copy(dockSlots = (state.dockSlots + DockSlot(nextFree, appKey)).sortedBy { it.index })
        } else {
            val replaced = state.dockSlots
                .filterNot { it.index == maxDockSlots - 1 } + DockSlot(maxDockSlots - 1, appKey)
            state.copy(dockSlots = replaced.sortedBy { it.index })
        }
    }

    fun unpinFromDock(state: LauncherLayoutState, appKey: String): LauncherLayoutState {
        return state.copy(dockSlots = state.dockSlots.filterNot { it.appKey == appKey })
    }

    fun swapGridSlots(
        state: LauncherLayoutState,
        first: GridSlot,
        secondPage: Int,
        secondCol: Int,
        secondRow: Int
    ): LauncherLayoutState {
        if (first.page == secondPage && first.col == secondCol && first.row == secondRow) return state

        val target = state.gridSlots.firstOrNull {
            it.page == secondPage && it.col == secondCol && it.row == secondRow
        }

        val updated = state.gridSlots.map { slot ->
            when {
                slot == first -> slot.copy(page = secondPage, col = secondCol, row = secondRow)
                target != null && slot == target -> slot.copy(page = first.page, col = first.col, row = first.row)
                else -> slot
            }
        }
        return state.copy(gridSlots = updated)
    }

    fun applyDragDrop(
        state: LauncherLayoutState,
        source: DragSource,
        target: DropTarget
    ): LauncherLayoutState {
        return when (source) {
            is DragSource.Grid -> when (target) {
                is DropTarget.Grid -> swapGridSlots(state, source.slot, target.page, target.col, target.row)
                is DropTarget.Dock -> {
                    val displacedDock = state.dockSlots.firstOrNull { it.index == target.index }
                    val newGrid = buildList {
                        state.gridSlots.forEach { slot ->
                            if (slot == source.slot) {
                                if (displacedDock != null) {
                                    add(slot.copy(appKey = displacedDock.appKey))
                                }
                            } else {
                                add(slot)
                            }
                        }
                    }
                    val newDock = (state.dockSlots.filterNot {
                        it.index == target.index || it.appKey == source.slot.appKey
                    } + DockSlot(target.index, source.slot.appKey)).sortedBy { it.index }
                    state.copy(gridSlots = newGrid, dockSlots = newDock)
                }
            }

            is DragSource.Dock -> when (target) {
                is DropTarget.Dock -> {
                    if (source.slot.index == target.index) return state
                    val displaced = state.dockSlots.firstOrNull { it.index == target.index }
                    val updated = state.dockSlots.map { slot ->
                        when {
                            slot == source.slot -> slot.copy(index = target.index)
                            displaced != null && slot == displaced -> slot.copy(index = source.slot.index)
                            else -> slot
                        }
                    }.sortedBy { it.index }
                    state.copy(dockSlots = updated)
                }

                is DropTarget.Grid -> {
                    val displacedGrid = state.gridSlots.firstOrNull {
                        it.page == target.page && it.col == target.col && it.row == target.row
                    }
                    val newGrid = buildList {
                        state.gridSlots.forEach { slot ->
                            if (slot != displacedGrid && slot.appKey != source.slot.appKey) {
                                add(slot)
                            }
                        }
                        add(GridSlot(page = target.page, col = target.col, row = target.row, appKey = source.slot.appKey))
                    }
                    val newDock = buildList {
                        state.dockSlots.forEach { slot ->
                            if (slot == source.slot) {
                                if (displacedGrid != null) {
                                    add(DockSlot(slot.index, displacedGrid.appKey))
                                }
                            } else {
                                add(slot)
                            }
                        }
                    }.sortedBy { it.index }
                    state.copy(gridSlots = newGrid, dockSlots = newDock)
                }
            }
        }
    }

    fun moveToPage(
        state: LauncherLayoutState,
        appKey: String,
        targetPage: Int,
        cols: Int = 4,
        rows: Int = 4
    ): LauncherLayoutState {
        val withoutApp = unpinFromHome(state, appKey)
        val pinned = pinToHome(withoutApp, appKey, page = targetPage, cols = cols, rows = rows)
        return if (pinned.gridSlots.size == withoutApp.gridSlots.size) {
            state
        } else {
            pinned
        }
    }

    fun pruneUninstalled(
        state: LauncherLayoutState,
        installedKeys: Set<String>
    ): LauncherLayoutState {
        return state.copy(
            gridSlots = state.gridSlots.filter { it.appKey in installedKeys },
            dockSlots = state.dockSlots.filter { it.appKey in installedKeys }
        )
    }

    fun resizeDock(
        state: LauncherLayoutState,
        maxDockSlots: Int
    ): LauncherLayoutState {
        val clamped = maxDockSlots.coerceAtLeast(0)
        return state.copy(
            dockSlots = state.dockSlots
                .filter { it.index in 0 until clamped }
                .sortedBy { it.index }
        )
    }

    fun trimRightPages(
        state: LauncherLayoutState,
        rightPageCount: Int
    ): LauncherLayoutState {
        val maxPage = rightPageCount.coerceAtLeast(0)
        return state.copy(
            gridSlots = state.gridSlots.filter { it.page in 0..maxPage }
        )
    }

    fun reflowPageToMaxRows(
        state: LauncherLayoutState,
        page: Int,
        maxRows: Int,
        cols: Int = 4
    ): LauncherLayoutState {
        val overflow = state.gridSlots.filter { it.page == page && it.row >= maxRows }
        if (overflow.isEmpty()) return state

        var current = state.copy(
            gridSlots = state.gridSlots.filterNot { it.page == page && it.row >= maxRows }
        )
        for (slot in overflow) {
            val placedSamePage = pinToHome(current, slot.appKey, page = page, cols = cols, rows = maxRows)
            current = if (placedSamePage.gridSlots.size > current.gridSlots.size) {
                placedSamePage
            } else {
                pinToHome(current, slot.appKey, page = 0, cols = cols, rows = 4)
            }
        }
        return current
    }

    fun pinnedKeys(state: LauncherLayoutState): Set<String> {
        return buildSet {
            state.gridSlots.forEach { add(it.appKey) }
            state.dockSlots.forEach { add(it.appKey) }
        }
    }
}
