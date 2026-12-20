package com.personalorganizer.feature.today

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals

class DateFormatTest {
    @Test
    fun longDate_ptBr() {
        assertEquals("Sábado, 19 de dezembro", formatLongDate(LocalDate.of(2026, 12, 19)))
    }

    @Test
    fun weekdayDate_ptBr() {
        assertEquals("quinta, 17 de dezembro", formatWeekdayDate(LocalDate.of(2026, 12, 17)))
    }
}
