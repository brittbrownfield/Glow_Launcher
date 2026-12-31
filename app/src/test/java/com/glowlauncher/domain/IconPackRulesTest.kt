package com.glowlauncher.domain

import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.IconChoice
import com.glowlauncher.model.IconRef
import com.glowlauncher.model.IconStyle
import com.glowlauncher.model.iconChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IconPackRulesTest {
    private fun filter(vararg tags: Pair<String, Map<String, String>>, keep: (String) -> Boolean = { true }) =
        AppFilter.Builder(keep).apply { tags.forEach { tag(it.first, it.second) } }.build()

    private fun item(component: String, drawable: String) = "item" to mapOf("component" to component, "drawable" to drawable)

    @Test
    fun readsComponentsTheWayPacksWriteThem() {
        assertEquals("com.a/com.a.Main", AppFilter.appKeyOf("ComponentInfo{com.a/com.a.Main}"))
        assertEquals("com.a/com.a.Main", AppFilter.appKeyOf("ComponentInfo{com.a/.Main}"))
        assertNull(AppFilter.appKeyOf(":BROWSER"))
        assertNull(AppFilter.appKeyOf("ComponentInfo{com.a}"))
    }

    @Test
    fun aRenamedScreenStillMatchesUnlessTheAppHasSeveralIcons() {
        val f = filter(item("ComponentInfo{com.a/com.a.Old}", "a"), item("ComponentInfo{com.b/com.b.One}", "b"))
        assertEquals(listOf("a"), f.picturesFor("com.a/com.a.New", true, 1))
        assertEquals(emptyList<String>(), f.picturesFor("com.b/com.b.Two", false, 1))
        assertEquals(listOf("b"), f.picturesFor("com.b/com.b.One", false, 1))
    }

    @Test
    fun calendarsTryTodayThenThePlainPicture() {
        val f = filter(item("ComponentInfo{com.c/.M}", "cal"), "calendar" to mapOf("component" to "ComponentInfo{com.c/.M}", "prefix" to "cal_"))
        assertEquals(listOf("cal_31", "cal"), f.picturesFor("com.c/com.c.M", true, 31))
    }

    @Test
    fun framesAndUnwantedAppsAreHandled() {
        val f = filter(
            item("ComponentInfo{com.a/.M}", "a"), item("ComponentInfo{com.z/.M}", "z"),
            "iconback" to mapOf("img1" to "b1", "img2" to "b2"), "scale" to mapOf("factor" to "9"),
            keep = { it == "com.a" }
        )
        assertEquals(listOf("a"), f.pictures)
        assertEquals(listOf("b1", "b2"), f.backs)
        assertTrue(f.framesOthers)
        assertEquals(1.5f, f.scale)
        assertFalse(filter().framesOthers)
    }

    @Test
    fun likelyIconsComeFirstAndSearchIgnoresUnderscores() {
        val names = listOf("alarm", "google_maps", "maps", "zoom")
        assertEquals(listOf("google_maps", "maps", "alarm", "zoom"), IconNames.arrange(names, "", "Maps"))
        assertEquals(listOf("google_maps"), IconNames.arrange(names, "google m", "Maps"))
    }

    @Test
    fun choicesSurviveBeingSaved() {
        assertEquals(IconRef("com.pack", "maps"), IconRef.parse(IconRef("com.pack", "maps").toString()))
        assertNull(IconRef.parse(IconRef.OWN))
    }

    @Test
    fun automaticIconsFollowDarkMode() {
        fun pack(style: String, theme: String, systemDark: Boolean) = GlowSettings(iconPack = style, themeMode = theme).iconChoice(systemDark).pack
        assertEquals("on by default", IconChoice.DARK, GlowSettings().iconChoice(systemDark = true).pack)
        assertEquals("", pack(IconStyle.AUTO, "auto", false))
        assertEquals("Glow's own setting wins", IconChoice.DARK, pack(IconStyle.AUTO, "night", false))
        assertEquals("", pack(IconStyle.AUTO, "day", true))
        assertEquals("", pack(IconStyle.NORMAL, "auto", true))
        assertEquals(IconChoice.DARK, pack(IconStyle.DARK, "auto", false))
        assertEquals("com.pack", pack("com.pack", "night", true))
        assertEquals("picked in 1.11", "", pack("dark", "auto", false))
    }

    private fun shape(size: Int = 100, solid: (Int, Int) -> Boolean) =
        IconShape.measure(IntArray(size * size) { if (solid(it % size, it / size)) 0xFFFF0000.toInt() else 0 }, size)

    @Test
    fun solidShapesFillTheCircleAndLooseOnesDoNot() {
        val square = shape { x, y -> x in 10..89 && y in 10..89 }!!
        assertTrue(square.fillsCircle)
        assertEquals(80, square.side)
        assertEquals(50f, square.centerX)
        assertTrue(shape { x, y -> (x - 50) * (x - 50) + (y - 50) * (y - 50) <= 1600 }!!.fillsCircle)
        assertFalse("outline", shape { x, y -> (x in 10..89 && y in 10..89) && !(x in 16..83 && y in 16..83) }!!.fillsCircle)
        assertFalse("tall bar", shape { x, y -> x in 40..60 && y in 5..95 }!!.fillsCircle)
        assertNull(shape { _, _ -> false })
    }
}
