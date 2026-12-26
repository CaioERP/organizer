package com.personalorganizer.feature.brain.reminders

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
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.ui.theme.Space

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImportantDateEditorScreen(
    id: Long?,
    container: AppContainer,
    onClose: () -> Unit,
) {
    val vm: ImportantDateEditorViewModel = viewModel(
        key = "important_date_editor_${id ?: "new"}",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
                ImportantDateEditorViewModel(
                    initialId = id,
                    repo = container.brainReminders,
                    scheduler = container.reminders,
                    logicalDay = container.logicalDay,
                    appScope = container.appScope,
                    savedStateHandle = extras.createSavedStateHandle(),
                ) as T
        },
    )
    val state by vm.state.collectAsState()
    var showDeleteConfirm by rememberSaveable(id) { mutableStateOf(false) }
    val currentOnClose by rememberUpdatedState(onClose)

    LaunchedEffect(state.shouldClose) {
        if (state.shouldClose) {
            vm.consumeClose()
            currentOnClose()
        }
    }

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
                    text = stringResource(if (state.currentId != null) R.string.date_edit_title else R.string.date_new_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (state.currentId != null) {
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = Space.screen, vertical = Space.m),
                    verticalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    state.errorRes?.let { res ->
                        Text(
                            text = stringResource(res),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    Button(
                        onClick = vm::save,
                        enabled = state.canSave,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                    ) {
                        Text(stringResource(R.string.reminder_save))
                    }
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
                placeholder = { Text(stringResource(R.string.date_title_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                OutlinedTextField(
                    value = state.dayText,
                    onValueChange = vm::setDayText,
                    label = { Text(stringResource(R.string.date_day_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = state.monthText,
                    onValueChange = vm::setMonthText,
                    label = { Text(stringResource(R.string.date_month_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = state.yearText,
                    onValueChange = vm::setYearText,
                    label = { Text(stringResource(R.string.date_year_optional)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1.3f),
                )
            }
            OutlinedTextField(
                value = state.note,
                onValueChange = vm::setNote,
                placeholder = { Text(stringResource(R.string.reminder_note_placeholder)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = stringResource(R.string.date_alerts_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val options = listOf(
                0 to stringResource(R.string.date_alert_on_day),
                1 to stringResource(R.string.date_alert_1_day),
                3 to stringResource(R.string.date_alert_3_days),
                7 to stringResource(R.string.date_alert_7_days),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                options.forEach { (daysBefore, label) ->
                    val selected = daysBefore in state.alerts
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        border = BorderStroke(
                            1.5.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        ),
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.large)
                            .clickable { vm.toggleAlert(daysBefore) },
                    ) {
                        Text(
                            text = label,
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

    if (showDeleteConfirm && state.currentId != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.date_delete_confirm_title)) },
            text = { Text(stringResource(R.string.date_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    enabled = !state.saving,
                    onClick = {
                        if (state.saving) return@TextButton
                        showDeleteConfirm = false
                        vm.delete()
                    },
                ) {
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
