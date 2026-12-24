package com.personalorganizer.feature.checkin.questions

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.data.catalog.YES_NO_NOTE_MAX_CHARS
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.ui.theme.organizerColors
import com.personalorganizer.ui.theme.Space

@Composable
fun YesNoQuestion(
    currentValue: AnswerValue.YesNo?,
    onAnswer: (AnswerValue.YesNo) -> Unit,
    modifier: Modifier = Modifier,
    categoryId: Long = 0L,
    noteLabel: String? = null,
) {
    var note by rememberSaveable(categoryId) { mutableStateOf(currentValue?.note.orEmpty()) }
    LaunchedEffect(categoryId, currentValue?.note) {
        val remote = currentValue?.note
        if (remote != null && remote != note) note = remote
    }

    val colors = MaterialTheme.organizerColors
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            val yesSelected = currentValue?.yes == true
            val noSelected = currentValue?.yes == false

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 112.dp)
                    .selectable(
                        selected = yesSelected,
                        role = Role.RadioButton,
                        onClick = { onAnswer(AnswerValue.YesNo(true, note.ifBlank { null })) },
                    ),
                shape = MaterialTheme.shapes.large,
                color = if (yesSelected) colors.action else Color.Transparent,
                border = BorderStroke(
                    width = 1.5.dp,
                    color = if (yesSelected) colors.action else colors.outline,
                ),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.checkin_yes),
                        style = MaterialTheme.typography.titleLarge,
                        color = if (yesSelected) colors.onAction else MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 112.dp)
                    .selectable(
                        selected = noSelected,
                        role = Role.RadioButton,
                        onClick = { onAnswer(AnswerValue.YesNo(false, note.ifBlank { null })) },
                    ),
                shape = MaterialTheme.shapes.large,
                color = if (noSelected) colors.action else Color.Transparent,
                border = BorderStroke(
                    width = 1.5.dp,
                    color = if (noSelected) colors.action else colors.outline,
                ),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.checkin_no),
                        style = MaterialTheme.typography.titleLarge,
                        color = if (noSelected) colors.onAction else MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
        }
        if (noteLabel != null && currentValue != null) {
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { raw ->
                    val truncated = raw.take(YES_NO_NOTE_MAX_CHARS)
                    note = truncated
                    onAnswer(AnswerValue.YesNo(currentValue.yes, truncated.ifBlank { null }))
                },
                label = { Text(noteLabel) },
                minLines = 2,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedBorderColor = colors.action,
                    unfocusedBorderColor = colors.outline,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
