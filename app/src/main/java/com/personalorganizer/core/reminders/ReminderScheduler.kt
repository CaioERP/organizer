package com.personalorganizer.core.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.settings.Settings
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.widget.RolloverReceiver
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList

interface ReminderScheduling {
    suspend fun rescheduleAll()
    fun canScheduleExact(): Boolean
    fun registerExtraScheduler(block: suspend () -> Unit)
    fun cancelBrainReminder(id: Long) {}
}

class ReminderScheduler(
    context: Context,
    private val clock: Clock,
    private val zone: () -> ZoneId,
    private val settings: SettingsRepository,
    private val hasDailyBrainItems: suspend () -> Boolean = { false },
    private val onCancelBrainReminder: (Long) -> Unit = {},
) : ReminderScheduling {
    private val appContext: Context = context.applicationContext
    private val alarmManager: AlarmManager =
        appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private val extraSchedulers = CopyOnWriteArrayList<suspend () -> Unit>()

    override fun registerExtraScheduler(block: suspend () -> Unit) {
        extraSchedulers.add(block)
    }

    override fun cancelBrainReminder(id: Long) {
        onCancelBrainReminder(id)
    }

    override fun canScheduleExact(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    override suspend fun rescheduleAll() {
        val current = settings.settings.first()
        if (current.onboardingDone) {
            val includeAllDaysForBrain = hasDailyBrainItems()
            scheduleFor(current, includeAllDaysForBrain)
        } else {
            cancelAll()
        }
        scheduleRollover()
        extraSchedulers.forEach { it() }
    }

    fun scheduleRollover() {
        val triggerAt = LogicalDay(clock, zone).nextRollover()
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAt.toEpochMilli(),
            rolloverPendingIntent(),
        )
    }

    private fun rolloverPendingIntent(): PendingIntent {
        val intent = Intent(appContext, RolloverReceiver::class.java).apply {
            action = ACTION_ROLLOVER
        }
        return PendingIntent.getBroadcast(
            appContext,
            REQ_ROLLOVER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun scheduleFor(current: Settings, includeAllDaysForBrain: Boolean = false) {
        val now = clock.instant()
        val currentZone = zone()
        val dailyDays = if (includeAllDaysForBrain) DayOfWeek.entries.toSet() else current.reminderDays

        val dailyAt = ReminderPlanner.nextDailyTrigger(
            now = now,
            zone = currentZone,
            time = current.reminderTime,
            days = dailyDays,
        )
        scheduleOrCancel(ACTION_DAILY_REMINDER, REQ_DAILY, dailyAt, currentZone)

        val rescueAt = ReminderPlanner.nextRescueTrigger(
            now = now,
            zone = currentZone,
            settings = current,
        )
        scheduleOrCancel(ACTION_RESCUE_REMINDER, REQ_RESCUE, rescueAt, currentZone)
    }

    fun scheduleExactOrInexact(triggerAt: Instant, pendingIntent: PendingIntent) {
        val triggerMs = triggerAt.toEpochMilli()
        if (canScheduleExact()) {
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerMs,
                    pendingIntent,
                )
                return
            } catch (_: SecurityException) {
                // Fall back to inexact alarm if exact alarm permission is revoked concurrently
            }
        }
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerMs,
            pendingIntent,
        )
    }

    fun cancel(pendingIntent: PendingIntent) {
        alarmManager.cancel(pendingIntent)
    }

    fun cancelAll() {
        alarmManager.cancel(receiverPendingIntent(ACTION_DAILY_REMINDER, REQ_DAILY))
        alarmManager.cancel(receiverPendingIntent(ACTION_RESCUE_REMINDER, REQ_RESCUE))
    }

    private fun scheduleOrCancel(action: String, requestCode: Int, triggerAt: Instant?, zone: ZoneId) {
        if (triggerAt == null) {
            alarmManager.cancel(receiverPendingIntent(action, requestCode))
        } else {
            val targetDay = ReminderPlanner.logicalDayOfTrigger(triggerAt, zone).toEpochDay()
            scheduleExactOrInexact(triggerAt, receiverPendingIntent(action, requestCode, targetDay))
        }
    }

    private fun receiverPendingIntent(action: String, requestCode: Int, targetEpochDay: Long? = null): PendingIntent {
        val intent = Intent(appContext, ReminderReceiver::class.java).apply {
            this.action = action
            // Extras do not take part in PendingIntent matching, so cancel() still finds this alarm.
            if (targetEpochDay != null) putExtra(EXTRA_TARGET_EPOCH_DAY, targetEpochDay)
        }
        return PendingIntent.getBroadcast(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_DAILY_REMINDER = "com.personalorganizer.ACTION_DAILY_REMINDER"
        const val ACTION_RESCUE_REMINDER = "com.personalorganizer.ACTION_RESCUE_REMINDER"
        const val ACTION_ROLLOVER = "com.personalorganizer.ACTION_ROLLOVER"

        const val REQ_DAILY = 1001
        const val REQ_RESCUE = 1002
        const val REQ_ROLLOVER = 1003

        const val EXTRA_TARGET_EPOCH_DAY = "target_epoch_day"
    }
}
