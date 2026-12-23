package com.personalorganizer.feature.brain

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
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
    fun chipsShowFourFixedFiltersAndMore() {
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
        composeRule.onNodeWithText("Lembretes").assertIsDisplayed()
        composeRule.onNodeWithText("Tarefas").assertIsDisplayed()
        composeRule.onNodeWithText("Notas").assertIsDisplayed()
        composeRule.onNodeWithText("Mais").assertIsDisplayed()
        composeRule.onNodeWithText("Links").assertDoesNotExist()

        composeRule.onNodeWithText("Mais").performClick()
        composeRule.onNodeWithText("Links").assertIsDisplayed()
        composeRule.onNodeWithText("Listas").assertIsDisplayed()
        composeRule.onNodeWithText("Ver e ler").assertIsDisplayed()
        composeRule.onNodeWithText("Acertos").assertIsDisplayed()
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
        composeRule.onNodeWithText("Mais").performClick()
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

    @Test
    fun secondLevelUsesSegmentedControl() {
        val state = BrainUiState(today = today, filter = BrainFilter.REMINDERS)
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
        val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        composeRule.onAllNodes(isTab).assertCountEquals(2)
        composeRule.onAllNodes(isTab and isSelected()).assertCountEquals(1)
        composeRule.onNode(isTab and isSelected() and hasText("Lembretes")).assertIsDisplayed()
        composeRule.onNode(isTab and hasText("Datas")).assertIsDisplayed()
    }

    @Test
    fun searchHasIconAnd48dp() {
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
        composeRule.onNodeWithTag("brain_search_icon").assertIsDisplayed()
        val field = composeRule.onNode(hasSetTextAction())
        field.assertIsDisplayed()
        field.assertHeightIsAtLeast(48.dp)
        val height = field.getUnclippedBoundsInRoot().height
        kotlin.test.assertTrue(height <= 56.dp, "campo de busca com ${height}")
    }
}
