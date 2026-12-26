package com.personalorganizer.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.data.backup.AutoBackupResult
import com.personalorganizer.data.backup.BackupPrefs
import com.personalorganizer.data.backup.BackupPreferences
import com.personalorganizer.data.backup.BackupService
import com.personalorganizer.data.backup.BackupTooLargeException
import com.personalorganizer.data.backup.RestoreCheck
import com.personalorganizer.data.backup.isNoSpaceError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant

enum class BackupMessage { ExportDone, ExportFailed, NotABackup, NewerVersion, Corrupted, NoSpace, ReadFailed, FolderFailed, TooLarge }

/** Backup validado e preparado, esperando a confirmação do usuário para reabrir o app. */
data class RestorePrompt(val createdAt: Instant)

data class BackupUiState(
    val prefs: BackupPrefs = BackupPrefs(),
    val folderName: String? = null,
    val folderAccess: Boolean = true,
    val internalBackupAt: Instant? = null,
    val message: BackupMessage? = null,
    val prompt: RestorePrompt? = null,
    val busy: Boolean = false,
    val restartRequested: Boolean = false,
    val restoreFailed: Boolean = false,
)

class BackupViewModel(
    private val service: BackupService,
    private val prefs: BackupPreferences,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private data class Local(
        val message: BackupMessage? = null,
        val prompt: RestorePrompt? = null,
        val busy: Boolean = false,
        val restartRequested: Boolean = false,
        val internalBackupAt: Instant? = null,
        val restoreFailed: Boolean = false,
    )

    private data class Folder(val prefs: BackupPrefs, val name: String?, val access: Boolean)

    private val local = MutableStateFlow(
        Local(internalBackupAt = readInternalBackupDate(), restoreFailed = service.hasFailedRestore()),
    )
    private var restartConfirmed = false

    /** Cada incremento força reler o acesso à pasta: o usuário pode ter revogado a permissão fora do app. */
    private val refreshTick = MutableStateFlow(0)

    val state: StateFlow<BackupUiState> = combine(
        combine(prefs.state, refreshTick) { p, _ -> p }.map { p ->
            val tree = p.treeUri
            Folder(p, tree?.let(service::folderName), tree?.let(service::hasFolderAccess) ?: true)
        }.flowOn(io),
        local,
    ) { folder, l ->
        BackupUiState(
            prefs = folder.prefs,
            folderName = folder.name,
            folderAccess = folder.access,
            internalBackupAt = l.internalBackupAt,
            message = l.message,
            prompt = l.prompt,
            busy = l.busy,
            restartRequested = l.restartRequested,
            restoreFailed = l.restoreFailed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BackupUiState())

    private fun readInternalBackupDate(): Instant? =
        service.latestInternalBackup()?.let { Instant.ofEpochMilli(it.lastModified()) }

    /**
     * Escreve o backup completo no fluxo que [open] devolve (um documento escolhido pelo usuário). [open] só é
     * chamado no primeiro byte: uma exportação recusada não toca no arquivo escolhido.
     */
    fun export(open: () -> OutputStream?) {
        viewModelScope.launch {
            local.update { it.copy(busy = true, message = null) }
            val message = try {
                withContext(io) { LazyOutputStream(open).use { service.exportTo(it) } }
                BackupMessage.ExportDone
            } catch (e: CancellationException) {
                throw e
            } catch (_: BackupTooLargeException) {
                BackupMessage.TooLarge
            } catch (_: Throwable) {
                BackupMessage.ExportFailed
            }
            local.update { it.copy(busy = false, message = message) }
        }
    }

    /** Valida o arquivo escolhido e, se for um backup bom, pede a confirmação. */
    fun stageRestore(open: () -> InputStream?) {
        viewModelScope.launch {
            local.update { it.copy(busy = true, message = null) }
            val check = try {
                withContext(io) { open()?.use { service.stageRestore(it) } }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            applyCheck(check)
        }
    }

    /** Restaura a cópia interna feita antes de apagar tudo. */
    fun stageInternalRestore() {
        viewModelScope.launch {
            local.update { it.copy(busy = true, message = null) }
            val check = try {
                withContext(io) { service.latestInternalBackup()?.let { service.stageRestore(it) } }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            applyCheck(check)
        }
    }

    private fun applyCheck(check: RestoreCheck?) {
        local.update {
            when (check) {
                is RestoreCheck.Ok -> it.copy(busy = false, prompt = RestorePrompt(check.createdAt))
                RestoreCheck.NotABackup -> it.copy(busy = false, message = BackupMessage.NotABackup)
                RestoreCheck.NewerVersion -> it.copy(busy = false, message = BackupMessage.NewerVersion)
                RestoreCheck.Corrupted -> it.copy(busy = false, message = BackupMessage.Corrupted)
                RestoreCheck.NoSpace -> it.copy(busy = false, message = BackupMessage.NoSpace)
                RestoreCheck.ReadFailed -> it.copy(busy = false, message = BackupMessage.ReadFailed)
                null -> it.copy(busy = false, message = BackupMessage.ReadFailed)
            }
        }
    }

    /** A tela de Ajustes voltou ao primeiro plano: recalcula o acesso à pasta e a data da cópia interna. */
    fun refresh() {
        refreshTick.update { it + 1 }
        viewModelScope.launch {
            val at = withContext(io) { readInternalBackupDate() }
            val failed = withContext(io) { service.hasFailedRestore() }
            local.update { it.copy(internalBackupAt = at, restoreFailed = failed) }
        }
    }

    fun confirmRestore() {
        viewModelScope.launch {
            val confirmed = try {
                service.confirmStagedRestore()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                local.update {
                    it.copy(
                        prompt = null,
                        message = if (isNoSpaceError(e)) BackupMessage.NoSpace else BackupMessage.ReadFailed,
                    )
                }
                return@launch
            }
            if (!confirmed) {
                local.update { it.copy(prompt = null, message = BackupMessage.ReadFailed) }
            } else {
                restartConfirmed = true
                local.update { it.copy(prompt = null, restartRequested = true) }
            }
        }
    }

    fun cancelRestore() {
        if (local.value.prompt == null) return
        local.update { it.copy(prompt = null) }
        viewModelScope.launch { service.discardStagedRestore() }
    }

    /** A pessoa tocou em "Entendi" no aviso de restauração não concluída. */
    fun dismissRestoreFailure() {
        viewModelScope.launch {
            val failed = withContext(io) {
                service.acknowledgeFailedRestore()
                service.hasFailedRestore()
            }
            local.update { it.copy(restoreFailed = failed) }
        }
    }

    fun dismissMessage() = local.update { it.copy(message = null) }

    fun setAutoEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setAutoEnabled(enabled) }
    }

    /** O usuário escolheu a pasta (e a permissão persistente já foi tomada). */
    fun onFolderPicked(treeUri: String, enableAuto: Boolean) {
        viewModelScope.launch {
            prefs.setFolder(treeUri)
            if (enableAuto) prefs.setAutoEnabled(true)
            // Escreve já, sem esperar os 7 dias: se a pasta nova tiver algum problema, o erro aparece em Ajustes na hora.
            runAutoNow(force = true)
        }
    }

    fun onFolderFailed() = local.update { it.copy(message = BackupMessage.FolderFailed) }

    private suspend fun runAutoNow(force: Boolean) {
        val result = service.runAutoBackupIfDue(force = force)
        if (result is AutoBackupResult.Done) {
            local.update { it.copy(internalBackupAt = readInternalBackupDate()) }
        }
    }

    override fun onCleared() {
        // Saiu da tela com o diálogo aberto: não deixa uma restauração pendente para o próximo início.
        // O viewModelScope já foi cancelado; se este descarte não terminar, o próximo início descarta de qualquer jeito.
        if (!restartConfirmed && local.value.prompt != null) {
            CoroutineScope(SupervisorJob() + io).launch { service.discardStagedRestore() }
        }
    }
}

/** Só abre o destino na primeira escrita: abrir antes já o criaria vazio ou truncaria o conteúdo anterior. */
private class LazyOutputStream(private val open: () -> OutputStream?) : OutputStream() {
    private var target: OutputStream? = null

    private fun target(): OutputStream =
        target ?: (open() ?: throw IOException("sem destino")).also { target = it }

    override fun write(b: Int) = target().write(b)

    override fun write(b: ByteArray, off: Int, len: Int) = target().write(b, off, len)

    override fun flush() {
        target?.flush()
    }

    override fun close() {
        target?.close()
    }
}
