package com.personalorganizer.feature.days

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.GoalDirection
import androidx.compose.ui.test.performClick
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class DayPageScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun futureDay_hidesCheckInAndPause() {
        val future = LocalDate.of(2026, 12, 25)
        val state = DayPageUiState(
            day = future,
            rows = emptyList(),
            completed = false,
            paused = false,
            canEdit = false,
            canPause = false,
            isFuture = true,
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DayPageContent(
                    state = state,
                    onEditCheckIn = {},
                    onNavigateDay = {},
                    onSetPaused = {},
                    extraSections = { Text("Lembretes futuros") },
                )
            }
        }
        composeRule.onNodeWithText("Check-in").assertDoesNotExist()
        composeRule.onNodeWithText("Pausar este dia").assertDoesNotExist()
        composeRule.onNodeWithText("Desfazer pausa").assertDoesNotExist()
        composeRule.onNodeWithText("Lembretes futuros").assertIsDisplayed()
    }

    @Test
    fun arrowsNavigateDays() {
        val day = LocalDate.of(2026, 12, 17)
        val navigated = mutableListOf<LocalDate>()
        val state = DayPageUiState(
            day = day,
            rows = emptyList(),
            completed = true,
            paused = false,
            canEdit = true,
            canPause = true,
            isFuture = false,
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DayPageContent(
                    state = state,
                    onEditCheckIn = {},
                    onNavigateDay = { navigated.add(it) },
                    onSetPaused = {},
                )
            }
        }
        composeRule.onNodeWithText("Quinta, 17 de dezembro").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Dia anterior").performClick()
        composeRule.onNodeWithContentDescription("Próximo dia").performClick()
        assertEquals(listOf(LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 18)), navigated)
    }

    @Test
    fun differentYear_headerShowsYear() {
        val state = DayPageUiState(
            day = LocalDate.of(2025, 12, 19),
            rows = emptyList(),
            completed = false,
            paused = false,
            canEdit = false,
            canPause = false,
            isFuture = false,
            today = LocalDate.of(2026, 12, 19),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DayPageContent(
                    state = state,
                    onEditCheckIn = {},
                    onNavigateDay = {},
                    onSetPaused = {},
                )
            }
        }
        composeRule.onNodeWithText("Sexta, 19 de dezembro de 2025").assertIsDisplayed()
    }

    @Test
    fun dayPage_topBarHasBackPreviousNext() {
        var back = 0
        val navigated = mutableListOf<LocalDate>()
        val day = LocalDate.of(2026, 12, 17)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DayPageContent(
                    state = DayPageUiState(day, emptyList(), true, false, true, true, false),
                    onEditCheckIn = {},
                    onNavigateDay = { navigated.add(it) },
                    onSetPaused = {},
                    onBack = { back++ },
                )
            }
        }
        composeRule.onNodeWithContentDescription("Voltar").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Dia anterior").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Próximo dia").assertIsDisplayed().performClick()
        assertEquals(1, back)
        assertEquals(listOf(day.minusDays(1), day.plusDays(1)), navigated)
    }

    @Test
    fun dayPage_unansweredHabit_showsSemResposta() {
        val day = LocalDate.of(2026, 12, 17)
        val cat = Category(
            id = 1L,
            catalogKey = null,
            name = "Sono",
            emoji = "😴",
            colorIndex = 0,
            prompt = "?",
            config = CategoryConfig.Number("h", 7.0, GoalDirection.AT_LEAST),
            frequency = Frequency.Daily,
            sortOrder = 0,
            createdDay = day,
            archivedRanges = emptyList(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DayPageContent(
                    state = DayPageUiState(day, listOf(cat to null), false, false, true, true, false),
                    onEditCheckIn = {},
                    onNavigateDay = {},
                    onSetPaused = {},
                )
            }
        }
        composeRule.onNodeWithText("sem resposta").assertIsDisplayed()
        composeRule.onNodeWithText("Responder").assertIsDisplayed()
    }

    @Test
    fun dayPage_pauseIsInOverflowMenu() {
        var paused: Boolean? = null
        val day = LocalDate.of(2026, 12, 17)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DayPageContent(
                    state = DayPageUiState(day, emptyList(), true, false, true, true, false),
                    onEditCheckIn = {},
                    onNavigateDay = {},
                    onSetPaused = { paused = it },
                )
            }
        }
        composeRule.onNodeWithText("Pausar este dia").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Mais opções").performClick()
        composeRule.onNodeWithText("Pausar este dia").assertIsDisplayed().performClick()
        assertEquals(true, paused)
    }

    private fun yesNoCategory(id: Long) = Category(
        id = id,
        catalogKey = null,
        name = "Água $id",
        emoji = "",
        colorIndex = 1,
        prompt = "Bebeu água?",
        config = CategoryConfig.YesNo,
        frequency = Frequency.Daily,
        sortOrder = id.toInt(),
        createdDay = LocalDate.of(2026, 12, 1),
        archivedRanges = emptyList(),
    )

    private fun showCheckInButton(rows: List<Pair<Category, Answer?>>, completed: Boolean) {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DayPageContent(
                    state = DayPageUiState(
                        day = LocalDate.of(2026, 12, 17),
                        rows = rows,
                        completed = completed,
                        paused = false,
                        canEdit = true,
                        canPause = true,
                        isFuture = false,
                    ),
                    onEditCheckIn = {},
                    onNavigateDay = {},
                    onSetPaused = {},
                )
            }
        }
    }

    @Test
    fun checkInWithSomeAnswers_offersContinueInsteadOfAnswer() {
        showCheckInButton(
            rows = listOf(
                yesNoCategory(1) to Answer(AnswerValue.YesNo(true), skipped = false),
                yesNoCategory(2) to null,
            ),
            completed = false,
        )
        composeRule.onNodeWithText("Continuar").assertIsDisplayed()
        composeRule.onNodeWithText("Responder").assertDoesNotExist()
    }

    @Test
    fun checkInWithoutAnswers_offersAnswer() {
        showCheckInButton(
            rows = listOf(yesNoCategory(1) to null, yesNoCategory(2) to null),
            completed = false,
        )
        composeRule.onNodeWithText("Responder").assertIsDisplayed()
        composeRule.onNodeWithText("Continuar").assertDoesNotExist()
    }

    @Test
    fun completedCheckIn_offersEdit() {
        showCheckInButton(
            rows = listOf(yesNoCategory(1) to Answer(AnswerValue.YesNo(true), skipped = false)),
            completed = true,
        )
        composeRule.onNodeWithText("Editar").assertIsDisplayed()
    }
}
