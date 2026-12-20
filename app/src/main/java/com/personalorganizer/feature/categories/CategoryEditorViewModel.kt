package com.personalorganizer.feature.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.data.repo.CategoryDraft
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.domain.model.AnswerType
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.GoalDirection
import com.personalorganizer.feature.checkin.formatNumber
import com.personalorganizer.feature.checkin.parseDecimalPtBr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class FrequencyMode { DAILY, TIMES_PER_WEEK, SPECIFIC_DAYS }

data class CategoryEditorState(
    val id: Long? = null,
    val typeLocked: Boolean = false,
    val name: String = "",
    val emoji: String = "⭐",
    val colorIndex: Int = 0,
    val prompt: String = "",
    val promptEdited: Boolean = false,
    val type: AnswerType = AnswerType.YES_NO,
    // Number fields
    val unit: String = "",
    val goalText: String = "",
    val direction: GoalDirection = GoalDirection.AT_LEAST,
    val quickStepsText: String = "",
    // Scale fields
    val scaleLabels: List<String> = listOf("Péssimo", "Ruim", "Normal", "Bem", "Ótimo"),
    // Text fields
    val maxCharsText: String = "140",
    // Choice fields
    val choiceOptionsText: String = "",
    // YesDetail fields
    val detailOptionsLabel: String = "",
    val detailOptionsText: String = "",
    val detailNumberLabel: String = "",
    val detailNumberUnit: String = "",
    val detailNumberChoicesText: String = "",
    // Frequency
    val frequencyMode: FrequencyMode = FrequencyMode.DAILY,
    val timesPerWeek: Int = 3,
    val specificDays: Set<Int> = setOf(1, 3, 5),
    val errors: List<DraftError> = emptyList(),
)

class CategoryEditorViewModel(
    private val id: Long?,
    private val repo: CategoryRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(
        CategoryEditorState(id = id, typeLocked = id != null),
    )
    val state: StateFlow<CategoryEditorState> = _state.asStateFlow()

    init {
        if (id != null) {
            viewModelScope.launch {
                val category = repo.get(id) ?: return@launch
                _state.update { current ->
                    val numberCfg = category.config as? CategoryConfig.Number
                    val scaleCfg = category.config as? CategoryConfig.Scale
                    val textCfg = category.config as? CategoryConfig.Text
                    val choiceCfg = category.config as? CategoryConfig.Choice
                    val detailCfg = category.config as? CategoryConfig.YesDetail

                    val freqMode = when (category.frequency) {
                        Frequency.Daily -> FrequencyMode.DAILY
                        is Frequency.TimesPerWeek -> FrequencyMode.TIMES_PER_WEEK
                        is Frequency.SpecificDays -> FrequencyMode.SPECIFIC_DAYS
                    }

                    current.copy(
                        id = category.id,
                        typeLocked = true,
                        name = category.name,
                        emoji = category.emoji,
                        colorIndex = category.colorIndex,
                        prompt = category.prompt,
                        promptEdited = true,
                        type = category.type,
                        unit = numberCfg?.unit ?: current.unit,
                        goalText = numberCfg?.goal?.let { formatNumber(it) } ?: "",
                        direction = numberCfg?.direction ?: GoalDirection.AT_LEAST,
                        quickStepsText = numberCfg?.quickSteps?.joinToString(", ") { formatNumber(it) } ?: "",
                        scaleLabels = scaleCfg?.labels ?: current.scaleLabels,
                        maxCharsText = textCfg?.maxChars?.toString() ?: current.maxCharsText,
                        choiceOptionsText = choiceCfg?.options?.joinToString(", ") ?: "",
                        detailOptionsLabel = detailCfg?.optionsLabel ?: "",
                        detailOptionsText = detailCfg?.options?.joinToString(", ") ?: "",
                        detailNumberLabel = detailCfg?.numberLabel ?: "",
                        detailNumberUnit = detailCfg?.numberUnit ?: "",
                        detailNumberChoicesText = detailCfg?.numberChoices?.joinToString(", ") ?: "",
                        frequencyMode = freqMode,
                        timesPerWeek = (category.frequency as? Frequency.TimesPerWeek)?.times ?: 3,
                        specificDays = (category.frequency as? Frequency.SpecificDays)?.isoDays ?: setOf(1, 3, 5),
                    )
                }
            }
        }
    }

    fun setName(name: String) {
        _state.update { s ->
            val nextPrompt = if (!s.promptEdited) {
                val trimmed = name.trim()
                if (trimmed.isEmpty()) "" else "$trimmed?"
            } else {
                s.prompt
            }
            s.copy(name = name, prompt = nextPrompt, errors = emptyList())
        }
    }

    fun setEmoji(emoji: String) {
        _state.update { it.copy(emoji = emoji) }
    }

    fun setColorIndex(index: Int) {
        _state.update { it.copy(colorIndex = index) }
    }

    fun setPrompt(prompt: String) {
        _state.update { it.copy(prompt = prompt, promptEdited = true) }
    }

    fun setType(type: AnswerType) {
        _state.update { s ->
            if (s.typeLocked) s else s.copy(type = type, errors = emptyList())
        }
    }

    fun setUnit(unit: String) = _state.update { it.copy(unit = unit) }
    fun setGoalText(text: String) = _state.update { it.copy(goalText = text) }
    fun setDirection(direction: GoalDirection) = _state.update { it.copy(direction = direction) }
    fun setQuickStepsText(text: String) = _state.update { it.copy(quickStepsText = text) }

    fun setScaleLabel(index: Int, value: String) {
        _state.update { s ->
            val list = s.scaleLabels.toMutableList()
            if (index in list.indices) list[index] = value
            s.copy(scaleLabels = list, errors = emptyList())
        }
    }

    fun setMaxCharsText(text: String) = _state.update { it.copy(maxCharsText = text, errors = emptyList()) }
    fun setChoiceOptionsText(text: String) = _state.update { it.copy(choiceOptionsText = text, errors = emptyList()) }
    fun setDetailOptionsLabel(text: String) = _state.update { it.copy(detailOptionsLabel = text) }
    fun setDetailOptionsText(text: String) = _state.update { it.copy(detailOptionsText = text) }
    fun setDetailNumberLabel(text: String) = _state.update { it.copy(detailNumberLabel = text) }
    fun setDetailNumberUnit(text: String) = _state.update { it.copy(detailNumberUnit = text) }
    fun setDetailNumberChoicesText(text: String) = _state.update { it.copy(detailNumberChoicesText = text) }

    fun setFrequencyMode(mode: FrequencyMode) = _state.update { it.copy(frequencyMode = mode, errors = emptyList()) }
    fun setTimesPerWeek(times: Int) = _state.update { it.copy(timesPerWeek = times, errors = emptyList()) }
    fun toggleSpecificDay(isoDay: Int) {
        _state.update { s ->
            val updated = if (isoDay in s.specificDays) s.specificDays - isoDay else s.specificDays + isoDay
            s.copy(specificDays = updated, errors = emptyList())
        }
    }

    fun buildDraft(): CategoryDraft {
        val s = _state.value
        val config: CategoryConfig = when (s.type) {
            AnswerType.YES_NO -> CategoryConfig.YesNo
            AnswerType.NUMBER -> CategoryConfig.Number(
                unit = s.unit.trim(),
                goal = parseDecimalPtBr(s.goalText),
                direction = s.direction,
                quickSteps = s.quickStepsText
                    .split(",", ";")
                    .mapNotNull { parseDecimalPtBr(it) }
                    .filter { it > 0.0 },
            )
            AnswerType.SCALE -> CategoryConfig.Scale(
                labels = s.scaleLabels.map { it.trim() },
            )
            AnswerType.TEXT -> CategoryConfig.Text(
                maxChars = s.maxCharsText.trim().toIntOrNull() ?: 0,
            )
            AnswerType.CHOICE -> CategoryConfig.Choice(
                options = s.choiceOptionsText.split(",", "\n").map { it.trim() }.filter { it.isNotEmpty() },
            )
            AnswerType.YES_DETAIL -> CategoryConfig.YesDetail(
                optionsLabel = s.detailOptionsLabel.trim().ifEmpty { null },
                options = s.detailOptionsText.split(",", "\n").map { it.trim() }.filter { it.isNotEmpty() },
                numberLabel = s.detailNumberLabel.trim().ifEmpty { null },
                numberUnit = s.detailNumberUnit.trim().ifEmpty { null },
                numberChoices = s.detailNumberChoicesText
                    .split(",", ";")
                    .mapNotNull { it.trim().toIntOrNull() }
                    .filter { it > 0 },
            )
        }

        val frequency: Frequency = when (s.frequencyMode) {
            FrequencyMode.DAILY -> Frequency.Daily
            FrequencyMode.TIMES_PER_WEEK -> Frequency.TimesPerWeek(s.timesPerWeek)
            FrequencyMode.SPECIFIC_DAYS -> Frequency.SpecificDays(s.specificDays)
        }

        val resolvedPrompt = s.prompt.trim().ifEmpty {
            val trimmedName = s.name.trim()
            if (trimmedName.isEmpty()) "" else "$trimmedName?"
        }

        return CategoryDraft(
            name = s.name.trim(),
            emoji = s.emoji,
            colorIndex = s.colorIndex,
            prompt = resolvedPrompt,
            config = config,
            frequency = frequency,
        )
    }

    fun save(onSaved: () -> Unit = {}) {
        val draft = buildDraft()
        val errors = validate(draft)
        if (errors.isNotEmpty()) {
            _state.update { it.copy(errors = errors) }
            return
        }
        viewModelScope.launch {
            val editId = _state.value.id
            if (editId == null) {
                repo.create(draft)
            } else {
                repo.update(editId, draft)
            }
            onSaved()
        }
    }
}
