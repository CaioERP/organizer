package com.personalorganizer.feature.today

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.util.Locale

private val ptBr: Locale = Locale.forLanguageTag("pt-BR")

internal fun weekdayPtBr(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
    DayOfWeek.MONDAY -> "segunda"
    DayOfWeek.TUESDAY -> "terça"
    DayOfWeek.WEDNESDAY -> "quarta"
    DayOfWeek.THURSDAY -> "quinta"
    DayOfWeek.FRIDAY -> "sexta"
    DayOfWeek.SATURDAY -> "sábado"
    DayOfWeek.SUNDAY -> "domingo"
}

internal fun monthPtBr(month: Month): String = when (month) {
    Month.JANUARY -> "janeiro"
    Month.FEBRUARY -> "fevereiro"
    Month.MARCH -> "março"
    Month.APRIL -> "abril"
    Month.MAY -> "maio"
    Month.JUNE -> "junho"
    Month.JULY -> "julho"
    Month.AUGUST -> "agosto"
    Month.SEPTEMBER -> "setembro"
    Month.OCTOBER -> "outubro"
    Month.NOVEMBER -> "novembro"
    Month.DECEMBER -> "dezembro"
}

fun formatWeekdayDate(day: LocalDate): String =
    "${weekdayPtBr(day.dayOfWeek)}, ${day.dayOfMonth} de ${monthPtBr(day.month)}"

fun formatLongDate(day: LocalDate, includeYear: Boolean = false): String {
    val base = formatWeekdayDate(day).replaceFirstChar { it.titlecase(ptBr) }
    return if (includeYear) "$base de ${day.year}" else base
}
