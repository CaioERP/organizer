package com.personalorganizer.feature.brain.tasks

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.personalorganizer.data.repo.TaskItem
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/** Saved task: the same arguments `onSave` receives. */
private data class SavedTask(
    val id: Long?,
    val title: String,
    val note: String?,
    val important: Boolean,
    val tags: List<String>,
)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp")
class TaskEditorSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val task = TaskItem(
        id = 7L,
        title = "Comprar pão",
        note = null,
        important = false,
        completedDay = null,
        tags = emptyList(),
    )

    @Test
    fun typedTextAndTagsSurviveRotation() {
        val restoration = StateRestorationTester(composeRule)
        var saved: SavedTask? = null
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TaskEditorSheet(
                    editingTask = null,
                    availableTags = listOf("casa", "trabalho"),
                    onDismiss = {},
                    onSave = { id, title, note, important, tags ->
                        saved = SavedTask(id, title, note, important, tags)
                    },
                )
            }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Pagar a conta")
        composeRule.onNodeWithText("casa").performClick()

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Pagar a conta").assertExists()
        composeRule.onNodeWithText("Salvar").performClick()
        assertEquals(SavedTask(null, "Pagar a conta", null, false, listOf("casa")), saved)
    }

    @Test
    fun editingATaskKeepsItsIdAfterRotation() {
        val restoration = StateRestorationTester(composeRule)
        var saved: SavedTask? = null
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TaskEditorSheet(
                    editingTask = task,
                    availableTags = emptyList(),
                    onDismiss = {},
                    onSave = { id, title, note, important, tags ->
                        saved = SavedTask(id, title, note, important, tags)
                    },
                )
            }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextReplacement("Comprar pão integral")

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Comprar pão integral").assertExists()
        composeRule.onNodeWithText("Salvar").performClick()
        assertEquals(SavedTask(7L, "Comprar pão integral", null, false, emptyList()), saved)
    }

    @Test
    fun deleteConfirmationSurvivesRotation() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TaskEditorSheet(
                    editingTask = task,
                    availableTags = emptyList(),
                    onDismiss = {},
                    onSave = { _, _, _, _, _ -> },
                    onDelete = {},
                )
            }
        }
        composeRule.onNodeWithText("Apagar").performClick()
        composeRule.onNodeWithText("Apagar tarefa?").assertExists()

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Apagar tarefa?").assertExists()
    }
}
