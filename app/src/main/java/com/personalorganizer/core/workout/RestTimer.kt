package com.personalorganizer.core.workout

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

/** Um fim vencido há mais que isto já não interessa. */
private const val STALE_MS = 30 * 60_000L

/** [REST] é o descanso entre séries; [SET], a contagem de uma série por tempo (prancha). */
enum class TimerKind { REST, SET }

/** Os instantes são de `elapsedRealtime`, que não muda quando o relógio do aparelho muda. */
data class TimerRun(
    val token: Long,
    val kind: TimerKind,
    val sessionId: Long,
    val setId: Long,
    val totalSeconds: Int,
    val startedAtElapsed: Long,
    val endsAtElapsed: Long,
    val bootCount: Int,
    /** Começou sem tela do app à vista: o Android pode calar o som, então o fim vibra como o do alarme reserva. */
    val startedOffScreen: Boolean = false,
)

sealed interface TimerState {
    data object Idle : TimerState
    data class Running(val run: TimerRun) : TimerState

    /** "Hora da próxima série". */
    data class Ended(val run: TimerRun) : TimerState
}

/** A contagem de que o estado fala, rodando ou já vencida. */
val TimerState.currentRun: TimerRun?
    get() = when (this) {
        TimerState.Idle -> null
        is TimerState.Running -> run
        is TimerState.Ended -> run
    }

/** O que o timer pede ao Android. Nos testes, uma versão falsa. */
interface RestTimerPlatform {
    fun scheduleBackup(run: TimerRun)
    fun cancelBackup()

    /** Inicia ou atualiza o serviço. */
    fun showRunning(run: TimerRun)

    /** Para o serviço e tira a notificação. */
    fun hide()
    fun alert(run: TimerRun, fromBackup: Boolean)
}

/**
 * O único timer do treino. É gravado em disco antes de qualquer agendamento, para sobreviver à morte do processo;
 * o token de cada contagem garante um aviso só, venha ele do serviço ou do alarme reserva.
 */
class RestTimer(
    private val store: RestTimerStore,
    private val platform: RestTimerPlatform,
    private val elapsedRealtime: () -> Long,
    private val bootCount: () -> Int,
    private val onScreen: () -> Boolean = { true },
) {
    private val lock = Any()

    /** A contagem atual ainda não avisou. */
    private var alertPending = false
    private val mutableState = MutableStateFlow(restore())
    val state: StateFlow<TimerState> = mutableState.asStateFlow()

    fun start(kind: TimerKind, sessionId: Long, setId: Long, seconds: Int) {
        synchronized(lock) {
            if (seconds <= 0) {
                clear()
                return
            }
            val now = elapsedRealtime()
            alertPending = true
            publish(
                TimerRun(
                    token = Random.nextLong(),
                    kind = kind,
                    sessionId = sessionId,
                    setId = setId,
                    totalSeconds = seconds,
                    startedAtElapsed = now,
                    endsAtElapsed = now + seconds * 1_000L,
                    bootCount = bootCount(),
                    startedOffScreen = !onScreen(),
                ),
            )
        }
    }

    fun addSeconds(seconds: Int) {
        synchronized(lock) {
            val run = (state.value as? TimerState.Running)?.run ?: return
            publish(
                run.copy(
                    totalSeconds = run.totalSeconds + seconds,
                    endsAtElapsed = run.endsAtElapsed + seconds * 1_000L,
                ),
            )
        }
    }

    /** Pular, Fechar, finalizar, descartar, recomeçar. */
    fun clear() {
        synchronized(lock) {
            alertPending = false
            store.clear()
            mutableState.value = TimerState.Idle
            platform.cancelBackup()
            platform.hide()
        }
    }

    fun remainingMs(run: TimerRun): Long = (run.endsAtElapsed - elapsedRealtime()).coerceAtLeast(0)

    /** Há quanto tempo o prazo venceu; 0 enquanto não vence. */
    fun overdueMs(run: TimerRun): Long = lateMs(run).coerceAtLeast(0)

    /** Encerra uma vez por token; false se já encerrou, foi cancelado ou ganhou tempo. */
    fun finishIfDue(token: Long, fromBackup: Boolean): Boolean = synchronized(lock) {
        val run = state.value.currentRun
        if (run == null || run.token != token || !alertPending || remainingMs(run) > 0) return false
        alertPending = false
        store.write(run, alerted = true)
        platform.cancelBackup()
        // Antes de mudar o estado: quem observa o fim já encontra o aviso tocando.
        platform.alert(run, fromBackup || run.startedOffScreen)
        mutableState.value = TimerState.Ended(run)
        true
    }

    /** Negativo enquanto o prazo não chega. */
    private fun lateMs(run: TimerRun): Long = elapsedRealtime() - run.endsAtElapsed

    private fun publish(run: TimerRun) {
        store.write(run, alerted = false)
        mutableState.value = TimerState.Running(run)
        platform.scheduleBackup(run)
        platform.showRunning(run)
    }

    private fun restore(): TimerState {
        val saved = store.read()
        if (saved == null || saved.run.bootCount != bootCount() || lateMs(saved.run) > STALE_MS) {
            store.clear()
            return TimerState.Idle
        }
        if (saved.alerted) return TimerState.Ended(saved.run)
        // Sem aviso ainda: quem subiu o processo pode ter sido o próprio alarme reserva, que vai pedir o fim.
        alertPending = true
        if (lateMs(saved.run) >= 0) return TimerState.Ended(saved.run)
        platform.scheduleBackup(saved.run)
        return TimerState.Running(saved.run)
    }
}
