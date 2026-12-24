package com.personalorganizer.core.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.personalorganizer.data.repo.BrainReminderRepository
import com.personalorganizer.data.settings.SettingsRepository
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

class BrainReminderScheduler(
    context: Context,
    private val clock: Clock,
    private val zone: () -> ZoneId,
    private val repo: BrainReminderRepository,
    private val settings: SettingsRepository,
) {
    private val appContext: Context = context.applicationContext
    private val alarmManager: AlarmManager =
        appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val scheduledIds = ConcurrentHashMap.newKeySet<Long>()

    suspend fun schedule() {
        val current = settings.settings.first()
        if (!current.onboardingDone) {
            cancelAllScheduled()
            return
        }
        val now = clock.instant()
        val currentZone = zone()
        val all = repo.getAllReminders()
        val activeTimedIds = HashSet<Long>()

        for (reminder in all) {
            val dueEpoch = reminder.nextDueEpochDay
            val minute = reminder.minuteOfDay
            if (dueEpoch == null || minute == null) {
                cancelForId(reminder.id)
                continue
            }
            val dueDate = LocalDate.ofEpochDay(dueEpoch)
            val time = LocalTime.of(minute / 60, minute % 60)
            val triggerAt = LocalDateTime.of(dueDate, time).atZone(currentZone).toInstant()
            if (!triggerAt.isAfter(now)) {
                cancelForId(reminder.id)
                continue
            }
            val targetDay = ReminderPlanner.logicalDayOfTrigger(triggerAt, currentZone).toEpochDay()
            val pi = timedPendingIntent(reminder.id, targetDay)
            scheduleExactOrInexact(triggerAt.toEpochMilli(), pi)
            activeTimedIds.add(reminder.id)
            scheduledIds.add(reminder.id)
        }

        val removedIds = scheduledIds.filter { it !in activeTimedIds }
        for (id in removedIds) {
            cancelForId(id)
            scheduledIds.remove(id)
        }
    }

    fun cancel(id: Long) {
        cancelForId(id)
        scheduledIds.remove(id)
    }

    private fun cancelAllScheduled() {
        for (id in scheduledIds.toList()) {
            cancelForId(id)
            scheduledIds.remove(id)
        }
    }

    private fun cancelForId(id: Long) {
        alarmManager.cancel(timedPendingIntent(id, targetEpochDay = null))
    }

    private fun scheduleExactOrInexact(triggerMs: Long, pendingIntent: PendingIntent) {
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
        if (canExact) {
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerMs,
                    pendingIntent,
                )
                return
            } catch (_: SecurityException) {
            }
        }
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerMs,
            pendingIntent,
        )
    }

    private fun timedPendingIntent(id: Long, targetEpochDay: Long?): PendingIntent {
        val intent = Intent(appContext, ReminderReceiver::class.java).apply {
            action = ACTION_BRAIN_TIMED
            putExtra(EXTRA_REMINDER_ID, id)
            if (targetEpochDay != null) {
                putExtra(ReminderScheduler.EXTRA_TARGET_EPOCH_DAY, targetEpochDay)
            }
        }
        return PendingIntent.getBroadcast(
            appContext,
            REQ_BRAIN_BASE + id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_BRAIN_TIMED = "com.personalorganizer.ACTION_BRAIN_TIMED"
        const val ACTION_BRAIN_DONE = "com.personalorganizer.ACTION_BRAIN_DONE"
        const val ACTION_BRAIN_SKIP = "com.personalorganizer.ACTION_BRAIN_SKIP"
        const val EXTRA_REMINDER_ID = "reminder_id"
        const val EXTRA_DUE_EPOCH_DAY = "due_epoch_day"
        const val REQ_BRAIN_BASE = 10_000
    }
}
