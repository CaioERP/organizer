package com.personalorganizer.ui.common

import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.personalorganizer.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Mostra o snackbar de [UNDO_WINDOW_MS] com "Desfazer" para ações adiadas (ver [PendingActionQueue]).
 *
 * Só o snackbar do gesto mais recente vale: um novo [announce] cancela o anterior, porque a fila já
 * gravou a primeira ação.
 */
class UndoAnnouncer(
    private val hostState: SnackbarHostState,
    private val scope: CoroutineScope,
    private val getString: (Int) -> String,
) {
    private var job: Job? = null

    /** Fecha o snackbar em exibição: a ação já foi gravada e o "Desfazer" não valeria mais. */
    fun dismiss() {
        job?.cancel()
    }

    fun announce(@StringRes message: Int, onUndo: () -> Unit) {
        job?.cancel()
        job = scope.launch {
            hostState.currentSnackbarData?.dismiss()
            val result = withTimeoutOrNull(UNDO_WINDOW_MS) {
                hostState.showSnackbar(
                    message = getString(message),
                    actionLabel = getString(R.string.debt_undo),
                    duration = SnackbarDuration.Indefinite,
                )
            }
            // Só fechamos nós mesmos no tempo esgotado: depois de um descarte, o snackbar atual é de outro gesto.
            if (result == null) hostState.currentSnackbarData?.dismiss()
            if (result == SnackbarResult.ActionPerformed) onUndo()
        }
    }
}

@Composable
fun rememberUndoAnnouncer(hostState: SnackbarHostState): UndoAnnouncer {
    val scope = rememberCoroutineScope()
    val resources = LocalContext.current.resources
    val announcer = remember(hostState, scope) {
        UndoAnnouncer(hostState, scope) { resources.getString(it) }
    }
    // No ON_STOP as telas gravam a ação pendente (ver flushPending dos ViewModels).
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        announcer.dismiss()
    }
    return announcer
}
