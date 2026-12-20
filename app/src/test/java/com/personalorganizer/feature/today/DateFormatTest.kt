package com.personalorganizer.feature.today

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals

class DateFormatTest {
    @Test
    fun longDate_ptBr() {
        assertEquals("Sábado, 19 de dezembro", formatLongDate(LocalDate.of(2026, 12, 19)))
        assertEquals("Sexta, 19 de dezembro de 2025", formatLongDate(LocalDate.of(2025, 12, 19), includeYear = true))
    }

    @Test
    fun weekdayDate_ptBr() {
        assertEquals("quinta, 17 de dezembro", formatWeekdayDate(LocalDate.of(2026, 12, 17)))
    }
}
