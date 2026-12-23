package com.personalorganizer.feature.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.data.reset.ResetMode

/**
 * Confirmação de "apagar dados": o usuário escolhe entre apagar só os registros ou tudo.
 * Serve ao atualizador (texto "Apagar e atualizar") e a Ajustes (texto "Apagar").
 */
@Composable
fun ResetConfirmDialog(
    title: String,
    confirmLabel: String,
    onConfirm: (ResetMode) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by rememberSaveable { mutableStateOf(ResetMode.RECORDS) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.selectableGroup()) {
                ResetModeRow(
                    label = stringResource(R.string.reset_mode_records),
                    selected = mode == ResetMode.RECORDS,
                    onSelect = { mode = ResetMode.RECORDS },
                )
                ResetModeRow(
                    label = stringResource(R.string.reset_mode_everything),
                    selected = mode == ResetMode.EVERYTHING,
                    onSelect = { mode = ResetMode.EVERYTHING },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(mode) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(confirmLabel, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.reset_dialog_cancel))
            }
        },
    )
}

@Composable
private fun ResetModeRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
