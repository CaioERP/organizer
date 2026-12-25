package com.personalorganizer.core.workout

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.personalorganizer.R
import com.personalorganizer.ui.nav.AppDeepLink

/** As notificações do timer. Nenhuma diz o nome do treino nem do exercício. */
object RestNotification {
    const val CHANNEL_ID = "workout_timer"
    const val RUNNING_ID = 3001
    const val ENDED_ID = 3002
    private const val REQUEST_CODE = 3001
    private const val ENDED_TIMEOUT_MS = 30 * 60_000L

    /**
     * A contagem regressiva do serviço. [run] nulo é a notificação sem contagem, para o serviço que precisa
     * entrar em primeiro plano antes de parar.
     */
    fun running(context: Context, run: TimerRun?, remainingMs: Long): Notification {
        val title = if (run?.kind == TimerKind.SET) R.string.rest_timer_counting else R.string.rest_timer_rest
        fun builder() = base(context, title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .apply {
                if (run != null) {
                    setWhen(System.currentTimeMillis() + remainingMs)
                    setShowWhen(true)
                    setUsesChronometer(true)
                    setChronometerCountDown(true)
                }
            }
        return hiddenOnLockScreen(builder(), builder()).apply {
            if (run == null) return@apply
            if (run.kind == TimerKind.REST) {
                addAction(action(context, run, RestTimerService.ACTION_ADD, R.string.rest_timer_add))
                addAction(action(context, run, RestTimerService.ACTION_SKIP, R.string.rest_timer_skip))
            } else {
                addAction(action(context, run, RestTimerService.ACTION_STOP, R.string.rest_timer_stop))
            }
        }.build()
    }

    /** "Hora da próxima série", que some sozinha. */
    fun ended(context: Context): Notification {
        fun builder() = base(context, R.string.rest_timer_next_set)
            .setAutoCancel(true)
            .setTimeoutAfter(ENDED_TIMEOUT_MS)
        return hiddenOnLockScreen(builder(), builder()).build()
    }

    private fun base(context: Context, title: Int) = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(context.getString(title))
        .setContentIntent(
            PendingIntent.getActivity(
                context,
                REQUEST_CODE,
                AppDeepLink.toIntent(context, AppDeepLink.Workout()),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )

    /** Na tela bloqueada aparece [public], que nunca ganha ações. */
    private fun hiddenOnLockScreen(builder: NotificationCompat.Builder, public: NotificationCompat.Builder) = builder
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setPublicVersion(public.setVisibility(NotificationCompat.VISIBILITY_PUBLIC).build())

    private fun action(context: Context, run: TimerRun, action: String, label: Int) = NotificationCompat.Action(
        0,
        context.getString(label),
        PendingIntent.getService(
            context,
            REQUEST_CODE,
            Intent(context, RestTimerService::class.java)
                .setAction(action)
                .putExtra(RestTimerService.EXTRA_TOKEN, run.token),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ),
    )
}
