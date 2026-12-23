package com.personalorganizer.feature.days

import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.GoalDirection
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals

class AnswerFormatTest {
    private val day = LocalDate.of(2026, 12, 19)

    private fun cat(config: CategoryConfig) = Category(
        id = 1L,
        catalogKey = null,
        name = "Cat",
        emoji = "⭐",
        colorIndex = 0,
        prompt = "?",
        config = config,
        frequency = Frequency.Daily,
        sortOrder = 0,
        createdDay = day,
        archivedRanges = emptyList(),
    )

    @Test
    fun yesNo_formatsSimAndNao() {
        val c = cat(CategoryConfig.YesNo)
        assertEquals("Sim", formatAnswer(c, Answer(AnswerValue.YesNo(true), skipped = false)))
        assertEquals("Não", formatAnswer(c, Answer(AnswerValue.YesNo(false), skipped = false)))
    }

    @Test
    fun number_formatsWithUnit() {
        val c = cat(CategoryConfig.Number("ml", 2000.0, GoalDirection.AT_LEAST))
        assertEquals("2000 ml", formatAnswer(c, Answer(AnswerValue.Number(2000.0), skipped = false)))
    }

    @Test
    fun number_decimalUsesComma() {
        val c = cat(CategoryConfig.Number("h", 7.0, GoalDirection.AT_LEAST))
        assertEquals("1,5 h", formatAnswer(c, Answer(AnswerValue.Number(1.5), skipped = false)))
    }

    @Test
    fun scale_formatsLevelLabel() {
        val c = cat(CategoryConfig.Scale(listOf("Péssimo", "Ruim", "Normal", "Bem", "Ótimo")))
        assertEquals("Bem", formatAnswer(c, Answer(AnswerValue.Scale(4), skipped = false)))
    }

    @Test
    fun text_formatsText() {
        val c = cat(CategoryConfig.Text(140))
        assertEquals("Bom dia", formatAnswer(c, Answer(AnswerValue.Text("Bom dia"), skipped = false)))
    }

    @Test
    fun choice_formatsOption() {
        val c = cat(CategoryConfig.Choice(listOf("Café", "Chá")))
        assertEquals("Café", formatAnswer(c, Answer(AnswerValue.Choice("Café"), skipped = false)))
    }

    @Test
    fun yesDetail_formatsAllVariants() {
        val c = cat(
            CategoryConfig.YesDetail(
                optionsLabel = "O quê?",
                options = listOf("Caminhada", "Corrida"),
                numberLabel = "Tempo?",
                numberUnit = "min",
                numberChoices = listOf(15, 30),
            ),
        )
        assertEquals("Não", formatAnswer(c, Answer(AnswerValue.YesDetail(false, null, null), skipped = false)))
        assertEquals("Sim", formatAnswer(c, Answer(AnswerValue.YesDetail(true, null, null), skipped = false)))
        assertEquals("Caminhada", formatAnswer(c, Answer(AnswerValue.YesDetail(true, "Caminhada", null), skipped = false)))
        assertEquals(
            "Caminhada, 30 min",
            formatAnswer(c, Answer(AnswerValue.YesDetail(true, "Caminhada", 30), skipped = false)),
        )
    }

    @Test
    fun skipped_isPulado() {
        val c = cat(CategoryConfig.YesNo)
        assertEquals("Pulado", formatAnswer(c, Answer(value = null, skipped = true)))
    }

    @Test
    fun isUnanswered_trueForMissingOrEmptyAnswer_falseForSkippedOrValue() {
        assertEquals(true, isUnanswered(null))
        assertEquals(true, isUnanswered(Answer(value = null, skipped = false)))
        assertEquals(false, isUnanswered(Answer(value = null, skipped = true)))
        assertEquals(false, isUnanswered(Answer(AnswerValue.YesNo(true), skipped = false)))
    }

    @Test
    fun missing_isDash() {
        val c = cat(CategoryConfig.YesNo)
        assertEquals("—", formatAnswer(c, null))
        assertEquals("—", formatAnswer(c, Answer(value = null, skipped = false)))
    }


    @Test
    fun formatAnswerNote_trimsAndHandlesEmptyCases() {
        assertEquals("salada", formatAnswerNote(Answer(AnswerValue.YesNo(true, "  salada  "), skipped = false)))
        assertEquals(null, formatAnswerNote(Answer(AnswerValue.YesNo(true, "   "), skipped = false)))
        assertEquals(null, formatAnswerNote(Answer(AnswerValue.YesNo(true, null), skipped = false)))
        assertEquals(null, formatAnswerNote(Answer(AnswerValue.YesNo(true, "salada"), skipped = true)))
        assertEquals(null, formatAnswerNote(null))
        val c = cat(CategoryConfig.YesNo)
        assertEquals("Sim", formatAnswer(c, Answer(AnswerValue.YesNo(true, "salada"), skipped = false)))
        assertEquals("Não", formatAnswer(c, Answer(AnswerValue.YesNo(false, "salada"), skipped = false)))
    }
}
