package com.personalorganizer.feature.brain.tasks

import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.core.text.normalizeKey
import com.personalorganizer.data.repo.TaskItem
import com.personalorganizer.feature.brain.TagSelector
import com.personalorganizer.ui.theme.Space

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskEditorSheet(
    editingTask: TaskItem?,
    availableTags: List<String>,
    onDismiss: () -> Unit,
    onSave: (id: Long?, title: String, note: String?, important: Boolean, tags: List<String>) -> Unit,
    onDelete: ((Long) -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by rememberSaveable(editingTask?.id) { mutableStateOf(editingTask?.title.orEmpty()) }
    var note by rememberSaveable(editingTask?.id) { mutableStateOf(editingTask?.note.orEmpty()) }
    var important by rememberSaveable(editingTask?.id) { mutableStateOf(editingTask?.important ?: false) }
    var selectedTags by rememberSaveable(
        editingTask?.id,
        stateSaver = listSaver(save = { it }, restore = { it }),
    ) { mutableStateOf(editingTask?.tags.orEmpty()) }
    var showDeleteConfirm by rememberSaveable(editingTask?.id) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        if (editingTask == null) R.string.task_new_title else R.string.task_edit_title,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (editingTask != null && onDelete != null) {
                    TextButton(onClick = { showDeleteConfirm = true }) {
                        Text(
                            text = stringResource(R.string.brain_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = { Text(stringResource(R.string.task_title_placeholder)) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = { Text(stringResource(R.string.task_note_placeholder)) },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.task_important_label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Switch(
                    checked = important,
                    onCheckedChange = { important = it },
                )
            }

            TagSelector(
                availableTags = availableTags,
                selectedTags = selectedTags,
                onToggleTag = { tag ->
                    val key = normalizeKey(tag)
                    val exists = selectedTags.any { normalizeKey(it) == key }
                    selectedTags = if (exists) {
                        selectedTags.filterNot { normalizeKey(it) == key }
                    } else {
                        selectedTags + tag.trim()
                    }
                },
                onAddTag = { tag ->
                    val trimmed = tag.trim()
                    val key = normalizeKey(trimmed)
                    if (key.isNotEmpty() && selectedTags.none { normalizeKey(it) == key }) {
                        val canonical = availableTags.firstOrNull { normalizeKey(it) == key } ?: trimmed
                        selectedTags = selectedTags + canonical
                    }
                },
            )

            Button(
                onClick = {
                    val trimmed = title.trim()
                    if (trimmed.isNotEmpty()) {
                        onSave(
                            editingTask?.id,
                            trimmed,
                            note.trim().takeIf { it.isNotEmpty() },
                            important,
                            selectedTags,
                        )
                    }
                },
                enabled = title.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text(
                    text = stringResource(R.string.task_save),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showDeleteConfirm && editingTask != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.task_delete_confirm_title)) },
            text = { Text(stringResource(R.string.task_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(editingTask.id)
                    },
                ) {
                    Text(stringResource(R.string.brain_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}
