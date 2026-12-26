package com.personalorganizer.feature.training.body

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.domain.workout.BodyMetric
import com.personalorganizer.domain.workout.formatMeasurement
import com.personalorganizer.domain.workout.isAboveMaximum
import com.personalorganizer.domain.workout.parseMeasurement
import com.personalorganizer.feature.brain.formatShortDayMonth
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * As medidas de um dia. Um dia que já tem valores os mostra para corrigir, e apagar o texto de um campo
 * apaga aquela medida. [onSave] recebe só o que mudou; um valor nulo é uma medida apagada.
 *
 * O que foi digitado fica em `rememberSaveable`: atravessa a rotação e o bloqueio do app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeasurementSheet(
    today: LocalDate,
    initialDay: LocalDate,
    loadDay: suspend (LocalDate) -> DayMeasurements,
    onSave: suspend (LocalDate, Map<BodyMetric, Int?>) -> Boolean,
    onDismiss: () -> Unit,
) {
    var epochDay by rememberSaveable { mutableStateOf(initialDay.toEpochDay()) }
    val day = LocalDate.ofEpochDay(epochDay)
    // Só o que a pessoa mexeu; um campo ausente mostra o que está gravado no dia.
    var typed by rememberSaveable { mutableStateOf(emptyMap<BodyMetric, String>()) }
    var loaded by remember { mutableStateOf<Pair<LocalDate, DayMeasurements>?>(null) }
    LaunchedEffect(day) { loaded = day to loadDay(day) }
    val data = loaded?.takeIf { it.first == day }?.second

    fun storedText(metric: BodyMetric): String = data?.values?.get(metric)?.let { inputText(metric, it) }.orEmpty()

    val dirty = typed.any { (metric, text) -> text != storedText(metric) }
    val invalid = typed.filter { (metric, text) -> text.isNotBlank() && parseMeasurement(metric, text) == null }.keys
    val changes: Map<BodyMetric, Int?> = buildMap {
        typed.forEach { (metric, text) ->
            val value = parseMeasurement(metric, text)
            val stored = data?.values?.get(metric)
            val erased = text.isBlank() && stored != null
            if (erased || (value != null && value != stored)) put(metric, value)
        }
    }

    var saved by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var focused by remember { mutableStateOf<BodyMetric?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val resources = LocalResources.current
    val colors = MaterialTheme.organizerColors

    ModalBottomSheet(
        onDismissRequest = {
            if (saving) {
                scope.launch { sheetState.show() }
            } else if (dirty && !saved) {
                confirmDiscard = true
                // A folha já saiu da tela quando este aviso chega: volta com o que foi digitado.
                scope.launch { sheetState.show() }
            } else {
                onDismiss()
            }
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.screen, vertical = Space.s),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            Text(
                text = stringResource(R.string.body_register),
                style = MaterialTheme.typography.titleLarge,
                color = colors.ink,
            )
            DayRow(day = day, today = today, onClick = { showPicker = true })
            BodyMetric.entries.forEach { metric ->
                val text = typed[metric] ?: storedText(metric)
                // Abaixo do mínimo ainda pode ser o começo do número (ex.: "10" rumo a "105"): só aponta ao sair do campo.
                val showError = metric in invalid && (focused != metric || isAboveMaximum(metric, text))
                val previous = data?.previous?.get(metric)
                val supporting = when {
                    showError -> stringResource(
                        if (metric == BodyMetric.WEIGHT) R.string.body_error_weight else R.string.body_error_length,
                    )
                    previous != null -> stringResource(R.string.body_hint_last, formatMeasurement(metric, previous))
                    else -> null
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { new ->
                        saveFailed = false
                        // Voltar ao que está gravado é o mesmo que não ter mexido; enquanto o dia carrega,
                        // apagar o campo também não pode virar exclusão quando o valor antigo chegar.
                        typed = if ((data != null && new == storedText(metric)) || (data == null && new.isBlank())) {
                            typed - metric
                        } else {
                            typed + (metric to new)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { state ->
                            if (state.isFocused) focused = metric else if (focused == metric) focused = null
                        },
                    // A unidade vai no rótulo: um sufixo some enquanto o campo está vazio.
                    label = { Text(resources.metricWithUnit(metric)) },
                    textStyle = MaterialTheme.typography.bodyLarge.merge(OrganizerTextStyles.numeric),
                    isError = showError,
                    supportingText = supporting?.let { message ->
                        {
                            Text(
                                text = message,
                                color = if (showError) colors.alert else colors.soft,
                                modifier = if (showError) {
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                                } else {
                                    Modifier
                                },
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = if (metric == BodyMetric.entries.last()) ImeAction.Done else ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                )
            }
            if (saveFailed) {
                Text(
                    text = stringResource(R.string.session_save_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.alert,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Button(
                onClick = {
                    if (!saving && !saved) {
                        saving = true
                        saveFailed = false
                        val snapshotDay = day
                        val snapshotChanges = changes
                        scope.launch {
                            val ok = onSave(snapshotDay, snapshotChanges)
                            saving = false
                            if (ok) {
                                saved = true
                                onDismiss()
                            } else {
                                saveFailed = true
                            }
                        }
                    }
                },
                enabled = !saving && data != null && invalid.isEmpty() && changes.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(stringResource(if (saveFailed) R.string.session_retry else R.string.body_save))
            }
        }
    }

    if (showPicker) {
        DayPickerDialog(
            day = day,
            today = today,
            onDismiss = { showPicker = false },
            onSelect = { picked ->
                if (picked != day) {
                    // Esvaziar um campo apaga a medida daquele dia; isso não vai junto para o outro.
                    typed = typed.filterValues { it.isNotBlank() }
                    epochDay = picked.toEpochDay()
                }
                showPicker = false
            },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.body_discard_title)) },
            text = { Text(stringResource(R.string.body_discard_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDiscard = false
                        onDismiss()
                    },
                ) {
                    Text(stringResource(R.string.exercise_discard_action), color = colors.alert)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) {
                    Text(stringResource(R.string.exercise_keep_editing))
                }
            },
        )
    }
}

@Composable
internal fun DayRow(day: LocalDate, today: LocalDate, onClick: () -> Unit) {
    val short = formatShortDayMonth(day)
    val label = when {
        day == today -> stringResource(R.string.brain_day_today, short)
        day.year != today.year -> stringResource(R.string.body_day_with_year, short, day.year)
        else -> short
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = Space.s),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.body_date),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.organizerColors.soft,
        )
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge.merge(OrganizerTextStyles.numeric),
            color = MaterialTheme.organizerColors.ink,
            textAlign = TextAlign.End,
        )
        Icon(
            imageVector = OrganizerIcons.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.organizerColors.soft,
            modifier = Modifier.size(16.dp),
        )
    }
}

/** Seletor de data do Material, sem dias depois de hoje. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayPickerDialog(
    day: LocalDate,
    today: LocalDate,
    onDismiss: () -> Unit,
    onSelect: (LocalDate) -> Unit,
) {
    val selectable = remember(today) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today.utcMillis()

            override fun isSelectableYear(year: Int) = year <= today.year
        }
    }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = day.utcMillis(),
        yearRange = DatePickerDefaults.YearRange.first..today.year,
        selectableDates = selectable,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = state.selectedDateMillis
                    if (millis == null) {
                        onDismiss()
                    } else {
                        onSelect(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                },
            ) {
                Text(stringResource(R.string.brain_confirm_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    ) {
        DatePicker(state = state)
    }
}

private fun LocalDate.utcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
