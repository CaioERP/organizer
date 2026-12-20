package com.personalorganizer.core.time

import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LogicalDayTest {
    private val sp = ZoneId.of("America/Sao_Paulo")

    private fun logicalDayAt(localIso: String, zone: ZoneId = sp): LogicalDay {
        val instant = LocalDateTime.parse(localIso).atZone(zone).toInstant()
        return LogicalDay(Clock.fixed(instant, zone)) { zone }
    }

    private fun dayAt(localIso: String, zone: ZoneId = sp): LocalDate {
        return logicalDayAt(localIso, zone).today()
    }

    @Test
    fun at0130_belongsToPreviousDay() {
        assertEquals(LocalDate.of(2026, 12, 19), dayAt("2026-12-20T01:30"))
    }

    @Test
    fun at0359_belongsToPreviousDay() {
        assertEquals(LocalDate.of(2026, 12, 19), dayAt("2026-12-20T03:59"))
    }

    @Test
    fun at0400_isNewDay() {
        assertEquals(LocalDate.of(2026, 12, 20), dayAt("2026-12-20T04:00"))
    }

    @Test
    fun nextRollover_beforeFour_isSameCalendarDay() {
        val ld = logicalDayAt("2026-12-20T01:30")
        val expected = LocalDateTime.parse("2026-12-20T04:00").atZone(sp).toInstant()
        assertEquals(expected, ld.nextRollover())
    }

    @Test
    fun nextRollover_afterFour_isNextCalendarDay() {
        val ld = logicalDayAt("2026-12-19T21:30")
        val expected = LocalDateTime.parse("2026-12-20T04:00").atZone(sp).toInstant()
        assertEquals(expected, ld.nextRollover())
    }

    @Test
    fun weekStart_isSunday() {
        assertEquals(LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 19).weekStart())
    }

    @Test
    fun weekStart_ofSunday_isItself() {
        assertEquals(LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 13).weekStart())
    }

    @Test
    fun window_includesTodayAndThreeDaysBack() {
        val today = LocalDate.of(2026, 12, 19)
        assertFalse(LocalDate.of(2026, 12, 15).isInCheckInWindow(today))
        assertTrue(LocalDate.of(2026, 12, 16).isInCheckInWindow(today))
        assertTrue(LocalDate.of(2026, 12, 17).isInCheckInWindow(today))
        assertTrue(LocalDate.of(2026, 12, 18).isInCheckInWindow(today))
        assertTrue(LocalDate.of(2026, 12, 19).isInCheckInWindow(today))
        assertFalse(LocalDate.of(2026, 12, 20).isInCheckInWindow(today))
    }

    @Test
    fun dstStart_doesNotSkipOrRepeatDays() {
        val ny = ZoneId.of("America/New_York")
        assertEquals(LocalDate.of(2026, 3, 7), dayAt("2026-03-08T01:30", ny))
        assertEquals(LocalDate.of(2026, 3, 7), dayAt("2026-03-08T03:30", ny))
        assertEquals(LocalDate.of(2026, 3, 8), dayAt("2026-03-08T04:30", ny))
    }
}
