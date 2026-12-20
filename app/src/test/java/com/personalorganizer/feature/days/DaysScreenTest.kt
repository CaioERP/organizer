package com.personalorganizer.feature.days

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.personalorganizer.data.repo.CalendarDay
import com.personalorganizer.data.settings.ThemeMode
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
                    onOpenDay = {},
                )
            }
        }
        composeRule.onNodeWithText("Dezembro 2026").assertIsDisplayed()
        composeRule.onNodeWithText("Péssimo").assertIsDisplayed()
        composeRule.onNodeWithText("Normal").assertIsDisplayed()
        composeRule.onNodeWithText("Ótimo").assertIsDisplayed()
        composeRule.onNodeWithText("Todos os hábitos").assertIsDisplayed()
        composeRule.onNodeWithText("Pausa").assertIsDisplayed()
    }

    @Test
    fun screen_tapDayOpensDayRoute() {
        val month = YearMonth.of(2026, 8)
        val today = LocalDate.of(2026, 8, 19)
        var opened: LocalDate? = null
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DaysContent(
                    state = DaysUiState(month = month, days = buildMonthDays(month, today), today = today),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onOpenDay = { opened = it },
                )
            }
        }
        // August 2026 has 6 weeks; ensure day 31 is displayed and clickable
        composeRule.onNodeWithText("31").assertIsDisplayed().performClick()
        assertEquals(LocalDate.of(2026, 8, 31), opened)
    }
}
