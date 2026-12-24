package com.personalorganizer.feature.checkin

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import kotlin.test.assertNull

/**
 * O campo de número precisa dizer a pergunta, o valor e a unidade, e anunciar o que muda pelos botões.
 * Na digitação o leitor de tela já ecoa cada tecla: uma região viva ali repetiria o número.
 */
@RunWith(RobolectricTestRunner::class)
class NumberQuestionAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var current by mutableStateOf<AnswerValue.Number?>(null)

    private fun setContent(initial: AnswerValue.Number? = null, unit: String = "copos") {
        current = initial
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                NumberQuestion(
                    categoryId = 1L,
                    question = "Quanta água você bebeu?",
                    config = CategoryConfig.Number(unit = unit, goal = null, quickSteps = listOf(2.0)),
                    currentValue = current,
                    onAnswer = { current = it },
                    onClear = { current = null },
                )
            }
        }
    }

    private fun field(): SemanticsNode = composeRule.onNode(hasSetTextAction()).fetchSemanticsNode()

    private fun description() = field().config.getOrNull(SemanticsProperties.ContentDescription)?.single()

    private fun liveRegion() = field().config.getOrNull(SemanticsProperties.LiveRegion)

    @Test
    fun emptyField_saysTheQuestionAndTheUnit() {
        setContent()

        assertEquals("Quanta água você bebeu? Sem valor, em copos", description())
        assertNull(liveRegion())
    }

    @Test
    fun fieldWithoutUnit_saysOnlyTheQuestionAndTheValue() {
        setContent(initial = AnswerValue.Number(3.0), unit = "")

        assertEquals("Quanta água você bebeu? 3", description())
    }

    @Test
    fun changesFromTheButtonsAreAnnounced() {
        setContent(initial = AnswerValue.Number(3.0))
        assertNull(liveRegion(), "o valor que já estava salvo não é anunciado sozinho")

        composeRule.onNodeWithContentDescription("Aumentar").performClick()
        composeRule.waitForIdle()

        assertEquals("Quanta água você bebeu? 5 copos", description())
        assertEquals(LiveRegionMode.Polite, liveRegion())

        composeRule.onNodeWithText("+2 copos").performClick()
        composeRule.waitForIdle()

        assertEquals("Quanta água você bebeu? 7 copos", description())
        assertEquals(LiveRegionMode.Polite, liveRegion())
    }

    @Test
    fun typingIsNotAnnouncedTwice() {
        setContent()
        composeRule.onNodeWithContentDescription("Diminuir").performClick()

        composeRule.onNode(hasSetTextAction()).performTextClearance()
        composeRule.onNode(hasSetTextAction()).performTextInput("8")
        composeRule.waitForIdle()

        assertNull(liveRegion())
        assertEquals("Quanta água você bebeu? 8 copos", description())
    }
}
