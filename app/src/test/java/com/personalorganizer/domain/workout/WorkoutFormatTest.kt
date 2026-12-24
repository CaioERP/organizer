package com.personalorganizer.domain.workout

import org.junit.Test
import kotlin.test.assertEquals

class WorkoutFormatTest {
    @Test
    fun formatKg_usesCommaAndDropsTrailingZeros() {
        assertEquals("2,5 kg", formatKg(2500))
        assertEquals("20 kg", formatKg(20000))
        assertEquals("1,25 kg", formatKg(1250))
        assertEquals("0 kg", formatKg(0))
    }

    @Test
    fun formatDuration_showsMinutesAndSeconds() {
        assertEquals("45s", formatDuration(45))
        assertEquals("1min30", formatDuration(90))
        assertEquals("2min", formatDuration(120))
        assertEquals("1min05", formatDuration(65))
        assertEquals("61min", formatDuration(3660))
    }

    @Test
    fun defaultLoadStep_isSmallerOnlyForDumbbells() {
        assertEquals(2_000, defaultLoadStepGrams(Equipment.DUMBBELL))
        assertEquals(2_500, defaultLoadStepGrams(Equipment.BARBELL))
        assertEquals(2_500, defaultLoadStepGrams(Equipment.MACHINE))
        assertEquals(2_500, defaultLoadStepGrams(Equipment.OTHER))
        assertEquals(2_500, defaultLoadStepGrams(null))
    }
}
