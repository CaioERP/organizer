package com.personalorganizer.feature.checkin

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.feature.checkin.questions.NumberQuestion
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * A emissão do banco chega depois de o usuário já ter editado o campo. Aqui o "banco" é um estado que o
 * teste muda à mão, depois das digitações, para reproduzir a emissão atrasada.
 */
@RunWith(RobolectricTestRunner::class)
class NumberQuestionLateEmissionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var current by mutableStateOf<AnswerValue.Number?>(null)
    private val answers = mutableListOf<Double>()
    private var cleared = 0

    private fun setContent(initial: AnswerValue.Number? = null) {
        current = initial
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                NumberQuestion(
                    categoryId = 1L,
                    question = "Quanta água?",
                    config = CategoryConfig.Number(unit = "ml", goal = null),
                    currentValue = current,
                    onAnswer = { answers += it.value },
                    onClear = { cleared++ },
                    recentValues = listOf(12.0),
                )
            }
        }
    }

    private fun fieldText(): String {
        val node = composeRule.onNode(hasSetTextAction()).fetchSemanticsNode()
        return node.config[SemanticsProperties.EditableText].text
    }

    private fun hasEditableText(text: String) =
        SemanticsMatcher("texto do campo = \"$text\"") {
            it.config.getOrNull(SemanticsProperties.EditableText)?.text == text
        }

    @Test
    fun databaseValueFillsTheFieldBeforeTheFirstEdit() {
        setContent(initial = null)
        current = AnswerValue.Number(5.0)
        composeRule.waitForIdle()
        assertEquals("5", fieldText())
    }

    @Test
    fun lateEmissionOfAnOlderValueDoesNotRewriteWhatWasTyped() {
        setContent()
        val field = composeRule.onNode(hasSetTextAction())
        field.performTextInput("7")
        field.performTextInput("5")
        composeRule.waitForIdle()
        assertEquals("75", fieldText())

        // Chega a emissão do "7", gravado antes do "75".
        current = AnswerValue.Number(7.0)
        composeRule.waitForIdle()

        assertEquals("75", fieldText())
    }

    @Test
    fun lateEmissionAfterErasingDoesNotBringTheOldValueBack() {
        setContent(initial = AnswerValue.Number(7.0))
        composeRule.onNode(hasSetTextAction()).performTextClearance()
        composeRule.waitForIdle()
        assertEquals("", fieldText())

        // O banco ainda emite o 7 antigo, e só depois a remoção.
        current = AnswerValue.Number(8.0)
        composeRule.waitForIdle()

        assertEquals("", fieldText())
        composeRule.onNode(hasEditableText("")).assertExists()
    }

    @Test
    fun lateEmissionAfterTypingAnotherNumberKeepsTheNewOne() {
        setContent(initial = AnswerValue.Number(7.0))
        val field = composeRule.onNode(hasSetTextAction())
        field.performTextClearance()
        field.performTextInput("9")
        composeRule.waitForIdle()
        assertEquals("9", fieldText())

        // Chegam as emissões antigas: a remoção e depois o 7.
        current = null
        composeRule.waitForIdle()
        current = AnswerValue.Number(7.0)
        composeRule.waitForIdle()

        assertEquals("9", fieldText())
    }

    @Test
    fun stepButtonsAndRecentValuesStillUpdateTheTextAfterEditing() {
        val step = numberStepFor(CategoryConfig.Number(unit = "ml", goal = null))
        setContent(initial = AnswerValue.Number(7.0))
        val field = composeRule.onNode(hasSetTextAction())
        field.performTextClearance()
        field.performTextInput("70")
        composeRule.waitForIdle()
        assertEquals("70", fieldText())

        composeRule.onNodeWithContentDescription("Aumentar").performClick()
        composeRule.waitForIdle()
        assertEquals(formatNumber(70.0 + step), fieldText())

        composeRule.onNodeWithContentDescription("Diminuir").performClick()
        composeRule.waitForIdle()
        assertEquals("70", fieldText())

        composeRule.onNodeWithText("12 ml").performClick()
        composeRule.waitForIdle()
        assertEquals("12", fieldText())
    }
}
