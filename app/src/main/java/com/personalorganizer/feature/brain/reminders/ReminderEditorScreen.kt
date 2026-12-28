package com.personalorganizer.feature.brain.reminders

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.domain.reminders.Repeat
import com.personalorganizer.ui.common.DayPickerDialog
import com.personalorganizer.ui.common.ExactTimePickerDialog
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.theme.Space

private val EDITOR_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.forLanguageTag("pt-BR"))
private val EDITOR_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.forLanguageTag("pt-BR"))

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderEditorScreen(
    id: Long?,
    epochDay: Long?,
    container: AppContainer,
    onClose: () -> Unit,
) {
    val vm: ReminderEditorViewModel = viewModel(
        key = "reminder_editor_${id ?: "new"}_${epochDay ?: 0}",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ReminderEditorViewModel(
                    reminderId = id,
                    initialEpochDay = epochDay,
                    repo = container.brainReminders,
                    changes = container.reminderChanges,
                    logicalDay = container.logicalDay,
                ) as T
        },
    )
    val state by vm.state.collectAsState()
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.imePadding(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onClose) {
                    Text(stringResource(R.string.common_cancel))
                }
                Text(
                    text = stringResource(
                        if (state.isEditing) R.string.reminder_edit_title else R.string.reminder_new_title,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (state.isEditing) {
                    TextButton(onClick = { showDeleteConfirm = true }) {
                        Text(stringResource(R.string.brain_delete), color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    Spacer(modifier = Modifier.padding(horizontal = 24.dp))
                }
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Button(
                    onClick = { vm.save(onClose) },
                    enabled = state.canSave,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .heightIn(min = 56.dp),
                ) {
                    Text(stringResource(R.string.reminder_save))
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            OutlinedTextField(
                value = state.title,
                onValueChange = vm::setTitle,
                placeholder = { Text(stringResource(R.string.reminder_title_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.note,
                onValueChange = vm::setNote,
                placeholder = { Text(stringResource(R.string.reminder_note_placeholder)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            val dateButton: @Composable (Modifier) -> Unit = { mod ->
                OrganizerOutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = mod.heightIn(min = 48.dp),
                ) {
                    Text(state.date.format(EDITOR_DATE_FMT))
                }
            }
            val timeButton: @Composable (Modifier) -> Unit = { mod ->
                OrganizerOutlinedButton(
                    onClick = { showTimePicker = true },
                    modifier = mod.heightIn(min = 48.dp),
                ) {
                    Text(
                        state.time?.format(EDITOR_TIME_FMT)
                            ?: stringResource(R.string.reminder_time_optional),
                    )
                }
            }
            if (LocalDensity.current.fontScale >= 1.3f) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    dateButton(Modifier.fillMaxWidth())
                    timeButton(Modifier.fillMaxWidth())
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    dateButton(Modifier.weight(1f))
                    timeButton(Modifier.weight(1f))
                }
            }
            if (state.time != null) {
                TextButton(
                    onClick = { vm.setTime(null) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.reminder_time_none))
                }
            }

            Text(
                text = stringResource(R.string.reminder_repeat_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Repeat.entries.forEach { option ->
                    val selected = state.repeat == option
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        border = BorderStroke(
                            1.5.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        ),
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.large)
                            .clickable { vm.setRepeat(option) },
                    ) {
                        Text(
                            text = repeatLabel(option),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            ),
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(horizontal = Space.m, vertical = Space.s),
                        )
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        DayPickerDialog(initial = state.date, onDismiss = { showDatePicker = false }, onConfirm = vm::setDate)
    }
    if (showTimePicker) {
        ExactTimePickerDialog(
            title = stringResource(R.string.reminder_time_title),
            initial = state.time ?: LocalTime.of(9, 0),
            onDismiss = { showTimePicker = false },
            onConfirm = {
                vm.setTime(it)
                showTimePicker = false
            },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.reminder_delete_confirm_title)) },
            text = { Text(stringResource(R.string.reminder_delete_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    vm.delete(onClose)
                }) {
                    Text(stringResource(R.string.brain_delete), color = MaterialTheme.colorScheme.error)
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
