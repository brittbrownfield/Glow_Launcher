package com.glowlauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickAnswersTest {
    private fun r(q: String) = QuickAnswers.answer(q)?.result

    @Test fun math() {
        assertEquals("18", r("4+5*2.8"))
        assertEquals("18", r("(4+5)*2"))
        assertEquals("1,024", r("2^10"))
        assertEquals("3.3333", r("10/3"))
        assertEquals("12", r("3 x 4"))
        assertEquals("25", r("50%*50"))
    }

    @Test fun percentOf() {
        assertEquals("11.52", r("18% of 64"))
    }

    @Test fun conversions() {
        assertEquals("8.0467 km", r("5 mi to km"))
        assertEquals("22.2°C", r("72f to c"))
        assertEquals("22.2°C", r("72 f in celsius"))
        assertEquals("4.5359 kg", r("10 lbs to kg"))
        assertEquals("3.7854 L", r("1 gallon to liters"))
    }

    @Test fun ignoresAppNamesAndPlainNumbers() {
        assertNull(r("teams"))
        assertNull(r("2048"))
        assertNull(r("x"))
        assertNull(r("5 mi to kg"))
        assertNull(r("Xbox"))
    }
}
