package com.personalorganizer.feature.brain.capture

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.feature.today.TodayScreen
import com.personalorganizer.testing.TestContainerRule
import com.personalorganizer.testing.waitForText
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextReplacement
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.testing.waitUntilIdle
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp")
class CaptureSheetsTest {
    @get:Rule(order = 0) val app = TestContainerRule()

    @get:Rule(order = 1) val composeRule = createComposeRule()

    @Test
    fun debtFromToday_suggestsPeopleFromPaidDebts() {
        runBlocking {
            val debts = app.container.debts
            val day = LocalDate.of(2026, 12, 1)
            debts.markPaid(debts.save(null, DebtDirection.OWED_TO_ME, "Bia", 2_000, null, day))
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayScreen(container = app.container, onOpenCheckIn = {}, onOpenCategories = {})
            }
        }
        composeRule.onNodeWithText("Bia").assertDoesNotExist()

        composeRule.onNodeWithContentDescription("Adicionar").performClick()
        composeRule.onNodeWithText("Acerto").performClick()
        composeRule.waitForText("Novo acerto")

        composeRule.waitForText("Bia")
    }

    @Test
    fun editedItemSurvivesRecreation() {
        val id = runBlocking { app.container.tasks.save(null, "Comprar pão", null, false, emptyList()) }
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Sheets() }
        composeRule.runOnUiThread { state.editTask(id) }
        composeRule.waitForText("Editar tarefa")

        restoration.emulateSavedInstanceStateRestore()

        composeRule.waitForText("Editar tarefa")
        composeRule.onNodeWithText("Comprar pão").assertExists()
    }

    @Test
    fun editedItemDeleted_closesTheSheet() {
        val id = runBlocking { app.container.tasks.save(null, "Comprar pão", null, false, emptyList()) }
        composeRule.setContent { Sheets() }
        composeRule.runOnUiThread { state.editTask(id) }
        composeRule.waitForText("Editar tarefa")

        runBlocking { app.container.tasks.delete(id) }

        composeRule.waitUntilIdle {
            composeRule.onAllNodesWithText("Editar tarefa").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText("Nova tarefa").assertDoesNotExist()
    }

    @Test
    fun editingTwoWatchItemsQuickly_opensTheLast() {
        val watch = app.container.watchItems
        val (first, second) = runBlocking {
            watch.save(null, "Duna", WatchKind.MOVIE, null, listOf("ficção")) to
                watch.save(null, "Ruptura", WatchKind.SERIES, null, listOf("suspense"))
        }
        composeRule.setContent { Sheets() }

        composeRule.runOnUiThread {
            state.editWatch(first)
            state.editWatch(second)
        }

        composeRule.waitForText("Ruptura")
        composeRule.onNodeWithText("Duna").assertDoesNotExist()
        // Saving writes the tags the sheet opened with: they must be the second item's.
        composeRule.onNode(hasSetTextAction() and hasText("Ruptura")).performTextReplacement("Ruptura 2")
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitUntilIdle { runBlocking { watch.get(second)?.title } == "Ruptura 2" }
        assertEquals(listOf("suspense"), runBlocking { watch.tagsFor(second) })
    }

    private lateinit var state: CaptureState

    @Composable
    private fun Sheets() {
        OrganizerTheme(ThemeMode.LIGHT) {
            state = rememberCaptureState()
            CaptureSheets(
                state = state,
                container = app.container,
                onNewNote = {},
                onNewLink = {},
                onNewReminder = {},
                onNewDate = {},
                onOpenList = {},
            )
        }
    }
}
