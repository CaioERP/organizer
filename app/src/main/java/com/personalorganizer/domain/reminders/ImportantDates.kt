package com.personalorganizer.domain.reminders

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

sealed interface DateCountdown {
    data object Today : DateCountdown
    data object Tomorrow : DateCountdown
    data class InDays(val days: Int) : DateCountdown
}

object ImportantDates {
    fun nextOccurrence(month: Int, day: Int, from: LocalDate): LocalDate {
        val thisYear = dateInYear(from.year, month, day)
        return if (!thisYear.isBefore(from)) {
            thisYear
        } else {
            dateInYear(from.year + 1, month, day)
        }
    }

    fun daysUntil(month: Int, day: Int, today: LocalDate): Int =
        ChronoUnit.DAYS.between(today, nextOccurrence(month, day, today)).toInt()

    fun ageOn(year: Int?, occurrence: LocalDate): Int? =
        year?.let { occurrence.year - it }

    fun isInAlertWindow(month: Int, day: Int, alertDaysBefore: Set<Int>, today: LocalDate): Boolean =
        daysUntil(month, day, today) in alertDaysBefore

    fun countdown(daysUntil: Int): DateCountdown = when (daysUntil) {
        0 -> DateCountdown.Today
        1 -> DateCountdown.Tomorrow
        else -> DateCountdown.InDays(daysUntil)
    }

    private fun dateInYear(year: Int, month: Int, day: Int): LocalDate {
        val ym = YearMonth.of(year, month)
        return ym.atDay(minOf(day, ym.lengthOfMonth()))
    }
}
