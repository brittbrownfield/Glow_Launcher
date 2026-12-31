package com.glowlauncher.domain

import com.glowlauncher.model.AppFolder
import com.glowlauncher.model.DockSlot
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.GridSlot
import com.glowlauncher.model.HaloIntensity
import com.glowlauncher.model.IslandSettings
import com.glowlauncher.model.LauncherLayoutState
import com.glowlauncher.model.WidgetSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BackupCodecTest {

    private val settings = GlowSettings(
        haloIntensity = HaloIntensity.VIVID, manualCity = "Seattle", rightPageCount = 2,
        island = IslandSettings(enabled = true, widthAdjustDp = 20, appColors = mapOf("teams" to 5))
    )
    private val layout = LauncherLayoutState(
        gridSlots = listOf(GridSlot(0, 1, 2, appKey = "a/A")),
        dockSlots = listOf(DockSlot(0, "b/B")),
        folders = listOf(AppFolder("f", "Work", 0, 0, 0, listOf("c/C", "d/D"))),
        widgets = listOf(WidgetSlot(7, "w", "W", 1))
    )

    @Test
    fun everythingComesBack() {
        val backup = BackupCodec.decode(BackupCodec.encode(settings, layout, 123L))!!
        assertEquals(settings, backup.settings)
        assertEquals(layout, backup.layout)
        assertEquals(123L, backup.savedAtMs)
        assertEquals("4 apps, 1 folder, 1 widget", BackupCodec.summary(layout))
        assertEquals("Settings only", BackupCodec.summary(LauncherLayoutState()))
    }

    @Test
    fun refusesOtherFiles() {
        val good = BackupCodec.encode(settings, layout, 1L)
        assertNull(BackupCodec.decode(""))
        assertNull(BackupCodec.decode("{}"))
        assertNull(BackupCodec.decode("not json"))
        assertNull("cut short", BackupCodec.decode(good.dropLast(40)))
        assertNull("from a newer Glow", BackupCodec.decode(good.replace("\"version\": 1", "\"version\": 99")))
    }

    @Test
    fun valuesNoSettingAllowsAreBroughtBackInRange() {
        val odd = BackupCodec.encode(
            settings.copy(dockSlotCount = 900, rightPageCount = -4, island = IslandSettings(widthAdjustDp = 5000, maxWidthPercent = 0)),
            layout.copy(gridSlots = listOf(GridSlot(0, 99, 0, appKey = "a/A")), dockSlots = listOf(DockSlot(0, "x"), DockSlot(0, "y"))),
            1L
        ).replace("VIVID", "SOMETHING_NEW")
        val backup = BackupCodec.decode(odd)!!
        assertEquals(5, backup.settings.dockSlotCount)
        assertEquals(0, backup.settings.rightPageCount)
        assertEquals(60, backup.settings.island.widthAdjustDp)
        assertEquals(60, backup.settings.island.maxWidthPercent)
        assertEquals(HaloIntensity.MEDIUM, backup.settings.haloIntensity)
        assertTrue(backup.layout.gridSlots.isEmpty())
        assertEquals(1, backup.layout.dockSlots.size)
    }

    @Test
    fun publicPolicyMatchesTheOneInTheApp() {
        val public = File("../docs/privacy-policy.md").readText()
        assertTrue(PrivacyPolicy.UPDATED in public)
        PrivacyPolicy.sections.forEach { assertTrue(it.title, "## ${it.title}\n\n${it.body}" in public) }
        assertEquals(PrivacyPolicy.sections.size, Regex("(?m)^## ").findAll(public).count())
    }
}
