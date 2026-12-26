package com.personalorganizer.feature.update

import com.personalorganizer.data.backup.BackupTooLargeException
import com.personalorganizer.data.backup.SafetyBackup
import com.personalorganizer.data.reset.DataResetter
import com.personalorganizer.data.reset.ResetMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ResetFailure { BACKUP, BACKUP_TOO_LARGE, RESET }

data class ResetUiState(
    val running: Boolean = false,
    val failure: ResetFailure? = null,
)

/**
 * "Apagar dados e recomeçar" de Ajustes: cópia de segurança, apagar e reiniciar o app.
 *
 * Vive no container do app (e roda no [scope] dele, o `appScope`), não na composição: girar a tela ou sair de
 * Ajustes não interrompe o trabalho nem reabilita o botão. Se a cópia falhar, nada é apagado.
 */
class ResetController(
    private val scope: CoroutineScope,
    private val safetyBackup: SafetyBackup,
    private val dataReset: DataResetter,
    private val restart: () -> Unit,
) {
    private val _state = MutableStateFlow(ResetUiState())
    val state: StateFlow<ResetUiState> = _state.asStateFlow()

    /** Devolve false (sem fazer nada) se um reset já está em andamento. */
    fun start(mode: ResetMode): Boolean {
        var accepted = false
        _state.update { current ->
            accepted = !current.running
            if (accepted) ResetUiState(running = true) else current
        }
        if (!accepted) return false
        scope.launch {
            val failure = run(mode)
            if (failure == null) {
                // O processo é encerrado; `running` continua true para o botão não voltar antes disso.
                restart()
            } else {
                _state.value = ResetUiState(running = false, failure = failure)
            }
        }
        return true
    }

    private suspend fun run(mode: ResetMode): ResetFailure? {
        val backedUp = try {
            safetyBackup.create()
        } catch (e: CancellationException) {
            throw e
        } catch (_: BackupTooLargeException) {
            return ResetFailure.BACKUP_TOO_LARGE
        } catch (_: Throwable) {
            false
        }
        if (!backedUp) return ResetFailure.BACKUP
        return try {
            dataReset.reset(mode)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            ResetFailure.RESET
        }
    }
}
