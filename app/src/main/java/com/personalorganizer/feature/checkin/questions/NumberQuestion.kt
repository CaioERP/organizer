package com.personalorganizer.feature.checkin.questions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personalorganizer.R
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.GoalDirection
import com.personalorganizer.feature.checkin.formatNumber
import com.personalorganizer.feature.checkin.numberBase
import com.personalorganizer.feature.checkin.numberStepFor
import com.personalorganizer.feature.checkin.parseDecimalPtBr
import com.personalorganizer.feature.checkin.stepNumber
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NumberQuestion(
    categoryId: Long,
    question: String,
    config: CategoryConfig.Number,
    currentValue: AnswerValue.Number?,
    onAnswer: (AnswerValue.Number) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    recentValues: List<Double> = emptyList(),
) {
    // Saveable: um número pela metade ("7,") não vai para o banco e se perderia ao bloquear o app.
    var text by rememberSaveable(categoryId) {
        mutableStateOf(currentValue?.let { formatNumber(it.value) } ?: "")
    }

    // Depois da primeira edição nesta pergunta, o texto local é a fonte da verdade: a emissão do banco
    // chega com atraso e devolveria um valor antigo (digitar 75 rápido voltaria a 7).
    var edited by rememberSaveable(categoryId) { mutableStateOf(false) }

    LaunchedEffect(categoryId, currentValue?.value) {
        val parsedCurrent = parseDecimalPtBr(text)
        if (!edited && currentValue != null && parsedCurrent != currentValue.value) {
            text = formatNumber(currentValue.value)
        }
    }

    // Região viva só para o que muda pelos botões; na digitação o leitor de tela já ecoa as teclas.
    var announceValue by remember(categoryId) { mutableStateOf(false) }

    // O leitor de tela fala a descrição no lugar do texto do campo, então ela leva também o valor.
    val spokenValue = when {
        text.isNotBlank() -> "$text ${config.unit}".trim()
        config.unit.isNotBlank() -> stringResource(R.string.checkin_number_empty_unit, config.unit)
        else -> stringResource(R.string.checkin_number_empty)
    }
    val fieldDescription = "$question $spokenValue"

    fun commit(value: Double) {
        edited = true
        announceValue = true
        text = formatNumber(value)
        onAnswer(AnswerValue.Number(value))
    }

    val step = numberStepFor(config)
    val colors = MaterialTheme.organizerColors

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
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
                color = colors.soft,
            )
            Spacer(modifier = Modifier.height(Space.l))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StepButton(
                icon = OrganizerIcons.Minus,
                description = stringResource(R.string.checkin_decrease),
                onClick = { commit(stepNumber(numberBase(text, currentValue?.value), step, up = false)) },
            )
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center,
            ) {
                val numberStyle = OrganizerTextStyles.numericLarge.copy(
                    fontSize = 56.sp,
                    lineHeight = 60.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )
                BasicTextField(
                    value = text,
                    onValueChange = { raw ->
                        edited = true
                        announceValue = false
                        text = raw
                        val parsed = parseDecimalPtBr(raw)
                        if (parsed != null) {
                            onAnswer(AnswerValue.Number(parsed))
                        } else {
                            // Campo vazio ou texto que não é número: nada de valor antigo gravado.
                            onClear()
                        }
                    },
                    singleLine = true,
                    textStyle = numberStyle,
                    cursorBrush = SolidColor(colors.action),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .width(IntrinsicSize.Min)
                        .widthIn(min = 56.dp)
                        .semantics {
                            contentDescription = fieldDescription
                            if (announceValue) liveRegion = LiveRegionMode.Polite
                        },
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.Center) {
                            if (text.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.checkin_number_placeholder),
                                    style = numberStyle,
                                    color = colors.soft,
                                )
                            }
                            inner()
                        }
                    },
                )
                if (config.unit.isNotBlank()) {
                    Text(
                        text = config.unit,
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.soft,
                        modifier = Modifier.padding(start = Space.s, bottom = Space.s),
                    )
                }
            }
            StepButton(
                icon = OrganizerIcons.Add,
                description = stringResource(R.string.checkin_increase),
                onClick = { commit(stepNumber(numberBase(text, currentValue?.value), step, up = true)) },
            )
        }

        if (recentValues.isNotEmpty() || config.quickSteps.isNotEmpty()) {
            Spacer(modifier = Modifier.height(Space.xl))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                recentValues.forEach { value ->
                    NumberChip(
                        label = withUnit(value, config.unit),
                        filled = true,
                        onClick = { commit(value) },
                    )
                }
                config.quickSteps.forEach { quick ->
                    NumberChip(
                        label = "+${withUnit(quick, config.unit)}",
                        filled = false,
                        onClick = {
                            commit(stepNumber(numberBase(text, currentValue?.value), quick, up = true))
                        },
                    )
                }
            }
        }
    }
}

private fun withUnit(value: Double, unit: String): String =
    if (unit.isBlank()) formatNumber(value) else "${formatNumber(value)} $unit"

@Composable
private fun StepButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    OrganizerIconButton(
        icon = icon,
        contentDescription = description,
        onClick = onClick,
        size = 56.dp,
        tint = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.border(
            BorderStroke(1.5.dp, MaterialTheme.organizerColors.outline),
            CircleShape,
        ),
    )
}

@Composable
private fun NumberChip(label: String, filled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.organizerColors
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (filled) colors.surfaceHigh else Color.Transparent,
        border = if (filled) null else BorderStroke(1.dp, colors.outline),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = Space.l),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.merge(OrganizerTextStyles.numeric),
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}
