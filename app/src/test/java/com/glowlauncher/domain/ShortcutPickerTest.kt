package com.glowlauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ShortcutPickerTest {
    private fun pick(vararg s: String) = ShortcutPicker.pick(s.toList(), { it[0] == 'f' }, { it.drop(1).toInt() }).joinToString(" ")

    @Test
    fun fixedFirstThenLiveInTheAppsOrder() = assertEquals("f0 f1 l0", pick("l0", "f1", "f0"))

    @Test
    fun liveOnesKeepTwoPlaces() = assertEquals("f0 f1 l0 l1", pick("f0", "f1", "f2", "f3", "l2", "l1", "l0"))

    @Test
    fun eitherKindMayFillTheMenu() {
        assertEquals("f0 f1 f2 f3", pick("f0", "f1", "f2", "f3", "f4"))
        assertEquals("l0 l1 l2 l3", pick("l0", "l1", "l2", "l3", "l4"))
        assertEquals("f0 f1 f2 l0", pick("f0", "f1", "f2", "f3", "l0"))
        assertEquals("", pick())
    }
}
