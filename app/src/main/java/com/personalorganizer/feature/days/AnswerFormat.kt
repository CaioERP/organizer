package com.personalorganizer.feature.days

import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.isAnswered
import com.personalorganizer.feature.checkin.formatNumber

/** Sem resposta: nada registrado (nem valor, nem "pulado"). */
fun isUnanswered(answer: Answer?): Boolean = !answer.isAnswered()

fun formatAnswer(category: Category, answer: Answer?): String {
    if (answer == null) return "—"
    if (answer.skipped) return "Pulado"
    val value = answer.value ?: return "—"

    return when (value) {
        is AnswerValue.YesNo -> if (value.yes) "Sim" else "Não"
        is AnswerValue.Number -> {
            val formatted = formatNumber(value.value)
            val unit = (category.config as? CategoryConfig.Number)?.unit.orEmpty().trim()
            if (unit.isEmpty()) formatted else "$formatted $unit"
        }
        is AnswerValue.Scale -> {
            val labels = (category.config as? CategoryConfig.Scale)?.labels.orEmpty()
            labels.getOrNull(value.level - 1) ?: value.level.toString()
        }
        is AnswerValue.Text -> value.text.ifBlank { "—" }
        is AnswerValue.Choice -> value.option.ifBlank { "—" }
        is AnswerValue.YesDetail -> {
            if (!value.yes) {
                "Não"
            } else {
                val unit = (category.config as? CategoryConfig.YesDetail)?.numberUnit.orEmpty().trim()
                val parts = buildList {
                    val opt = value.option?.trim()
                    if (!opt.isNullOrEmpty()) add(opt)
                    val num = value.number
                    if (num != null) {
                        add(if (unit.isEmpty()) num.toString() else "$num $unit")
                    }
                }
                if (parts.isEmpty()) "Sim" else parts.joinToString(", ")
            }
        }
    }
}

fun formatAnswerNote(answer: Answer?): String? {
    if (answer == null || answer.skipped) return null
    val yesNo = answer.value as? AnswerValue.YesNo ?: return null
    return yesNo.note?.trim()?.takeIf { it.isNotEmpty() }
}
