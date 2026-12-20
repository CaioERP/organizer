package com.personalorganizer.domain.streak

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals

class StreakCalculatorTest {
    @Test
    fun days_countsConsecutiveDone() {
        val from = LocalDate.of(2026, 12, 14)
        val today = LocalDate.of(2026, 12, 19)
        val streak = StreakCalculator.days(from, today) { day ->
            if (day == today) DayMark.SKIP else DayMark.DONE
        }
        assertEquals(Streak(current = 5, best = 5, unit = StreakUnit.DAYS), streak)
    }

    @Test
    fun days_missedResets() {
        val from = LocalDate.of(2026, 12, 15)
        val today = LocalDate.of(2026, 12, 19)
        val marks = listOf(DayMark.DONE, DayMark.DONE, DayMark.MISSED, DayMark.DONE, DayMark.DONE)
        val streak = StreakCalculator.days(from, today) { day ->
            marks[(day.toEpochDay() - from.toEpochDay()).toInt()]
        }
        assertEquals(Streak(current = 2, best = 2, unit = StreakUnit.DAYS), streak)
    }

    @Test
    fun days_skipNeitherBreaksNorCounts() {
        val from = LocalDate.of(2026, 12, 17)
        val today = LocalDate.of(2026, 12, 19)
        val marks = listOf(DayMark.DONE, DayMark.SKIP, DayMark.DONE)
        val streak = StreakCalculator.days(from, today) { day ->
            marks[(day.toEpochDay() - from.toEpochDay()).toInt()]
        }
        assertEquals(Streak(current = 2, best = 2, unit = StreakUnit.DAYS), streak)
    }

    @Test
    fun days_todayPendingKeepsStreak() {
        val from = LocalDate.of(2026, 12, 17)
        val today = LocalDate.of(2026, 12, 19)
        val marks = listOf(DayMark.DONE, DayMark.DONE, DayMark.SKIP)
        val streak = StreakCalculator.days(from, today) { day ->
            marks[(day.toEpochDay() - from.toEpochDay()).toInt()]
        }
        assertEquals(Streak(current = 2, best = 2, unit = StreakUnit.DAYS), streak)
    }

    @Test
    fun days_bestIsLongestRun() {
        val from = LocalDate.of(2026, 12, 15)
        val today = LocalDate.of(2026, 12, 19)
        val marks = listOf(DayMark.DONE, DayMark.DONE, DayMark.DONE, DayMark.MISSED, DayMark.DONE)
        val streak = StreakCalculator.days(from, today) { day ->
            marks[(day.toEpochDay() - from.toEpochDay()).toInt()]
        }
        assertEquals(Streak(current = 1, best = 3, unit = StreakUnit.DAYS), streak)
    }

    @Test
    fun weeks_countsConsecutiveWeeks() {
        // Week 1: Nov 29..Dec 5 (3 done)
        // Week 2: Dec 6..Dec 12 (4 done)
        // Week 3: Dec 13..Dec 19 (3 done, today = Dec 19)
        val from = LocalDate.of(2026, 11, 29)
        val today = LocalDate.of(2026, 12, 19)
        val done = setOf(
            LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 4),
            LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12),
            LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 18),
        )
        val streak = StreakCalculator.weeks(from, today, done, emptySet()) { 3 }
        assertEquals(Streak(current = 3, best = 3, unit = StreakUnit.WEEKS, weekDone = 3, weekTarget = 3), streak)
    }

    @Test
    fun weeks_pastWeekBelowTargetBreaks() {
        val from = LocalDate.of(2026, 11, 29)
        val today = LocalDate.of(2026, 12, 19)
        val done = setOf(
            // Week 1: 3 done
            LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 4),
            // Week 2: only 2 done -> MISSED
            LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 10),
            // Week 3: 3 done
            LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 18),
        )
        val streak = StreakCalculator.weeks(from, today, done, emptySet()) { 3 }
        assertEquals(Streak(current = 1, best = 1, unit = StreakUnit.WEEKS, weekDone = 3, weekTarget = 3), streak)
    }

    @Test
    fun weeks_currentWeekStillPossible_isSkip() {
        // Week 1: Dec 6..12 (3 done)
        // Current week: Dec 13..19; today is Tuesday Dec 15; 1 done (Dec 14), target 3 -> still possible -> SKIP
        val from = LocalDate.of(2026, 12, 6)
        val today = LocalDate.of(2026, 12, 15)
        val done = setOf(
            LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 11),
            LocalDate.of(2026, 12, 14),
        )
        val streak = StreakCalculator.weeks(from, today, done, emptySet()) { 3 }
        assertEquals(Streak(current = 1, best = 1, unit = StreakUnit.WEEKS, weekDone = 1, weekTarget = 3), streak)
    }

    @Test
    fun weeks_currentWeekImpossible_breaks() {
        // Week 1: Dec 6..12 (3 done)
        // Current week: Dec 13..19; today is Saturday Dec 19; only 1 done -> 1 + 1 (today) = 2 < 3 -> MISSED -> current 0
        val from = LocalDate.of(2026, 12, 6)
        val today = LocalDate.of(2026, 12, 19)
        val done = setOf(
            LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 11),
            LocalDate.of(2026, 12, 14),
        )
        val streak = StreakCalculator.weeks(from, today, done, emptySet()) { 3 }
        assertEquals(Streak(current = 0, best = 1, unit = StreakUnit.WEEKS, weekDone = 1, weekTarget = 3), streak)
    }

    @Test
    fun weeks_pausedDaysReduceTarget() {
        // Week Dec 13..19: 5 paused days -> only 2 applicable days -> effectiveTarget = min(3, 2) = 2
        val from = LocalDate.of(2026, 12, 13)
        val today = LocalDate.of(2026, 12, 19)
        val skip = setOf(
            LocalDate.of(2026, 12, 13),
            LocalDate.of(2026, 12, 14),
            LocalDate.of(2026, 12, 15),
            LocalDate.of(2026, 12, 16),
            LocalDate.of(2026, 12, 17),
        )
        val done = setOf(LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 19))
        val streak = StreakCalculator.weeks(from, today, done, skip) { 3 }
        assertEquals(Streak(current = 1, best = 1, unit = StreakUnit.WEEKS, weekDone = 2, weekTarget = 2), streak)
    }

    @Test
    fun weeks_partialFirstWeek_doesNotBreak() {
        // Review Focus 3: from = Friday 2026-12-18, target 3, done Fri + Sat -> effectiveTarget 2 -> DONE
        val from = LocalDate.of(2026, 12, 18)
        val today = LocalDate.of(2026, 12, 19)
        val done = setOf(LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 19))
        val streak = StreakCalculator.weeks(from, today, done, emptySet()) { 3 }
        assertEquals(Streak(current = 1, best = 1, unit = StreakUnit.WEEKS, weekDone = 2, weekTarget = 2), streak)
    }
}
