package com.personalorganizer.feature.settings

import androidx.compose.runtime.saveable.rememberSaveable
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.core.ProcessRestarter
import com.personalorganizer.data.backup.backupFileName
import com.personalorganizer.ui.common.ListItemRow
import com.personalorganizer.ui.common.openForExport as openDocumentForExport
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val shortFormat = DateTimeFormatter.ofPattern("dd/MM HH:mm")
private val longFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/** Conteúdo da seção "Backup" de Ajustes: exportar, restaurar e o backup automático semanal. */
@Composable
fun BackupSection(container: AppContainer) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val vm: BackupViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                BackupViewModel(service = container.backups, prefs = container.backupPreferences) as T
        },
    )
    val state by vm.state.collectAsState()
    val zone = container.zone()

    // O usuário pode revogar a pasta nas configurações do sistema e voltar: reavalia o acesso.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.export { openForExport { mode -> appContext.contentResolver.openOutputStream(uri, mode) } }
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.stageRestore { appContext.contentResolver.openInputStream(uri) }
    }
    // Ligar o switch sem pasta abre o seletor; o switch só liga depois que a pasta for escolhida.
    var enableAfterPick by rememberSaveable { mutableStateOf(false) }
    val treeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val taken = takeFolderPermission(appContext, uri)
            if (taken) vm.onFolderPicked(uri.toString(), enableAfterPick) else vm.onFolderFailed()
        }
    }

    val activity = context.findActivity()
    LaunchedEffect(state.restartRequested) {
        if (state.restartRequested && activity != null) ProcessRestarter.restart(activity)
    }

    BackupSectionContent(
        state = state,
        zone = zone,
        onExport = { exportLauncher.launch(backupFileName(ZonedDateTime.now(container.clock.withZone(zone)))) },
        onRestoreFile = { openLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
        onRestoreInternal = vm::stageInternalRestore,
        onToggleAuto = { enabled ->
            when {
                !enabled -> vm.setAutoEnabled(false)
                state.prefs.treeUri != null && state.folderAccess -> vm.setAutoEnabled(true)
                else -> {
                    enableAfterPick = true
                    treeLauncher.launch(null)
                }
            }
        },
        onPickFolder = {
            enableAfterPick = state.prefs.autoEnabled
            treeLauncher.launch(null)
        },
        onConfirmRestore = vm::confirmRestore,
        onCancelRestore = vm::cancelRestore,
        onDismissRestoreFailure = vm::dismissRestoreFailure,
    )
}

/**
 * Abre o destino da exportação truncando: com "w" alguns provedores deixam o fim do arquivo anterior, e o ZIP
 * sai inválido. Quem não aceita "wt" é aberto com "w".
 */
internal fun openForExport(open: (mode: String) -> OutputStream?): OutputStream? =
    openDocumentForExport(open)

@Composable
fun BackupSectionContent(
    state: BackupUiState,
    zone: ZoneId,
    onExport: () -> Unit,
    onRestoreFile: () -> Unit,
    onRestoreInternal: () -> Unit,
    onToggleAuto: (Boolean) -> Unit,
    onPickFolder: () -> Unit,
    onConfirmRestore: () -> Unit,
    onCancelRestore: () -> Unit,
    onDismissRestoreFailure: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.backup_privacy_note),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.soft,
            modifier = Modifier.padding(vertical = Space.s),
        )
        if (state.restoreFailed) {
            Text(
                text = stringResource(R.string.backup_restore_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.alert,
                modifier = Modifier.padding(vertical = Space.s),
            )
            TextButton(onClick = onDismissRestoreFailure) {
                Text(stringResource(R.string.backup_restore_failed_ack))
            }
        }
        ListItemRow(
            icon = OrganizerIcons.ArrowUp,
            title = stringResource(R.string.backup_export_now),
            supporting = stringResource(R.string.backup_export_now_desc),
            onClick = if (state.busy) null else onExport,
        )
        ListItemRow(
            icon = OrganizerIcons.ArrowDown,
            title = stringResource(R.string.backup_restore_file),
            supporting = stringResource(R.string.backup_restore_file_desc),
            onClick = if (state.busy) null else onRestoreFile,
        )
        state.internalBackupAt?.let { at ->
            ListItemRow(
                icon = OrganizerIcons.ArrowDown,
                title = stringResource(R.string.backup_restore_internal, formatAt(at, zone, longFormat)),
                onClick = if (state.busy) null else onRestoreInternal,
            )
        }
        state.message?.let { message ->
            Text(
                text = stringResource(message.textRes()),
                style = MaterialTheme.typography.bodyMedium,
                color = if (message == BackupMessage.ExportDone) colors.positive else colors.alert,
                modifier = Modifier.padding(vertical = Space.s),
            )
        }

        ListItemRow(
            icon = OrganizerIcons.Clock,
            title = stringResource(R.string.backup_auto_weekly),
            supporting = stringResource(R.string.backup_auto_weekly_desc),
            onClick = { onToggleAuto(!state.prefs.autoEnabled) },
            trailing = {
                Switch(checked = state.prefs.autoEnabled, onCheckedChange = onToggleAuto)
            },
        )
        if (state.prefs.treeUri != null) {
            ListItemRow(
                icon = OrganizerIcons.List,
                title = stringResource(
                    R.string.backup_folder_label,
                    state.folderName ?: stringResource(R.string.backup_folder_chosen),
                ),
                supporting = stringResource(R.string.backup_folder_change),
                onClick = onPickFolder,
            )
        }
        if (state.prefs.autoEnabled) {
            val error = state.prefs.lastAutoBackupError
            val last = state.prefs.lastAutoBackupAt
            val text = when {
                error != null -> error
                last != null -> stringResource(
                    R.string.backup_last_auto,
                    formatAt(Instant.ofEpochMilli(last), zone, shortFormat),
                )
                else -> stringResource(R.string.backup_last_auto_never)
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (error != null) colors.alert else colors.soft,
                modifier = Modifier.padding(vertical = Space.s),
            )
        }
    }

    state.prompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = onCancelRestore,
            title = { Text(stringResource(R.string.backup_restore_confirm_title)) },
            text = {
                Text(stringResource(R.string.backup_restore_confirm, formatAt(prompt.createdAt, zone, longFormat)))
            },
            confirmButton = {
                TextButton(onClick = onConfirmRestore) {
                    Text(stringResource(R.string.backup_restore_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelRestore) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }
}

private fun BackupMessage.textRes(): Int = when (this) {
    BackupMessage.ExportDone -> R.string.backup_export_done
    BackupMessage.ExportFailed -> R.string.backup_export_failed
    BackupMessage.NotABackup -> R.string.backup_restore_not_a_backup
    BackupMessage.NewerVersion -> R.string.backup_restore_newer
    BackupMessage.Corrupted -> R.string.backup_restore_corrupted
    BackupMessage.NoSpace -> R.string.backup_restore_no_space
    BackupMessage.ReadFailed -> R.string.backup_restore_read_failed
    BackupMessage.FolderFailed -> R.string.backup_folder_failed
    BackupMessage.TooLarge -> R.string.backup_error_too_large
}

private fun formatAt(at: Instant, zone: ZoneId, format: DateTimeFormatter): String =
    format.format(at.atZone(zone))

/** Pede ao sistema para lembrar a pasta (leitura e escrita). Falso se o sistema recusar. */
private fun takeFolderPermission(context: Context, uri: Uri): Boolean = try {
    context.contentResolver.takePersistableUriPermission(
        uri,
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
    )
    true
} catch (_: SecurityException) {
    false
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
