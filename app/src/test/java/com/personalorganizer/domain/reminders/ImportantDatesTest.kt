package com.personalorganizer.domain.reminders

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImportantDatesTest {
    @Test
    fun nextOccurrence_thisYearOrNext() {
        val from = LocalDate.of(2026, 6, 15)
        assertEquals(LocalDate.of(2026, 6, 15), ImportantDates.nextOccurrence(6, 15, from))
        assertEquals(LocalDate.of(2026, 8, 10), ImportantDates.nextOccurrence(8, 10, from))
        assertEquals(LocalDate.of(2027, 3, 1), ImportantDates.nextOccurrence(3, 1, from))
    }

    @Test
    fun leapDayBirthday_nonLeapYear() {
        assertEquals(
            LocalDate.of(2027, 2, 28),
            ImportantDates.nextOccurrence(2, 29, LocalDate.of(2027, 1, 10)),
        )
        assertEquals(
            LocalDate.of(2028, 2, 29),
            ImportantDates.nextOccurrence(2, 29, LocalDate.of(2027, 3, 1)),
        )
    }

    @Test
    fun ageOn_withYear() {
        assertEquals(58, ImportantDates.ageOn(1968, LocalDate.of(2026, 5, 10)))
    }

    @Test
    fun ageOn_withoutYear_isNull() {
        assertNull(ImportantDates.ageOn(null, LocalDate.of(2026, 5, 10)))
    }

    @Test
    fun alertWindow_default3AndZero() {
        val alertDays = setOf(0, 3)
        assertTrue(ImportantDates.isInAlertWindow(12, 23, alertDays, LocalDate.of(2026, 12, 20)))
        assertTrue(ImportantDates.isInAlertWindow(12, 23, alertDays, LocalDate.of(2026, 12, 23)))
        assertFalse(ImportantDates.isInAlertWindow(12, 23, alertDays, LocalDate.of(2026, 12, 21)))
        assertFalse(ImportantDates.isInAlertWindow(12, 23, alertDays, LocalDate.of(2026, 12, 19)))
    }

    @Test
    fun countdownValues() {
        assertEquals(DateCountdown.Today, ImportantDates.countdown(0))
        assertEquals(DateCountdown.Tomorrow, ImportantDates.countdown(1))
        assertEquals(DateCountdown.InDays(5), ImportantDates.countdown(5))
    }
}
