package com.personalorganizer.core.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.personalorganizer.App
import com.personalorganizer.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == null) return
        val app = context.applicationContext as? App ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                handleIntent(context.applicationContext, app.container, intent)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        /** Lê os extras do intent e executa a ação; separado do onReceive para ser testável. */
        internal suspend fun handleIntent(context: Context, container: AppContainer, intent: Intent) {
            val action = intent.action ?: return
            val targetEpochDay = intent.getLongExtra(ReminderScheduler.EXTRA_TARGET_EPOCH_DAY, Long.MIN_VALUE)
                .takeIf { it != Long.MIN_VALUE }
            val reminderId = intent.getLongExtra(BrainReminderScheduler.EXTRA_REMINDER_ID, -1L)
                .takeIf { it > 0L }
            val dueEpochDay = intent.getLongExtra(BrainReminderScheduler.EXTRA_DUE_EPOCH_DAY, Long.MIN_VALUE)
                .takeIf { it != Long.MIN_VALUE }
            handleAction(context, container, action, targetEpochDay, reminderId, dueEpochDay)
        }

        internal suspend fun handleAction(
            context: Context,
            container: AppContainer,
            action: String,
            targetEpochDay: Long? = null,
            reminderId: Long? = null,
            dueEpochDay: Long? = null,
        ) {
            val known = action == ReminderScheduler.ACTION_DAILY_REMINDER ||
                action == ReminderScheduler.ACTION_RESCUE_REMINDER ||
                action == BrainReminderScheduler.ACTION_BRAIN_TIMED ||
                action == BrainReminderScheduler.ACTION_BRAIN_DONE ||
                action == BrainReminderScheduler.ACTION_BRAIN_SKIP
            if (!known) return

            try {
                val currentSettings = container.settings.settings.first()
                if (!currentSettings.onboardingDone) return

                val today = container.logicalDay.today()
                when (action) {
                    BrainReminderScheduler.ACTION_BRAIN_DONE -> {
                        if (reminderId != null) {
                            container.reminders.cancelBrainReminder(reminderId)
                            container.brainReminders.markDone(reminderId, dueEpochDay)
                            NotificationHelper.cancelBrainTimedNotification(context, reminderId)
                        }
                        return
                    }
                    BrainReminderScheduler.ACTION_BRAIN_SKIP -> {
                        if (reminderId != null) {
                            container.reminders.cancelBrainReminder(reminderId)
                            container.brainReminders.skip(reminderId, dueEpochDay)
                            NotificationHelper.cancelBrainTimedNotification(context, reminderId)
                        }
                        return
                    }
                    BrainReminderScheduler.ACTION_BRAIN_TIMED -> {
                        if (targetEpochDay != null && targetEpochDay != today.toEpochDay()) return
                        val reminder = reminderId?.let { container.brainReminders.getReminder(it) } ?: return
                        val dueEpoch = reminder.nextDueEpochDay ?: return
                        val dueDate = LocalDate.ofEpochDay(dueEpoch)
                        val dueLogicalDay = reminder.minuteOfDay?.let { m ->
                            ReminderPlanner.logicalDayForWallClock(dueDate, LocalTime.of(m / 60, m % 60))
                        } ?: dueDate
                        if (dueLogicalDay.toEpochDay() <= today.toEpochDay()) {
                            NotificationHelper.showBrainTimedReminder(context, reminder)
                        }
                        return
                    }
                }

                // A delayed (inexact) alarm can land after the 04:00 rollover: never notify about another day.
                if (targetEpochDay != null && targetEpochDay != today.toEpochDay()) return
                val dayState = container.checkIns.observeDay(today).first()
                val hasCategories = dayState.categories.isNotEmpty()

                when (action) {
                    ReminderScheduler.ACTION_DAILY_REMINDER -> {
                        val untimedDue = container.brainReminders.observeDueOrOverdue(today).first()
                            .filter { it.time == null }
                        val datesInWindow = container.brainReminders.observeDatesInAlertWindow(today).first()
                        val summaryLines = untimedDue.map { it.title } + datesInWindow.map { it.title }
                        val checkInShouldNotify = ReminderPlanner.dailyAppliesTo(currentSettings, today) &&
                            ReminderPlanner.shouldNotifyDaily(dayState.completed, dayState.paused, hasCategories)
                        if (checkInShouldNotify) {
                            val streak = container.streaks.summary().checkIn.current
                            NotificationHelper.showDailyCheckIn(
                                context = context,
                                epochDay = today.toEpochDay(),
                                currentStreak = streak,
                                extraSummaryCount = summaryLines.size,
                            )
                        } else if (summaryLines.isNotEmpty()) {
                            NotificationHelper.showBrainDailySummary(
                                context = context,
                                epochDay = today.toEpochDay(),
                                lines = summaryLines,
                            )
                        }
                    }
                    ReminderScheduler.ACTION_RESCUE_REMINDER -> {
                        if (!ReminderPlanner.rescueAppliesTo(currentSettings, today)) return
                        val streak = container.streaks.summary().checkIn.current
                        if (
                            ReminderPlanner.shouldNotifyRescue(
                                dayCompleted = dayState.completed,
                                dayPaused = dayState.paused,
                                hasActiveCategories = hasCategories,
                                checkInStreak = streak,
                                dailyTime = currentSettings.reminderTime,
                                rescueTime = currentSettings.rescueTime,
                                dailyDaysNotEmpty = currentSettings.reminderDays.isNotEmpty(),
                            )
                        ) {
                            NotificationHelper.showRescue(context, today.toEpochDay(), streak)
                        }
                    }
                }
            } finally {
                container.reminders.rescheduleAll()
            }
        }
    }
}
