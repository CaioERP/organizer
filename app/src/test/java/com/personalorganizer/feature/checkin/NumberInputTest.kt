package com.personalorganizer.feature.checkin

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NumberInputTest {
    @Test
    fun parsesCommaDecimal() {
        assertEquals(1.5, parseDecimalPtBr("1,5"))
    }

    @Test
    fun parsesDotDecimal() {
        assertEquals(1.5, parseDecimalPtBr("1.5"))
    }

    @Test
    fun rejectsEmptyAndGarbage() {
        assertNull(parseDecimalPtBr(""))
        assertNull(parseDecimalPtBr("   "))
        assertNull(parseDecimalPtBr("abc"))
        assertNull(parseDecimalPtBr("1,2,3"))
    }

    @Test
    fun formatsIntegerWithoutDecimals() {
        assertEquals("2000", formatNumber(2000.0))
    }

    @Test
    fun formatsDecimalWithComma() {
        assertEquals("1,5", formatNumber(1.5))
    }
}
