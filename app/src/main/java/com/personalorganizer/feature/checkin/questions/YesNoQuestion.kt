package com.personalorganizer.feature.checkin.questions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.sp
import com.personalorganizer.R
import com.personalorganizer.data.catalog.YES_NO_NOTE_MAX_CHARS
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.ui.theme.contentColorOn
import com.personalorganizer.ui.theme.Space

@Composable
fun YesNoQuestion(
    emoji: String,
    accentColor: Color,
    currentValue: AnswerValue.YesNo?,
    onAnswer: (AnswerValue.YesNo) -> Unit,
    modifier: Modifier = Modifier,
    categoryId: Long = 0L,
    noteLabel: String? = null,
) {
    var note by remember(categoryId) { mutableStateOf(currentValue?.note.orEmpty()) }
    LaunchedEffect(categoryId, currentValue?.note) {
        val remote = currentValue?.note
        if (remote != null && remote != note) note = remote
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            val yesSelected = currentValue?.yes == true
            val noSelected = currentValue?.yes == false

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 112.dp)
                    .clickable { onAnswer(AnswerValue.YesNo(true, note.ifBlank { null })) },
                shape = MaterialTheme.shapes.large,
                color = if (yesSelected) accentColor else Color.Transparent,
                border = BorderStroke(
                    width = 1.5.dp,
                    color = if (yesSelected) accentColor else MaterialTheme.colorScheme.outline,
                ),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(text = emoji, fontSize = 28.sp)
                    Text(
                        text = stringResource(R.string.checkin_yes),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (yesSelected) contentColorOn(accentColor) else MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 112.dp)
                    .clickable { onAnswer(AnswerValue.YesNo(false, note.ifBlank { null })) },
                shape = MaterialTheme.shapes.large,
                color = if (noSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                border = BorderStroke(
                    width = 1.5.dp,
                    color = if (noSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                ),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.checkin_no),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (noSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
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
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
