package com.personalorganizer.feature.checkin.questions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.GoalDirection
import com.personalorganizer.feature.checkin.formatNumber
import com.personalorganizer.feature.checkin.parseDecimalPtBr
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NumberQuestion(
    categoryId: Long,
    config: CategoryConfig.Number,
    accentColor: Color,
    currentValue: AnswerValue.Number?,
    onAnswer: (AnswerValue.Number) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by remember(categoryId) {
        mutableStateOf(currentValue?.let { formatNumber(it.value) } ?: "")
    }

    LaunchedEffect(categoryId, currentValue?.value) {
        val parsedCurrent = parseDecimalPtBr(text)
        if (currentValue != null && parsedCurrent != currentValue.value) {
            text = formatNumber(currentValue.value)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (config.goal != null) {
            val goalText = when (config.direction) {
                GoalDirection.AT_LEAST -> stringResource(
                    R.string.checkin_goal_at_least,
                    formatNumber(config.goal),
                    config.unit,
                )
                GoalDirection.AT_MOST -> stringResource(
                    R.string.checkin_goal_at_most,
                    formatNumber(config.goal),
                    config.unit,
                )
            }
            Text(
                text = goalText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(14.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { raw ->
                    text = raw
                    val parsed = parseDecimalPtBr(raw)
                    if (parsed != null) {
                        onAnswer(AnswerValue.Number(parsed))
                    }
                },
                placeholder = {
                    Text(
                        text = stringResource(R.string.checkin_number_placeholder),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.merge(OrganizerTextStyles.numeric),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedBorderColor = accentColor,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                ),
                modifier = Modifier.weight(1f),
            )
            if (config.unit.isNotBlank()) {
                Text(
                    text = config.unit,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (config.quickSteps.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                config.quickSteps.forEach { step ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = accentColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.3f)),
                        modifier = Modifier.clickable {
                            val base = parseDecimalPtBr(text) ?: currentValue?.value ?: 0.0
                            val updated = base + step
                            text = formatNumber(updated)
                            onAnswer(AnswerValue.Number(updated))
                        },
                    ) {
                        Text(
                            text = "+${formatNumber(step)}",
                            style = MaterialTheme.typography.labelLarge.merge(OrganizerTextStyles.numeric),
                            color = accentColor,
                            modifier = Modifier.padding(horizontal = Space.l, vertical = Space.s),
                        )
                    }
                }
            }
        }
    }
}
