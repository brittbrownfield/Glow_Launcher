package com.glowlauncher.domain

import com.glowlauncher.model.DockSlot
import com.glowlauncher.model.GridSlot
import com.glowlauncher.model.LauncherLayoutState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutStateReducerTest {

    @Test
    fun pinsIntoFirstFreeCellInRowMajorOrderWithoutDuplicates() {
        var state = LauncherLayoutState(
            gridSlots = listOf(GridSlot(page = 0, col = 0, row = 0, appKey = "a/Main"))
        )
        state = LayoutStateReducer.pinToHome(state, "b/Main", page = 0)
        state = LayoutStateReducer.pinToHome(state, "b/Main", page = 0)

        assertEquals(2, state.gridSlots.size)
        assertEquals(GridSlot(page = 0, col = 1, row = 0, appKey = "b/Main"), state.gridSlots[1])
    }

    @Test
    fun swapsOccupiedAndEmptyCellsCleanly() {
        val slotA = GridSlot(page = 0, col = 0, row = 0, appKey = "a/Main")
        val slotB = GridSlot(page = 0, col = 2, row = 1, appKey = "b/Main")
        val initial = LauncherLayoutState(gridSlots = listOf(slotA, slotB))

        val swapped = LayoutStateReducer.swapGridSlots(initial, slotA, 0, 2, 1)
        assertEquals(
            setOf(
                GridSlot(page = 0, col = 2, row = 1, appKey = "a/Main"),
                GridSlot(page = 0, col = 0, row = 0, appKey = "b/Main")
            ),
            swapped.gridSlots.toSet()
        )

        val moved = LayoutStateReducer.swapGridSlots(initial, slotA, 0, 3, 3)
        assertEquals(
            setOf(
                GridSlot(page = 0, col = 3, row = 3, appKey = "a/Main"),
                slotB
            ),
            moved.gridSlots.toSet()
        )
    }

    @Test
    fun prunesUninstalledKeysWithoutShiftingRemainingCoords() {
        val state = LauncherLayoutState(
            gridSlots = listOf(
                GridSlot(page = 0, col = 0, row = 0, appKey = "removed/Main"),
                GridSlot(page = 0, col = 3, row = 2, appKey = "kept/Main")
            ),
            dockSlots = listOf(
                DockSlot(index = 0, appKey = "removed/Main"),
                DockSlot(index = 2, appKey = "keptDock/Main")
            )
        )

        val pruned = LayoutStateReducer.pruneUninstalled(state, setOf("kept/Main", "keptDock/Main"))
        assertEquals(listOf(GridSlot(page = 0, col = 3, row = 2, appKey = "kept/Main")), pruned.gridSlots)
        assertEquals(listOf(DockSlot(index = 2, appKey = "keptDock/Main")), pruned.dockSlots)
    }

    @Test
    fun resizesDockFrom5To4KeepingFirst4() {
        val state = LauncherLayoutState(
            dockSlots = (0..4).map { DockSlot(index = it, appKey = "app$it/Main") }
        )
        val resized = LayoutStateReducer.resizeDock(state, maxDockSlots = 4)
        assertEquals(4, resized.dockSlots.size)
        assertEquals(listOf("app0/Main", "app1/Main", "app2/Main", "app3/Main"), resized.dockSlots.map { it.appKey })
    }

    @Test
    fun trimsRemovedRightPagesWhilePreservingPage0() {
        val state = LauncherLayoutState(
            gridSlots = listOf(
                GridSlot(page = 0, col = 0, row = 0, appKey = "home/Main"),
                GridSlot(page = 1, col = 0, row = 0, appKey = "p1/Main"),
                GridSlot(page = 2, col = 1, row = 0, appKey = "p2/Main")
            )
        )
        val trimmed = LayoutStateReducer.trimRightPages(state, rightPageCount = 0)
        assertEquals(listOf("home/Main"), trimmed.gridSlots.map { it.appKey })
        assertTrue(LayoutStateReducer.pinnedKeys(trimmed).contains("home/Main"))
    }

    @Test
    fun reflowsHiddenPage1RowsWhenWeatherCardEnabled() {
        val state = LauncherLayoutState(
            gridSlots = listOf(
                GridSlot(page = 1, col = 0, row = 0, appKey = "visible/Main"),
                GridSlot(page = 1, col = 0, row = 2, appKey = "hiddenRow2/Main"),
                GridSlot(page = 1, col = 1, row = 3, appKey = "hiddenRow3/Main")
            )
        )
        val reflowed = LayoutStateReducer.reflowPageToMaxRows(state, page = 1, maxRows = 2, cols = 4)
        assertTrue(reflowed.gridSlots.filter { it.page == 1 }.all { it.row < 2 })
        assertEquals(
            setOf("visible/Main", "hiddenRow2/Main", "hiddenRow3/Main"),
            reflowed.gridSlots.map { it.appKey }.toSet()
        )
    }

    @Test
    fun dragDropSwapsBetweenGridAndDockAndWithinDock() {
        val gridSlot = GridSlot(page = 0, col = 1, row = 2, appKey = "gmail/Main")
        val dock0 = DockSlot(index = 0, appKey = "phone/Main")
        val dock1 = DockSlot(index = 1, appKey = "sms/Main")
        val initial = LauncherLayoutState(gridSlots = listOf(gridSlot), dockSlots = listOf(dock0, dock1))

        // Drag Grid -> occupied Dock swaps cleanly
        val afterGridToDock = LayoutStateReducer.applyDragDrop(
            initial,
            DragSource.Grid(gridSlot),
            DropTarget.Dock(0)
        )
        assertEquals("phone/Main", afterGridToDock.gridSlots.single().appKey)
        assertEquals(1, afterGridToDock.gridSlots.single().col)
        assertEquals(2, afterGridToDock.gridSlots.single().row)
        assertEquals("gmail/Main", afterGridToDock.dockSlots.first { it.index == 0 }.appKey)

        // Drag Dock -> Dock swaps indices cleanly
        val afterDockSwap = LayoutStateReducer.applyDragDrop(
            initial,
            DragSource.Dock(dock0),
            DropTarget.Dock(1)
        )
        assertEquals("sms/Main", afterDockSwap.dockSlots.first { it.index == 0 }.appKey)
        assertEquals("phone/Main", afterDockSwap.dockSlots.first { it.index == 1 }.appKey)
    }

    @Test
    fun folderCreateMergeRenameMoveDissolveAndUninstallPruneWorkCleanly() {
        val slotA = GridSlot(page = 0, col = 0, row = 0, appKey = "a/Main")
        val slotB = GridSlot(page = 0, col = 1, row = 0, appKey = "b/Main")
        val slotC = GridSlot(page = 0, col = 2, row = 0, appKey = "c/Main")
        val initial = LauncherLayoutState(gridSlots = listOf(slotA, slotB, slotC))

        // Drop A onto B creates a folder at B's cell (1, 0)
        val created = LayoutStateReducer.applyDragDrop(
            state = initial,
            source = DragSource.Grid(slotA),
            target = DropTarget.FolderMerge(slotB),
            folderIdGenerator = { "f1" }
        )
        assertEquals(1, created.folders.size)
        assertEquals(listOf("b/Main", "a/Main"), created.folders.single().appKeys)
        assertEquals(listOf("c/Main"), created.gridSlots.map { it.appKey })
        assertTrue(LayoutStateReducer.pinnedKeys(created).containsAll(setOf("a/Main", "b/Main", "c/Main")))

        // Add C into folder f1 + rename folder
        val added = LayoutStateReducer.addAppToFolder(created, DragSource.Grid(slotC), "f1")
        val renamed = LayoutStateReducer.renameFolder(added, "f1", "Streaming")
        assertEquals("Streaming", renamed.folders.single().name)
        assertEquals(listOf("b/Main", "a/Main", "c/Main"), renamed.folders.single().appKeys)

        // Move folder to (0, 3, 2)
        val moved = LayoutStateReducer.moveFolder(renamed, "f1", targetPage = 0, targetCol = 3, targetRow = 2)
        assertEquals(3, moved.folders.single().col)
        assertEquals(2, moved.folders.single().row)

        // Remove 1 app (3 -> 2) keeps folder; prune 1 more via uninstall (2 -> 1) dissolves back to GridSlot!
        val twoLeft = LayoutStateReducer.removeAppFromFolder(moved, "f1", "c/Main", moveToGrid = false)
        assertEquals(1, twoLeft.folders.size)
        val dissolved = LayoutStateReducer.pruneUninstalled(twoLeft, setOf("b/Main"))
        assertTrue(dissolved.folders.isEmpty())
        assertEquals(GridSlot(page = 0, col = 3, row = 2, appKey = "b/Main"), dissolved.gridSlots.single())
    }

    @Test
    fun widgetAddResizeRemoveAndPageTrimWorkCleanly() {
        val widget = com.glowlauncher.model.WidgetSlot(
            appWidgetId = 42,
            providerPackage = "com.google.android.calendar",
            providerClass = "CalendarWidget",
            page = 1,
            spanX = 4,
            spanY = 2
        )
        var state = LayoutStateReducer.addWidget(LauncherLayoutState(), widget)
        assertEquals(1, state.widgets.size)

        // Resize clamps cleanly to 2..4 x 1..4
        state = LayoutStateReducer.resizeWidget(state, appWidgetId = 42, spanX = 9, spanY = 0)
        assertEquals(4, state.widgets.single().spanX)
        assertEquals(1, state.widgets.single().spanY)

        // Trimming right pages removes page-1 widget cleanly
        val trimmed = LayoutStateReducer.trimRightPages(state, rightPageCount = 0)
        assertTrue(trimmed.widgets.isEmpty())

        // Removing directly works cleanly
        val removed = LayoutStateReducer.removeWidget(state, 42)
        assertTrue(removed.widgets.isEmpty())
    }
}

