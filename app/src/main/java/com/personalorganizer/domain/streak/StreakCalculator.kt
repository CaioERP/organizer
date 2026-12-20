package com.personalorganizer.domain.streak

import com.personalorganizer.core.time.weekStart
import java.time.LocalDate
import kotlin.math.min

enum class DayMark { DONE, MISSED, SKIP }

enum class StreakUnit { DAYS, WEEKS }

data class Streak(
    val current: Int,
    val best: Int,
    val unit: StreakUnit,
    val weekDone: Int? = null,
    val weekTarget: Int? = null,
)

object StreakCalculator {
    fun days(from: LocalDate, today: LocalDate, mark: (LocalDate) -> DayMark): Streak {
        if (from.isAfter(today)) return Streak(current = 0, best = 0, unit = StreakUnit.DAYS)
        var current = 0
        var best = 0
        var day = from
        while (!day.isAfter(today)) {
            when (mark(day)) {
                DayMark.DONE -> {
                    current++
                    if (current > best) best = current
                }
                DayMark.MISSED -> {
                    current = 0
                }
                DayMark.SKIP -> Unit
            }
            day = day.plusDays(1)
        }
        return Streak(current = current, best = best, unit = StreakUnit.DAYS)
    }

    fun weeks(
        from: LocalDate,
        today: LocalDate,
        doneDays: Set<LocalDate>,
        skipDays: Set<LocalDate>,
        targetForWeek: (weekStart: LocalDate) -> Int,
    ): Streak {
        if (from.isAfter(today)) {
            return Streak(current = 0, best = 0, unit = StreakUnit.WEEKS, weekDone = 0, weekTarget = 0)
        }

        val currentWeekStart = today.weekStart()
        var ws = from.weekStart()
        var current = 0
        var best = 0
        var lastWeekDone = 0
        var lastWeekTarget = 0

        while (!ws.isAfter(currentWeekStart)) {
            val applicableDays = (0L..6L)
                .map { ws.plusDays(it) }
                .filter { d -> !d.isBefore(from) && d !in skipDays }

            val rawTarget = targetForWeek(ws).coerceAtLeast(0)
            val effectiveTarget = min(rawTarget, applicableDays.size)
            val doneCount = applicableDays.count { d -> !d.isAfter(today) && d in doneDays }

            val weekMark = if (effectiveTarget == 0) {
                DayMark.SKIP
            } else if (ws.isBefore(currentWeekStart)) {
                if (doneCount >= effectiveTarget) DayMark.DONE else DayMark.MISSED
            } else {
                val remainingApplicable = applicableDays.count { d ->
                    !d.isBefore(today) && d !in doneDays
                }
                when {
                    doneCount >= effectiveTarget -> DayMark.DONE
                    doneCount + remainingApplicable < effectiveTarget -> DayMark.MISSED
                    else -> DayMark.SKIP
                }
            }

            when (weekMark) {
                DayMark.DONE -> {
                    current++
                    if (current > best) best = current
                }
                DayMark.MISSED -> {
                    current = 0
                }
                DayMark.SKIP -> Unit
            }

            if (ws == currentWeekStart) {
                lastWeekDone = doneCount
                lastWeekTarget = effectiveTarget
            }

            ws = ws.plusWeeks(1)
        }

        return Streak(
            current = current,
            best = best,
            unit = StreakUnit.WEEKS,
            weekDone = lastWeekDone,
            weekTarget = lastWeekTarget,
        )
    }
}
