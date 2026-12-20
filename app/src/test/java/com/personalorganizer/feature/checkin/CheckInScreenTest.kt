package com.personalorganizer.feature.checkin

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class CheckInScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleCategory(
        id: Long,
        name: String,
        prompt: String,
        config: CategoryConfig,
    ) = Category(
        id = id,
        catalogKey = null,
        name = name,
        emoji = "🙂",
        colorIndex = 0,
        prompt = prompt,
        config = config,
        frequency = Frequency.Daily,
        sortOrder = id.toInt(),
        createdDay = LocalDate.of(2026, 12, 19),
        archivedRanges = emptyList(),
    )

    @Test
    fun lastQuestion_showsConcluirODia() {
        val questions = listOf(
            sampleCategory(1, "Água", "Bebeu água?", CategoryConfig.YesNo),
            sampleCategory(2, "Exercício", "Fez exercício?", CategoryConfig.YesNo),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CheckInContent(
                    state = CheckInUiState(
                        day = LocalDate.of(2026, 12, 19),
                        questions = questions,
                        index = 1,
                    ),
                    onAnswer = {},
                    onSkip = {},
                    onNext = {},
                    onBack = {},
                    onClose = {},
                    onComplete = {},
                )
            }
        }
        composeRule.onNodeWithText("Concluir o dia").assertIsDisplayed()
    }

    @Test
    fun textQuestion_truncatesPastedTextAtLimit() {
        val textCat = sampleCategory(1, "Resumo", "Resuma o dia", CategoryConfig.Text(maxChars = 140))
        var captured: AnswerValue? = null
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CheckInContent(
                    state = CheckInUiState(
                        day = LocalDate.of(2026, 12, 19),
                        questions = listOf(textCat),
                        index = 0,
                    ),
                    onAnswer = { captured = it },
                    onSkip = {},
                    onNext = {},
                    onBack = {},
                    onClose = {},
                    onComplete = {},
                )
            }
        }
        val longText = "a".repeat(200)
        composeRule.onNodeWithText("Escreva aqui…").performTextInput(longText)
        composeRule.waitForIdle()
        assertEquals("a".repeat(140), (captured as? AnswerValue.Text)?.text)
        composeRule.onNodeWithText("140 / 140").assertIsDisplayed()
    }

    @Test
    fun progressShowsNdeM() {
        val questions = (1L..4L).map {
            sampleCategory(it, "Cat $it", "Pergunta $it", CategoryConfig.YesNo)
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CheckInContent(
                    state = CheckInUiState(
                        day = LocalDate.of(2026, 12, 19),
                        questions = questions,
                        index = 0,
                    ),
                    onAnswer = {},
                    onSkip = {},
                    onNext = {},
                    onBack = {},
                    onClose = {},
                    onComplete = {},
                )
            }
        }
        composeRule.onNodeWithText("1 de 4").assertIsDisplayed()
    }
}
