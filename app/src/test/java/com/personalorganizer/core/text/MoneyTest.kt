package com.personalorganizer.core.text

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MoneyTest {
    @Test
    fun parse_variants() {
        assertEquals(5000L, parseMoneyPtBr("50"))
        assertEquals(1000L, parseMoneyPtBr("10"))
        assertEquals(5050L, parseMoneyPtBr("50,5"))
        assertEquals(50L, parseMoneyPtBr(",50"))
        assertEquals(50L, parseMoneyPtBr(".50"))
        assertEquals(123456L, parseMoneyPtBr("1.234,56"))
        assertEquals(123400L, parseMoneyPtBr("1.234"))
        assertEquals(2000L, parseMoneyPtBr("R$ 20"))
    }

    @Test
    fun parse_rejects() {
        assertNull(parseMoneyPtBr(""))
        assertNull(parseMoneyPtBr(","))
        assertNull(parseMoneyPtBr("."))
        assertNull(parseMoneyPtBr("abc"))
        assertNull(parseMoneyPtBr("-5"))
        assertNull(parseMoneyPtBr("1.234.56"))
        assertNull(parseMoneyPtBr("1.234.56,00"))
        assertNull(parseMoneyPtBr("1234.567"))
        assertNull(parseMoneyPtBr("99999999999999999"))
        assertNull(parseMoneyPtBr("92233720368547758,08"))
    }

    @Test
    fun format() {
        assertEquals("R$ 1.234,56", formatMoney(123456L))
        assertEquals("R$ 0,05", formatMoney(5L))
    }
}
