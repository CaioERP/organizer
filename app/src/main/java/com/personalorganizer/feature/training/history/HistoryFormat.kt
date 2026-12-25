package com.personalorganizer.feature.training.history

import com.personalorganizer.feature.today.monthPtBr
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PtBr = Locale.forLanguageTag("pt-BR")
private val DayMonthFormatter = DateTimeFormatter.ofPattern("dd/MM", PtBr)
private val TimeHHmmFormatter = DateTimeFormatter.ofPattern("HH:mm", PtBr)

/** "dezembro"; se o ano for outro, "novembro de 2025". */
internal fun formatHistoryMonthHeader(month: YearMonth, today: LocalDate): String {
    val name = monthPtBr(month.month)
    return if (month.year == today.year) name else "$name de ${month.year}"
}

/** "qui., 24/12, 52 min". */
internal fun formatHistoryRowSupporting(day: LocalDate, startedAt: Long, endedAt: Long): String =
    "${shortWeekdayPtBr(day.dayOfWeek)}, ${DayMonthFormatter.format(day)}, ${formatWorkoutDuration(startedAt, endedAt)}"

/** "52 min", "1 h", "1 h 15 min". */
internal fun formatWorkoutDuration(startedAt: Long, endedAt: Long): String {
    val totalMinutes = ((endedAt - startedAt).coerceAtLeast(0L) / 60_000L).toInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours == 0 -> "$totalMinutes min"
        minutes == 0 -> "$hours h"
        else -> "$hours h $minutes min"
    }
}

/** "19:10". */
internal fun formatClockHHmm(time: LocalTime): String = TimeHHmmFormatter.format(time)

/** 450_000 → "450 kg"; 1_200_000 → "1.200 kg"; 42_500 → "42,5 kg". */
internal fun formatVolumeKg(volumeGrams: Long): String {
    val kg = BigDecimal.valueOf(volumeGrams, 3).stripTrailingZeros()
    val formatter = NumberFormat.getNumberInstance(PtBr).apply {
        maximumFractionDigits = 2
        isGroupingUsed = true
    }
    return "${formatter.format(kg)} kg"
}

private fun shortWeekdayPtBr(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
    DayOfWeek.MONDAY -> "seg."
    DayOfWeek.TUESDAY -> "ter."
    DayOfWeek.WEDNESDAY -> "qua."
    DayOfWeek.THURSDAY -> "qui."
    DayOfWeek.FRIDAY -> "sex."
    DayOfWeek.SATURDAY -> "sáb."
    DayOfWeek.SUNDAY -> "dom."
}
