package com.glowlauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkIconTest {
    private val n = 96
    private val mid = n / 2 * n + n / 2
    private val edge = n / 2 * n + 4
    private val white = 0xFFFFFFFF.toInt()
    private val blue = 0xFF1877F2.toInt()
    private val red = 0xFFE11D48.toInt()
    private fun paint(color: (Int, Int) -> Int) = IntArray(n * n) { color(it % n, it / n) }
    private fun logo(x: Int, y: Int) = x in 34..61 && y in 24..71
    private fun layers(back: Int, front: Int) =
        DarkIcon.lift(paint { x, y -> if (logo(x, y)) front else back }, n, paint { _, _ -> back }, paint { x, y -> if (logo(x, y)) front else 0 })
    private fun flat(back: (Int, Int) -> Int, front: Int) = DarkIcon.lift(paint { x, y -> if (logo(x, y)) front else back(x, y) }, n)

    @Test
    fun whiteLogosTakeTheColorBehindThem() {
        val px = layers(blue, white)!!
        assertEquals(blue, px[mid])
        assertEquals(0, px[edge] ushr 24)
    }

    @Test
    fun colorfulLogosKeepTheirColorAndBlackOnesTurnWhite() {
        assertEquals(red, layers(white, red)!![mid])
        assertEquals(white, layers(white, 0xFF000000.toInt())!![mid])
        assertEquals("already dark", white, layers(0xFF111111.toInt(), white)!![mid])
    }

    @Test
    fun aFlatPictureWorksTheSameWay() {
        assertEquals(red, flat({ _, _ -> white }, red)!![mid])
        // The background is measured, so it can be a shade off.
        val px = flat({ _, _ -> blue }, white)!![mid]
        for (c in listOf(0, 8, 16)) assertTrue(kotlin.math.abs((px shr c and 0xFF) - (blue shr c and 0xFF)) <= 1)
    }

    @Test
    fun aGradientBehindIsTakenAwayToo() {
        val px = flat({ x, y -> (0xFF shl 24) or ((120 + x) shl 16) or (30 shl 8) or (200 - y) }, white)
        assertNotNull(px)
        assertEquals(0, px!![edge] ushr 24)
        assertTrue(px[mid] ushr 24 > 250 && px[mid] != white)
    }

    @Test
    fun blendedEdgesFadeInsteadOfLeavingAPaleOutline() {
        val pale = 0xFFF08EA3.toInt() // halfway between red and white
        val px = DarkIcon.lift(paint { x, y -> if (logo(x, y)) red else if (x == 33 && y in 24..71) pale else white }, n)!!
        val edgePixel = px[n / 2 * n + 33]
        assertEquals(red and 0xFFFFFF, edgePixel and 0xFFFFFF)
        assertTrue((edgePixel ushr 24) in 100..150)
    }

    @Test
    fun whiteOnWhiteDisappearsLikeAHole() {
        val px = DarkIcon.lift(
            IntArray(n * n), n, paint { _, _ -> white },
            paint { x, y -> if (x in 42..53 && y in 42..53) white else if (logo(x, y)) red else 0 }
        )!!
        assertEquals(0, px[mid] ushr 24)
    }

    /** A red ring with [dots] red dots inside it, on white. */
    private fun ring(dots: Int) = DarkIcon.lift(paint { x, y ->
        val d = (x - 48) * (x - 48) + (y - 48) * (y - 48)
        val dot = y in 46..49 && (x - 24) % 6 in 0..2 && x >= 24 && (x - 24) / 6 < dots
        if (d in 900..1300 || dot) red else white
    }, n)!!

    @Test
    fun aFaceKeepsItsWhiteButAHoleInALogoDoesNot() {
        val above = 30 * n + 48
        assertEquals(white, ring(8)[above])
        assertEquals("outside stays black", 0, ring(8)[edge] ushr 24)
        assertEquals(0, ring(1)[above] ushr 24)
        assertEquals("a few letters in a badge", 0, ring(5)[above] ushr 24)
    }

    @Test
    fun picturesWithoutALogoAreLeftAlone() {
        assertNull(DarkIcon.lift(paint { x, y -> (0xFF shl 24) or ((x * 37 xor y * 91) * 7919 and 0xFFFFFF) }, n))
        assertNull(DarkIcon.lift(paint { _, _ -> blue }, n))
    }
}
