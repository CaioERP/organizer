package com.personalorganizer.ui.common

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Tempo mínimo do "Desfazer"; o sistema de acessibilidade pode pedir mais (ver rememberUndoWindow). */
const val UNDO_WINDOW_MS = 5_000L

private const val TAG = "PendingAction"

/**
 * Fila de uma única ação adiada, que sustenta o "Desfazer" dos gestos de deslizar.
 *
 * A UI esconde a linha na hora ([hidden]) e a ação só é gravada depois do prazo passado em [submit]
 * ([delayMs] se não for informado) mais a folga [graceMs]. Se outra ação chega antes, a anterior é gravada imediatamente e o Desfazer passa a valer só para a nova. A
 * gravação roda em [NonCancellable]: cancelar o temporizador (Desfazer) é a única forma de não gravar.
 * Uma gravação que falha é registrada em [onError] e não derruba o app.
 */
class PendingActionQueue(
    private val scope: CoroutineScope,
    private val delayMs: Long = UNDO_WINDOW_MS,
    private val graceMs: Long = 0L,
    private val onError: (Throwable) -> Unit = { Log.e(TAG, "Falha ao gravar a ação pendente", it) },
) {
    private class Pending(val key: String, val commit: suspend () -> Unit) {
        var timer: Job? = null
    }

    private val lock = Any()
    private var pending: Pending? = null

    // Uma chave continua escondida até a gravação terminar, para a linha não reaparecer por um instante.
    private val hiddenKeys = mutableListOf<String>()
    private val _hidden = MutableStateFlow<Set<String>>(emptySet())

    /** Chaves que a UI deve esconder enquanto a ação está pendente ou sendo gravada. */
    val hidden: StateFlow<Set<String>> = _hidden.asStateFlow()

    /**
     * Agenda [commit] para depois do prazo do Desfazer. Se [key] já está escondida (pendente ou sendo
     * gravada), a chamada é ignorada: um toque duplo mantém a ação e o prazo originais, em vez de
     * gravar a primeira na hora e deixar a segunda pendente.
     */
    fun submit(key: String, windowMs: Long = delayMs, commit: suspend () -> Unit) {
        val next = Pending(key, commit)
        val previous = synchronized(lock) {
            if (key in hiddenKeys) return
            val old = pending
            pending = next
            hiddenKeys += key
            publish()
            old
        }
        if (previous != null) {
            previous.timer?.cancel()
            // Grava já: o ViewModel (ou o escopo de teste) continua vivo, então só despachamos.
            scope.launch(start = CoroutineStart.UNDISPATCHED) { run(previous) }
        }
        next.timer = scope.launch {
            // Long.MAX_VALUE (sem prazo) não pode estourar para negativo ao somar a folga.
            delay(if (windowMs > Long.MAX_VALUE - graceMs) Long.MAX_VALUE else windowMs + graceMs)
            val mine = synchronized(lock) {
                if (pending === next) {
                    pending = null
                    true
                } else {
                    false
                }
            }
            if (mine) run(next)
        }
    }

    /** Cancela a ação pendente. Devolve `true` se havia uma. */
    fun undo(): Boolean {
        val current = synchronized(lock) {
            val old = pending ?: return false
            pending = null
            hiddenKeys.remove(old.key)
            publish()
            old
        }
        current.timer?.cancel()
        return true
    }

    /** Grava a ação pendente agora, sem esperar o prazo do Desfazer. */
    suspend fun flush() {
        val current = synchronized(lock) {
            val old = pending
            pending = null
            old
        } ?: return
        current.timer?.cancel()
        run(current)
    }

    private suspend fun run(action: Pending) {
        withContext(NonCancellable) {
            try {
                action.commit()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                onError(e)
            } finally {
                synchronized(lock) {
                    hiddenKeys.remove(action.key)
                    publish()
                }
            }
        }
    }

    private fun publish() {
        _hidden.value = hiddenKeys.toSet()
    }
}
