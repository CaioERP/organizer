package com.personalorganizer.feature.training.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors

sealed interface FinishPrompt {
    data class PendingSets(val pendingCount: Int) : FinishPrompt
    data class Discard(val nothingConfirmed: Boolean) : FinishPrompt
}

@Composable
fun FinishDialogs(
    prompt: FinishPrompt?,
    busy: Boolean,
    onFinishWithout: () -> Unit,
    onConfirmAll: () -> Unit,
    onDiscard: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    when (prompt) {
        null -> Unit
        is FinishPrompt.PendingSets -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Text(
                        numericDigits(
                            pluralStringResource(
                                R.plurals.finish_pending_sets_title,
                                prompt.pendingCount,
                                prompt.pendingCount,
                            ),
                        ),
                    )
                },
                // Botões vão no corpo que rola: com fonte grande ou em paisagem nada fica cortado.
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(Space.xs),
                    ) {
                        Button(
                            onClick = onFinishWithout,
                            enabled = !busy,
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.action,
                                contentColor = colors.onAction,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.finish_without_pending))
                        }
                        OrganizerOutlinedButton(
                            onClick = onConfirmAll,
                            enabled = !busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.finish_confirm_all))
                        }
                        TextButton(
                            onClick = onDismiss,
                            enabled = !busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.common_back))
                        }
                    }
                },
                confirmButton = {},
            )
        }
        is FinishPrompt.Discard -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Text(
                        stringResource(
                            if (prompt.nothingConfirmed) {
                                R.string.finish_nothing_confirmed_title
                            } else {
                                R.string.finish_discard_title
                            },
                        ),
                    )
                },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(Space.xs),
                    ) {
                        if (!prompt.nothingConfirmed) {
                            Text(stringResource(R.string.finish_discard_body))
                        }
                        TextButton(
                            onClick = onDiscard,
                            enabled = !busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.finish_discard_confirm), color = colors.alert)
                        }
                        TextButton(
                            onClick = onDismiss,
                            enabled = !busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.common_back))
                        }
                    }
                },
                confirmButton = {},
            )
        }
    }
}

@Composable
fun AlreadyRunningDialog(
    onContinueCurrent: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.training_already_running_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                Text(stringResource(R.string.training_already_running_body))
                Button(
                    onClick = onContinueCurrent,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.action,
                        contentColor = colors.onAction,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.training_continue_current))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.common_back))
                }
            }
        },
        confirmButton = {},
    )
}
