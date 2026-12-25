package com.personalorganizer.feature.progress

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.streak.DayMark
import com.personalorganizer.domain.streak.Streak
import com.personalorganizer.domain.streak.StreakUnit
import com.personalorganizer.ui.theme.OrganizerTheme
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class ProgressScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleCategory(
        name: String = "Exercício",
        emoji: String = "🏃",
        frequency: Frequency = Frequency.TimesPerWeek(3),
    ) = Category(
        id = 1L,
        catalogKey = null,
        name = name,
        emoji = emoji,
        colorIndex = 2,
        prompt = "?",
        config = CategoryConfig.YesNo,
        frequency = frequency,
        sortOrder = 0,
        createdDay = LocalDate.of(2026, 12, 1),
        archivedRanges = emptyList(),
    )

    private val today = LocalDate.of(2026, 12, 22)

    @Test
    fun streakBlock_single() {
        val state = ProgressUiState(
            today = today,
            checkIn = Streak(current = 16, best = 16, unit = StreakUnit.DAYS),
            moodStrip = emptyList(),
            habits = emptyList(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ProgressContent(state = state)
            }
        }
        composeRule.onNodeWithText("16 dias seguidos").assertIsDisplayed()
        composeRule.onNodeWithText("Recorde: 16 dias").assertIsDisplayed()
        // Um bloco só: nada dos dois cartões antigos.
        composeRule.onAllNodesWithText("sua maior sequência").assertCountEquals(0)
        composeRule.onAllNodesWithText("dias seguidos de check-in").assertCountEquals(0)
    }

    @Test
    fun moodCalendar_hasMonthLabels() {
        val state = ProgressUiState(
            today = today,
            checkIn = Streak(current = 1, best = 1, unit = StreakUnit.DAYS),
            moodStrip = List(35) { 4 },
            habits = emptyList(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ProgressContent(state = state)
            }
        }
        composeRule.onNodeWithText("Humor nas últimas 5 semanas").assertIsDisplayed()
        composeRule.onNodeWithText("nov").assertIsDisplayed()
        composeRule.onNodeWithText("dez").assertIsDisplayed()
        composeRule.onAllNodesWithTag("mood_cell").assertCountEquals(35)
    }

    @Test
    fun moodCalendar_futureDayCellHasNoSemantics_butTodayDoes() {
        val state = ProgressUiState(
            today = today,
            checkIn = Streak(current = 1, best = 1, unit = StreakUnit.DAYS),
            moodStrip = List(35) { 4 },
            habits = emptyList(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ProgressContent(state = state)
            }
        }
        fun describedAs(prefix: String) = SemanticsMatcher("descrição começa com \"$prefix\"") { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)
                ?.any { it.startsWith(prefix) } == true
        }
        // 22/12/2026 é terça (hoje); a grade termina no sábado seguinte, então 26/12 é futuro e mudo.
        composeRule.onAllNodes(describedAs("26 de dezembro")).assertCountEquals(0)
        composeRule.onAllNodes(describedAs("22 de dezembro")).assertCountEquals(1)
        // O espaço e a tag continuam: o layout da grade não muda.
        composeRule.onAllNodesWithTag("mood_cell").assertCountEquals(35)
    }

    @Test
    fun habitRow_usesCategoryDotOnly() {
        val state = ProgressUiState(
            today = today,
            checkIn = Streak(current = 0, best = 0, unit = StreakUnit.DAYS),
            moodStrip = emptyList(),
            habits = listOf(
                HabitRow(
                    category = sampleCategory(),
                    last14 = List(14) { if (it % 2 == 0) DayMark.DONE else DayMark.MISSED },
                    streak = Streak(current = 1, best = 2, unit = StreakUnit.DAYS),
                ),
            ),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ProgressContent(state = state)
            }
        }
        composeRule.onNodeWithTag("habit_dot_1").assertWidthIsEqualTo(8.dp).assertHeightIsEqualTo(8.dp)
        // As células feitas usam a cor de ação, nunca a da categoria.
        composeRule.onAllNodesWithTag("habit_cell_done").assertCountEquals(7)
        composeRule.onAllNodesWithTag("habit_cell_missed").assertCountEquals(7)
    }

    @Test
    fun showsCheckInAndBest() {
        val state = ProgressUiState(
            today = today,
            checkIn = Streak(current = 12, best = 31, unit = StreakUnit.DAYS),
            moodStrip = List(35) { 4 },
            habits = emptyList(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ProgressContent(state = state)
            }
        }
        composeRule.onNodeWithText("Progresso").assertIsDisplayed()
        composeRule.onNodeWithText("12 dias seguidos").assertIsDisplayed()
        composeRule.onNodeWithText("Recorde: 31 dias").assertIsDisplayed()
        composeRule.onNodeWithText("Humor nas últimas 5 semanas").assertIsDisplayed()
    }

    @Test
    fun weeklyRow_showsNdeMNaSemana() {
        val state = ProgressUiState(
            today = today,
            checkIn = Streak(current = 0, best = 0, unit = StreakUnit.DAYS),
            moodStrip = emptyList(),
            habits = listOf(
                HabitRow(
                    category = sampleCategory(),
                    last14 = List(14) { DayMark.SKIP },
                    streak = Streak(current = 1, best = 2, unit = StreakUnit.WEEKS, weekDone = 2, weekTarget = 3),
                ),
            ),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ProgressContent(state = state)
            }
        }
        composeRule.onNodeWithText("🏃 Exercício").assertIsDisplayed()
        composeRule.onNodeWithText("2 de 3 na semana").assertIsDisplayed()
    }

    @Test
    fun moodCalendar_showsWeekdaysLegendAndDayDescription() {
        val state = ProgressUiState(
            today = today,
            checkIn = Streak(current = 1, best = 1, unit = StreakUnit.DAYS),
            moodStrip = List(35) { 4 },
            habits = emptyList(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ProgressContent(state = state)
            }
        }
        listOf("domingo", "segunda", "terça", "quarta", "quinta", "sexta", "sábado").forEach { name ->
            composeRule.onNodeWithContentDescription(name).assertExists()
        }
        listOf("Péssimo", "Ruim", "Normal", "Bem", "Ótimo", "Sem registro").forEach { label ->
            composeRule.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        }
        composeRule.onNodeWithContentDescription("20 de dezembro, humor Bem").assertExists()
    }

    @Test
    fun screenTitleIsAHeading() {
        val state = ProgressUiState(
            today = today,
            checkIn = Streak(current = 1, best = 1, unit = StreakUnit.DAYS),
            moodStrip = emptyList(),
            habits = emptyList(),
        )
        composeRule.setContent { OrganizerTheme(ThemeMode.LIGHT) { ProgressContent(state = state) } }
        composeRule.onNode(hasText("Progresso") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
    }

    @Test
    fun legendAndDescription_doNotIncludeWorkout() {
        val state = ProgressUiState(
            today = today,
            checkIn = Streak(current = 1, best = 1, unit = StreakUnit.DAYS),
            moodStrip = List(35) { 4 },
            habits = emptyList(),
        )
        composeRule.setContent { OrganizerTheme(ThemeMode.LIGHT) { ProgressContent(state = state) } }
        composeRule.onNodeWithText("Treino feito").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("20 de dezembro, humor Bem, treino feito").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("20 de dezembro, humor Bem").assertExists()
    }
}
