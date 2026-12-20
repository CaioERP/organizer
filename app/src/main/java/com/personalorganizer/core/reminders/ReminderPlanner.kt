package com.personalorganizer.core.reminders

import com.personalorganizer.core.time.DAY_ROLLOVER_HOUR
import com.personalorganizer.data.settings.Settings
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object ReminderPlanner {
    /**
     * Converts a wall-clock time to minutes elapsed since the logical day rollover (04:00).
     * Example: 04:00 -> 0, 21:30 -> 1050, 22:30 -> 1110, 01:00 -> 1260.
     */
    fun logicalMinutes(time: LocalTime): Int {
        val shiftedHour = (time.hour - DAY_ROLLOVER_HOUR + 24) % 24
        return shiftedHour * 60 + time.minute
    }

    /**
     * Spec 5.7: if the daily reminder is scheduled at or after the rescue reminder
     * within the same logical day, rescue does not fire.
     */
    fun isRescueSuppressed(dailyTime: LocalTime, rescueTime: LocalTime): Boolean {
        return logicalMinutes(dailyTime) >= logicalMinutes(rescueTime)
    }

    fun logicalDayForWallClock(civilDate: LocalDate, time: LocalTime): LocalDate {
        return if (time.hour < DAY_ROLLOVER_HOUR) civilDate.minusDays(1) else civilDate
    }

    fun nextDailyTrigger(
        now: Instant,
        zone: ZoneId,
        time: LocalTime,
        days: Set<DayOfWeek>,
    ): Instant? {
        if (days.isEmpty()) return null
        val nowLocal = now.atZone(zone)
        val startCivilDate = nowLocal.toLocalDate()
        for (offset in 0L..8L) {
            val candidateDate = startCivilDate.plusDays(offset)
            val candidateInstant = LocalDateTime.of(candidateDate, time).atZone(zone).toInstant()
            if (!candidateInstant.isAfter(now)) continue
            val logicalDayOfTrigger = logicalDayForWallClock(candidateDate, time)
            if (logicalDayOfTrigger.dayOfWeek in days) {
                return candidateInstant
            }
        }
        return null
    }

    fun nextRescueTrigger(
        now: Instant,
        zone: ZoneId,
        settings: Settings,
    ): Instant? {
        if (!settings.rescueEnabled) return null
        val hasDaily = settings.reminderDays.isNotEmpty()
        if (hasDaily && isRescueSuppressed(settings.reminderTime, settings.rescueTime)) {
            return null
        }
        val activeDays = if (hasDaily) settings.reminderDays else DayOfWeek.entries.toSet()
        return nextDailyTrigger(now, zone, settings.rescueTime, activeDays)
    }

    fun dailyAppliesTo(settings: Settings, logicalDay: LocalDate): Boolean =
        logicalDay.dayOfWeek in settings.reminderDays

    /** Mirrors [nextRescueTrigger]: rescue follows the daily days, or every day when none are set. */
    fun rescueAppliesTo(settings: Settings, logicalDay: LocalDate): Boolean {
        if (!settings.rescueEnabled) return false
        val hasDaily = settings.reminderDays.isNotEmpty()
        if (hasDaily && isRescueSuppressed(settings.reminderTime, settings.rescueTime)) return false
        return !hasDaily || logicalDay.dayOfWeek in settings.reminderDays
    }

    fun logicalDayOfTrigger(trigger: Instant, zone: ZoneId): LocalDate {
        val local = trigger.atZone(zone)
        return logicalDayForWallClock(local.toLocalDate(), local.toLocalTime())
    }

    fun shouldNotifyDaily(
        dayCompleted: Boolean,
        dayPaused: Boolean,
        hasActiveCategories: Boolean,
    ): Boolean {
        return !dayCompleted && !dayPaused && hasActiveCategories
    }

    fun shouldNotifyRescue(
        dayCompleted: Boolean,
        dayPaused: Boolean,
        hasActiveCategories: Boolean,
        checkInStreak: Int,
        dailyTime: LocalTime,
        rescueTime: LocalTime,
        dailyDaysNotEmpty: Boolean,
    ): Boolean {
        if (dayCompleted || dayPaused || !hasActiveCategories) return false
        if (checkInStreak <= 0) return false
        if (dailyDaysNotEmpty && isRescueSuppressed(dailyTime, rescueTime)) return false
        return true
    }
}
