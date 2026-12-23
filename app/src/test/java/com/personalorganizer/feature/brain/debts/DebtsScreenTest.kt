package com.personalorganizer.feature.brain.debts

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.personalorganizer.core.text.formatMoney
import com.personalorganizer.data.db.DebtEntity
import com.personalorganizer.data.repo.DebtSummary
import com.personalorganizer.data.repo.PersonDebts
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class DebtsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun debt(id: Long, cents: Long, desc: String) = DebtEntity(
        id = id,
        direction = DebtDirection.OWED_TO_ME,
        person = "Ana",
        personKey = "ana",
        amountCents = cents,
        description = desc,
        epochDay = 20_000L,
        paidEpochDay = null,
    )

    @Test
    fun groupedByPerson_expandsAndSettlesAll() {
        val items = listOf(debt(1, 3000L, "Almoço"), debt(2, 2000L, "Cinema"))
        val group = PersonDebts("ana", "Ana", 5000L, items)
        val settled = mutableListOf<String>()
        val reopened = mutableListOf<List<Long>>()
        val hostState = SnackbarHostState()

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                Box {
                    DebtsScreen(
                        summary = DebtSummary(5000L, 0L, emptyList()),
                        groups = listOf(group),
                        paidDebts = emptyList(),
                        onMarkPaid = {},
                        onReopen = {},
                        onEdit = {},
                        onSettleAll = { key ->
                            settled += key
                            listOf(1L, 2L)
                        },
                        onReopenAll = { reopened += it },
                        snackbarHostState = hostState,
                    )
                    SnackbarHost(hostState, modifier = Modifier.align(Alignment.BottomCenter))
                }
            }
        }

        composeRule.onNodeWithText("Ana").assertIsDisplayed()
        composeRule.onNodeWithText("te deve ${formatMoney(5000L)}").assertIsDisplayed()
        composeRule.onNodeWithText("2 itens").assertIsDisplayed()
        composeRule.onNodeWithText("Almoço").assertDoesNotExist()

        composeRule.onNodeWithText("Ana").performClick()
        composeRule.onNodeWithText("Almoço").assertIsDisplayed()
        composeRule.onNodeWithText("Cinema").assertIsDisplayed()
        assertEquals(2, composeRule.onAllNodesWithContentDescription("Marcar como pago").fetchSemanticsNodes().size)

        composeRule.onNodeWithText("Quitar tudo de Ana").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("ana"), settled)
        composeRule.onNodeWithText("Desfazer").assertIsDisplayed()

        composeRule.onNodeWithText("Desfazer").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(listOf(1L, 2L)), reopened)
    }

    @Test
    fun zeroBalancePerson_isStillListedWithItems() {
        val items = listOf(debt(1, 5000L, "A"), debt(2, 5000L, "B").copy(direction = DebtDirection.I_OWE))
        val group = PersonDebts("ana", "Ana", 0L, items)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DebtsScreen(
                    summary = DebtSummary(0L, 0L, emptyList()),
                    groups = listOf(group),
                    paidDebts = emptyList(),
                    onMarkPaid = {},
                    onReopen = {},
                    onEdit = {},
                    onSettleAll = { emptyList() },
                    onReopenAll = {},
                    snackbarHostState = remember { SnackbarHostState() },
                )
            }
        }
        composeRule.onNodeWithText("Ana").assertIsDisplayed()
        composeRule.onNodeWithText("saldo zerado").assertIsDisplayed()
        composeRule.onNodeWithText("2 itens").assertIsDisplayed()
    }
}
