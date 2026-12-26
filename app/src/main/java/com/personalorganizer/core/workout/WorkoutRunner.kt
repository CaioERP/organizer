package com.personalorganizer.core.workout

import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.data.repo.WorkoutCheckIn
import com.personalorganizer.domain.workout.ConfirmResult
import com.personalorganizer.domain.workout.StartResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Os toques do treino que mexem também no timer. Rodam em ordem e no [scope] do app: sair da tela não deixa um
 * toque pela metade.
 */
class WorkoutRunner(
    private val sessions: SessionRepository,
    private val timer: RestTimer,
    private val scope: CoroutineScope,
    private val workoutCheckIn: WorkoutCheckIn,
) {
    private val mutex = Mutex()

    /** A série por tempo parada que o banco recusou, enquanto nada tomou o lugar dela no timer. */
    private var clearedOnFailureToken: Long? = null
    val timerState: StateFlow<TimerState> get() = timer.state

    suspend fun start(workoutId: Long?): StartResult = serial {
        sessions.start(workoutId).also {
            if (it is StartResult.Started) {
                clearedOnFailureToken = null
                timer.clear()
            }
        }
    }

    /** Confirma e troca o timer: o descanso desta série, ou nenhum. */
    suspend fun confirm(setId: Long): ConfirmResult = serial {
        val result = sessions.confirm(setId)
        if (result is ConfirmResult.Confirmed) {
            val sessionId = sessions.openSetState(setId)?.sessionId
            val seconds = result.restSeconds
            clearedOnFailureToken = null
            if (sessionId != null && seconds != null) {
                timer.start(TimerKind.REST, sessionId, setId, seconds)
            } else {
                timer.clear()
            }
        }
        result
    }

    /** Só cancela o descanso que esta série iniciou. */
    suspend fun unconfirm(setId: Long) = serial {
        sessions.unconfirm(setId)
        val run = timer.state.value.currentRun
        if (run?.kind == TimerKind.REST && run.setId == setId) timer.clear()
    }

    suspend fun startTimedSet(setId: Long) = serial {
        val set = sessions.openSetState(setId)?.takeUnless { it.confirmed } ?: return@serial
        val seconds = set.values.seconds ?: set.targetSeconds ?: return@serial
        clearedOnFailureToken = null
        timer.start(TimerKind.SET, set.sessionId, setId, seconds)
    }

    /** O relógio do cronômetro, para marcar o instante de um toque que pode ser gravado mais tarde. */
    fun timerNow(): Long = timer.now()

    /** Grava o tempo cumprido até agora; menos de 1 s não grava nada. */
    suspend fun stopTimedSet(
        setId: Long,
        at: Long? = null,
        previous: Pair<TimerRun, Int>? = null,
        onMeasured: (Pair<TimerRun, Int>) -> Unit = {},
    ) = serial {
        val stoppedAt = at ?: timer.now()
        val target = previous ?: run {
            val run = timer.state.value.currentRun
            if (run == null || run.kind != TimerKind.SET || run.setId != setId) return@serial
            val left = ((timer.remainingMs(run, stoppedAt) + 999) / 1_000).toInt()
            val done = run.totalSeconds - left
            if (done < 1) {
                timer.clear()
                return@serial
            }
            // A contagem que de fato houve: o descanso, a repetição e o disco partem do toque, não do prazo.
            (run.copy(totalSeconds = done, endsAtElapsed = stoppedAt) to done).also(onMeasured)
        }
        try {
            record(target.first, target.second, allowClearedOnFailure = previous != null)
        } catch (t: Throwable) {
            if (timer.state.value.currentRun?.token == target.first.token) {
                clearedOnFailureToken = target.first.token
                timer.clearKeeping(target.first)
            }
            throw t
        }
    }

    /** Grava o alvo e inicia o descanso. Se um "Parar" que falhou passou na frente, vale o tempo que ele mediu. */
    suspend fun onTimedSetFinished(run: TimerRun) = serial {
        if (clearedOnFailureToken != run.token) record(run, run.totalSeconds)
    }

    /**
     * No início do app: uma série por tempo que acabou sem ser gravada (processo morto, erro no banco, alarme
     * removido pelo sistema). Repetir não muda nada.
     */
    suspend fun recoverTimedSet(run: TimerRun) {
        // Se ninguém avisou ainda, avisa aqui: o alarme que subiu o processo disputa o mesmo token, e sai um aviso só.
        timer.finishIfDue(run.token, fromBackup = true)
        onTimedSetFinished(run)
    }

    /** O prazo chegou, pelo serviço ou pelo alarme reserva: só o primeiro a avisar faz alguma coisa. */
    suspend fun onDeadline(token: Long, fromBackup: Boolean) {
        val run = timer.state.value.currentRun ?: return
        // Fora da fila: o aviso não espera um toque que esteja sendo gravado.
        if (!timer.finishIfDue(token, fromBackup)) return
        if (run.kind == TimerKind.SET) onTimedSetFinished(run)
    }

    suspend fun confirmAll(sessionId: Long): Int = serial { sessions.confirmAll(sessionId) }

    suspend fun touch(id: Long) = serial { sessions.touch(id) }

    suspend fun finish(id: Long, endedAt: Long? = null): Boolean = serial {
        sessions.finish(id, endedAt).also {
            if (it) {
                clearTimerOf(id)
                markCheckIn(id)
            }
        }
    }

    /** Falhar aqui nunca desfaz nem atrapalha o fim do treino: a pessoa marca o hábito com um toque. */
    private suspend fun markCheckIn(sessionId: Long) {
        try {
            workoutCheckIn.markFinished(sessionId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    suspend fun discard(id: Long) = serial {
        sessions.discard(id)
        clearTimerOf(id)
    }

    fun clearTimedSetIfActive(setId: Long) {
        val run = timer.state.value.currentRun
        if (run?.kind == TimerKind.SET && run.setId == setId) timer.clear()
    }

    suspend fun removeSet(setId: Long) = serial {
        sessions.removeSet(setId)
        clearTimedSetIfActive(setId)
    }

    suspend fun removeExercise(sessionExerciseId: Long) = serial {
        sessions.removeExercise(sessionExerciseId)
        clearOrphanedTimedSet()
    }

    /** No escopo do app: sair da escolha de exercício antes do commit não cancela a gravação. */
    suspend fun addExercises(sessionId: Long, exerciseIds: List<Long>) = serial {
        sessions.addExercises(sessionId, exerciseIds)
    }

    suspend fun swap(sessionExerciseId: Long, newExerciseId: Long) = serial {
        sessions.swap(sessionExerciseId, newExerciseId)
        clearOrphanedTimedSet()
    }

    private suspend fun clearOrphanedTimedSet() {
        val run = timer.state.value.currentRun
        if (run?.kind == TimerKind.SET && sessions.openSetState(run.setId) == null) timer.clear()
    }

    /**
     * Grava o tempo na série, confirma e começa o descanso. Uma série removida ou já confirmada fica como está, e
     * um timer que já é de outra coisa não é tocado.
     */
    private suspend fun record(run: TimerRun, seconds: Int, allowClearedOnFailure: Boolean = false) {
        val set = sessions.openSetState(run.setId)?.takeUnless { it.confirmed }
        val current = timer.state.value.currentRun?.token == run.token ||
            (allowClearedOnFailure && timer.state.value == TimerState.Idle && clearedOnFailureToken == run.token)
        var rest: Int? = null
        if (set != null) {
            sessions.updateValues(run.setId, set.values.copy(seconds = seconds))
            rest = (sessions.confirm(run.setId) as? ConfirmResult.Confirmed)?.restSeconds
        }
        if (!current) return
        clearedOnFailureToken = null
        if (rest == null) {
            timer.clear()
            return
        }
        // O descanso conta do fim da série: gravada com atraso, sobra menos dele, ou nada.
        val left = (rest * 1_000L - timer.overdueMs(run) + 999) / 1_000
        timer.start(TimerKind.REST, run.sessionId, run.setId, left.toInt())
    }

    private fun clearTimerOf(sessionId: Long) {
        if (timer.state.value.currentRun?.sessionId == sessionId) timer.clear()
    }

    private suspend fun <T> serial(block: suspend () -> T): T = scope.async { mutex.withLock { block() } }.await()
}
