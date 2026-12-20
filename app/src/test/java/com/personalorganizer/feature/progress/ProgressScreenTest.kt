package com.personalorganizer.feature.progress

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.streak.DayMark
import com.personalorganizer.domain.streak.Streak
import com.personalorganizer.domain.streak.StreakUnit
import com.personalorganizer.ui.theme.OrganizerTheme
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

    @Test
    fun showsCheckInAndBest() {
        val state = ProgressUiState(
            checkIn = Streak(current = 12, best = 31, unit = StreakUnit.DAYS),
            moodStrip = List(30) { 4 },
            habits = emptyList(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ProgressContent(state = state)
            }
        }
        composeRule.onNodeWithText("Progresso").assertIsDisplayed()
        composeRule.onNodeWithText("🔥 12").assertIsDisplayed()
        composeRule.onNodeWithText("dias seguidos de check-in").assertIsDisplayed()
        composeRule.onNodeWithText("31").assertIsDisplayed()
        composeRule.onNodeWithText("sua maior sequência").assertIsDisplayed()
        composeRule.onNodeWithText("Humor nos últimos 30 dias").assertIsDisplayed()
    }

    @Test
    fun weeklyRow_showsNdeMNaSemana() {
        val state = ProgressUiState(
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
}
