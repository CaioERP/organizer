package com.personalorganizer.feature.checkin.questions

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.data.repo.numberChoicesWith
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.ui.theme.contentColorOn
import com.personalorganizer.ui.theme.Space

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun YesDetailQuestion(
    config: CategoryConfig.YesDetail,
    accentColor: Color,
    currentValue: AnswerValue.YesDetail?,
    onAnswer: (AnswerValue.YesDetail) -> Unit,
    modifier: Modifier = Modifier,
) {
    val yesSelected = currentValue?.yes == true
    val noSelected = currentValue?.yes == false

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(92.dp)
                    .selectable(
                        selected = yesSelected,
                        role = Role.RadioButton,
                        onClick = {
                            onAnswer(
                                AnswerValue.YesDetail(
                                    yes = true,
                                    option = currentValue?.option,
                                    number = currentValue?.number,
                                ),
                            )
                        },
                    ),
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
                    .height(92.dp)
                    .selectable(
                        selected = noSelected,
                        role = Role.RadioButton,
                        onClick = {
                            onAnswer(AnswerValue.YesDetail(yes = false, option = null, number = null))
                        },
                    ),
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

        if (currentValue?.yes == true) {
            if (config.options.isNotEmpty()) {
                Spacer(modifier = Modifier.height(18.dp))
                if (!config.optionsLabel.isNullOrBlank()) {
                    Text(
                        text = config.optionsLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                FlowRow(
                    modifier = Modifier.selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    config.options.forEach { option ->
                        val selected = currentValue.option == option
                        DetailChip(
                            label = option,
                            selected = selected,
                            accentColor = accentColor,
                            onClick = {
                                onAnswer(
                                    AnswerValue.YesDetail(
                                        yes = true,
                                        option = if (selected) null else option,
                                        number = currentValue.number,
                                    ),
                                )
                            },
                        )
                    }
                }
            }

            if (config.numberChoices.isNotEmpty()) {
                Spacer(modifier = Modifier.height(18.dp))
                if (!config.numberLabel.isNullOrBlank()) {
                    Text(
                        text = config.numberLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                FlowRow(
                    modifier = Modifier.selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    numberChoicesWith(config.numberChoices, currentValue.number).forEach { num ->
                        val selected = currentValue.number == num
                        val unitSuffix = config.numberUnit?.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""
                        DetailChip(
                            label = "$num$unitSuffix",
                            selected = selected,
                            accentColor = accentColor,
                            onClick = {
                                onAnswer(
                                    AnswerValue.YesDetail(
                                        yes = true,
                                        option = currentValue.option,
                                        number = if (selected) null else num,
                                    ),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (selected) accentColor else Color.Transparent,
        border = BorderStroke(
            width = 1.5.dp,
            color = if (selected) accentColor else MaterialTheme.colorScheme.outline,
        ),
        modifier = Modifier.selectable(
            selected = selected,
            role = Role.RadioButton,
            onClick = onClick,
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            ),
            color = if (selected) contentColorOn(accentColor) else MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = Space.l, vertical = Space.s),
        )
    }
}
