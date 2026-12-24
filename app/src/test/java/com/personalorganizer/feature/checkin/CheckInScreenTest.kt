package com.personalorganizer.feature.checkin

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.model.Answer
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class CheckInScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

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
                    onAnswer = { _, _ -> },
                    onClearAnswer = {},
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
                    onAnswer = { _, value -> captured = value },
                    onClearAnswer = {},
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

    private fun setState(
        state: CheckInUiState,
        onAnswer: (AnswerValue) -> Unit = {},
        onClearAnswer: () -> Unit = {},
    ) {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CheckInContent(
                    state = state,
                    onAnswer = { _, value -> onAnswer(value) },
                    onClearAnswer = { onClearAnswer() },
                    onSkip = {},
                    onNext = {},
                    onBack = {},
                    onClose = {},
                    onComplete = {},
                )
            }
        }
    }

    @Test
    fun progressText_isOnlyInSemantics() {
        val questions = (1L..3L).map {
            sampleCategory(it, "Cat $it", "Pergunta $it", CategoryConfig.YesNo)
        }
        setState(CheckInUiState(day = LocalDate.of(2026, 12, 19), questions = questions, index = 0))
        composeRule.onNodeWithText("1 de 3").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Pergunta 1 de 3").assertExists()
    }

    @Test
    fun outgoingQuestionDuringTheTransition_emitsItsOwnCategoryId() {
        val questions = listOf(
            sampleCategory(1, "Água", "Quantos copos?", CategoryConfig.Number("copos", 8.0)),
            sampleCategory(2, "Sono", "Quanto você dormiu?", CategoryConfig.Number("h", 7.0)),
        )
        var uiState by mutableStateOf(
            CheckInUiState(
                day = LocalDate.of(2026, 12, 19),
                questions = questions,
                answers = mapOf(
                    1L to Answer(AnswerValue.Number(3.0), skipped = false),
                    2L to Answer(AnswerValue.Number(8.0), skipped = false),
                ),
            ),
        )
        val cleared = mutableListOf<Long>()
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CheckInContent(
                    state = uiState,
                    onAnswer = { _, _ -> },
                    onClearAnswer = { cleared += it },
                    onSkip = {},
                    onNext = {},
                    onBack = {},
                    onClose = {},
                    onComplete = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread {
            uiState = uiState.copy(index = 1)
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeBy(48)
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)

        composeRule.onNode(hasSetTextAction() and hasText("3")).performTextClearance()
        composeRule.mainClock.advanceTimeByFrame()

        assertEquals(listOf(1L), cleared)
    }

    private fun sleepCategory() = sampleCategory(
        1, "Sono", "Quanto você dormiu?", CategoryConfig.Number("h", 7.0),
    )

    @Test
    fun numberQuestion_plusAndMinus_changeValueByStep() {
        val captured = mutableListOf<AnswerValue>()
        setState(
            CheckInUiState(day = LocalDate.of(2026, 12, 19), questions = listOf(sleepCategory())),
            onAnswer = { captured += it },
        )
        composeRule.onNodeWithContentDescription("Aumentar").performClick()
        composeRule.onNodeWithContentDescription("Aumentar").performClick()
        composeRule.onNodeWithText("1").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Diminuir").performClick()
        composeRule.onNodeWithText("0,5").assertIsDisplayed()
        assertEquals(AnswerValue.Number(0.5), captured.last())
    }

    @Test
    fun numberQuestion_recentChips_answerOnTap() {
        var captured: AnswerValue? = null
        setState(
            CheckInUiState(
                day = LocalDate.of(2026, 12, 19),
                questions = listOf(sleepCategory()),
                recentNumbers = mapOf(1L to listOf(8.0, 7.0)),
            ),
            onAnswer = { captured = it },
        )
        composeRule.onNodeWithText("8 h").assertIsDisplayed()
        composeRule.onNodeWithText("7 h").performClick()
        assertEquals(AnswerValue.Number(7.0), captured)
    }

    @Test
    fun numberQuestion_withoutHistory_showsNoRecentChips() {
        setState(CheckInUiState(day = LocalDate.of(2026, 12, 19), questions = listOf(sleepCategory())))
        composeRule.onNodeWithText("8 h").assertDoesNotExist()
    }

    @Test
    fun yesNo_hasNoEmojiOnButtons() {
        setState(
            CheckInUiState(
                day = LocalDate.of(2026, 12, 19),
                questions = listOf(sampleCategory(1, "Água", "Bebeu água?", CategoryConfig.YesNo)),
            ),
        )
        composeRule.onAllNodesWithText("🙂").assertCountEquals(1)
        composeRule.onNodeWithText("Sim").assertIsDisplayed()
    }

    @Test
    fun doneContent_showsSummaryAndStreak() {
        var noted = false
        var closed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CheckInDoneContent(
                    summary = CheckInDoneSummary(answered = 4, total = 5, streakDays = 16),
                    onAddNote = { noted = true },
                    onClose = { closed = true },
                )
            }
        }
        composeRule.onNodeWithText("Check-in feito").assertIsDisplayed()
        composeRule.onNodeWithText("4 de 5 respondidas").assertIsDisplayed()
        composeRule.onNodeWithText("16 dias seguidos").assertIsDisplayed()
        composeRule.onNodeWithText("Adicionar uma nota ao dia").performClick()
        composeRule.onNodeWithText("Concluir").performClick()
        assertTrue(noted)
        assertTrue(closed)
    }

    private fun setYesNo(
        catalogKey: String,
        answer: AnswerValue.YesNo?,
        onAnswer: (AnswerValue) -> Unit = {},
    ) {
        val category = sampleCategory(1, "Cat", "Pergunta?", CategoryConfig.YesNo).copy(catalogKey = catalogKey)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CheckInContent(
                    state = CheckInUiState(
                        day = LocalDate.of(2026, 12, 19),
                        questions = listOf(category),
                        index = 0,
                        answers = if (answer == null) emptyMap() else mapOf(1L to Answer(answer, skipped = false)),
                    ),
                    onAnswer = { _, value -> onAnswer(value) },
                    onClearAnswer = {},
                    onSkip = {},
                    onNext = {},
                    onBack = {},
                    onClose = {},
                    onComplete = {},
                )
            }
        }
    }

    @Test
    fun yesNoNote_shownAfterAnswer_forFoodCategory() {
        setYesNo("alimentacao", AnswerValue.YesNo(true, "salada"))
        composeRule.onNodeWithText("Cardápio do dia").assertIsDisplayed()
        composeRule.onNodeWithText("salada").assertIsDisplayed()
    }

    @Test
    fun yesNoNote_hiddenWithoutAnswer() {
        setYesNo("alimentacao", null)
        composeRule.onNodeWithText("Cardápio do dia").assertDoesNotExist()
    }

    @Test
    fun yesNoNote_hiddenForOtherCategories() {
        setYesNo("sem_alcool", AnswerValue.YesNo(true))
        composeRule.onNodeWithText("Cardápio do dia").assertDoesNotExist()
    }

    @Test
    fun yesNoNote_keptWhenSwitchingToNo() {
        var captured: AnswerValue? = null
        setYesNo("alimentacao", AnswerValue.YesNo(true, "salada")) { captured = it }
        composeRule.onNodeWithText("Não").performClick()
        composeRule.waitForIdle()
        assertEquals(AnswerValue.YesNo(false, "salada"), captured)
    }

    @Test
    fun emptyNumberShowsDashInsteadOfZero() {
        setState(
            CheckInUiState(
                day = LocalDate.of(2026, 12, 19),
                questions = listOf(sleepCategory()),
            ),
        )
        composeRule.onNodeWithText("–").assertIsDisplayed()
        composeRule.onNodeWithText("0").assertDoesNotExist()
    }

    @Test
    fun numberQuestion_erasingTheText_asksToClearTheAnswer() {
        var clears = 0
        val answers = mutableListOf<AnswerValue>()
        setState(
            CheckInUiState(day = LocalDate.of(2026, 12, 19), questions = listOf(sleepCategory())),
            onAnswer = { answers += it },
            onClearAnswer = { clears++ },
        )
        val field = composeRule.onNode(hasSetTextAction())
        field.performTextInput("7")
        composeRule.waitForIdle()
        assertEquals(listOf<AnswerValue>(AnswerValue.Number(7.0)), answers)
        assertEquals(0, clears)

        field.performTextClearance()
        composeRule.waitForIdle()
        assertEquals(1, clears)
        // Apagar não grava nada novo e não devolve texto ao campo.
        assertEquals(1, answers.size)
        composeRule.onNodeWithText("–").assertIsDisplayed()
    }

    @Test
    fun numberQuestion_invalidPartialText_alsoClearsTheAnswer() {
        var clears = 0
        setState(
            CheckInUiState(day = LocalDate.of(2026, 12, 19), questions = listOf(sleepCategory())),
            onClearAnswer = { clears++ },
        )
        composeRule.onNode(hasSetTextAction()).performTextInput(",")
        composeRule.waitForIdle()
        assertEquals(1, clears)
    }

    private fun assertNextStartsDisabled(config: CategoryConfig) {
        val questions = listOf(
            sampleCategory(1, "Cat", "Pergunta?", config),
            sampleCategory(2, "Água", "Bebeu água?", CategoryConfig.YesNo),
        )
        setState(CheckInUiState(day = LocalDate.of(2026, 12, 19), questions = questions))
        composeRule.onNodeWithText("Próximo").assertIsNotEnabled()
        composeRule.onNodeWithText("Pular").assertIsEnabled()
    }

    @Test
    fun nextStartsDisabled_forYesNo() = assertNextStartsDisabled(CategoryConfig.YesNo)

    @Test
    fun nextStartsDisabled_forText() = assertNextStartsDisabled(CategoryConfig.Text(maxChars = 140))

    @Test
    fun nextStartsDisabled_forChoice() = assertNextStartsDisabled(CategoryConfig.Choice(listOf("A", "B")))

    @Test
    fun nextStartsDisabled_forYesDetail() = assertNextStartsDisabled(
        CategoryConfig.YesDetail(
            optionsLabel = "O quê?",
            options = listOf("Caminhada", "Corrida"),
            numberLabel = "Quanto tempo?",
            numberUnit = "min",
            numberChoices = listOf(15, 30),
        ),
    )

    @Test
    fun nextStaysDisabled_forAnAnswerWithoutValueOrSkip() {
        val questions = listOf(
            sleepCategory(),
            sampleCategory(2, "Água", "Bebeu água?", CategoryConfig.YesNo),
        )
        setState(
            CheckInUiState(
                day = LocalDate.of(2026, 12, 19),
                questions = questions,
                answers = mapOf(1L to Answer(value = null, skipped = false)),
            ),
        )
        composeRule.onNodeWithText("Próximo").assertIsNotEnabled()
    }

    @Test
    fun nextIsDisabledUntilAnswered() {
        val questions = listOf(
            sleepCategory(),
            sampleCategory(2, "Água", "Bebeu água?", CategoryConfig.YesNo),
        )
        var uiState by mutableStateOf(
            CheckInUiState(
                day = LocalDate.of(2026, 12, 19),
                questions = questions,
                index = 0,
            ),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CheckInContent(
                    state = uiState,
                    onAnswer = { _, _ -> },
                    onClearAnswer = {},
                    onSkip = {},
                    onNext = {},
                    onBack = {},
                    onClose = {},
                    onComplete = {},
                )
            }
        }

        composeRule.onNodeWithText("Próximo").assertIsNotEnabled()
        composeRule.onNodeWithText("Pular").assertIsEnabled()

        uiState = uiState.copy(
            answers = mapOf(1L to Answer(AnswerValue.Number(7.0), skipped = false)),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Próximo").assertIsEnabled()
        composeRule.onNodeWithText("Pular").assertIsEnabled()

        uiState = uiState.copy(
            answers = mapOf(1L to Answer(value = null, skipped = true)),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Próximo").assertIsEnabled()
        composeRule.onNodeWithText("Pular").assertIsEnabled()
    }

    @Test
    fun systemBackGoesToPreviousQuestion() {
        val questions = listOf(
            sampleCategory(1, "Água", "Bebeu água?", CategoryConfig.YesNo),
            sampleCategory(2, "Exercício", "Fez exercício?", CategoryConfig.YesNo),
        )
        var index by mutableStateOf(1)
        var backs = 0
        var closes = 0
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CheckInContent(
                    state = CheckInUiState(
                        day = LocalDate.of(2026, 12, 19),
                        questions = questions,
                        index = index,
                    ),
                    onAnswer = { _, _ -> },
                    onClearAnswer = {},
                    onSkip = {},
                    onNext = {},
                    onBack = { backs++ },
                    onClose = { closes++ },
                    onComplete = {},
                )
            }
        }

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, backs)
        assertEquals(0, closes)

        index = 0
        composeRule.waitForIdle()
        assertFalse(composeRule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, backs)
        assertEquals(0, closes)
    }

    private val isRadio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
    private val hasGroup = SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)

    private fun assertRadios(count: Int, selectedText: String?) {
        composeRule.onAllNodes(isRadio).assertCountEquals(count)
        composeRule.onAllNodes(isRadio and isSelected()).assertCountEquals(if (selectedText == null) 0 else 1)
        if (selectedText != null) {
            composeRule.onNode(isRadio and isSelected() and hasText(selectedText)).assertExists()
        }
        composeRule.onAllNodes(hasGroup).assertCountEquals(1)
    }

    @Test
    fun questionPromptIsAHeadingAndAPoliteLiveRegion() {
        val q = sampleCategory(1, "Água", "Bebeu água?", CategoryConfig.YesNo)
        setState(CheckInUiState(day = LocalDate.of(2026, 12, 19), questions = listOf(q)))
        composeRule.onNode(
            hasText("Bebeu água?") and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading) and
                SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite),
        ).assertExists()
    }

    @Test
    fun scaleOptionsAreRadioButtonsWithSelection() {
        val q = sampleCategory(1, "Humor", "Como foi?", CategoryConfig.Scale(listOf("Péssimo", "Ruim", "Normal", "Bem", "Ótimo")))
        setState(
            CheckInUiState(
                day = LocalDate.of(2026, 12, 19),
                questions = listOf(q),
                answers = mapOf(1L to Answer(AnswerValue.Scale(4), skipped = false)),
            ),
        )
        assertRadios(count = 5, selectedText = "Bem")
    }

    @Test
    fun choiceOptionsAreRadioButtonsWithSelection() {
        val q = sampleCategory(1, "Clima", "Como está?", CategoryConfig.Choice(listOf("Sol", "Chuva", "Nublado")))
        setState(
            CheckInUiState(
                day = LocalDate.of(2026, 12, 19),
                questions = listOf(q),
                answers = mapOf(1L to Answer(AnswerValue.Choice("Chuva"), skipped = false)),
            ),
        )
        assertRadios(count = 3, selectedText = "Chuva")
    }

    @Test
    fun yesNoOptionsAreRadioButtonsWithSelection() {
        val q = sampleCategory(1, "Água", "Bebeu água?", CategoryConfig.YesNo)
        setState(
            CheckInUiState(
                day = LocalDate.of(2026, 12, 19),
                questions = listOf(q),
                answers = mapOf(1L to Answer(AnswerValue.YesNo(false, null), skipped = false)),
            ),
        )
        assertRadios(count = 2, selectedText = "Não")
    }

    @Test
    fun yesDetailOptionsAreRadioButtonsWithSelection() {
        val q = sampleCategory(
            1, "Treino", "Treinou?",
            CategoryConfig.YesDetail(
                optionsLabel = "Qual",
                options = listOf("Corrida", "Peso"),
                numberLabel = null,
                numberUnit = null,
                numberChoices = emptyList(),
            ),
        )
        setState(
            CheckInUiState(
                day = LocalDate.of(2026, 12, 19),
                questions = listOf(q),
                answers = mapOf(1L to Answer(AnswerValue.YesDetail(true, "Peso", null), skipped = false)),
            ),
        )
        composeRule.onAllNodes(isRadio).assertCountEquals(4)
        composeRule.onAllNodes(isRadio and isSelected()).assertCountEquals(2)
        composeRule.onNode(isRadio and isSelected() and hasText("Peso")).assertExists()
        composeRule.onNode(isRadio and isSelected() and hasText("Sim")).assertExists()
        composeRule.onAllNodes(hasGroup).assertCountEquals(2)
    }
}
