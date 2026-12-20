package com.personalorganizer.feature.categories

import com.personalorganizer.data.repo.CategoryDraft
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency

sealed interface DraftError {
    data object NameRequired : DraftError
    data object ScaleNeedsFiveLabels : DraftError
    data object ChoiceNeedsTwoOptions : DraftError
    data object TimesPerWeekOutOfRange : DraftError
    data object NoDaysSelected : DraftError
    data object TextLimitOutOfRange : DraftError
}

fun validate(draft: CategoryDraft): List<DraftError> {
    val errors = mutableListOf<DraftError>()
    if (draft.name.trim().isEmpty()) {
        errors.add(DraftError.NameRequired)
    }
    when (val config = draft.config) {
        is CategoryConfig.Scale -> {
            if (config.labels.size != 5 || config.labels.any { it.trim().isEmpty() }) {
                errors.add(DraftError.ScaleNeedsFiveLabels)
            }
        }
        is CategoryConfig.Choice -> {
            val validOptions = config.options.map { it.trim() }.filter { it.isNotEmpty() }
            if (validOptions.size < 2) {
                errors.add(DraftError.ChoiceNeedsTwoOptions)
            }
        }
        is CategoryConfig.Text -> {
            if (config.maxChars !in 20..500) {
                errors.add(DraftError.TextLimitOutOfRange)
            }
        }
        CategoryConfig.YesNo, is CategoryConfig.Number, is CategoryConfig.YesDetail -> Unit
    }
    when (val freq = draft.frequency) {
        Frequency.Daily -> Unit
        is Frequency.TimesPerWeek -> {
            if (freq.times !in 1..7) {
                errors.add(DraftError.TimesPerWeekOutOfRange)
            }
        }
        is Frequency.SpecificDays -> {
            if (freq.isoDays.isEmpty() || freq.isoDays.any { it !in 1..7 }) {
                errors.add(DraftError.NoDaysSelected)
            }
        }
    }
    return errors
}
