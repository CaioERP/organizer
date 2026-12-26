package com.personalorganizer.feature.brain.reminders

import android.util.Log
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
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
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.repo.BrainReminderRepository
import com.personalorganizer.ui.theme.Space
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "ImportantDateEditor"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImportantDateEditorScreen(
    id: Long?,
    container: AppContainer,
    onClose: () -> Unit,
) {
    val today = rememberSaveable { container.logicalDay.today() }
    var currentId by rememberSaveable(id) { mutableStateOf(id) }
    var title by rememberSaveable(id) { mutableStateOf("") }
    var dayText by rememberSaveable(id) { mutableStateOf(today.dayOfMonth.toString()) }
    var monthText by rememberSaveable(id) { mutableStateOf(today.monthValue.toString()) }
    var yearText by rememberSaveable(id) { mutableStateOf("") }
    var note by rememberSaveable(id) { mutableStateOf("") }
    var alerts by rememberSaveable(
        id,
        stateSaver = listSaver(
            save = { it.toList() },
            restore = { it.toSet() },
        ),
    ) { mutableStateOf(setOf(0, 3)) }
    var loaded by rememberSaveable(id) { mutableStateOf(false) }
    // Só de memória: a gravação em curso não sobrevive à recriação da tela, então o botão não pode ficar preso.
    var saving by remember(id) { mutableStateOf(false) }
    var errorRes by rememberSaveable(id) { mutableStateOf<Int?>(null) }
    var showDeleteConfirm by rememberSaveable(id) { mutableStateOf(false) }
    val currentOnClose by rememberUpdatedState(onClose)
    val inComposition = remember { AtomicBoolean(true) }

    DisposableEffect(Unit) {
        inComposition.set(true)
        onDispose { inComposition.set(false) }
    }

    LaunchedEffect(id) {
        if (id != null && !loaded) {
            val existing = container.brainReminders.getDate(id) ?: return@LaunchedEffect
            title = existing.title
            dayText = existing.day.toString()
            monthText = existing.month.toString()
            yearText = existing.year?.toString().orEmpty()
            note = existing.note.orEmpty()
            alerts = BrainReminderRepository.parseAlertDays(existing.alertDaysBeforeJson)
            loaded = true
        }
    }

    val month = monthText.toIntOrNull()?.takeIf { it in 1..12 }
    val day = dayText.toIntOrNull()?.takeIf { d ->
        month != null && d in 1..YearMonth.of(2024, month).lengthOfMonth()
    }
    val year = yearText.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
    val yearValid = yearText.trim().isEmpty() || (year != null && year in 1900..2100)
    val canSave = !saving && title.isNotBlank() && month != null && day != null && yearValid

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
                    text = stringResource(if (currentId != null) R.string.date_edit_title else R.string.date_new_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (currentId != null) {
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
                    errorRes?.let { res ->
                        Text(
                            text = stringResource(res),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    Button(
                        onClick = {
                            if (saving || !canSave) return@Button
                            val validMonth = month
                            val validDay = day
                            val targetId = currentId
                            saving = true
                            errorRes = null
                            val snapshotTitle = title
                            val snapshotYear = year
                            val snapshotNote = note
                            val snapshotAlerts = alerts
                            container.appScope.launch {
                                val persistedId = try {
                                    container.brainReminders.saveDate(
                                        id = targetId,
                                        title = snapshotTitle,
                                        month = validMonth,
                                        day = validDay,
                                        year = snapshotYear,
                                        note = snapshotNote,
                                        alertDaysBefore = snapshotAlerts,
                                    )
                                } catch (t: Throwable) {
                                    if (t is CancellationException) throw t
                                    Log.e(TAG, "Falha ao salvar a data importante", t)
                                    withContext(Dispatchers.Main.immediate) {
                                        if (inComposition.get()) {
                                            saving = false
                                            errorRes = R.string.date_save_failed
                                        }
                                    }
                                    return@launch
                                }
                                withContext(Dispatchers.Main.immediate) {
                                    if (inComposition.get()) {
                                        currentId = persistedId
                                    }
                                }
                                try {
                                    container.reminders.rescheduleAll()
                                } catch (t: Throwable) {
                                    if (t is CancellationException) throw t
                                    Log.e(TAG, "Falha ao atualizar os avisos após salvar a data importante", t)
                                    withContext(Dispatchers.Main.immediate) {
                                        if (inComposition.get()) {
                                            saving = false
                                            errorRes = R.string.date_reschedule_failed
                                        }
                                    }
                                    return@launch
                                }
                                withContext(Dispatchers.Main.immediate) {
                                    if (inComposition.get()) {
                                        saving = false
                                        currentOnClose()
                                    }
                                }
                            }
                        },
                        enabled = canSave,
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
                value = title,
                onValueChange = { title = it },
                placeholder = { Text(stringResource(R.string.date_title_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                OutlinedTextField(
                    value = dayText,
                    onValueChange = { dayText = it.filter(Char::isDigit).take(2) },
                    label = { Text(stringResource(R.string.date_day_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = monthText,
                    onValueChange = { monthText = it.filter(Char::isDigit).take(2) },
                    label = { Text(stringResource(R.string.date_month_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = yearText,
                    onValueChange = { yearText = it.filter(Char::isDigit).take(4) },
                    label = { Text(stringResource(R.string.date_year_optional)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1.3f),
                )
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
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
                    val selected = daysBefore in alerts
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        border = BorderStroke(
                            1.5.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        ),
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.large)
                            .clickable {
                                alerts = if (selected) alerts - daysBefore else alerts + daysBefore
                            },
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

    val targetDeleteId = currentId
    if (showDeleteConfirm && targetDeleteId != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.date_delete_confirm_title)) },
            text = { Text(stringResource(R.string.date_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    enabled = !saving,
                    onClick = {
                        if (saving) return@TextButton
                        saving = true
                        errorRes = null
                        showDeleteConfirm = false
                        container.appScope.launch {
                            try {
                                container.brainReminders.deleteDate(targetDeleteId)
                            } catch (t: Throwable) {
                                if (t is CancellationException) throw t
                                Log.e(TAG, "Falha ao apagar a data importante", t)
                                withContext(Dispatchers.Main.immediate) {
                                    if (inComposition.get()) {
                                        saving = false
                                        errorRes = R.string.date_delete_failed
                                    }
                                }
                                return@launch
                            }
                            // A linha já saiu do banco: se só o reagendamento falhar, o App.kt reagenda na
                            // próxima abertura, e manter a tela aberta deixaria o usuário recriar ou tentar apagar de novo.
                            try {
                                container.reminders.rescheduleAll()
                            } catch (t: Throwable) {
                                if (t is CancellationException) throw t
                                Log.e(TAG, "Falha ao atualizar os avisos após apagar a data importante", t)
                            }
                            withContext(Dispatchers.Main.immediate) {
                                if (inComposition.get()) {
                                    saving = false
                                    currentOnClose()
                                }
                            }
                        }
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
