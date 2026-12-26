package com.personalorganizer.feature.days

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.personalorganizer.data.repo.CalendarDay
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class DaysScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun buildMonthDays(month: YearMonth, today: LocalDate): List<CalendarDay> =
        (1..month.lengthOfMonth()).map { d ->
            val date = month.atDay(d)
            CalendarDay(
                date = date,
                moodLevel = null,
                checkInDone = false,
                allHabitsDone = false,
                paused = false,
                hasMarkers = false,
                isFuture = date.isAfter(today),
            )
        }

    @Test
    fun screen_showsMonthTitle() {
        val month = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 19)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DaysContent(
                    state = DaysUiState(month = month, days = buildMonthDays(month, today), today = today),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onDayTap = {},
                    onOpenSelected = {},
                )
            }
        }
        composeRule.onNodeWithText("Dezembro 2026").assertIsDisplayed()
        composeRule.onNodeWithText("Péssimo").assertIsDisplayed()
        composeRule.onNodeWithText("Normal").assertIsDisplayed()
        composeRule.onNodeWithText("Ótimo").assertIsDisplayed()
        composeRule.onNodeWithText("Todos os hábitos").assertIsDisplayed()
        composeRule.onNodeWithText("Pausa").assertIsDisplayed()
        composeRule.onNodeWithText("Check-in sem humor").assertExists()
    }

    @Test
    fun legend_showsFiveMoodSteps() {
        val month = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 19)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DaysContent(
                    state = DaysUiState(month = month, days = buildMonthDays(month, today), today = today),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onDayTap = {},
                    onOpenSelected = {},
                )
            }
        }
        listOf("Péssimo", "Ruim", "Normal", "Bem", "Ótimo", "Sem registro", "Lembrete ou data").forEach {
            composeRule.onAllNodesWithText(it).assertCountEquals(1)
        }
        composeRule.onNodeWithText("Bom").assertDoesNotExist()
    }

    @Test
    fun selectedDay_showsSummaryCard_andOpenButtonOpensIt() {
        val month = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 19)
        val selected = LocalDate.of(2026, 12, 10)
        var opened = 0
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DaysContent(
                    state = DaysUiState(
                        month = month,
                        days = buildMonthDays(month, today),
                        today = today,
                        selected = selected,
                        summary = DaySummary(
                            selected,
                            moodLevel = 4,
                            answered = 3,
                            total = 5,
                            items = listOf(DaySummaryItem("Retro do projeto", OrganizerIcons.Note)),
                        ),
                    ),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onDayTap = {},
                    onOpenSelected = { opened++ },
                )
            }
        }
        composeRule.onNodeWithText("3 de 5 hábitos").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Retro do projeto").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Abrir o dia").performScrollTo().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun noSelection_hidesSummaryCard() {
        val month = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 19)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DaysContent(
                    state = DaysUiState(month = month, days = buildMonthDays(month, today), today = today),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onDayTap = {},
                    onOpenSelected = {},
                )
            }
        }
        composeRule.onNodeWithText("Abrir o dia").assertDoesNotExist()
    }

    @Test
    fun screen_tappingDayReportsTap() {
        val month = YearMonth.of(2026, 8)
        val today = LocalDate.of(2026, 8, 19)
        var tapped: LocalDate? = null
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DaysContent(
                    state = DaysUiState(month = month, days = buildMonthDays(month, today), today = today),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onDayTap = { tapped = it },
                    onOpenSelected = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("12 de agosto, sem registro")
            .assertIsDisplayed()
            .performClick()
        assertEquals(LocalDate.of(2026, 8, 12), tapped)
    }

    @Test
    fun monthTitleIsAHeading() {
        val month = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 19)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DaysContent(
                    state = DaysUiState(month = month, days = buildMonthDays(month, today), today = today),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onDayTap = {},
                    onOpenSelected = {},
                )
            }
        }
        composeRule.onNode(hasText("Dezembro 2026") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
    }

    @Test
    fun monthTitleIsAnnouncedWhenTheMonthChanges() {
        val month = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 19)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DaysContent(
                    state = DaysUiState(month = month, days = buildMonthDays(month, today), today = today),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onDayTap = {},
                    onOpenSelected = {},
                )
            }
        }
        composeRule.onNode(
            hasText("Dezembro 2026") and
                SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite),
        ).assertExists()
    }

    @Test
    fun legend_hasWorkoutInDaysOnly() {
        val month = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 19)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DaysContent(
                    state = DaysUiState(month = month, days = buildMonthDays(month, today), today = today),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onDayTap = {},
                    onOpenSelected = {},
                )
            }
        }
        composeRule.onNodeWithText("Treino feito").assertIsDisplayed()
    }
}
