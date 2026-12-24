package com.personalorganizer.feature.checkin.questions

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.ui.theme.contentColorOn
import com.personalorganizer.ui.theme.Space

@Composable
fun ChoiceQuestion(
    config: CategoryConfig.Choice,
    accentColor: Color,
    currentValue: AnswerValue.Choice?,
    onAnswer: (AnswerValue.Choice) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        config.options.forEach { option ->
            val selected = currentValue?.option == option
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = selected,
                        role = Role.RadioButton,
                        onClick = { onAnswer(AnswerValue.Choice(option)) },
                    ),
                shape = RoundedCornerShape(16.dp),
                color = if (selected) accentColor else Color.Transparent,
                border = BorderStroke(
                    width = 1.5.dp,
                    color = if (selected) accentColor else MaterialTheme.colorScheme.outline,
                ),
            ) {
                Text(
                    text = option,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    ),
                    color = if (selected) contentColorOn(accentColor) else MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = Space.l, vertical = Space.l),
                )
            }
        }
    }
}
