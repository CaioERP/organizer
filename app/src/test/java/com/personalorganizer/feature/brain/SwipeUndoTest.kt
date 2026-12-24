package com.personalorganizer.feature.brain

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.test.hasText
import com.personalorganizer.data.db.DebtEntity
import com.personalorganizer.data.db.ReminderEntity
import com.personalorganizer.data.repo.DebtSummary
import com.personalorganizer.data.repo.PersonDebts
import com.personalorganizer.data.repo.TaskItem
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.domain.reminders.Repeat
import com.personalorganizer.ui.common.PendingActionQueue
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.test.TestScope
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Deslizar uma linha a esconde na hora, mostra "Desfazer" e só grava depois do prazo. */
@RunWith(RobolectricTestRunner::class)
class SwipeUndoTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 22)
    private val queueScope = TestScope()
    private val queue = PendingActionQueue(queueScope, delayMs = 5_000)
    private val committed = mutableListOf<String>()

    private val hasCustomActions = SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)

    private fun task(id: Long, title: String) = TaskItem(
        id = id, title = title, note = null, important = false, completedDay = null, tags = emptyList(),
    )

    private fun reminder(id: Long, title: String) = ReminderEntity(
        id = id, title = title, note = null, repeat = Repeat.ONCE, anchorEpochDay = today.toEpochDay(),
        minuteOfDay = null, nextDueEpochDay = today.toEpochDay(), createdAt = 0L,
    )

    private fun debt(id: Long, cents: Long, desc: String) = DebtEntity(
        id = id, direction = DebtDirection.OWED_TO_ME, person = "Ana", personKey = "ana",
        amountCents = cents, description = desc, epochDay = 20_000L, paidEpochDay = null,
    )

    private fun setScreen(base: BrainUiState) {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                val hidden by queue.hidden.collectAsState()
                BrainContent(
                    state = base.copy(hiddenKeys = hidden),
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
                    swipe = SwipeActions(
                        completeTask = { id -> queue.submit(taskKey(id)) { committed += "complete $id" } },
                        deleteTask = { id -> queue.submit(taskKey(id)) { committed += "delete $id" } },
                        doneReminder = { id, _ -> queue.submit(reminderKey(id)) { committed += "done $id" } },
                        deleteReminder = { id -> queue.submit(reminderKey(id)) { committed += "deleteReminder $id" } },
                        payDebt = { id -> queue.submit(debtKey(id)) { committed += "pay $id" } },
                        deleteDebt = { id -> queue.submit(debtKey(id)) { committed += "deleteDebt $id" } },
                        undo = { queue.undo() },
                    ),
                )
            }
        }
    }

    private fun swipeRowRight(title: String) {
        composeRule.onAllNodes(hasCustomActions and hasAnyDescendantText(title))[0]
            .performTouchInput { swipeRight() }
        composeRule.waitForIdle()
    }

    private fun hasAnyDescendantText(text: String) =
        androidx.compose.ui.test.hasAnyDescendant(hasText(text))

    @Test
    fun swipeTaskRight_hidesRow_showsUndo_andUndoBringsItBack() {
        setScreen(
            BrainUiState(
                today = today,
                filter = BrainFilter.TASKS,
                pendingTasks = listOf(task(1, "Pagar aluguel"), task(2, "Ligar para o banco")),
            ),
        )
        composeRule.onNodeWithText("Pagar aluguel").assertIsDisplayed()

        swipeRowRight("Pagar aluguel")

        composeRule.onNodeWithText("Pagar aluguel").assertDoesNotExist()
        composeRule.onNodeWithText("Ligar para o banco").assertIsDisplayed()
        composeRule.onNodeWithText("Tarefa concluída").assertIsDisplayed()
        composeRule.onNodeWithText("Desfazer").assertIsDisplayed()
        assertTrue(committed.isEmpty(), "nada é gravado antes do prazo")

        composeRule.onNodeWithText("Desfazer").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Pagar aluguel").assertIsDisplayed()
        assertTrue(committed.isEmpty(), "o repositório não foi chamado")
    }

    @Test
    fun swipeTaskLeft_deletesWithUndo() {
        setScreen(
            BrainUiState(today = today, filter = BrainFilter.TASKS, pendingTasks = listOf(task(1, "Pagar aluguel"))),
        )

        composeRule.onAllNodes(hasCustomActions and hasAnyDescendantText("Pagar aluguel"))[0]
            .performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Pagar aluguel").assertDoesNotExist()
        composeRule.onNodeWithText("Tarefa apagada").assertIsDisplayed()
        assertTrue(committed.isEmpty())
    }

    @Test
    fun swipeReminderRight_marksDoneWithUndo() {
        setScreen(
            BrainUiState(
                today = today,
                filter = BrainFilter.REMINDERS,
                reminders = listOf(reminder(7, "Tomar remédio")),
            ),
        )

        swipeRowRight("Tomar remédio")

        composeRule.onNodeWithText("Tomar remédio").assertDoesNotExist()
        composeRule.onNodeWithText("Lembrete feito").assertIsDisplayed()
        composeRule.onNodeWithText("Desfazer").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Tomar remédio").assertIsDisplayed()
        assertTrue(committed.isEmpty())
    }

    @Test
    fun swipeDebtRight_updatesBalancesAndUndoRestores() {
        val items = listOf(debt(1, 3000L, "Almoço"), debt(2, 2000L, "Cinema"))
        setScreen(
            BrainUiState(
                today = today,
                filter = BrainFilter.DEBTS,
                debtSummary = DebtSummary(5000L, 0L, emptyList()),
                debtGroups = listOf(PersonDebts("ana", "Ana", 5000L, items)),
            ),
        )
        composeRule.onNodeWithText("Ana").performClick()
        composeRule.onNodeWithText("Almoço").assertIsDisplayed()

        swipeRowRight("Almoço")

        composeRule.onNodeWithText("Almoço").assertDoesNotExist()
        composeRule.onNodeWithText("Cinema").assertIsDisplayed()
        composeRule.onNodeWithText("Acerto pago").assertIsDisplayed()
        composeRule.onNodeWithText("1 item").assertIsDisplayed()

        composeRule.onNodeWithText("Desfazer").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Almoço").assertIsDisplayed()
        composeRule.onNodeWithText("2 itens").assertIsDisplayed()
        assertTrue(committed.isEmpty())
    }

    @Test
    fun accessibilityActions_doTheSameAsTheGestures() {
        setScreen(
            BrainUiState(today = today, filter = BrainFilter.TASKS, pendingTasks = listOf(task(1, "Pagar aluguel"))),
        )

        val node = composeRule.onAllNodes(hasCustomActions and hasAnyDescendantText("Pagar aluguel"))[0]
        val labels = node.fetchSemanticsNode().config[SemanticsActions.CustomActions].map(CustomAccessibilityAction::label)
        assertEquals(listOf("Concluir tarefa", "Apagar tarefa"), labels)

        val actions = node.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        composeRule.runOnUiThread { actions.first().action() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Pagar aluguel").assertDoesNotExist()
        composeRule.onNodeWithText("Tarefa concluída").assertIsDisplayed()
    }

    @Test
    fun withoutHiddenDebts_recomputesBalancesAndDropsEmptyPeople() {
        val ana = PersonDebts("ana", "Ana", 5000L, listOf(debt(1, 3000L, "Almoço"), debt(2, 2000L, "Cinema")))
        val bia = PersonDebts("bia", "Bia", -700L, listOf(debt(3, 700L, "Táxi").copy(direction = DebtDirection.I_OWE)))
        val summary = DebtSummary(5000L, 700L, emptyList())

        val (s, groups) = withoutHiddenDebts(summary, listOf(ana, bia), setOf(debtKey(1), debtKey(3)))

        assertEquals(2000L, s.toReceiveCents)
        assertEquals(0L, s.toPayCents)
        assertEquals(listOf("Ana"), groups.map { it.person })
        assertEquals(2000L, groups.single().netCents)
    }

    @Test
    fun twoSwipesInARow_snackbarIsAlwaysTheLastGestures() {
        setScreen(
            BrainUiState(
                today = today,
                filter = BrainFilter.TASKS,
                pendingTasks = listOf(task(1, "Pagar aluguel"), task(2, "Ligar para o banco")),
            ),
        )

        swipeRowRight("Pagar aluguel")
        composeRule.onNodeWithText("Tarefa concluída").assertIsDisplayed()

        composeRule.onAllNodes(hasCustomActions and hasAnyDescendantText("Ligar para o banco"))[0]
            .performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Tarefa apagada").assertIsDisplayed()
        composeRule.onNodeWithText("Tarefa concluída").assertDoesNotExist()
        // O Desfazer vale para o último gesto: a primeira já foi gravada e a segunda volta.
        composeRule.onNodeWithText("Desfazer").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ligar para o banco").assertIsDisplayed()
        assertEquals(listOf("complete 1"), committed)
    }

    @Test
    fun withoutHiddenDebts_totalsFollowNetBalancePerPerson() {
        // Ana te deve 100 e você deve 40 a ela: saldo líquido 60 a receber, nada a pagar.
        val owedToMe = debt(1, 10_000L, "Aluguel")
        val iOwe = debt(2, 4_000L, "Mercado").copy(direction = DebtDirection.I_OWE)
        val ana = PersonDebts("ana", "Ana", 6_000L, listOf(owedToMe, iOwe))
        val summary = DebtSummary(6_000L, 0L, emptyList())

        val (s, groups) = withoutHiddenDebts(summary, listOf(ana), setOf(debtKey(2)))

        assertEquals(10_000L, s.toReceiveCents)
        assertEquals(0L, s.toPayCents)
        assertEquals(10_000L, groups.single().netCents)

        // Esconder o de 100 inverte o saldo: sobra só o que você deve.
        val (s2, _) = withoutHiddenDebts(summary, listOf(ana), setOf(debtKey(1)))
        assertEquals(0L, s2.toReceiveCents)
        assertEquals(4_000L, s2.toPayCents)
    }
}
