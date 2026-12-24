package com.personalorganizer.feature.update

import androidx.compose.runtime.saveable.listSaver
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.reset.ResetMode
import com.personalorganizer.update.ReleaseInfo
import com.personalorganizer.ui.theme.Space

@Composable
fun UpdateAvailableBanner(
    version: String,
    onSeeNotes: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.update_available_banner, version),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onSeeNotes) {
                Text(stringResource(R.string.update_see_notes))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSheet(
    release: ReleaseInfo,
    container: AppContainer,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val failureMsg = stringResource(R.string.update_download_failed)
    val verificationFailureMsg = stringResource(R.string.update_verification_failed)
    val backupFailureMsg = stringResource(R.string.reset_backup_failed)
    val backupTooLargeMsg = stringResource(R.string.backup_error_too_large)
    val vm: UpdateViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return UpdateViewModel(
                    repo = container.updates,
                    installer = container.updateInstaller,
                    failureMessage = failureMsg,
                    verificationFailureMessage = verificationFailureMsg,
                    backupFailureMessage = backupFailureMsg,
                    backupTooLargeMessage = backupTooLargeMsg,
                    safetyBackup = container.safetyBackup,
                    dataReset = container.dataReset,
                ) as T
            }
        },
    )
    val state by vm.state.collectAsState()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.onResume()
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (state !is UpdateState.Downloading && state !is UpdateState.Preparing) {
                onDismiss()
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        UpdateSheetContent(
            release = release,
            state = state,
            onStart = { reset -> vm.start(release, reset) },
            onCancelDownload = vm::cancelDownload,
            onContinuePermission = vm::requestInstallPermission,
            onDismissError = vm::dismissError,
            onClose = onDismiss,
        )
    }
}

@Composable
fun UpdateSheetContent(
    release: ReleaseInfo,
    state: UpdateState,
    onStart: (ResetMode?) -> Unit,
    onCancelDownload: () -> Unit,
    onContinuePermission: () -> Unit,
    onDismissError: () -> Unit,
    onClose: () -> Unit,
) {
    var resetOnUpdate by rememberSaveable { mutableStateOf(false) }
    var confirmingReset by rememberSaveable { mutableStateOf(false) }
    val requestInstall: () -> Unit = {
        if (resetOnUpdate) confirmingReset = true else onStart(null)
    }

    if (confirmingReset) {
        ResetConfirmDialog(
            title = stringResource(R.string.reset_dialog_title_update),
            confirmLabel = stringResource(R.string.reset_dialog_confirm_update),
            onDismiss = { confirmingReset = false },
            onConfirm = { mode ->
                confirmingReset = false
                onStart(mode)
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            text = stringResource(R.string.update_sheet_title, release.version),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(12.dp))

        val formattedNotes = remember(release.notes) { formatReleaseNotes(release.notes) }
        if (formattedNotes.isNotBlank()) {
            Text(
                text = formattedNotes,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        when (state) {
            UpdateState.Idle -> {
                ResetOnUpdateOption(
                    checked = resetOnUpdate,
                    onCheckedChange = { resetOnUpdate = it },
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    OutlinedButton(
                        onClick = onClose,
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(stringResource(R.string.checkin_close))
                    }
                    Button(
                        onClick = requestInstall,
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(stringResource(R.string.update_action_install))
                    }
                }
            }

            is UpdateState.Downloading -> {
                Text(
                    text = stringResource(R.string.update_downloading),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (state.progress > 0f) {
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onCancelDownload,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text(stringResource(R.string.update_action_cancel))
                }
            }

            UpdateState.Preparing -> {
                Text(
                    text = stringResource(R.string.update_preparing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            UpdateState.NeedsPermission -> {
                Text(
                    text = stringResource(R.string.update_permission_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    OutlinedButton(
                        onClick = onClose,
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(stringResource(R.string.common_cancel))
                    }
                    Button(
                        onClick = onContinuePermission,
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(stringResource(R.string.update_permission_continue))
                    }
                }
            }

            is UpdateState.Failed -> {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(modifier = Modifier.height(14.dp))
                ResetOnUpdateOption(
                    checked = resetOnUpdate,
                    onCheckedChange = { resetOnUpdate = it },
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismissError()
                            onClose()
                        },
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(stringResource(R.string.checkin_close))
                    }
                    Button(
                        onClick = requestInstall,
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(stringResource(R.string.update_action_install))
                    }
                }
            }
        }
    }
}

/** Linha com caixa de seleção "Recomeçar do zero ao atualizar" (linha inteira clicável, 48 dp). */
@Composable
private fun ResetOnUpdateOption(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.reset_update_option_title),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.reset_update_option_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun rememberUpdateSettingsViewModel(container: AppContainer): UpdateSettingsViewModel =
    viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return UpdateSettingsViewModel(
                    repo = container.updates,
                    tokenStore = container.tokenStore,
                ) as T
            }
        },
    )

/** Botão "Verificar atualizações", o resultado da checagem e a folha com as notas da versão. */
@Composable
fun UpdateSettingsSection(container: AppContainer) {
    val vm = rememberUpdateSettingsViewModel(container)
    val state by vm.state.collectAsState()
    var sheetRelease by rememberSaveable(stateSaver = ReleaseInfoSaver) { mutableStateOf<ReleaseInfo?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        OutlinedButton(
            onClick = vm::checkNow,
            enabled = !state.checking,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = if (state.checking) {
                    stringResource(R.string.settings_update_checking)
                } else {
                    stringResource(R.string.settings_update_check)
                },
            )
        }

        when (val status = state.status) {
            CheckStatus.Idle, CheckStatus.Checking -> Unit
            is CheckStatus.Available -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.update_available_banner, status.release.version),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { sheetRelease = status.release }) {
                        Text(stringResource(R.string.update_see_notes))
                    }
                }
            }
            CheckStatus.UpToDate -> StatusText(stringResource(R.string.settings_update_up_to_date))
            CheckStatus.Offline -> StatusText(stringResource(R.string.settings_update_offline))
            CheckStatus.NotFound -> StatusText(stringResource(R.string.settings_update_not_found))
            CheckStatus.Unauthorized -> StatusText(stringResource(R.string.settings_update_unauthorized))
            CheckStatus.RateLimited -> StatusText(stringResource(R.string.settings_update_rate_limit))
            CheckStatus.NotConfigured -> StatusText(stringResource(R.string.settings_update_not_configured))
            CheckStatus.Failed -> StatusText(stringResource(R.string.settings_update_failed))
        }
    }

    val targetRelease = sheetRelease
    if (targetRelease != null) {
        UpdateSheet(
            release = targetRelease,
            container = container,
            onDismiss = { sheetRelease = null },
        )
    }
}

/** Guarda a versão aberta na folha de notas ao girar a tela; `null` vira lista vazia. */
private val ReleaseInfoSaver = listSaver<ReleaseInfo?, Any>(
    save = { r ->
        if (r == null) emptyList() else listOf(r.version, r.notes, r.apkUrl, r.apkApiUrl, r.sizeBytes)
    },
    restore = { l ->
        if (l.isEmpty()) {
            null
        } else {
            ReleaseInfo(
                version = l[0] as String,
                notes = l[1] as String,
                apkUrl = l[2] as String,
                apkApiUrl = l[3] as String,
                sizeBytes = l[4] as Long,
            )
        }
    },
)

/** Token do GitHub (só para repositório privado): fica na seção "Avançado" de Ajustes. */
@Composable
fun UpdateTokenSection(container: AppContainer) {
    val vm = rememberUpdateSettingsViewModel(container)
    val state by vm.state.collectAsState()
    var tokenInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        OutlinedTextField(
            value = tokenInput,
            onValueChange = { tokenInput = it },
            label = { Text(stringResource(R.string.settings_update_token_label)) },
            placeholder = if (state.hasToken) {
                { Text("•••••••• (${stringResource(R.string.settings_update_token_saved)})") }
            } else {
                null
            },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            Button(
                onClick = {
                    vm.saveToken(tokenInput)
                    tokenInput = ""
                },
                enabled = tokenInput.isNotBlank(),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.settings_update_token_save))
            }
            if (state.hasToken) {
                OutlinedButton(
                    onClick = {
                        vm.clearToken()
                        tokenInput = ""
                    },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.settings_update_token_remove))
                }
            }
        }
    }
}

@Composable
private fun StatusText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

internal fun formatReleaseNotes(notes: String): String =
    notes.lines().joinToString("\n") { line ->
        val trimmed = line.trimStart()
        if (trimmed.startsWith("- ")) "• ${trimmed.drop(2)}" else line
    }.trim()
