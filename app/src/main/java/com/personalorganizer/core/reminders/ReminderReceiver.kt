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

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val app = context.applicationContext as? App ?: return
        val targetEpochDay = intent.getLongExtra(ReminderScheduler.EXTRA_TARGET_EPOCH_DAY, Long.MIN_VALUE)
            .takeIf { it != Long.MIN_VALUE }
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                handleAction(context.applicationContext, app.container, action, targetEpochDay)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        internal suspend fun handleAction(
            context: Context,
            container: AppContainer,
            action: String,
            targetEpochDay: Long? = null,
        ) {
            if (
                action != ReminderScheduler.ACTION_DAILY_REMINDER &&
                action != ReminderScheduler.ACTION_RESCUE_REMINDER
            ) {
                return
            }

            try {
                val currentSettings = container.settings.settings.first()
                if (!currentSettings.onboardingDone) return

                val today = container.logicalDay.today()
                // A delayed (inexact) alarm can land after the 04:00 rollover: never notify about another day.
                if (targetEpochDay != null && targetEpochDay != today.toEpochDay()) return
                val dayState = container.checkIns.observeDay(today).first()
                val hasCategories = dayState.categories.isNotEmpty()

                when (action) {
                    ReminderScheduler.ACTION_DAILY_REMINDER -> {
                        if (!ReminderPlanner.dailyAppliesTo(currentSettings, today)) return
                        if (ReminderPlanner.shouldNotifyDaily(dayState.completed, dayState.paused, hasCategories)) {
                            val streak = container.streaks.summary().checkIn.current
                            NotificationHelper.showDailyCheckIn(context, today.toEpochDay(), streak)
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
