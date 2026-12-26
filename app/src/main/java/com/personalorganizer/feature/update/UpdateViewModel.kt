package com.personalorganizer.feature.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.data.backup.BackupTooLargeException
import com.personalorganizer.data.backup.SafetyBackup
import com.personalorganizer.data.reset.DataResetter
import com.personalorganizer.data.reset.ResetBackupFailedException
import com.personalorganizer.data.reset.ResetMode
import com.personalorganizer.update.ApkVerificationException
import com.personalorganizer.update.CheckResult
import com.personalorganizer.update.ReleaseInfo
import com.personalorganizer.update.TokenStore
import com.personalorganizer.update.UpdateInstaller
import com.personalorganizer.update.UpdateRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Downloading(val progress: Float) : UpdateState

    /** Cópia de segurança e apagar dados antes de instalar: não dá para cancelar daqui em diante. */
    data object Preparing : UpdateState
    data object NeedsPermission : UpdateState
    data class Failed(val message: String) : UpdateState
}

class ResetFailedException(cause: Throwable) : Exception("Data reset failed", cause)

class UpdateViewModel(
    private val repo: UpdateRepository,
    private val installer: UpdateInstaller,
    private val failureMessage: String,
    private val verificationFailureMessage: String,
    private val backupFailureMessage: String,
    private val backupTooLargeMessage: String,
    private val resetFailureMessage: String,
    private val safetyBackup: SafetyBackup,
    private val dataReset: DataResetter,
) : ViewModel() {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    val available: StateFlow<ReleaseInfo?> = repo.available

    private var downloadJob: Job? = null
    private var pendingRelease: ReleaseInfo? = null
    private var pendingReset: ResetMode? = null
    private var pendingPermissionResume = false

    /**
     * Baixa e instala. Com [reset] != null, depois de verificar o APK faz uma cópia de segurança e apaga os dados
     * (conforme o modo) antes de instalar. Se a cópia falhar, nada é apagado nem instalado.
     */
    fun start(release: ReleaseInfo? = repo.available.value, reset: ResetMode? = null) {
        val target = release ?: return
        pendingRelease = target
        pendingReset = reset
        if (!installer.canInstall()) {
            _state.value = UpdateState.NeedsPermission
            return
        }
        downloadJob?.cancel()
        _state.value = UpdateState.Downloading(0f)
        downloadJob = viewModelScope.launch {
            try {
                installer.downloadAndInstall(
                    release = target,
                    beforeInstall = {
                        if (reset != null) {
                            _state.value = UpdateState.Preparing
                            if (!safetyBackup.create()) throw ResetBackupFailedException()
                            try {
                                dataReset.reset(reset)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                throw ResetFailedException(t)
                            }
                        }
                    },
                ) { progress ->
                    _state.value = UpdateState.Downloading(progress)
                }
                _state.value = UpdateState.Idle
            } catch (e: CancellationException) {
                if (_state.value is UpdateState.Downloading) {
                    _state.value = UpdateState.Idle
                }
                throw e
            } catch (_: ApkVerificationException) {
                _state.value = UpdateState.Failed(verificationFailureMessage)
            } catch (_: ResetBackupFailedException) {
                _state.value = UpdateState.Failed(backupFailureMessage)
            } catch (_: BackupTooLargeException) {
                _state.value = UpdateState.Failed(backupTooLargeMessage)
            } catch (_: ResetFailedException) {
                _state.value = UpdateState.Failed(resetFailureMessage)
            } catch (_: Throwable) {
                _state.value = UpdateState.Failed(failureMessage)
            }
        }
    }

    fun cancelDownload() {
        // Depois que a cópia de segurança começa, o fluxo (cópia + apagar + instalar) segue até o fim.
        if (_state.value is UpdateState.Preparing) return
        downloadJob?.cancel()
        downloadJob = null
        _state.value = UpdateState.Idle
    }

    fun requestInstallPermission() {
        pendingPermissionResume = true
        installer.openInstallPermissionSettings()
    }

    fun onResume() {
        if (pendingPermissionResume && _state.value is UpdateState.NeedsPermission) {
            pendingPermissionResume = false
            if (installer.canInstall()) {
                start(pendingRelease ?: repo.available.value, pendingReset)
            }
        }
    }

    fun dismissError() {
        if (_state.value is UpdateState.Failed) {
            _state.value = UpdateState.Idle
        }
    }
}

sealed interface CheckStatus {
    data object Idle : CheckStatus
    data object Checking : CheckStatus
    data class Available(val release: ReleaseInfo) : CheckStatus
    data object UpToDate : CheckStatus
    data object Offline : CheckStatus
    data object NotFound : CheckStatus
    data object Unauthorized : CheckStatus
    data object RateLimited : CheckStatus
    data object NotConfigured : CheckStatus
    data object Failed : CheckStatus
}

data class UpdateSettingsUiState(
    val checking: Boolean = false,
    val status: CheckStatus = CheckStatus.Idle,
    val hasToken: Boolean = false,
)

class UpdateSettingsViewModel(
    private val repo: UpdateRepository,
    private val tokenStore: TokenStore,
) : ViewModel() {
    private val _state = MutableStateFlow(UpdateSettingsUiState())
    val state: StateFlow<UpdateSettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val has = !tokenStore.get().isNullOrBlank()
            _state.update { it.copy(hasToken = has) }
        }
    }

    fun checkNow() {
        if (_state.value.checking) return
        _state.update { it.copy(checking = true, status = CheckStatus.Checking) }
        viewModelScope.launch {
            val mapped = when (val result = repo.checkNow()) {
                is CheckResult.Available -> CheckStatus.Available(result.release)
                CheckResult.UpToDate -> CheckStatus.UpToDate
                CheckResult.Offline -> CheckStatus.Offline
                CheckResult.NotFound -> CheckStatus.NotFound
                CheckResult.Unauthorized -> CheckStatus.Unauthorized
                CheckResult.NotConfigured -> CheckStatus.NotConfigured
                is CheckResult.Failed -> if (result.code == 429) CheckStatus.RateLimited else CheckStatus.Failed
            }
            _state.update { it.copy(checking = false, status = mapped) }
        }
    }

    fun saveToken(token: String) {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            tokenStore.set(trimmed)
            _state.update { it.copy(hasToken = true) }
        }
    }

    fun clearToken() {
        viewModelScope.launch {
            tokenStore.set(null)
            _state.update { it.copy(hasToken = false) }
        }
    }
}
