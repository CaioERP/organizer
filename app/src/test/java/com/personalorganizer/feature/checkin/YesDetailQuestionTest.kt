package com.personalorganizer.feature.checkin

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.feature.checkin.questions.YesDetailQuestion
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class YesDetailQuestionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val config = CategoryConfig.YesDetail(
        optionsLabel = "O quê?",
        options = listOf("Academia"),
        numberLabel = "Quanto tempo?",
        numberUnit = "min",
        numberChoices = listOf(15, 30, 45, 60),
    )

    private val answers = mutableListOf<AnswerValue.YesDetail>()

    private fun show(number: Int?) {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                YesDetailQuestion(
                    config = config,
                    accentColor = androidx.compose.ui.graphics.Color(0xFF336699),
                    currentValue = AnswerValue.YesDetail(yes = true, option = null, number = number),
                    onAnswer = { answers += it },
                )
            }
        }
    }

    private fun position(label: String) =
        composeRule.onNodeWithText(label).fetchSemanticsNode().positionInRoot

    /** Ordem de leitura: de cima para baixo, depois da esquerda para a direita. */
    private fun before(first: String, second: String): Boolean {
        val a = position(first)
        val b = position(second)
        return a.y < b.y || (a.y == b.y && a.x < b.x)
    }

    @Test
    fun value52_showsSelectedChipBetween45And60() {
        show(52)

        composeRule.onNodeWithText("52 min").assertIsSelected()
        assertTrue(before("45 min", "52 min"))
        assertTrue(before("52 min", "60 min"))
    }

    @Test
    fun value52_tapClears() {
        show(52)

        composeRule.onNodeWithText("52 min").performClick()

        assertEquals(AnswerValue.YesDetail(yes = true, option = null, number = null), answers.single())
    }

    @Test
    fun listedValue_doesNotDuplicate() {
        show(45)

        composeRule.onAllNodesWithText("45 min").assertCountEquals(1)
        composeRule.onNodeWithText("45 min").assertIsSelected()
    }

    @Test
    fun noValue_showsOnlyConfig() {
        show(null)

        listOf("15 min", "30 min", "45 min", "60 min").forEach {
            composeRule.onAllNodesWithText(it).assertCountEquals(1)
        }
        composeRule.onAllNodesWithText("52 min").assertCountEquals(0)
    }
}
