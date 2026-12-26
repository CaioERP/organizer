package com.personalorganizer.core.workout

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.personalorganizer.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val SERVICE_HEAD_START_MS = 700L
private const val ALERT_TIMEOUT_MS = 5_000L

/** O alarme reserva: avisa o fim quando o serviço não existe ou falhou. */
class RestAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_DEADLINE) return
        val container = (context.applicationContext as App).container
        val token = intent.getLongExtra(RestTimerService.EXTRA_TOKEN, 0)
        val pending = goAsync()
        container.appScope.launch {
            try {
                // Os dois disparam no mesmo instante. Com o serviço vivo o aviso é dele, e a vibração forçada do
                // alarme reserva fica para quando ele falhou.
                if (RestTimerService.isCounting) delay(SERVICE_HEAD_START_MS)
                container.workoutRunner.onDeadline(token, fromBackup = true)
                // O processo precisa continuar vivo até o aviso terminar de tocar.
                withTimeoutOrNull(ALERT_TIMEOUT_MS) { container.restAlertPlayer.awaitIdle() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e("RestAlarmReceiver", "Falha ao avisar o fim do descanso", e)
            } finally {
                pending?.finish()
            }
        }
    }

    companion object {
        const val ACTION_DEADLINE = "com.personalorganizer.workout.DEADLINE"
    }
}
