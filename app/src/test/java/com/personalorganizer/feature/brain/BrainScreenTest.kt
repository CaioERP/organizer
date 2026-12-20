package com.personalorganizer.feature.brain

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class BrainScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 19)

    @Test
    fun chipsShowFourFilters() {
        val state = BrainUiState(today = today)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BrainContent(
                    state = state,
                    onSelectFilter = {},
                    onSelectLinkFilter = {},
                    onQueryChange = {},
                    onOpenNote = {},
                    onOpenLink = {},
                    onEditLink = {},
                    onToggleLinkStatus = {},
                    onToggleTaskComplete = {},
                    onEditTask = {},
                    onQuickAdd = {},
                )
            }
        }
        composeRule.onNodeWithText("Tudo").assertIsDisplayed()
        composeRule.onNodeWithText("Tarefas").assertIsDisplayed()
        composeRule.onNodeWithText("Notas").assertIsDisplayed()
        composeRule.onNodeWithText("Links").assertIsDisplayed()
    }

    @Test
    fun linkSubfilterVisibleOnlyOnLinks() {
        var currentFilter = BrainFilter.ALL
        val state = androidx.compose.runtime.mutableStateOf(
            BrainUiState(today = today, filter = currentFilter),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BrainContent(
                    state = state.value,
                    onSelectFilter = { f ->
                        currentFilter = f
                        state.value = state.value.copy(filter = f)
                    },
                    onSelectLinkFilter = {},
                    onQueryChange = {},
                    onOpenNote = {},
                    onOpenLink = {},
                    onEditLink = {},
                    onToggleLinkStatus = {},
                    onToggleTaskComplete = {},
                    onEditTask = {},
                    onQuickAdd = {},
                )
            }
        }

        composeRule.onNodeWithText("Para ler").assertDoesNotExist()
        composeRule.onNodeWithText("Links").performClick()
        composeRule.onNodeWithText("Para ler").assertIsDisplayed()
        composeRule.onNodeWithText("Lidos").assertIsDisplayed()
        composeRule.onNodeWithText("Todos").assertIsDisplayed()

        composeRule.onNodeWithText("Notas").performClick()
        composeRule.onNodeWithText("Para ler").assertDoesNotExist()
    }

    @Test
    fun chipsInSpecOrder() {
        kotlin.test.assertEquals(
            listOf("Tudo", "Lembretes", "Tarefas", "Notas", "Links", "Listas", "Ver e ler", "Acertos"),
            BrainFilter.entries.map { it.label },
        )
    }
}
