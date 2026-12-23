package com.personalorganizer.feature.update

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.core.ProcessRestarter
import com.personalorganizer.data.reset.ResetMode
import com.personalorganizer.ui.common.ListItemRow
import com.personalorganizer.ui.icons.OrganizerIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Item "Apagar dados e recomeçar" de Ajustes › Avançado: cópia de segurança, apagar e reiniciar o app.
 * Se a cópia falhar, nada é apagado.
 */
@Composable
fun ResetDataSection(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirming by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var errorRes by remember { mutableStateOf<Int?>(null) }

    Column(modifier = Modifier.fillMaxWidth()) {
        ListItemRow(
            icon = OrganizerIcons.Delete,
            title = stringResource(R.string.reset_settings_item),
            supporting = stringResource(
                if (running) R.string.reset_settings_running else R.string.reset_settings_item_hint,
            ),
            onClick = if (running) null else ({ confirming = true }),
        )
        errorRes?.let {
            Text(
                text = stringResource(it),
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
                errorRes = null
                running = true
                scope.launch {
                    val failure = runReset(container, mode)
                    if (failure == null) {
                        context.findActivity()?.let { ProcessRestarter.restart(it) }
                    } else {
                        errorRes = failure
                    }
                    running = false
                }
            },
        )
    }
}

/** Devolve o recurso da mensagem de erro, ou null quando apagou com sucesso. */
private suspend fun runReset(container: AppContainer, mode: ResetMode): Int? {
    if (!container.safetyBackup.create()) return R.string.reset_backup_failed
    return try {
        container.dataReset.reset(mode)
        null
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        R.string.reset_failed
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
