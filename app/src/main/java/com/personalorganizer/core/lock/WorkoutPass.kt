package com.personalorganizer.core.lock

import android.util.Log
import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.domain.workout.WorkoutSession
import com.personalorganizer.domain.workout.isStale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch

private const val TAG = "WorkoutPass"
private const val SUMMARY_TIMEOUT_MS = 60_000L
private const val RETRY_DELAY_MS = 5_000L

/** Em memória, no AppContainer. Diz o que pode aparecer com o app bloqueado. */
@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutPass(
    private val sessions: SessionRepository,
    private val nowMillis: () -> Long,
    private val elapsedRealtime: () -> Long,
    scope: CoroutineScope,
    private val summaryTimeoutMs: Long = SUMMARY_TIMEOUT_MS,
    private val retryDelayMs: Long = RETRY_DELAY_MS,
) {
    sealed interface Pass {
        data object Loading : Pass
        data object None : Pass
        data class Session(val id: Long) : Pass
        data class Summary(val id: Long) : Pass
    }

    private val lock = Any()
    private val _pass = MutableStateFlow<Pass>(Pass.Loading)
    val pass: StateFlow<Pass> = _pass.asStateFlow()

    private val _canReturn = MutableStateFlow(false)
    val canReturn: StateFlow<Boolean> = _canReturn.asStateFlow()

    private var activeLoaded = false
    private var activeSession: WorkoutSession? = null
    private var leftSessionId: Long? = null
    private var summarySessionId: Long? = null
    private var finishingSessionId: Long? = null
    private var stoppedAt: Long? = null

    private sealed interface Observed {
        data class Value(val session: WorkoutSession?) : Observed
        data object Error : Observed
    }

    init {
        scope.launch {
            sessions.observeActiveId()
                .flatMapLatest { id ->
                    if (id == null) flowOf(null) else sessions.observeSession(id)
                }
                .map<WorkoutSession?, Observed> { Observed.Value(it) }
                // Com o erro, o passe fica em None (o lado seguro: o app segue bloqueado) e a leitura recomeça depois.
                .retryWhen { e, _ ->
                    try {
                        Log.e(TAG, "Failed to observe active workout", e)
                    } catch (_: RuntimeException) {
                        // Pure JVM unit tests without Robolectric do not mock android.util.Log.
                    }
                    emit(Observed.Error)
                    delay(retryDelayMs)
                    true
                }
                .collect { observed ->
                    synchronized(lock) {
                        activeLoaded = true
                        when (observed) {
                            Observed.Error -> activeSession = null
                            is Observed.Value -> {
                                val active = observed.session?.takeIf { it.endedAt == null }
                                activeSession = active
                                if (active == null) {
                                    leftSessionId = null
                                }
                            }
                        }
                        recomputeLocked()
                    }
                }
        }
    }

    /** Só depois de finalizar por esta tela. */
    fun showSummary(sessionId: Long) {
        synchronized(lock) {
            val currentSessionId = (_pass.value as? Pass.Session)?.id
            if (currentSessionId == sessionId || finishingSessionId == sessionId) {
                finishingSessionId = null
                leftSessionId = null
                if (activeSession?.id == sessionId) activeSession = null
                summarySessionId = sessionId
                recomputeLocked()
            }
        }
    }

    /** Mantém o passe livre em estado de finalização enquanto a tela grava o encerramento no banco. */
    fun setFinishing(sessionId: Long, finishing: Boolean) {
        synchronized(lock) {
            if (finishing) {
                if ((_pass.value as? Pass.Session)?.id == sessionId) {
                    finishingSessionId = sessionId
                }
            } else if (finishingSessionId == sessionId) {
                finishingSessionId = null
            }
            recomputeLocked()
        }
    }

    /** Reavalia as 4 h sem esperar o app voltar ao primeiro plano: o host chama de tempos em tempos. */
    fun refresh() {
        synchronized(lock) { recomputeLocked() }
    }

    /** Voltar ou Concluir. */
    fun leave() {
        synchronized(lock) {
            when (val current = _pass.value) {
                is Pass.Session -> {
                    finishingSessionId = null
                    leftSessionId = current.id
                }
                is Pass.Summary -> {
                    summarySessionId = null
                }
                Pass.Loading, Pass.None -> Unit
            }
            recomputeLocked()
        }
    }

    fun comeBack() {
        synchronized(lock) {
            leftSessionId = null
            recomputeLocked()
        }
    }

    fun onStop() {
        synchronized(lock) {
            stoppedAt = elapsedRealtime()
        }
    }

    /** Reavalia as 4 h; o resumo expira com 60 s em segundo plano. */
    fun onStart() {
        synchronized(lock) {
            val stopped = stoppedAt
            stoppedAt = null
            if (stopped != null) {
                leftSessionId = null
                val summary = summarySessionId
                if (summary != null && elapsedRealtime() - stopped >= summaryTimeoutMs) {
                    summarySessionId = null
                }
            }
            recomputeLocked()
        }
    }

    private fun recomputeLocked() {
        if (!activeLoaded) {
            _pass.value = Pass.Loading
            _canReturn.value = false
            return
        }
        val active = activeSession
        val validActive = active?.takeIf { !isStale(it, nowMillis()) }
        if (summarySessionId != null && validActive != null && validActive.id != summarySessionId) {
            summarySessionId = null
        }

        val summary = summarySessionId
        val finishing = finishingSessionId
        val nextPass: Pass = when {
            summary != null -> Pass.Summary(summary)
            finishing != null && (_pass.value as? Pass.Session)?.id == finishing -> Pass.Session(finishing)
            validActive != null -> if (leftSessionId == validActive.id) Pass.None else Pass.Session(validActive.id)
            else -> Pass.None
        }
        _pass.value = nextPass
        _canReturn.value = nextPass == Pass.None && validActive != null && leftSessionId == validActive.id
    }
}
