package com.personalorganizer.feature.brain.reminders

import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.assertEquals

class FormatReminderWhenTest {
    private val today = LocalDate.of(2026, 12, 15)

    @Test
    fun today_showsHojeAndHour() {
        assertEquals("Hoje, 9h", formatReminderWhen(LocalDateTime.of(2026, 12, 15, 9, 0), today))
    }

    @Test
    fun tomorrow_showsAmanhaAndMinutesWhenNotZero() {
        assertEquals("Amanhã, 14h30", formatReminderWhen(LocalDateTime.of(2026, 12, 16, 14, 30), today))
    }

    @Test
    fun otherDay_showsWeekdayDayAndMonth() {
        assertEquals("Dom, 20 dez, 9h", formatReminderWhen(LocalDateTime.of(2026, 12, 20, 9, 0), today))
    }

    @Test
    fun withoutTime_showsOnlyTheDay() {
        assertEquals("Hoje", formatReminderWhen(today, null, today))
        assertEquals("Qua, 30 dez", formatReminderWhen(LocalDate.of(2026, 12, 30), null, today))
    }
}
