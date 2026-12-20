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
import com.personalorganizer.R
import com.personalorganizer.ui.nav.AppDeepLink

object NotificationHelper {
    const val CHANNEL_CHECKIN = "checkin_reminders"

    const val NOTIF_ID_DAILY = 2001
    const val NOTIF_ID_RESCUE = 2002

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val checkInChannel = NotificationChannel(
            CHANNEL_CHECKIN,
            context.getString(R.string.notif_channel_checkin_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notif_channel_checkin_desc)
        }
        manager.createNotificationChannel(checkInChannel)
    }

    /** True only when check-in notifications can actually appear (permission, app switch and channel). */
    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = manager.getNotificationChannel(CHANNEL_CHECKIN) ?: return true
        return channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    @SuppressLint("MissingPermission")
    fun showDailyCheckIn(context: Context, epochDay: Long, currentStreak: Int) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)
        val body = if (currentStreak > 0) {
            if (currentStreak == 1) {
                context.getString(R.string.notif_daily_body_streak_one)
            } else {
                context.getString(R.string.notif_daily_body_streak, currentStreak)
            }
        } else {
            context.getString(R.string.notif_daily_body)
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
    fun showRescue(context: Context, epochDay: Long, currentStreak: Int) {
        if (!hasNotificationPermission(context)) return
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
