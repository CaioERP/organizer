package com.personalorganizer.domain.reminders

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class Repeat {
    ONCE,
    DAILY,
    WEEKLY,
    MONTHLY,
    YEARLY,
}

data class RecurrenceRule(
    val repeat: Repeat,
    val anchor: LocalDate,
)

object Recurrence {
    fun occurrenceOnOrAfter(rule: RecurrenceRule, date: LocalDate): LocalDate? {
        if (!date.isAfter(rule.anchor)) return rule.anchor
        if (rule.repeat == Repeat.ONCE) return null
        return nextAfter(rule, date.minusDays(1))
    }

    fun nextAfter(rule: RecurrenceRule, due: LocalDate): LocalDate? {
        if (due.isBefore(rule.anchor)) return rule.anchor
        return when (rule.repeat) {
            Repeat.ONCE -> null
            Repeat.DAILY -> due.plusDays(1)
            Repeat.WEEKLY -> {
                val days = ChronoUnit.DAYS.between(rule.anchor, due)
                rule.anchor.plusWeeks(days / 7L + 1L)
            }
            Repeat.MONTHLY -> {
                val ym = YearMonth.from(due)
                val sameMonth = clampDay(ym, rule.anchor.dayOfMonth)
                if (sameMonth.isAfter(due)) sameMonth else clampDay(ym.plusMonths(1), rule.anchor.dayOfMonth)
            }
            Repeat.YEARLY -> {
                val sameYear = clampDay(YearMonth.of(due.year, rule.anchor.month), rule.anchor.dayOfMonth)
                if (sameYear.isAfter(due)) sameYear else clampDay(YearMonth.of(due.year + 1, rule.anchor.month), rule.anchor.dayOfMonth)
            }
        }
    }

    fun occurrencesBetween(rule: RecurrenceRule, from: LocalDate, to: LocalDate): List<LocalDate> {
        if (to.isBefore(from)) return emptyList()
        val result = mutableListOf<LocalDate>()
        var current = occurrenceOnOrAfter(rule, from)
        while (current != null && !current.isAfter(to)) {
            result.add(current)
            current = nextAfter(rule, current)
        }
        return result
    }

    fun advanceFromToday(rule: RecurrenceRule, due: LocalDate, today: LocalDate): LocalDate? {
        val base = if (due.isAfter(today)) due else today
        return nextAfter(rule, base)
    }

    private fun clampDay(ym: YearMonth, desiredDay: Int): LocalDate =
        ym.atDay(minOf(desiredDay, ym.lengthOfMonth()))
}
