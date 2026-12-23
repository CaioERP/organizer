package com.personalorganizer.domain.insights

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class WeekSummaryTest {
    private val monday = LocalDate.of(2026, 12, 14)

    private fun day(
        offset: Int,
        done: Boolean = true,
        mood: Int? = null,
        habitsDone: Int = 0,
        habitsTotal: Int = 0,
    ) = WeekDayData(monday.plusDays(offset.toLong()), done, mood, habitsDone, habitsTotal)

    @Test
    fun weekWithoutCheckIn_isNull() {
        val days = (0..6).map { day(it, done = false, habitsTotal = 3) }
        assertNull(summarizeWeek(days))
        assertNull(summarizeWeek(emptyList()))
    }

    @Test
    fun moodAverage_ignoresDaysWithoutMood() {
        val days = listOf(day(0, mood = 2), day(1), day(2, mood = 4), day(3, mood = 3))
        val summary = assertNotNull(summarizeWeek(days))
        assertEquals(3.0, summary.moodAverage)
    }

    @Test
    fun rangeCoversFirstAndLastDay() {
        val days = (0..6).map { day(it, mood = 3) }
        val summary = assertNotNull(summarizeWeek(days))
        assertEquals(monday, summary.start)
        assertEquals(monday.plusDays(6), summary.end)
    }

    @Test
    fun habitsAreSummedAcrossTheWeek() {
        val days = listOf(day(0, habitsDone = 2, habitsTotal = 3), day(1, habitsDone = 3, habitsTotal = 3), day(2, done = false, habitsDone = 0, habitsTotal = 3))
        val summary = assertNotNull(summarizeWeek(days))
        assertEquals(5, summary.habitsDone)
        assertEquals(9, summary.habitsTotal)
    }

    @Test
    fun bestDay_isHighestMood() {
        val days = listOf(day(0, mood = 3, habitsDone = 9), day(1, mood = 5), day(2, mood = 4))
        assertEquals(monday.plusDays(1), assertNotNull(summarizeWeek(days)).bestDay)
    }

    @Test
    fun bestDay_moodTieIsBrokenByHabitsThenByDate() {
        val byHabits = listOf(day(0, mood = 4, habitsDone = 1), day(1, mood = 4, habitsDone = 3), day(2, mood = 4, habitsDone = 2))
        assertEquals(monday.plusDays(1), assertNotNull(summarizeWeek(byHabits)).bestDay)

        val byDate = listOf(day(0, mood = 4, habitsDone = 2), day(3, mood = 4, habitsDone = 2), day(1, mood = 4, habitsDone = 2))
        assertEquals(monday.plusDays(3), assertNotNull(summarizeWeek(byDate)).bestDay)
    }

    @Test
    fun withoutAnyMood_averageIsNullAndBestDayFollowsHabits() {
        val days = listOf(day(0, habitsDone = 1, habitsTotal = 3), day(1, habitsDone = 3, habitsTotal = 3), day(2, habitsDone = 2, habitsTotal = 3))
        val summary = assertNotNull(summarizeWeek(days))
        assertNull(summary.moodAverage)
        assertEquals(monday.plusDays(1), summary.bestDay)
    }

    @Test
    fun daysWithoutCheckIn_neverWinBestDay() {
        val days = listOf(day(0, done = false, mood = 5, habitsDone = 5), day(1, mood = 2))
        val summary = assertNotNull(summarizeWeek(days))
        assertEquals(monday.plusDays(1), summary.bestDay)
        assertEquals(2.0, summary.moodAverage)
    }
}
