package com.personalorganizer.feature.brain

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import com.personalorganizer.data.db.ReminderEntity
import com.personalorganizer.data.repo.TaskItem
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.reminders.Repeat
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** As listas do Cérebro só compõem as linhas visíveis: 500 itens não podem virar 500 composições. */
@RunWith(RobolectricTestRunner::class)
class LazyBrainListsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 22)

    private fun task(id: Long) = TaskItem(
        id = id, title = "Tarefa número $id", note = null, important = false,
        completedDay = null, tags = emptyList(),
    )

    private fun reminder(id: Long) = ReminderEntity(
        id = id, title = "Lembrete número $id", note = null, repeat = Repeat.ONCE,
        anchorEpochDay = today.toEpochDay(), minuteOfDay = null,
        nextDueEpochDay = today.toEpochDay() + id, createdAt = 0L,
    )

    private fun setScreen(state: BrainUiState) {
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
    }

    @Test
    fun pendingTasks_onlyComposeWhatIsVisible() {
        setScreen(
            BrainUiState(
                today = today,
                filter = BrainFilter.TASKS,
                pendingTasks = (1L..500L).map { task(it) },
            ),
        )
        composeRule.onNodeWithText("Tarefa número 1").assertExists()
        composeRule.onNodeWithText("Tarefa número 500").assertDoesNotExist()

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Tarefa número 500"))
        composeRule.onNodeWithText("Tarefa número 500").assertExists()
        composeRule.onNodeWithText("Tarefa número 1").assertDoesNotExist()
    }

    @Test
    fun reminders_onlyComposeWhatIsVisible() {
        setScreen(
            BrainUiState(
                today = today,
                filter = BrainFilter.REMINDERS,
                reminders = (1L..500L).map { reminder(it) },
            ),
        )
        composeRule.onNodeWithText("Lembrete número 1").assertExists()
        composeRule.onNodeWithText("Lembrete número 500").assertDoesNotExist()

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Lembrete número 500"))
        composeRule.onNodeWithText("Lembrete número 500").assertExists()
    }

    @Test
    fun completedSectionStaysExpandedAcrossRotation() {
        val restorer = StateRestorationTester(composeRule)
        val state = BrainUiState(
            today = today,
            filter = BrainFilter.TASKS,
            pendingTasks = listOf(task(1)),
            completedTasks = listOf(task(2).copy(completedDay = today)),
        )
        restorer.setContent {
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
        composeRule.onNodeWithText("Tarefa número 2").assertDoesNotExist()
        composeRule.onNodeWithText("Concluídas (1)").performClick()
        composeRule.onNodeWithText("Tarefa número 2").assertExists()

        restorer.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("Tarefa número 2").assertExists()
    }

    @Test
    fun sameTaskInBothSections_hasDistinctKeysAndDoesNotCrash() {
        val shared = task(7)
        setScreen(
            BrainUiState(
                today = today,
                filter = BrainFilter.TASKS,
                pendingTasks = listOf(shared),
                completedTasks = listOf(shared.copy(completedDay = today)),
            ),
        )
        composeRule.onNodeWithText("Concluídas (1)").performClick()
        composeRule.onAllNodesWithText("Tarefa número 7").assertCountEquals(2)
    }
}
