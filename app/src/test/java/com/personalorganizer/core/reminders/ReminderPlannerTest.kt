package com.personalorganizer.core.reminders

import com.personalorganizer.data.settings.Settings
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReminderPlannerTest {
    private val sp = ZoneId.of("America/Sao_Paulo")

    private fun instant(localIso: String) = LocalDateTime.parse(localIso).atZone(sp).toInstant()

    @Test
    fun logicalMinutes_countsFromFourAm() {
        assertEquals(0, ReminderPlanner.logicalMinutes(LocalTime.of(4, 0)))
        assertEquals(1050, ReminderPlanner.logicalMinutes(LocalTime.of(21, 30)))
        assertEquals(1260, ReminderPlanner.logicalMinutes(LocalTime.of(1, 0)))
    }

    @Test
    fun rescueNotSuppressed_whenDailyBefore() {
        assertFalse(ReminderPlanner.isRescueSuppressed(LocalTime.of(21, 30), LocalTime.of(22, 30)))
    }

    @Test
    fun rescueSuppressed_whenDailyAfter() {
        assertTrue(ReminderPlanner.isRescueSuppressed(LocalTime.of(23, 0), LocalTime.of(22, 30)))
    }

    @Test
    fun rescueSuppressed_whenDailyAfterMidnight() {
        assertTrue(ReminderPlanner.isRescueSuppressed(LocalTime.of(1, 0), LocalTime.of(22, 30)))
    }

    @Test
    fun rescueSuppressed_whenSameTime() {
        assertTrue(ReminderPlanner.isRescueSuppressed(LocalTime.of(22, 30), LocalTime.of(22, 30)))
    }

    @Test
    fun nextDaily_laterToday() {
        val trigger = ReminderPlanner.nextDailyTrigger(
            now = instant("2026-12-19T20:00"),
            zone = sp,
            time = LocalTime.of(21, 30),
            days = DayOfWeek.entries.toSet(),
        )
        assertEquals(instant("2026-12-19T21:30"), trigger)
    }

    @Test
    fun nextDaily_tomorrowWhenPassed() {
        val trigger = ReminderPlanner.nextDailyTrigger(
            now = instant("2026-12-19T21:31"),
            zone = sp,
            time = LocalTime.of(21, 30),
            days = DayOfWeek.entries.toSet(),
        )
        assertEquals(instant("2026-12-20T21:30"), trigger)
    }

    @Test
    fun nextDaily_skipsUnselectedDays() {
        // 2026-12-19 is Saturday; next Monday is 2026-12-21
        val trigger = ReminderPlanner.nextDailyTrigger(
            now = instant("2026-12-19T22:00"),
            zone = sp,
            time = LocalTime.of(21, 30),
            days = setOf(DayOfWeek.MONDAY),
        )
        assertEquals(instant("2026-12-21T21:30"), trigger)
    }

    @Test
    fun nextDaily_afterMidnightUsesLogicalDay() {
        // 2026-12-19 is Saturday; 2026-12-20T01:00 belongs to logical day Saturday 2026-12-19
        assertEquals(
            LocalDate.of(2026, 12, 19),
            ReminderPlanner.logicalDayForWallClock(LocalDate.of(2026, 12, 20), LocalTime.of(1, 0)),
        )
        val trigger = ReminderPlanner.nextDailyTrigger(
            now = instant("2026-12-19T20:00"),
            zone = sp,
            time = LocalTime.of(1, 0),
            days = setOf(DayOfWeek.SATURDAY),
        )
        assertEquals(instant("2026-12-20T01:00"), trigger)
    }

    @Test
    fun nextDaily_noDays_isNull() {
        val trigger = ReminderPlanner.nextDailyTrigger(
            now = instant("2026-12-19T20:00"),
            zone = sp,
            time = LocalTime.of(21, 30),
            days = emptySet(),
        )
        assertNull(trigger)
    }

    @Test
    fun nextRescue_disabled_isNull() {
        val settings = Settings(
            onboardingDone = true,
            rescueEnabled = false,
            rescueTime = LocalTime.of(22, 30),
        )
        assertNull(ReminderPlanner.nextRescueTrigger(instant("2026-12-19T20:00"), sp, settings))
    }

    @Test
    fun nextRescue_suppressed_isNull() {
        val settings = Settings(
            onboardingDone = true,
            reminderTime = LocalTime.of(23, 0),
            reminderDays = DayOfWeek.entries.toSet(),
            rescueEnabled = true,
            rescueTime = LocalTime.of(22, 30),
        )
        assertNull(ReminderPlanner.nextRescueTrigger(instant("2026-12-19T20:00"), sp, settings))
    }

    @Test
    fun nextRescue_noDailyDays_firesEveryDay() {
        val settings = Settings(
            onboardingDone = true,
            reminderTime = LocalTime.of(23, 0), // would suppress if daily were enabled
            reminderDays = emptySet(),
            rescueEnabled = true,
            rescueTime = LocalTime.of(22, 30),
        )
        val trigger = ReminderPlanner.nextRescueTrigger(instant("2026-12-19T20:00"), sp, settings)
        assertEquals(instant("2026-12-19T22:30"), trigger)
    }

    @Test
    fun shouldNotifyDaily_falseWhenCompletedPausedOrNoCategories() {
        assertFalse(ReminderPlanner.shouldNotifyDaily(dayCompleted = true, dayPaused = false, hasActiveCategories = true))
        assertFalse(ReminderPlanner.shouldNotifyDaily(dayCompleted = false, dayPaused = true, hasActiveCategories = true))
        assertFalse(ReminderPlanner.shouldNotifyDaily(dayCompleted = false, dayPaused = false, hasActiveCategories = false))
        assertTrue(ReminderPlanner.shouldNotifyDaily(dayCompleted = false, dayPaused = false, hasActiveCategories = true))
    }

    @Test
    fun shouldNotifyRescue_falseWhenStreakZero() {
        assertFalse(
            ReminderPlanner.shouldNotifyRescue(
                dayCompleted = false,
                dayPaused = false,
                hasActiveCategories = true,
                checkInStreak = 0,
                dailyTime = LocalTime.of(21, 30),
                rescueTime = LocalTime.of(22, 30),
                dailyDaysNotEmpty = true,
            ),
        )
    }

    @Test
    fun shouldNotifyRescue_trueWhenPendingAndStreakPositive() {
        assertTrue(
            ReminderPlanner.shouldNotifyRescue(
                dayCompleted = false,
                dayPaused = false,
                hasActiveCategories = true,
                checkInStreak = 3,
                dailyTime = LocalTime.of(21, 30),
                rescueTime = LocalTime.of(22, 30),
                dailyDaysNotEmpty = true,
            ),
        )
        assertFalse(
            ReminderPlanner.shouldNotifyRescue(
                dayCompleted = false,
                dayPaused = false,
                hasActiveCategories = true,
                checkInStreak = 3,
                dailyTime = LocalTime.of(23, 0),
                rescueTime = LocalTime.of(22, 30),
                dailyDaysNotEmpty = true,
            ),
        )
    }

    // 2026-12-19 is a Saturday.
    private val saturday = LocalDate.of(2026, 12, 19)

    @Test
    fun dailyAppliesTo_respectsReminderDays() {
        assertTrue(ReminderPlanner.dailyAppliesTo(Settings(reminderDays = setOf(DayOfWeek.SATURDAY)), saturday))
        assertFalse(ReminderPlanner.dailyAppliesTo(Settings(reminderDays = setOf(DayOfWeek.MONDAY)), saturday))
        assertFalse(ReminderPlanner.dailyAppliesTo(Settings(reminderDays = emptySet()), saturday))
    }

    @Test
    fun rescueAppliesTo_respectsEnabledDaysAndSuppression() {
        assertFalse(ReminderPlanner.rescueAppliesTo(Settings(rescueEnabled = false), saturday))
        assertTrue(ReminderPlanner.rescueAppliesTo(Settings(reminderDays = emptySet()), saturday))
        assertFalse(ReminderPlanner.rescueAppliesTo(Settings(reminderDays = setOf(DayOfWeek.MONDAY)), saturday))
        assertTrue(ReminderPlanner.rescueAppliesTo(Settings(reminderDays = setOf(DayOfWeek.SATURDAY)), saturday))
        val suppressed = Settings(
            reminderDays = setOf(DayOfWeek.SATURDAY),
            reminderTime = LocalTime.of(23, 0),
            rescueTime = LocalTime.of(22, 30),
        )
        assertFalse(ReminderPlanner.rescueAppliesTo(suppressed, saturday))
    }

    @Test
    fun logicalDayOfTrigger_afterMidnightBelongsToPreviousDay() {
        assertEquals(saturday, ReminderPlanner.logicalDayOfTrigger(instant("2026-12-20T03:50"), sp))
        assertEquals(saturday, ReminderPlanner.logicalDayOfTrigger(instant("2026-12-19T21:30"), sp))
        assertEquals(saturday.plusDays(1), ReminderPlanner.logicalDayOfTrigger(instant("2026-12-20T04:05"), sp))
    }
}
