package com.personalorganizer.core.workout

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

/** Um fim vencido há mais que isto já não interessa. */
internal const val ENDED_STALE_MS = 30 * 60_000L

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
    /**
     * O serviço desta contagem não nasceu do app à vista, ou não existe mais: o Android pode calar o som, então o
     * fim vibra sempre, como o do alarme reserva.
     */
    val mayBeMuted: Boolean = false,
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
            // O descanso de uma série por tempo segue no serviço dela, com a tela acesa ou não: vale o que valia
            // para a série.
            val timedSet = state.value.currentRun?.takeIf {
                kind == TimerKind.REST && it.kind == TimerKind.SET && it.setId == setId
            }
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
                    mayBeMuted = timedSet?.mayBeMuted ?: !onScreen(),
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

    /**
     * Encerra como [clear], mas deixa [run] em disco, já avisada: o banco recusou a série, e o próximo início do app
     * a grava.
     */
    fun clearKeeping(run: TimerRun) {
        synchronized(lock) {
            clear()
            store.write(run, alerted = true)
        }
    }

    /** Traz de volta o serviço e a notificação de uma contagem restaurada do disco. Inofensivo se já estão de pé. */
    fun ensureVisible() {
        synchronized(lock) { (state.value as? TimerState.Running)?.run?.let(platform::showRunning) }
    }

    fun now(): Long = elapsedRealtime()

    fun remainingMs(run: TimerRun, at: Long = elapsedRealtime()): Long = (run.endsAtElapsed - at).coerceAtLeast(0)

    /** Há quanto tempo o prazo venceu; 0 enquanto não vence. */
    fun overdueMs(run: TimerRun): Long = lateMs(run).coerceAtLeast(0)

    /** Encerra uma vez por token; false se já encerrou, foi cancelado ou ganhou tempo. */
    fun finishIfDue(token: Long, fromBackup: Boolean): Boolean = synchronized(lock) {
        val run = state.value.currentRun
        if (run == null || run.token != token || !alertPending || remainingMs(run) > 0) return false
        alertPending = false
        store.write(run, alerted = true)
        platform.cancelBackup()
        // O alarme reserva só chega primeiro sem serviço, e o que começar daqui não pode contar com ele.
        val ended = if (fromBackup) run.copy(mayBeMuted = true) else run
        // Antes de mudar o estado: quem observa o fim já encontra o aviso tocando.
        platform.alert(ended, ended.mayBeMuted)
        mutableState.value = TimerState.Ended(ended)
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
        if (saved == null || saved.run.bootCount != bootCount() || lateMs(saved.run) > ENDED_STALE_MS) {
            store.clear()
            return TimerState.Idle
        }
        // O processo morreu, e o serviço com ele.
        val run = saved.run.copy(mayBeMuted = true)
        if (saved.alerted) return TimerState.Ended(run)
        // Sem aviso ainda: quem subiu o processo pode ter sido o próprio alarme reserva, que vai pedir o fim.
        alertPending = true
        if (lateMs(run) >= 0) return TimerState.Ended(run)
        platform.scheduleBackup(run)
        return TimerState.Running(run)
    }
}
