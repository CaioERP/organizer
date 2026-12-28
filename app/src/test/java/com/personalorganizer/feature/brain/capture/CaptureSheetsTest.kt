package com.personalorganizer.feature.brain.capture

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.feature.today.TodayScreen
import com.personalorganizer.testing.TestContainerRule
import com.personalorganizer.testing.waitForText
import com.personalorganizer.testing.waitUntilIdle
import com.personalorganizer.ui.theme.OrganizerTheme
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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

        composeRule.runOnUiThread { state.editWatch(first) }
        composeRule.waitForText("Duna")
        composeRule.runOnUiThread { state.editWatch(second) }

        composeRule.waitForText("Ruptura")
        composeRule.onNodeWithText("Duna").assertDoesNotExist()
        // Saving writes the tags the sheet opened with: they must be the second item's.
        composeRule.onNode(hasSetTextAction() and hasText("Ruptura")).performTextReplacement("Ruptura 2")
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitUntilIdle { runBlocking { watch.get(second)?.title } == "Ruptura 2" }
        assertEquals(listOf("suspense"), runBlocking { watch.tagsFor(second) })
    }

    @Test
    fun watchDraftSurvivesRecreation() {
        val watch = app.container.watchItems
        val id = runBlocking { watch.save(null, "Duna", WatchKind.MOVIE, null, listOf("ficção")) }
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Sheets() }
        composeRule.runOnUiThread { state.editWatch(id) }
        composeRule.waitForText("Duna")
        composeRule.onNode(hasSetTextAction() and hasText("Duna")).performTextReplacement("Duna 2")

        restoration.emulateSavedInstanceStateRestore()

        composeRule.waitForText("Duna 2")
        // Saving writes what the restored sheet holds, tags included.
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitUntilIdle { runBlocking { watch.get(id)?.title } == "Duna 2" }
        assertEquals(listOf("ficção"), runBlocking { watch.tagsFor(id) })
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
