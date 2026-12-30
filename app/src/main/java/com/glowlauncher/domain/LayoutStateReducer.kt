package com.glowlauncher.domain

import com.glowlauncher.model.AppFolder
import com.glowlauncher.model.DockSlot
import com.glowlauncher.model.GridSlot
import com.glowlauncher.model.LauncherLayoutState
import com.glowlauncher.model.WidgetSlot
import java.util.UUID

sealed interface DragSource {
    data class Grid(val slot: GridSlot) : DragSource
    data class Dock(val slot: DockSlot) : DragSource
    data class Folder(val folder: AppFolder) : DragSource
}

sealed interface DropTarget {
    data class Grid(val page: Int, val col: Int, val row: Int) : DropTarget
    data class Dock(val index: Int) : DropTarget
    data class FolderMerge(val targetSlot: GridSlot) : DropTarget
    data class Folder(val folderId: String) : DropTarget
}

object LayoutStateReducer {

    private fun occupiedCells(state: LauncherLayoutState, page: Int): Set<Pair<Int, Int>> {
        return buildSet {
            state.gridSlots.filter { it.page == page }.forEach { add(it.col to it.row) }
            state.folders.filter { it.page == page }.forEach { add(it.col to it.row) }
        }
    }

    private fun isKeyInPageHomeOrFolder(state: LauncherLayoutState, appKey: String, page: Int): Boolean {
        return state.gridSlots.any { it.page == page && it.appKey == appKey } ||
            state.folders.any { it.page == page && appKey in it.appKeys }
    }

    fun isKeyPinnedOnAnyHomeOrFolder(state: LauncherLayoutState, appKey: String): Boolean {
        return state.gridSlots.any { it.appKey == appKey } ||
            state.folders.any { appKey in it.appKeys }
    }

    private fun firstFreeCell(
        state: LauncherLayoutState,
        page: Int,
        cols: Int = 4,
        rows: Int = 4
    ): Pair<Int, Int>? {
        val occupied = occupiedCells(state, page)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if ((c to r) !in occupied) return c to r
            }
        }
        return null
    }

    fun pinToHome(
        state: LauncherLayoutState,
        appKey: String,
        page: Int = 0,
        cols: Int = 4,
        rows: Int = 4
    ): LauncherLayoutState {
        if (isKeyInPageHomeOrFolder(state, appKey, page)) return state
        val free = firstFreeCell(state, page, cols, rows) ?: return state
        val newSlot = GridSlot(page = page, col = free.first, row = free.second, appKey = appKey)
        return state.copy(gridSlots = state.gridSlots + newSlot)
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

        val targetSlot = state.gridSlots.firstOrNull {
            it.page == secondPage && it.col == secondCol && it.row == secondRow
        }
        val targetFolder = state.folders.firstOrNull {
            it.page == secondPage && it.col == secondCol && it.row == secondRow
        }

        val updatedSlots = state.gridSlots.map { slot ->
            when {
                slot == first -> slot.copy(page = secondPage, col = secondCol, row = secondRow)
                targetSlot != null && slot == targetSlot -> slot.copy(page = first.page, col = first.col, row = first.row)
                else -> slot
            }
        }
        val updatedFolders = if (targetFolder != null) {
            state.folders.map { folder ->
                if (folder.id == targetFolder.id) {
                    folder.copy(page = first.page, col = first.col, row = first.row)
                } else {
                    folder
                }
            }
        } else {
            state.folders
        }
        return state.copy(gridSlots = updatedSlots, folders = updatedFolders)
    }

    fun moveFolder(
        state: LauncherLayoutState,
        folderId: String,
        targetPage: Int,
        targetCol: Int,
        targetRow: Int
    ): LauncherLayoutState {
        val source = state.folders.firstOrNull { it.id == folderId } ?: return state
        if (source.page == targetPage && source.col == targetCol && source.row == targetRow) return state

        val displacedSlot = state.gridSlots.firstOrNull {
            it.page == targetPage && it.col == targetCol && it.row == targetRow
        }
        val displacedFolder = state.folders.firstOrNull {
            it.id != folderId && it.page == targetPage && it.col == targetCol && it.row == targetRow
        }

        val updatedFolders = state.folders.map { folder ->
            when {
                folder.id == folderId -> folder.copy(page = targetPage, col = targetCol, row = targetRow)
                displacedFolder != null && folder.id == displacedFolder.id ->
                    folder.copy(page = source.page, col = source.col, row = source.row)
                else -> folder
            }
        }
        val updatedSlots = if (displacedSlot != null) {
            state.gridSlots.map { slot ->
                if (slot == displacedSlot) {
                    slot.copy(page = source.page, col = source.col, row = source.row)
                } else {
                    slot
                }
            }
        } else {
            state.gridSlots
        }
        return state.copy(gridSlots = updatedSlots, folders = updatedFolders)
    }

    fun createFolderFromDrop(
        state: LauncherLayoutState,
        source: DragSource,
        targetSlot: GridSlot,
        folderId: String,
        defaultName: String = "Folder"
    ): LauncherLayoutState {
        val sourceAppKey = when (source) {
            is DragSource.Grid -> {
                if (source.slot == targetSlot) return state
                source.slot.appKey
            }
            is DragSource.Dock -> source.slot.appKey
            is DragSource.Folder -> return state
        }
        if (sourceAppKey == targetSlot.appKey) return state
        if (state.gridSlots.none { it == targetSlot }) return state

        val remainingGrid = state.gridSlots.filterNot { slot ->
            slot == targetSlot ||
                (source is DragSource.Grid && slot == source.slot) ||
                (slot.page == targetSlot.page && slot.appKey == sourceAppKey)
        }
        val remainingDock = if (source is DragSource.Dock) {
            state.dockSlots.filterNot { it == source.slot }
        } else {
            state.dockSlots
        }
        val newFolder = AppFolder(
            id = folderId,
            name = defaultName,
            page = targetSlot.page,
            col = targetSlot.col,
            row = targetSlot.row,
            appKeys = listOf(targetSlot.appKey, sourceAppKey).distinct()
        )
        return state.copy(
            gridSlots = remainingGrid,
            dockSlots = remainingDock,
            folders = state.folders + newFolder
        )
    }

    fun addAppToFolder(
        state: LauncherLayoutState,
        source: DragSource,
        folderId: String
    ): LauncherLayoutState {
        val targetFolder = state.folders.firstOrNull { it.id == folderId } ?: return state
        val sourceAppKey = when (source) {
            is DragSource.Grid -> source.slot.appKey
            is DragSource.Dock -> source.slot.appKey
            is DragSource.Folder -> return state
        }

        val remainingGrid = if (source is DragSource.Grid) {
            state.gridSlots.filterNot { it == source.slot }
        } else {
            state.gridSlots
        }
        val remainingDock = if (source is DragSource.Dock) {
            state.dockSlots.filterNot { it == source.slot }
        } else {
            state.dockSlots
        }
        val nextKeys = if (sourceAppKey in targetFolder.appKeys) {
            targetFolder.appKeys
        } else {
            targetFolder.appKeys + sourceAppKey
        }
        val updatedFolders = state.folders.map { folder ->
            if (folder.id == folderId) folder.copy(appKeys = nextKeys) else folder
        }
        return state.copy(
            gridSlots = remainingGrid,
            dockSlots = remainingDock,
            folders = updatedFolders
        )
    }

    fun removeAppFromFolder(
        state: LauncherLayoutState,
        folderId: String,
        appKey: String,
        moveToGrid: Boolean = false,
        pageMaxRows: Int = 4
    ): LauncherLayoutState {
        val folder = state.folders.firstOrNull { it.id == folderId } ?: return state
        if (appKey !in folder.appKeys) return state

        val remainingKeys = folder.appKeys.filterNot { it == appKey }
        val baseState = when (remainingKeys.size) {
            0 -> state.copy(folders = state.folders.filterNot { it.id == folderId })
            1 -> {
                val survivingKey = remainingKeys.single()
                val withoutFolder = state.copy(folders = state.folders.filterNot { it.id == folderId })
                val alreadyOnPage = isKeyInPageHomeOrFolder(withoutFolder, survivingKey, folder.page)
                val cellFree = (folder.col to folder.row) !in occupiedCells(withoutFolder, folder.page)
                when {
                    alreadyOnPage -> withoutFolder
                    cellFree -> withoutFolder.copy(
                        gridSlots = withoutFolder.gridSlots + GridSlot(
                            page = folder.page,
                            col = folder.col,
                            row = folder.row,
                            appKey = survivingKey
                        )
                    )
                    else -> pinToHome(withoutFolder, survivingKey, page = folder.page, rows = pageMaxRows)
                }
            }
            else -> state.copy(
                folders = state.folders.map { f ->
                    if (f.id == folderId) f.copy(appKeys = remainingKeys) else f
                }
            )
        }

        if (!moveToGrid) return baseState

        // If moving back to Home grid, ensure a free slot exists before mutating so we never silently delete the app!
        if (isKeyInPageHomeOrFolder(baseState, appKey, folder.page)) return baseState
        val placedSamePage = pinToHome(baseState, appKey, page = folder.page, rows = pageMaxRows)
        if (placedSamePage.gridSlots.size > baseState.gridSlots.size) {
            return placedSamePage
        }
        val placedHome = pinToHome(baseState, appKey, page = 0, rows = 4)
        if (placedHome.gridSlots.size > baseState.gridSlots.size) {
            return placedHome
        }
        return state
    }

    fun setFolderGlow(state: LauncherLayoutState, folderId: String, argb: Int?): LauncherLayoutState =
        state.copy(folders = state.folders.map { if (it.id == folderId) it.copy(glowColor = argb) else it })

    fun setFolderShape(state: LauncherLayoutState, folderId: String, shape: String): LauncherLayoutState =
        state.copy(folders = state.folders.map { if (it.id == folderId) it.copy(shape = shape) else it })

    fun renameFolder(
        state: LauncherLayoutState,
        folderId: String,
        newName: String
    ): LauncherLayoutState {
        val trimmed = newName.trim().ifEmpty { "Folder" }.take(24)
        return state.copy(
            folders = state.folders.map { folder ->
                if (folder.id == folderId) folder.copy(name = trimmed) else folder
            }
        )
    }

    fun applyDragDrop(
        state: LauncherLayoutState,
        source: DragSource,
        target: DropTarget,
        folderIdGenerator: () -> String = { "folder_${UUID.randomUUID()}" }
    ): LauncherLayoutState {
        return when (target) {
            is DropTarget.FolderMerge -> createFolderFromDrop(
                state = state,
                source = source,
                targetSlot = target.targetSlot,
                folderId = folderIdGenerator()
            )

            is DropTarget.Folder -> addAppToFolder(state, source, target.folderId)

            is DropTarget.Grid -> when (source) {
                is DragSource.Grid -> swapGridSlots(state, source.slot, target.page, target.col, target.row)
                is DragSource.Folder -> moveFolder(state, source.folder.id, target.page, target.col, target.row)
                is DragSource.Dock -> {
                    val displacedFolder = state.folders.firstOrNull {
                        it.page == target.page && it.col == target.col && it.row == target.row
                    }
                    if (displacedFolder != null) {
                        return addAppToFolder(state, source, displacedFolder.id)
                    }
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
                                if (displacedGrid != null && state.dockSlots.none { it != source.slot && it.appKey == displacedGrid.appKey }) {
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

            is DropTarget.Dock -> when (source) {
                is DragSource.Folder -> state
                is DragSource.Grid -> {
                    val displacedDock = state.dockSlots.firstOrNull { it.index == target.index }
                    val newGrid = buildList {
                        state.gridSlots.forEach { slot ->
                            when {
                                slot == source.slot -> {
                                    if (displacedDock != null && !isKeyInPageHomeOrFolder(
                                            state.copy(gridSlots = state.gridSlots.filterNot { it == source.slot }),
                                            displacedDock.appKey,
                                            source.slot.page
                                        )
                                    ) {
                                        add(slot.copy(appKey = displacedDock.appKey))
                                    }
                                }
                                else -> add(slot)
                            }
                        }
                    }
                    val newDock = (state.dockSlots.filterNot {
                        it.index == target.index || it.appKey == source.slot.appKey
                    } + DockSlot(target.index, source.slot.appKey)).sortedBy { it.index }
                    state.copy(gridSlots = newGrid, dockSlots = newDock)
                }

                is DragSource.Dock -> {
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
            }
        }
    }

    fun addWidget(state: LauncherLayoutState, widget: WidgetSlot): LauncherLayoutState {
        val withoutDup = state.widgets.filterNot { it.appWidgetId == widget.appWidgetId }
        return state.copy(widgets = withoutDup + widget)
    }

    fun resizeWidget(
        state: LauncherLayoutState,
        appWidgetId: Int,
        spanX: Int,
        spanY: Int
    ): LauncherLayoutState {
        val clampedX = spanX.coerceIn(2, 4)
        val clampedY = spanY.coerceIn(1, 4)
        return state.copy(
            widgets = state.widgets.map { w ->
                if (w.appWidgetId == appWidgetId) w.copy(spanX = clampedX, spanY = clampedY) else w
            }
        )
    }

    fun removeWidget(state: LauncherLayoutState, appWidgetId: Int): LauncherLayoutState {
        return state.copy(widgets = state.widgets.filterNot { it.appWidgetId == appWidgetId })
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
        var working = state.copy(
            gridSlots = state.gridSlots.filter { it.appKey in installedKeys },
            dockSlots = state.dockSlots.filter { it.appKey in installedKeys },
            folders = emptyList()
        )
        val survivingFolders = mutableListOf<AppFolder>()
        val dissolvedSingletons = mutableListOf<Pair<AppFolder, String>>()

        for (folder in state.folders) {
            val kept = folder.appKeys.filter { it in installedKeys }
            when (kept.size) {
                0 -> Unit
                1 -> dissolvedSingletons += folder to kept.single()
                else -> survivingFolders += folder.copy(appKeys = kept)
            }
        }
        working = working.copy(folders = survivingFolders)

        for ((folder, key) in dissolvedSingletons) {
            if (isKeyInPageHomeOrFolder(working, key, folder.page)) continue
            val cellFree = (folder.col to folder.row) !in occupiedCells(working, folder.page)
            working = if (cellFree) {
                working.copy(
                    gridSlots = working.gridSlots + GridSlot(
                        page = folder.page,
                        col = folder.col,
                        row = folder.row,
                        appKey = key
                    )
                )
            } else {
                pinToHome(working, key, page = folder.page)
            }
        }

        return working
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
            gridSlots = state.gridSlots.filter { it.page in 0..maxPage },
            folders = state.folders.filter { it.page in 0..maxPage },
            widgets = state.widgets.filter { it.page in 0..maxPage }
        )
    }

    fun reflowPageToMaxRows(
        state: LauncherLayoutState,
        page: Int,
        maxRows: Int,
        cols: Int = 4
    ): LauncherLayoutState {
        val overflowSlots = state.gridSlots.filter { it.page == page && it.row >= maxRows }
        val overflowFolders = state.folders.filter { it.page == page && it.row >= maxRows }
        if (overflowSlots.isEmpty() && overflowFolders.isEmpty()) return state

        var current = state.copy(
            gridSlots = state.gridSlots.filterNot { it.page == page && it.row >= maxRows },
            folders = state.folders.filterNot { it.page == page && it.row >= maxRows }
        )

        // Relocate overflowing folders into free cells on same page or page 0 (never drop!)
        for (folder in overflowFolders) {
            val freeSame = firstFreeCell(current, page = page, cols = cols, rows = maxRows)
            val freeHome = if (freeSame == null) firstFreeCell(current, page = 0, cols = cols, rows = 4) else null
            current = when {
                freeSame != null -> current.copy(
                    folders = current.folders + folder.copy(page = page, col = freeSame.first, row = freeSame.second)
                )
                freeHome != null -> current.copy(
                    folders = current.folders + folder.copy(page = 0, col = freeHome.first, row = freeHome.second)
                )
                else -> current.copy(folders = current.folders + folder)
            }
        }

        // Relocate overflowing single icons into free cells on same page or page 0 (never silently drop!)
        for (slot in overflowSlots) {
            val placedSamePage = pinToHome(current, slot.appKey, page = page, cols = cols, rows = maxRows)
            if (placedSamePage.gridSlots.size > current.gridSlots.size) {
                current = placedSamePage
            } else {
                val placedHome = pinToHome(current, slot.appKey, page = 0, cols = cols, rows = 4)
                current = if (placedHome.gridSlots.size > current.gridSlots.size) {
                    placedHome
                } else {
                    current.copy(gridSlots = current.gridSlots + slot)
                }
            }
        }
        return current
    }

    fun pinnedKeys(state: LauncherLayoutState): Set<String> {
        return buildSet {
            state.gridSlots.forEach { add(it.appKey) }
            state.dockSlots.forEach { add(it.appKey) }
            state.folders.forEach { folder -> folder.appKeys.forEach { add(it) } }
        }
    }
}
