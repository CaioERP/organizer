package com.personalorganizer.core.time

import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

const val DAY_ROLLOVER_HOUR = 4

class LogicalDay(
    private val clock: Clock,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    fun today(): LocalDate = dayOf(clock.instant())

    fun nowMillis(): Long = clock.millis()

    fun dayOf(instant: Instant): LocalDate {
        val local = instant.atZone(zone()).toLocalDateTime()
        return if (local.hour < DAY_ROLLOVER_HOUR) {
            local.toLocalDate().minusDays(1)
        } else {
            local.toLocalDate()
        }
    }

    fun timeOf(instant: Instant): LocalTime = instant.atZone(zone()).toLocalTime()

    /** Quando o relógio marca [time] dentro do dia lógico [day]: antes das 4 h já é o dia de calendário seguinte. */
    fun instantOf(day: LocalDate, time: LocalTime): Instant {
        val date = if (time.hour < DAY_ROLLOVER_HOUR) day.plusDays(1) else day
        return date.atTime(time).atZone(zone()).toInstant()
    }

    /** Quando o relógio marca [time] na mesma data de calendário de [reference], [plusDays] dias depois. */
    fun sameDayAt(reference: Instant, time: LocalTime, plusDays: Long): Instant {
        val currentZone = zone()
        val date = reference.atZone(currentZone).toLocalDate().plusDays(plusDays)
        return date.atTime(time).atZone(currentZone).toInstant()
    }

    fun nextRollover(): Instant {
        val currentZone = zone()
        val now = clock.instant().atZone(currentZone)
        val targetDate = if (now.hour < DAY_ROLLOVER_HOUR) {
            now.toLocalDate()
        } else {
            now.toLocalDate().plusDays(1)
        }
        return targetDate.atTime(DAY_ROLLOVER_HOUR, 0).atZone(currentZone).toInstant()
    }
}

fun LocalDate.weekStart(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))

fun LocalDate.isInCheckInWindow(today: LocalDate): Boolean = this in today.minusDays(3)..today
