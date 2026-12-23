package com.personalorganizer.feature.checkin

import com.personalorganizer.domain.model.CategoryConfig
import org.junit.Test
import kotlin.test.assertEquals

class NumberStepTest {
    @Test
    fun stepFor_usesUnitWhenNoQuickSteps() {
        assertEquals(0.5, numberStepFor(CategoryConfig.Number("h", 7.0, quickSteps = emptyList())))
        assertEquals(1000.0, numberStepFor(CategoryConfig.Number("passos", 8000.0)))
        assertEquals(5.0, numberStepFor(CategoryConfig.Number("min", 30.0)))
    }

    @Test
    fun stepFor_usesSmallestQuickStep() {
        assertEquals(
            250.0,
            numberStepFor(CategoryConfig.Number("ml", 2000.0, quickSteps = listOf(500.0, 250.0))),
        )
    }

    @Test
    fun stepFor_unknownUnitIsOne() {
        assertEquals(1.0, numberStepFor(CategoryConfig.Number("km", null)))
    }

    @Test
    fun stepNumber_addsAndSubtracts() {
        assertEquals(7.5, stepNumber(7.0, 0.5, up = true))
        assertEquals(250.0, stepNumber(null, 250.0, up = true))
    }

    @Test
    fun stepNumber_neverBelowZero() {
        assertEquals(0.0, stepNumber(0.25, 0.5, up = false))
        assertEquals(0.0, stepNumber(null, 1.0, up = false))
    }

    @Test
    fun stepNumber_hasNoFloatingPointResidue() {
        assertEquals(0.2, stepNumber(0.1, 0.1, up = true))
        assertEquals(0.3, stepNumber(0.1 + 0.1, 0.1, up = true))
    }

    @Test
    fun formatted_usesCommaAsDecimalSeparator() {
        assertEquals("7,5", formatNumber(stepNumber(7.0, 0.5, true)))
    }
}
