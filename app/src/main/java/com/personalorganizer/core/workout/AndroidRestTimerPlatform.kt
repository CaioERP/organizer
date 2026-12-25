package com.personalorganizer.core.workout

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.personalorganizer.core.reminders.NotificationHelper

private const val TAG = "RestTimer"
private const val BACKUP_REQUEST_CODE = 3001

/** Serviço, alarme reserva, aviso e notificação de verdade. Nada aqui pode derrubar o app. */
internal class AndroidRestTimerPlatform(
    private val context: Context,
    private val alerts: RestAlertPlayer,
) : RestTimerPlatform {
    override fun scheduleBackup(run: TimerRun) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val operation = PendingIntent.getBroadcast(
            context,
            BACKUP_REQUEST_CODE,
            backupIntent(context).putExtra(RestTimerService.EXTRA_TOKEN, run.token),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, run.endsAtElapsed, operation)
                return
            } catch (e: SecurityException) {
                Log.w(TAG, "Alarme exato negado", e)
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, run.endsAtElapsed, operation)
    }

    override fun cancelBackup() = cancelBackupAlarm(context)

    override fun showRunning(run: TimerRun) {
        NotificationManagerCompat.from(context).cancel(RestNotification.ENDED_ID)
        try {
            ContextCompat.startForegroundService(context, Intent(context, RestTimerService::class.java))
        } catch (e: Exception) {
            // O Android 12+ pode recusar com o app em segundo plano; o alarme reserva avisa do mesmo jeito.
            Log.w(TAG, "Serviço do timer recusado", e)
        }
    }

    // Sem stopService: parar um serviço que ainda não entrou em primeiro plano derruba o app. Ele mesmo para
    // ao ver o timer vazio.
    override fun hide() = cancelTimerNotifications(context)

    @SuppressLint("MissingPermission")
    override fun alert(run: TimerRun, fromBackup: Boolean) {
        alerts.play(fromBackup)
        // No fim de uma série por tempo vem em seguida o descanso, com a notificação dele.
        if (run.kind != TimerKind.REST) return
        if (!NotificationHelper.hasNotificationPermission(context, RestNotification.CHANNEL_ID)) return
        NotificationHelper.ensureChannels(context)
        NotificationManagerCompat.from(context).notify(RestNotification.ENDED_ID, RestNotification.ended(context))
    }
}

/**
 * Depois de restaurar um backup o que o timer guardou fala de outro banco. Roda antes de o [RestTimer] nascer.
 */
internal fun forgetRestTimer(context: Context) {
    RestTimerStore(context.noBackupFilesDir).clear()
    cancelBackupAlarm(context)
    cancelTimerNotifications(context)
}

private fun backupIntent(context: Context) =
    Intent(context, RestAlarmReceiver::class.java).setAction(RestAlarmReceiver.ACTION_DEADLINE)

private fun cancelBackupAlarm(context: Context) {
    val operation = PendingIntent.getBroadcast(
        context,
        BACKUP_REQUEST_CODE,
        backupIntent(context),
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    ) ?: return
    context.getSystemService(AlarmManager::class.java).cancel(operation)
}

private fun cancelTimerNotifications(context: Context) {
    val notifications = NotificationManagerCompat.from(context)
    notifications.cancel(RestNotification.RUNNING_ID)
    notifications.cancel(RestNotification.ENDED_ID)
}
