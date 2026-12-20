package com.personalorganizer.feature.categories

import com.personalorganizer.data.repo.CategoryDraft
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DraftValidationTest {
    private fun validDraft(
        name: String = "Meditar",
        config: CategoryConfig = CategoryConfig.YesNo,
        frequency: Frequency = Frequency.Daily,
    ) = CategoryDraft(
        name = name,
        emoji = "🧘",
        colorIndex = 5,
        prompt = "Meditou hoje?",
        config = config,
        frequency = frequency,
    )

    @Test
    fun validDraft_hasNoErrors() {
        assertTrue(validate(validDraft()).isEmpty())
    }

    @Test
    fun blankName_returnsNameRequired() {
        val errors = validate(validDraft(name = "   "))
        assertEquals(listOf(DraftError.NameRequired), errors)
    }

    @Test
    fun scaleWithoutFiveNonEmptyLabels_returnsScaleNeedsFiveLabels() {
        val shortScale = validate(validDraft(config = CategoryConfig.Scale(listOf("1", "2", "3"))))
        assertEquals(listOf(DraftError.ScaleNeedsFiveLabels), shortScale)

        val blankLabel = validate(validDraft(config = CategoryConfig.Scale(listOf("1", "2", " ", "4", "5"))))
        assertEquals(listOf(DraftError.ScaleNeedsFiveLabels), blankLabel)
    }

    @Test
    fun choiceWithFewerThanTwoOptions_returnsChoiceNeedsTwoOptions() {
        val errors = validate(validDraft(config = CategoryConfig.Choice(listOf("Só uma"))))
        assertEquals(listOf(DraftError.ChoiceNeedsTwoOptions), errors)
    }

    @Test
    fun timesPerWeekOutOfRange_returnsTimesPerWeekOutOfRange() {
        assertEquals(
            listOf(DraftError.TimesPerWeekOutOfRange),
            validate(validDraft(frequency = Frequency.TimesPerWeek(0))),
        )
        assertEquals(
            listOf(DraftError.TimesPerWeekOutOfRange),
            validate(validDraft(frequency = Frequency.TimesPerWeek(8))),
        )
    }

    @Test
    fun specificDaysEmpty_returnsNoDaysSelected() {
        val errors = validate(validDraft(frequency = Frequency.SpecificDays(emptySet())))
        assertEquals(listOf(DraftError.NoDaysSelected), errors)
    }

    @Test
    fun textLimitOutOfRange_returnsTextLimitOutOfRange() {
        assertEquals(
            listOf(DraftError.TextLimitOutOfRange),
            validate(validDraft(config = CategoryConfig.Text(10))),
        )
        assertEquals(
            listOf(DraftError.TextLimitOutOfRange),
            validate(validDraft(config = CategoryConfig.Text(600))),
        )
    }
}
