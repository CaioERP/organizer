package com.personalorganizer.feature.brain.debts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.core.text.parseMoneyPtBr
import com.personalorganizer.data.db.DebtEntity
import com.personalorganizer.domain.debts.DebtDirection
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.personalorganizer.ui.common.DayPickerDialog
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.theme.Space

private val DEBT_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.forLanguageTag("pt-BR"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebtEditorSheet(
    editingDebt: DebtEntity?,
    knownPeople: List<String>,
    today: LocalDate,
    onDismiss: () -> Unit,
    onSave: (
        id: Long?,
        direction: DebtDirection,
        person: String,
        amountCents: Long,
        description: String?,
        day: LocalDate,
    ) -> Unit,
    onDelete: (Long) -> Unit = {},
) {
    val key = editingDebt?.id
    var direction by rememberSaveable(key) {
        mutableStateOf(editingDebt?.direction ?: DebtDirection.OWED_TO_ME)
    }
    var person by rememberSaveable(key) { mutableStateOf(editingDebt?.person.orEmpty()) }
    var amountText by rememberSaveable(key) {
        mutableStateOf(
            editingDebt?.let {
                val reais = it.amountCents / 100
                val cents = (it.amountCents % 100).toString().padStart(2, '0')
                "$reais,$cents"
            }.orEmpty(),
        )
    }
    var description by rememberSaveable(key) { mutableStateOf(editingDebt?.description.orEmpty()) }
    var day by rememberSaveable(key) {
        mutableStateOf(editingDebt?.let { LocalDate.ofEpochDay(it.epochDay) } ?: today)
    }
    var showDeleteConfirm by rememberSaveable(key) { mutableStateOf(false) }
    var showDatePicker by rememberSaveable(key) { mutableStateOf(false) }

    val parsedCents = parseMoneyPtBr(amountText)?.takeIf { it > 0L }
    val canSave = person.isNotBlank() && parsedCents != null
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(
                        if (editingDebt != null) R.string.debt_edit_title else R.string.debt_new_title,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (editingDebt != null) {
                    TextButton(onClick = { showDeleteConfirm = true }) {
                        Text(stringResource(R.string.brain_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DirectionChip(
                    label = stringResource(R.string.debt_direction_owed_to_me),
                    selected = direction == DebtDirection.OWED_TO_ME,
                    onClick = { direction = DebtDirection.OWED_TO_ME },
                )
                DirectionChip(
                    label = stringResource(R.string.debt_direction_i_owe),
                    selected = direction == DebtDirection.I_OWE,
                    onClick = { direction = DebtDirection.I_OWE },
                )
            }

            OutlinedTextField(
                value = person,
                onValueChange = { person = it },
                placeholder = { Text(stringResource(R.string.debt_person_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (knownPeople.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    knownPeople.distinct().forEach { suggestion ->
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.large)
                                .clickable { person = suggestion },
                        ) {
                            Text(
                                text = suggestion,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = Space.s, vertical = 5.dp),
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                placeholder = { Text(stringResource(R.string.debt_amount_placeholder)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                placeholder = { Text(stringResource(R.string.debt_desc_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            OrganizerOutlinedButton(
                onClick = { showDatePicker = true },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(day.format(DEBT_DATE_FMT))
            }

            Button(
                onClick = {
                    val cents = parsedCents ?: return@Button
                    onSave(
                        editingDebt?.id,
                        direction,
                        person,
                        cents,
                        description.takeIf { it.isNotBlank() },
                        day,
                    )
                },
                enabled = canSave,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
            ) {
                Text(stringResource(R.string.reminder_save))
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showDatePicker) {
        DayPickerDialog(initial = day, onDismiss = { showDatePicker = false }, onConfirm = { day = it })
    }

    if (showDeleteConfirm && editingDebt != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.debt_delete_confirm_title)) },
            text = { Text(stringResource(R.string.debt_delete_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete(editingDebt.id)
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

@Composable
private fun DirectionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        border = BorderStroke(
            1.5.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
        modifier = Modifier
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick),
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
