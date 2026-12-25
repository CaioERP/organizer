package com.personalorganizer.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.coerceIn
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.ui.theme.Space
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.Locale

/**
 * Seletores de data e hora desenhados dentro da composição. Os da plataforma abrem janelas próprias, que
 * ficariam por cima da tela de bloqueio.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayPickerDialog(
    initial: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
    maxDay: LocalDate? = null,
) {
    // O DatePicker fala em meia-noite UTC: converter em outro fuso faria o dia andar.
    val initialMillis = remember(initial) { initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
    val selectable = remember(maxDay) {
        if (maxDay == null) {
            DatePickerDefaults.AllDates
        } else {
            val maxMillis = maxDay.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= maxMillis
                override fun isSelectableYear(year: Int) = year <= maxDay.year
            }
        }
    }
    val yearRange = remember(maxDay) {
        if (maxDay == null) DatePickerDefaults.YearRange else DatePickerDefaults.YearRange.first..maxDay.year
    }
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialMillis,
        yearRange = yearRange,
        selectableDates = selectable,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        onConfirm(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    onDismiss()
                },
            ) {
                Text(stringResource(R.string.brain_confirm_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    ) {
        DatePicker(state = pickerState)
    }
}

@Composable
fun TimePickerDialog(
    title: String,
    initial: LocalTime,
    onDismiss: () -> Unit,
    onConfirm: (LocalTime) -> Unit,
) {
    var hour by rememberSaveable { mutableStateOf(initial.hour) }
    var minute by rememberSaveable { mutableStateOf(initial.minute) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TimeStepperColumn(
                    value = hour,
                    prevValue = (hour + 23) % 24,
                    nextValue = (hour + 1) % 24,
                    prevDescription = stringResource(R.string.settings_time_hour_less),
                    nextDescription = stringResource(R.string.settings_time_hour_more),
                    onPrev = { hour = (hour + 23) % 24 },
                    onNext = { hour = (hour + 1) % 24 },
                )
                Text(
                    text = ":",
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                TimeStepperColumn(
                    value = minute,
                    prevValue = (minute + 55) % 60,
                    nextValue = (minute + 5) % 60,
                    prevDescription = stringResource(R.string.settings_time_minute_less),
                    nextDescription = stringResource(R.string.settings_time_minute_more),
                    onPrev = { minute = (minute + 55) % 60 },
                    onNext = { minute = (minute + 5) % 60 },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(LocalTime.of(hour, minute)) }) {
                Text(stringResource(R.string.categories_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

/**
 * Seletor de horário minuto a minuto com dois campos próprios (hora e minuto).
 * Não depende do `TimeInput` do Material 3 porque ele trata campo vazio como 0 e mantém
 * um estado válido separado do texto inválido após recriação da tela.
 */
@Composable
fun ExactTimePickerDialog(
    title: String,
    initial: LocalTime,
    onDismiss: () -> Unit,
    onConfirm: (LocalTime) -> Unit,
) {
    var hourText by rememberSaveable { mutableStateOf(formatTwoDigits(initial.hour)) }
    var minuteText by rememberSaveable { mutableStateOf(formatTwoDigits(initial.minute)) }
    val minuteFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    val parsedHour = hourText.toIntOrNull()
    val parsedMinute = minuteText.toIntOrNull()
    val hourError = hourText.isNotEmpty() && (parsedHour == null || parsedHour !in 0..23)
    val minuteError = minuteText.isNotEmpty() && (parsedMinute == null || parsedMinute !in 0..59)
    val canConfirm = parsedHour != null && parsedHour in 0..23 && parsedMinute != null && parsedMinute in 0..59

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            val stacked = LocalDensity.current.fontScale >= 1.3f
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (stacked) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(Space.m),
                    ) {
                        TimeDigitField(
                            text = hourText,
                            onTextChange = { hourText = it },
                            label = stringResource(R.string.time_hour_label),
                            isError = hourError,
                            errorText = stringResource(R.string.time_hour_error),
                            imeAction = ImeAction.Next,
                            onImeAction = { minuteFocusRequester.requestFocus() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TimeDigitField(
                            text = minuteText,
                            onTextChange = { minuteText = it },
                            label = stringResource(R.string.time_minute_label),
                            isError = minuteError,
                            errorText = stringResource(R.string.time_minute_error),
                            imeAction = ImeAction.Done,
                            onImeAction = { focusManager.clearFocus() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(minuteFocusRequester),
                        )
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Space.s),
                        verticalAlignment = Alignment.Top,
                    ) {
                        TimeDigitField(
                            text = hourText,
                            onTextChange = { hourText = it },
                            label = stringResource(R.string.time_hour_label),
                            isError = hourError,
                            errorText = stringResource(R.string.time_hour_error),
                            imeAction = ImeAction.Next,
                            onImeAction = { minuteFocusRequester.requestFocus() },
                            modifier = Modifier.widthIn(min = 96.dp, max = 112.dp),
                        )
                        Text(
                            text = ":",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(top = Space.m),
                        )
                        TimeDigitField(
                            text = minuteText,
                            onTextChange = { minuteText = it },
                            label = stringResource(R.string.time_minute_label),
                            isError = minuteError,
                            errorText = stringResource(R.string.time_minute_error),
                            imeAction = ImeAction.Done,
                            onImeAction = { focusManager.clearFocus() },
                            modifier = Modifier
                                .widthIn(min = 96.dp, max = 112.dp)
                                .focusRequester(minuteFocusRequester),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canConfirm,
                onClick = {
                    val h = hourText.toIntOrNull()
                    val m = minuteText.toIntOrNull()
                    if (h != null && h in 0..23 && m != null && m in 0..59) {
                        onConfirm(LocalTime.of(h, m))
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.categories_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Composable
private fun TimeDigitField(
    text: String,
    onTextChange: (String) -> Unit,
    label: String,
    isError: Boolean,
    errorText: String,
    imeAction: ImeAction,
    onImeAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selection by remember { mutableStateOf(TextRange(text.length)) }
    var composition by remember { mutableStateOf<TextRange?>(null) }
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(focused) {
        if (focused) {
            selection = TextRange(0, text.length)
        }
    }

    val fieldValue = TextFieldValue(
        text = text,
        selection = selection.coerceIn(0, text.length),
        composition = composition,
    )

    OutlinedTextField(
        value = fieldValue,
        onValueChange = { next ->
            val accepted = filterTwoDigits(current = text, selection = selection, nextText = next.text)
            if (accepted == next.text) {
                onTextChange(accepted)
                selection = next.selection
                composition = next.composition
            } else {
                onTextChange(accepted)
                selection = TextRange(accepted.length)
                composition = null
            }
        },
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        supportingText = if (isError) {
            {
                Text(
                    text = errorText,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        } else {
            null
        },
        textStyle = MaterialTheme.typography.titleLarge.copy(textAlign = TextAlign.Center),
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(
            onNext = { onImeAction() },
            onDone = { onImeAction() },
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .onFocusChanged { state ->
                if (state.isFocused != focused) {
                    focused = state.isFocused
                    if (state.isFocused) {
                        selection = TextRange(0, text.length)
                    }
                }
            },
    )
}

private fun filterTwoDigits(current: String, selection: TextRange, nextText: String): String {
    if (selection.collapsed && current.length >= 2 && nextText.length > current.length && nextText.all(Char::isDigit)) {
        return current
    }
    return nextText.filter(Char::isDigit).take(2)
}

private fun formatTwoDigits(value: Int): String = String.format(Locale.ROOT, "%02d", value)

@Composable
private fun TimeStepperColumn(
    value: Int,
    prevValue: Int,
    nextValue: Int,
    prevDescription: String,
    nextDescription: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = String.format(Locale.ROOT, "%02d", prevValue),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .semantics { contentDescription = prevDescription }
                .clickable(role = Role.Button, onClick = onPrev)
                .heightIn(min = 48.dp)
                .widthIn(min = 48.dp)
                .wrapContentSize(Alignment.Center),
        )
        Text(
            text = String.format(Locale.ROOT, "%02d", value),
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = String.format(Locale.ROOT, "%02d", nextValue),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .semantics { contentDescription = nextDescription }
                .clickable(role = Role.Button, onClick = onNext)
                .heightIn(min = 48.dp)
                .widthIn(min = 48.dp)
                .wrapContentSize(Alignment.Center),
        )
    }
}
