package com.personalorganizer.core.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.personalorganizer.MainActivity
import com.personalorganizer.R
import com.personalorganizer.core.workout.RestNotification
import com.personalorganizer.data.db.ReminderEntity
import com.personalorganizer.ui.nav.AppDeepLink

object NotificationHelper {
    const val CHANNEL_CHECKIN = "checkin_reminders"
    const val CHANNEL_BRAIN = "brain_reminders"

    const val NOTIF_ID_DAILY = 2001
    const val NOTIF_ID_RESCUE = 2002
    const val NOTIF_ID_BRAIN_SUMMARY = 2003
    const val NOTIF_ID_BRAIN_TIMED_BASE = 10_000

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val checkInChannel = NotificationChannel(
            CHANNEL_CHECKIN,
            context.getString(R.string.notif_channel_checkin_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notif_channel_checkin_desc)
        }
        val brainChannel = NotificationChannel(
            CHANNEL_BRAIN,
            context.getString(R.string.notif_channel_brain_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notif_channel_brain_desc)
        }
        // Sem som: quem avisa o fim é o RestAlertPlayer.
        val workoutTimerChannel = NotificationChannel(
            RestNotification.CHANNEL_ID,
            context.getString(R.string.notif_channel_workout_timer_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notif_channel_workout_timer_desc)
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(checkInChannel)
        manager.createNotificationChannel(brainChannel)
        manager.createNotificationChannel(workoutTimerChannel)
    }

    /** True only when notifications on [channelId] can actually appear (permission, app switch and channel). */
    fun hasNotificationPermission(context: Context, channelId: String = CHANNEL_CHECKIN): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = manager.getNotificationChannel(channelId) ?: return true
        return channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    @SuppressLint("MissingPermission")
    fun showDailyCheckIn(
        context: Context,
        epochDay: Long,
        currentStreak: Int,
        extraSummaryCount: Int = 0,
    ) {
        if (!hasNotificationPermission(context, CHANNEL_BRAIN)) return
        ensureChannels(context)
        val baseBody = if (currentStreak > 0) {
            if (currentStreak == 1) {
                context.getString(R.string.notif_daily_body_streak_one)
            } else {
                context.getString(R.string.notif_daily_body_streak, currentStreak)
            }
        } else {
            context.getString(R.string.notif_daily_body)
        }
        val body = if (extraSummaryCount > 0) {
            val suffix = context.resources.getQuantityString(
                R.plurals.notif_daily_extra_reminders,
                extraSummaryCount,
                extraSummaryCount,
            )
            "$baseBody · $suffix"
        } else {
            baseBody
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_CHECKIN)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_daily_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(checkInPendingIntent(context, epochDay, NOTIF_ID_DAILY))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIF_ID_DAILY, notification)
    }

    @SuppressLint("MissingPermission")
    fun showBrainDailySummary(
        context: Context,
        epochDay: Long,
        lines: List<String>,
    ) {
        if (lines.isEmpty() || !hasNotificationPermission(context, CHANNEL_BRAIN)) return
        ensureChannels(context)
        val inbox = NotificationCompat.InboxStyle()
            .setBigContentTitle(context.getString(R.string.notif_brain_summary_title))
        lines.take(5).forEach { inbox.addLine(it) }
        if (lines.size > 5) {
            inbox.setSummaryText("+ ${lines.size - 5}")
        }
        val openAppIntent = PendingIntent.getActivity(
            context,
            NOTIF_ID_BRAIN_SUMMARY,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_BRAIN)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_brain_summary_title))
            .setContentText(lines.first())
            .setStyle(inbox)
            .setContentIntent(openAppIntent)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIF_ID_BRAIN_SUMMARY, notification)
    }

    @SuppressLint("MissingPermission")
    fun showBrainTimedReminder(context: Context, reminder: ReminderEntity) {
        if (!hasNotificationPermission(context, CHANNEL_BRAIN)) return
        ensureChannels(context)
        val body = reminder.note?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.notif_brain_tap_to_view)
        val notifId = NOTIF_ID_BRAIN_TIMED_BASE + reminder.id.toInt()
        val openAppIntent = PendingIntent.getActivity(
            context,
            notifId,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val donePi = brainActionPendingIntent(context, BrainReminderScheduler.ACTION_BRAIN_DONE, reminder, notifId * 2)
        val skipPi = brainActionPendingIntent(context, BrainReminderScheduler.ACTION_BRAIN_SKIP, reminder, notifId * 2 + 1)
        val notification = NotificationCompat.Builder(context, CHANNEL_BRAIN)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(reminder.title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openAppIntent)
            .addAction(0, context.getString(R.string.notif_brain_action_done), donePi)
            .addAction(0, context.getString(R.string.notif_brain_action_skip), skipPi)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(notifId, notification)
    }

    fun cancelBrainTimedNotification(context: Context, reminderId: Long) {
        NotificationManagerCompat.from(context).cancel(NOTIF_ID_BRAIN_TIMED_BASE + reminderId.toInt())
    }

    private fun brainActionPendingIntent(
        context: Context,
        action: String,
        reminder: ReminderEntity,
        reqCode: Int,
    ): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            this.action = action
            putExtra(BrainReminderScheduler.EXTRA_REMINDER_ID, reminder.id)
            reminder.nextDueEpochDay?.let { putExtra(BrainReminderScheduler.EXTRA_DUE_EPOCH_DAY, it) }
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    @SuppressLint("MissingPermission")
    fun showRescue(context: Context, epochDay: Long, currentStreak: Int) {
        if (!hasNotificationPermission(context, CHANNEL_BRAIN)) return
        ensureChannels(context)
        val title = if (currentStreak == 1) {
            context.getString(R.string.notif_rescue_title_one)
        } else {
            context.getString(R.string.notif_rescue_title, currentStreak)
        }
        val body = context.getString(R.string.notif_rescue_body)
        val notification = NotificationCompat.Builder(context, CHANNEL_CHECKIN)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(checkInPendingIntent(context, epochDay, NOTIF_ID_RESCUE))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIF_ID_RESCUE, notification)
    }

    private fun checkInPendingIntent(context: Context, epochDay: Long, reqCode: Int): PendingIntent {
        val intent = AppDeepLink.toIntent(context, AppDeepLink.CheckIn(epochDay))
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
