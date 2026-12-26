package com.personalorganizer.feature.training.history

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import com.personalorganizer.R
import com.personalorganizer.domain.workout.workoutMinutes
import com.personalorganizer.feature.today.monthPtBr
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PtBr = Locale.forLanguageTag("pt-BR")
private val DayMonthFormatter = DateTimeFormatter.ofPattern("dd/MM", PtBr)
private val TimeHHmmFormatter = DateTimeFormatter.ofPattern("HH:mm", PtBr)

/** "dezembro"; se o ano for outro, "novembro de 2025". */
@Composable
internal fun formatHistoryMonthHeader(month: YearMonth, today: LocalDate): String {
    val name = monthPtBr(month.month)
    return if (month.year == today.year) name else stringResource(R.string.history_month_year, name, month.year)
}

/** "qui., 24/12, 52 min". */
@Composable
internal fun formatHistoryRowSupporting(day: LocalDate, startedAt: Long, endedAt: Long): String =
    stringResource(
        R.string.history_row_supporting,
        stringArrayResource(R.array.history_weekdays_short)[day.dayOfWeek.ordinal],
        DayMonthFormatter.format(day),
        formatWorkoutDuration(startedAt, endedAt),
    )

/** "52 min", "1 h", "1 h 15 min". */
@Composable
internal fun formatWorkoutDuration(startedAt: Long, endedAt: Long): String =
    formatWorkoutDuration(workoutMinutes(startedAt, endedAt))

/** "52 min", "1 h", "1 h 15 min". */
@Composable
internal fun formatWorkoutDuration(totalMinutes: Int): String {
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours == 0 -> stringResource(R.string.history_duration_minutes, totalMinutes)
        minutes == 0 -> stringResource(R.string.history_duration_hours, hours)
        else -> stringResource(R.string.history_duration_hours_minutes, hours, minutes)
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
