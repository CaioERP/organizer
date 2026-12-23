package com.personalorganizer.feature.categories

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.domain.model.AnswerType
import com.personalorganizer.domain.model.GoalDirection
import com.personalorganizer.ui.theme.organizerColors
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.common.OrganizerIconButton

private val fixedEmojis = listOf(
    "⭐", "🎸", "🎹", "🎨", "✍", "📚",
    "💧", "🏃", "😴", "🥗", "🧘", "💊",
    "🧠", "💡", "🎯", "🔥", "🌿", "☀️",
    "🎵", "💼", "🧹", "💸", "❤️", "🙏",
)

private val specificWeekDays = listOf(
    7 to "D",
    1 to "S",
    2 to "T",
    3 to "Q",
    4 to "Q",
    5 to "S",
    6 to "S",
)

@Composable
fun CategoryEditorScreen(
    id: Long?,
    container: AppContainer,
    onClose: () -> Unit,
) {
    val vm: CategoryEditorViewModel = viewModel(
        key = "category_editor_${id ?: "new"}",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CategoryEditorViewModel(id = id, repo = container.categories) as T
            }
        },
    )
    val state by vm.state.collectAsState()

    CategoryEditorContent(
        state = state,
        onClose = onClose,
        onSave = { vm.save(onClose) },
        onNameChange = vm::setName,
        onEmojiChange = vm::setEmoji,
        onColorChange = vm::setColorIndex,
        onPromptChange = vm::setPrompt,
        onTypeChange = vm::setType,
        onUnitChange = vm::setUnit,
        onGoalChange = vm::setGoalText,
        onDirectionChange = vm::setDirection,
        onQuickStepsChange = vm::setQuickStepsText,
        onScaleLabelChange = vm::setScaleLabel,
        onMaxCharsChange = vm::setMaxCharsText,
        onChoiceOptionsChange = vm::setChoiceOptionsText,
        onDetailOptionsLabelChange = vm::setDetailOptionsLabel,
        onDetailOptionsChange = vm::setDetailOptionsText,
        onDetailNumberLabelChange = vm::setDetailNumberLabel,
        onDetailNumberUnitChange = vm::setDetailNumberUnit,
        onDetailNumberChoicesChange = vm::setDetailNumberChoicesText,
        onFrequencyModeChange = vm::setFrequencyMode,
        onTimesPerWeekChange = vm::setTimesPerWeek,
        onToggleSpecificDay = vm::toggleSpecificDay,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryEditorContent(
    state: CategoryEditorState,
    onClose: () -> Unit,
    onSave: () -> Unit,
    onNameChange: (String) -> Unit,
    onEmojiChange: (String) -> Unit,
    onColorChange: (Int) -> Unit,
    onPromptChange: (String) -> Unit,
    onTypeChange: (AnswerType) -> Unit,
    onUnitChange: (String) -> Unit,
    onGoalChange: (String) -> Unit,
    onDirectionChange: (GoalDirection) -> Unit,
    onQuickStepsChange: (String) -> Unit,
    onScaleLabelChange: (Int, String) -> Unit,
    onMaxCharsChange: (String) -> Unit,
    onChoiceOptionsChange: (String) -> Unit,
    onDetailOptionsLabelChange: (String) -> Unit,
    onDetailOptionsChange: (String) -> Unit,
    onDetailNumberLabelChange: (String) -> Unit,
    onDetailNumberUnitChange: (String) -> Unit,
    onDetailNumberChoicesChange: (String) -> Unit,
    onFrequencyModeChange: (FrequencyMode) -> Unit,
    onTimesPerWeekChange: (Int) -> Unit,
    onToggleSpecificDay: (Int) -> Unit,
) {
    val emojiOptions = if (state.emoji in fixedEmojis) fixedEmojis else listOf(state.emoji) + fixedEmojis

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Header: ✕ | Nova categoria / Editar categoria | Salvar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.l, vertical = Space.s),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OrganizerIconButton(
                icon = OrganizerIcons.Close,
                contentDescription = stringResource(R.string.action_close),
                onClick = onClose,
            )
            Text(
                text = if (state.id == null) {
                    stringResource(R.string.categories_new)
                } else {
                    stringResource(R.string.categories_edit)
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            TextButton(onClick = onSave) {
                Text(
                    text = stringResource(R.string.categories_save),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            if (state.errors.isNotEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        state.errors.forEach { error ->
                            val msg = when (error) {
                                DraftError.NameRequired -> stringResource(R.string.error_name_required)
                                DraftError.ScaleNeedsFiveLabels -> stringResource(R.string.error_scale_labels)
                                DraftError.ChoiceNeedsTwoOptions -> stringResource(R.string.error_choice_options)
                                DraftError.TimesPerWeekOutOfRange -> stringResource(R.string.error_times_per_week)
                                DraftError.NoDaysSelected -> stringResource(R.string.error_no_days_selected)
                                DraftError.TextLimitOutOfRange -> stringResource(R.string.error_text_limit)
                            }
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            EditorField(
                value = state.name,
                onValueChange = onNameChange,
                placeholder = stringResource(R.string.category_name_placeholder),
            )

            // 8 color swatches
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MaterialTheme.organizerColors.category.forEachIndexed { index, color ->
                    val selected = state.colorIndex == index
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(color)
                            .then(
                                if (selected) {
                                    Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                } else {
                                    Modifier
                                },
                            )
                            .clickable { onColorChange(index) },
                    )
                }
            }

            // 24 emoji grid (+ current)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Space.s),
                verticalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                emojiOptions.forEach { emoji ->
                    val selected = state.emoji == emoji
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .then(
                                if (selected) {
                                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
                                } else {
                                    Modifier
                                },
                            )
                            .clickable { onEmojiChange(emoji) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = emoji, fontSize = 18.sp)
                    }
                }
            }

            // Type selector (6 cards, 2x3)
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                FieldLabel(stringResource(R.string.category_type_label))
                if (state.typeLocked) {
                    Text(
                        text = stringResource(R.string.category_type_locked),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val typeCards = listOf(
                    Triple(AnswerType.YES_NO, R.string.category_type_yes_no, R.string.category_type_yes_no_desc),
                    Triple(AnswerType.NUMBER, R.string.category_type_number, R.string.category_type_number_desc),
                    Triple(AnswerType.SCALE, R.string.category_type_scale, R.string.category_type_scale_desc),
                    Triple(AnswerType.TEXT, R.string.category_type_text, R.string.category_type_text_desc),
                    Triple(AnswerType.CHOICE, R.string.category_type_choice, R.string.category_type_choice_desc),
                    Triple(AnswerType.YES_DETAIL, R.string.category_type_yes_detail, R.string.category_type_yes_detail_desc),
                )
                typeCards.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pair.forEach { (type, titleRes, descRes) ->
                            val selected = state.type == type
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                border = BorderStroke(
                                    width = 1.5.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .alpha(if (state.typeLocked && !selected) 0.45f else 1f)
                                    .clickable(enabled = !state.typeLocked) { onTypeChange(type) },
                            ) {
                                Column(modifier = Modifier.padding(Space.s)) {
                                    Text(
                                        text = stringResource(titleRes),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        ),
                                        color = MaterialTheme.colorScheme.onBackground,
                                    )
                                    Text(
                                        text = stringResource(descRes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Type-specific fields
            when (state.type) {
                AnswerType.YES_NO -> Unit
                AnswerType.NUMBER -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            FieldLabel(stringResource(R.string.category_unit_label))
                            EditorField(value = state.unit, onValueChange = onUnitChange, placeholder = "ml, min")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            FieldLabel(stringResource(R.string.category_goal_label))
                            EditorField(
                                value = state.goalText,
                                onValueChange = onGoalChange,
                                placeholder = "20",
                                keyboardType = KeyboardType.Decimal,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectableChip(
                            label = stringResource(R.string.category_direction_at_least),
                            selected = state.direction == GoalDirection.AT_LEAST,
                            onClick = { onDirectionChange(GoalDirection.AT_LEAST) },
                        )
                        SelectableChip(
                            label = stringResource(R.string.category_direction_at_most),
                            selected = state.direction == GoalDirection.AT_MOST,
                            onClick = { onDirectionChange(GoalDirection.AT_MOST) },
                        )
                    }
                    Column {
                        FieldLabel(stringResource(R.string.category_quick_steps_label))
                        EditorField(
                            value = state.quickStepsText,
                            onValueChange = onQuickStepsChange,
                            placeholder = "250, 500",
                        )
                    }
                }
                AnswerType.SCALE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                        FieldLabel(stringResource(R.string.category_scale_labels_label))
                        state.scaleLabels.forEachIndexed { idx, label ->
                            EditorField(
                                value = label,
                                onValueChange = { onScaleLabelChange(idx, it) },
                                placeholder = "${idx + 1}",
                            )
                        }
                    }
                }
                AnswerType.TEXT -> {
                    Column {
                        FieldLabel(stringResource(R.string.category_text_limit_label))
                        EditorField(
                            value = state.maxCharsText,
                            onValueChange = onMaxCharsChange,
                            placeholder = "140",
                            keyboardType = KeyboardType.Number,
                        )
                    }
                }
                AnswerType.CHOICE -> {
                    Column {
                        FieldLabel(stringResource(R.string.category_options_label))
                        EditorField(
                            value = state.choiceOptionsText,
                            onValueChange = onChoiceOptionsChange,
                            placeholder = "Opção 1, Opção 2",
                        )
                    }
                }
                AnswerType.YES_DETAIL -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FieldLabel(stringResource(R.string.category_detail_options_title))
                        EditorField(
                            value = state.detailOptionsLabel,
                            onValueChange = onDetailOptionsLabelChange,
                            placeholder = "O quê?",
                        )
                        FieldLabel(stringResource(R.string.category_options_label))
                        EditorField(
                            value = state.detailOptionsText,
                            onValueChange = onDetailOptionsChange,
                            placeholder = "Caminhada, Corrida",
                        )
                        FieldLabel(stringResource(R.string.category_detail_number_title))
                        EditorField(
                            value = state.detailNumberLabel,
                            onValueChange = onDetailNumberLabelChange,
                            placeholder = "Quanto tempo?",
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                FieldLabel(stringResource(R.string.category_detail_number_unit))
                                EditorField(
                                    value = state.detailNumberUnit,
                                    onValueChange = onDetailNumberUnitChange,
                                    placeholder = "min",
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                FieldLabel(stringResource(R.string.category_detail_number_choices))
                                EditorField(
                                    value = state.detailNumberChoicesText,
                                    onValueChange = onDetailNumberChoicesChange,
                                    placeholder = "15, 30, 45",
                                )
                            }
                        }
                    }
                }
            }

            // Prompt
            Column {
                FieldLabel(stringResource(R.string.category_prompt_label))
                EditorField(
                    value = state.prompt,
                    onValueChange = onPromptChange,
                    placeholder = if (state.name.isBlank()) "?" else "${state.name.trim()}?",
                )
            }

            // Frequency
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel(stringResource(R.string.category_frequency_label))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SelectableChip(
                        label = stringResource(R.string.category_freq_daily),
                        selected = state.frequencyMode == FrequencyMode.DAILY,
                        onClick = { onFrequencyModeChange(FrequencyMode.DAILY) },
                    )
                    SelectableChip(
                        label = if (state.frequencyMode == FrequencyMode.TIMES_PER_WEEK) {
                            stringResource(R.string.category_freq_weekly_count, state.timesPerWeek)
                        } else {
                            stringResource(R.string.category_freq_weekly)
                        },
                        selected = state.frequencyMode == FrequencyMode.TIMES_PER_WEEK,
                        onClick = { onFrequencyModeChange(FrequencyMode.TIMES_PER_WEEK) },
                    )
                    SelectableChip(
                        label = stringResource(R.string.category_freq_days),
                        selected = state.frequencyMode == FrequencyMode.SPECIFIC_DAYS,
                        onClick = { onFrequencyModeChange(FrequencyMode.SPECIFIC_DAYS) },
                    )
                }

                if (state.frequencyMode == FrequencyMode.TIMES_PER_WEEK) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        (1..7).forEach { count ->
                            SelectableChip(
                                label = "${count}x",
                                selected = state.timesPerWeek == count,
                                onClick = { onTimesPerWeekChange(count) },
                            )
                        }
                    }
                } else if (state.frequencyMode == FrequencyMode.SPECIFIC_DAYS) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        specificWeekDays.forEach { (isoDay, label) ->
                            val selected = isoDay in state.specificDays
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    )
                                    .border(
                                        1.5.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        CircleShape,
                                    )
                                    .clickable { onToggleSpecificDay(isoDay) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

@Composable
private fun EditorField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = {
            Text(
                text = placeholder,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = MaterialTheme.shapes.medium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        border = BorderStroke(
            width = 1.5.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
        modifier = Modifier.clickable(onClick = onClick),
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
