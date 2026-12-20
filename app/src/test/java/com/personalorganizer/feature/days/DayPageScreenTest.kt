package com.personalorganizer.feature.days

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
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
        composeRule.onNodeWithText("Marcar como pausa").assertDoesNotExist()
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
        composeRule.onNodeWithText("Quinta").assertIsDisplayed()
        composeRule.onNodeWithText("17 de dezembro").assertIsDisplayed()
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
        composeRule.onNodeWithText("Sexta").assertIsDisplayed()
        composeRule.onNodeWithText("19 de dezembro de 2025").assertIsDisplayed()
    }
}
