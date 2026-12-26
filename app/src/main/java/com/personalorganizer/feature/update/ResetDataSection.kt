package com.personalorganizer.feature.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.ui.common.ListItemRow
import com.personalorganizer.ui.icons.OrganizerIcons

/**
 * Item "Apagar dados e recomeçar" de Ajustes › Avançado: cópia de segurança, apagar e reiniciar o app.
 * Se a cópia falhar, nada é apagado. O trabalho roda no [ResetController] (escopo do app), não na composição.
 */
@Composable
fun ResetDataSection(container: AppContainer) {
    val controller = container.resetController
    val state by controller.state.collectAsState()
    var confirming by rememberSaveable { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        ListItemRow(
            icon = OrganizerIcons.Delete,
            title = stringResource(R.string.reset_settings_item),
            supporting = stringResource(
                if (state.running) R.string.reset_settings_running else R.string.reset_settings_item_hint,
            ),
            onClick = if (state.running) null else ({ confirming = true }),
        )
        state.failure?.let {
            Text(
                text = stringResource(
                    when (it) {
                        ResetFailure.BACKUP -> R.string.reset_backup_failed
                        ResetFailure.BACKUP_TOO_LARGE -> R.string.backup_error_too_large
                        ResetFailure.RESET -> R.string.reset_failed
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }

    if (confirming) {
        ResetConfirmDialog(
            title = stringResource(R.string.reset_dialog_title_settings),
            confirmLabel = stringResource(R.string.reset_dialog_confirm_settings),
            onDismiss = { confirming = false },
            onConfirm = { mode ->
                confirming = false
                controller.start(mode)
            },
        )
    }
}
