package com.personalorganizer

import android.app.Application
import android.content.res.Configuration
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.personalorganizer.data.backup.PendingRestore
import com.personalorganizer.core.reminders.NotificationHelper
import com.personalorganizer.core.workout.TimerKind
import com.personalorganizer.core.workout.TimerRun
import com.personalorganizer.core.workout.TimerState
import com.personalorganizer.core.workout.forgetRestTimer
import com.personalorganizer.widget.WidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {
    lateinit var container: AppContainer
        @VisibleForTesting internal set

    @VisibleForTesting internal val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastFontScale: Float = 0f

    override fun onCreate() {
        super.onCreate()
        lastFontScale = resources.configuration.fontScale
        // Antes de o Room e o DataStore abrirem os arquivos: aplica uma restauração de backup pendente.
        PendingRestore.applyIfPresent(filesDir, getDatabasePath("organizer.db"))
        // O que o timer guardou fala do banco que uma restauração substituiu: sai antes de ele nascer.
        val restoredAt = PendingRestore.appliedAt(filesDir)
        if (restoredAt != null) forgetRestTimer(this)
        // Os trabalhos abaixo ficam com este container, mesmo que um teste troque o do app antes de eles começarem.
        val container = AppContainer(this)
        this.container = container
        NotificationHelper.ensureChannels(this)
        // Criado já: um descanso interrompido pela morte do processo recupera o estado e o alarme reserva.
        val timer = container.restTimer.state.value
        appScope.launch {
            if (restoredAt != null) closeRestoredWorkout(restoredAt)
            // Só depois: o banco já é o definitivo e uma restauração pendente já foi aplicada.
            sweepWorkoutMedia()
        }
        // Numa restauração o timer nasce vazio (forgetRestTimer): isto não disputa com o encerramento acima.
        val ended = (timer as? TimerState.Ended)?.run
        if (ended?.kind == TimerKind.SET) recoverTimedSet(ended)
        appScope.launch {
            container.reminders.rescheduleAll()
            // Único caminho do backup automático: este código também roda quando o processo sobe só para atender
            // um receiver (virada do dia), então o backup semanal não precisa de um `goAsync()` próprio.
            // Depois do reagendamento: uma falha do backup não pode atrapalhar os alarmes.
            try {
                container.backups.runAutoBackupIfDue()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e("App", "Falha no backup automático", e)
            }
        }
        appScope.launch {
            com.personalorganizer.widget.widgetRefreshTriggers(container).collect {
                WidgetUpdater.updateAll(this@App)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (newConfig.fontScale != lastFontScale) {
            lastFontScale = newConfig.fontScale
            appScope.launch {
                try {
                    WidgetUpdater.updateAll(this@App)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.e("App", "Falha ao atualizar os widgets após mudança de fonte", e)
                }
            }
        }
    }

    /** A série por tempo que acabou sem ser gravada. Se falhar, o próximo início repete. */
    private fun recoverTimedSet(run: TimerRun) {
        appScope.launch {
            try {
                container.workoutRunner.recoverTimedSet(run)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e("App", "Falha ao gravar a série por tempo", e)
            }
        }
    }

    /** A marca só sai depois de encerrado: se o processo morrer antes, o próximo início repete. */
    private suspend fun closeRestoredWorkout(restoredAt: Long) {
        try {
            container.sessions.closeRestored(startedUpTo = restoredAt)
            PendingRestore.clearApplied(filesDir)
            WidgetUpdater.updateAll(this@App)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.e("App", "Falha ao encerrar o treino restaurado", e)
        }
    }

    /** As sobras de fotos e vídeos de um processo morto no meio saem uma vez por abertura do app. */
    private suspend fun sweepWorkoutMedia() {
        try {
            container.workoutMedia.sweep { container.db.body().citedMediaFiles().toSet() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.e("App", "Falha ao limpar as mídias dos treinos", e)
        }
    }
}
