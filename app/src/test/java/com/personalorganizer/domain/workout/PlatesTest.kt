package com.personalorganizer.domain.workout

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlatesTest {
    @Test
    fun exact_40kg_isTenEachSide() {
        assertEquals(PlateResult(listOf(10_000), 40_000, true), platesFor(40_000, 20_000))
    }

    @Test
    fun exact_62_5kg() {
        assertEquals(PlateResult(listOf(20_000, 1_250), 62_500, true), platesFor(62_500, 20_000))
    }

    @Test
    fun inexact_41kg_nearest40() {
        val result = platesFor(41_000, 20_000)
        assertEquals(listOf(10_000), result.perSide)
        assertEquals(40_000, result.totalGrams)
        assertFalse(result.exact)
    }

    @Test
    fun tie_roundsDown_andAboveTieRoundsUp() {
        assertEquals(40_000, platesFor(41_250, 20_000).totalGrams)
        assertEquals(42_500, platesFor(41_251, 20_000).totalGrams)
    }

    @Test
    fun below_bar_isEmpty() {
        val result = platesFor(10_000, 20_000)
        assertTrue(result.perSide.isEmpty())
        assertEquals(20_000, result.totalGrams)
        assertFalse(result.exact)
    }

    @Test
    fun zeroBar_works() {
        assertEquals(PlateResult(listOf(20_000), 40_000, true), platesFor(40_000, 0))
    }

    @Test
    fun heavy_200kg() {
        assertEquals(
            PlateResult(listOf(25_000, 25_000, 25_000, 15_000), 200_000, true),
            platesFor(200_000, 20_000),
        )
    }
}
