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
        assertEquals("0 s", formatDuration(0))
        assertEquals("30 s", formatDuration(30))
        assertEquals("45 s", formatDuration(45))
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

    @Test
    fun workoutMinutes_roundsAndNeverZero() {
        assertEquals(52, workoutMinutes(0L, (51 * 60 + 40) * 1_000L))
        assertEquals(1, workoutMinutes(0L, 20_000L))
        assertEquals(53, workoutMinutes(0L, (52 * 60 + 40) * 1_000L))
        assertEquals(1, workoutMinutes(5_000_000L, 1_000_000L))
    }

    @Test
    fun millisUntilNextWorkoutMinute_wakesWhenTheRoundedMinuteChanges() {
        // Aos 29,999 s ainda é 1 min (mínimo); aos 30 s passa para 1 e aos 90 s para 2.
        for (elapsed in listOf(0L, 20_000L, 29_999L, 30_000L, 89_999L, 90_000L, 3_100_000L)) {
            val before = workoutMinutes(0L, elapsed)
            val wait = millisUntilNextWorkoutMinute(elapsed)
            assertEquals(before, workoutMinutes(0L, elapsed + wait - 1), "antes do instante, em $elapsed")
            assertEquals(workoutMinutes(0L, elapsed + wait), before + (if (elapsed < 30_000L) 0 else 1), "em $elapsed")
        }
        assertEquals(60_000L, millisUntilNextWorkoutMinute(30_000L))
        assertEquals(1L, millisUntilNextWorkoutMinute(29_999L))
    }
}
