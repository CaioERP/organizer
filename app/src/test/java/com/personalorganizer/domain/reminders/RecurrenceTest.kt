package com.personalorganizer.domain.reminders

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RecurrenceTest {
    @Test
    fun monthly31_clampsAndReturns() {
        val rule = RecurrenceRule(Repeat.MONTHLY, LocalDate.of(2027, 1, 31))
        val feb = Recurrence.nextAfter(rule, LocalDate.of(2027, 1, 31))
        assertEquals(LocalDate.of(2027, 2, 28), feb)
        val mar = Recurrence.nextAfter(rule, feb!!)
        assertEquals(LocalDate.of(2027, 3, 31), mar)
        val apr = Recurrence.nextAfter(rule, mar!!)
        assertEquals(LocalDate.of(2027, 4, 30), apr)
        val may = Recurrence.nextAfter(rule, apr!!)
        assertEquals(LocalDate.of(2027, 5, 31), may)
    }

    @Test
    fun yearlyLeapDay() {
        val rule = RecurrenceRule(Repeat.YEARLY, LocalDate.of(2028, 2, 29))
        val d2029 = Recurrence.nextAfter(rule, LocalDate.of(2028, 2, 29))
        assertEquals(LocalDate.of(2029, 2, 28), d2029)
        val d2032 = Recurrence.occurrenceOnOrAfter(rule, LocalDate.of(2032, 1, 1))
        assertEquals(LocalDate.of(2032, 2, 29), d2032)
    }

    @Test
    fun weeklyAddsSeven() {
        val rule = RecurrenceRule(Repeat.WEEKLY, LocalDate.of(2026, 12, 20))
        assertEquals(LocalDate.of(2026, 12, 27), Recurrence.nextAfter(rule, LocalDate.of(2026, 12, 20)))
    }

    @Test
    fun dailyAddsOne() {
        val rule = RecurrenceRule(Repeat.DAILY, LocalDate.of(2026, 12, 20))
        assertEquals(LocalDate.of(2026, 12, 21), Recurrence.nextAfter(rule, LocalDate.of(2026, 12, 20)))
    }

    @Test
    fun onceHasNoNext() {
        val rule = RecurrenceRule(Repeat.ONCE, LocalDate.of(2026, 12, 20))
        assertNull(Recurrence.nextAfter(rule, LocalDate.of(2026, 12, 20)))
        assertNull(Recurrence.occurrenceOnOrAfter(rule, LocalDate.of(2026, 12, 21)))
        assertEquals(LocalDate.of(2026, 12, 20), Recurrence.occurrenceOnOrAfter(rule, LocalDate.of(2026, 12, 20)))
    }

    @Test
    fun occurrenceOnOrAfter_beforeAnchor_isAnchor() {
        val anchor = LocalDate.of(2026, 12, 25)
        val rule = RecurrenceRule(Repeat.DAILY, anchor)
        assertEquals(anchor, Recurrence.occurrenceOnOrAfter(rule, LocalDate.of(2026, 12, 20)))
    }

    @Test
    fun advanceFromToday_skipsMissedCycles() {
        val rule = RecurrenceRule(Repeat.DAILY, LocalDate.of(2026, 12, 10))
        val next = Recurrence.advanceFromToday(
            rule = rule,
            due = LocalDate.of(2026, 12, 15),
            today = LocalDate.of(2026, 12, 20),
        )
        assertEquals(LocalDate.of(2026, 12, 21), next)
    }

    @Test
    fun advanceFromToday_onTime() {
        val rule = RecurrenceRule(Repeat.MONTHLY, LocalDate.of(2026, 1, 15))
        val next = Recurrence.advanceFromToday(
            rule = rule,
            due = LocalDate.of(2026, 1, 15),
            today = LocalDate.of(2026, 1, 15),
        )
        assertEquals(LocalDate.of(2026, 2, 15), next)
    }

    @Test
    fun occurrencesBetween_month() {
        val rule = RecurrenceRule(Repeat.WEEKLY, LocalDate.of(2026, 12, 6))
        val list = Recurrence.occurrencesBetween(
            rule = rule,
            from = LocalDate.of(2026, 12, 1),
            to = LocalDate.of(2026, 12, 31),
        )
        assertEquals(
            listOf(
                LocalDate.of(2026, 12, 6),
                LocalDate.of(2026, 12, 13),
                LocalDate.of(2026, 12, 20),
                LocalDate.of(2026, 12, 27),
            ),
            list,
        )
    }
}
