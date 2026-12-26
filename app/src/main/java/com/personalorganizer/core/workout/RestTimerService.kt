package com.personalorganizer.core.workout

import android.app.Notification
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import com.personalorganizer.App
import com.personalorganizer.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private const val TAG = "RestTimerService"
private const val ADD_SECONDS = 15
private const val WAKE_LOCK_SLACK_MS = 10_000L

/** Quanto esperar, no fim de uma série por tempo, pela gravação que começa o descanso dela. */
private const val SET_HANDOFF_MS = 30_000L

/**
 * Mantém a contagem viva com a tela desligada. Não guarda estado próprio: segue o [RestTimer] do container e para
 * quando não há mais o que contar. Se o sistema o recusar ou matar, o alarme reserva avisa.
 */
class RestTimerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        val container = (application as App).container
        val timer = container.restTimer
        // Antes de qualquer outra coisa: quem veio de startForegroundService tem poucos segundos para isto, mesmo
        // com um intent desconhecido ou um timer que já acabou.
        val run = (timer.state.value as? TimerState.Running)?.run
        val inForeground = goForeground(RestNotification.running(this, run, run?.let(timer::remainingMs) ?: 0))
        handle(container, intent)
        if (inForeground) watch(container) else stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        letSleep()
        super.onDestroy()
    }

    private fun handle(container: AppContainer, intent: Intent?) {
        val run = (container.restTimer.state.value as? TimerState.Running)?.run ?: return
        // A ação de uma contagem anterior não mexe na atual.
        if (intent == null || intent.getLongExtra(EXTRA_TOKEN, 0) != run.token) return
        when (intent.action) {
            ACTION_ADD -> container.restTimer.addSeconds(ADD_SECONDS)
            ACTION_SKIP -> container.restTimer.clear()
            ACTION_STOP -> {
                val tappedAt = container.restTimer.now()
                record(container) { stopTimedSet(run.setId, tappedAt) }
            }
        }
    }

    private fun watch(container: AppContainer) {
        watching?.cancel()
        watching = scope.launch {
            container.restTimer.state.collectLatest { state ->
                if (state is TimerState.Running) count(container, state.run) else end(container, state)
            }
        }
    }

    private suspend fun count(container: AppContainer, run: TimerRun) {
        val timer = container.restTimer
        var left = timer.remainingMs(run)
        keepAwake(left)
        goForeground(RestNotification.running(this, run, left))
        isCounting = true
        while (left > 0) {
            delay(left)
            left = timer.remainingMs(run)
        }
        record(container) { onDeadline(run.token, fromBackup = false) }
    }

    /**
     * Grava fora do escopo do serviço: o fim muda o estado, e isso cancela a contagem antes de a série ser gravada.
     * Uma falha não derruba o app nem deixa o serviço esperando; a série fica para o próximo início do app.
     */
    private fun record(container: AppContainer, write: suspend WorkoutRunner.() -> Unit) {
        container.appScope.launch {
            try {
                container.workoutRunner.write()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "Falha ao gravar a série", e)
                scope.launch {
                    watching?.cancel()
                    watching = scope.launch { quit(container) }
                }
            }
        }
    }

    private suspend fun end(container: AppContainer, state: TimerState) {
        // Uma série por tempo que acabou ainda vai virar descanso, neste mesmo serviço.
        if (state is TimerState.Ended && state.run.kind == TimerKind.SET) delay(SET_HANDOFF_MS)
        quit(container)
    }

    private suspend fun quit(container: AppContainer) {
        container.restAlertPlayer.awaitIdle()
        letSleep()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(lastStartId)
    }

    private fun goForeground(notification: Notification): Boolean = try {
        // O tipo só existe a partir do Android 14.
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, RestNotification.RUNNING_ID, notification, type)
        true
    } catch (e: Exception) {
        Log.e(TAG, "O sistema recusou o primeiro plano; o alarme reserva avisa", e)
        false
    }

    private fun keepAwake(remainingMs: Long) {
        val lock = wakeLock ?: getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:rest-timer")
            .apply { setReferenceCounted(false) }
            .also { wakeLock = it }
        lock.acquire(remainingMs + WAKE_LOCK_SLACK_MS)
    }

    private fun letSleep() {
        isCounting = false
        wakeLock?.takeIf { it.isHeld }?.release()
    }

    companion object {
        const val ACTION_ADD = "com.personalorganizer.workout.ADD"
        const val ACTION_SKIP = "com.personalorganizer.workout.SKIP"
        const val ACTION_STOP = "com.personalorganizer.workout.STOP"
        const val EXTRA_TOKEN = "token"

        /** Há um serviço vivo contando: o alarme reserva lhe dá a vez. */
        @Volatile
        var isCounting = false
            private set
    }
}
