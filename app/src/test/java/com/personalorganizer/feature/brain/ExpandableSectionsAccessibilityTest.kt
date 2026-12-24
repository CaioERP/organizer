package com.personalorganizer.feature.brain

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.db.DebtEntity
import com.personalorganizer.data.repo.DebtSummary
import com.personalorganizer.data.repo.PersonDebts
import com.personalorganizer.data.repo.TaskItem
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.feature.brain.debts.debtsItems
import com.personalorganizer.feature.brain.tasks.tasksItems
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** As seções que abrem e fecham dizem ao leitor de tela o que são e em que estado estão. */
@RunWith(RobolectricTestRunner::class)
class ExpandableSectionsAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val isHeading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private fun state(value: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, value)

    private fun assertExpandableHeader(text: String) {
        val header = composeRule.onNode(hasText(text) and hasClickAction())
        header.assert(isHeading).assert(isButton).assert(state("recolhido"))
        header.assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        header.performClick()
        header.assert(state("expandido"))
        header.performClick()
        header.assert(state("recolhido"))
    }

    @Test
    fun tasks_completedSectionAnnouncesItsStateAndPendingIsAHeading() {
        val task = TaskItem(1, "Comprar pão", null, false, null, emptyList())
        composeRule.setContent {
            var expanded by remember { mutableStateOf(false) }
            OrganizerTheme(ThemeMode.LIGHT) {
                LazyColumn {
                    tasksItems(
                        pending = listOf(task),
                        completed = listOf(task.copy(id = 2, title = "Lavar o carro", completedDay = LocalDate.of(2026, 12, 19))),
                        completedExpanded = expanded,
                        onToggleCompletedExpanded = { expanded = !expanded },
                        onToggleComplete = {},
                        onEdit = {},
                    )
                }
            }
        }

        composeRule.onNode(hasText("Pendentes")).assert(isHeading)
        assertExpandableHeader("Concluídas (1)")
    }

    @Test
    fun debts_personGroupAndPaidSectionAnnounceTheirState() {
        val debt = DebtEntity(
            id = 1,
            direction = DebtDirection.OWED_TO_ME,
            person = "Ana",
            personKey = "ana",
            amountCents = 3000L,
            description = "Almoço",
            epochDay = 20_000L,
            paidEpochDay = null,
        )
        composeRule.setContent {
            var paidExpanded by remember { mutableStateOf(false) }
            var expandedKey by remember { mutableStateOf<String?>(null) }
            OrganizerTheme(ThemeMode.LIGHT) {
                LazyColumn {
                    debtsItems(
                        summary = DebtSummary(3000L, 0L, emptyList()),
                        groups = listOf(PersonDebts("ana", "Ana", 3000L, listOf(debt))),
                        paidDebts = listOf(debt.copy(id = 2, paidEpochDay = 20_001L)),
                        paidExpanded = paidExpanded,
                        onTogglePaidExpanded = { paidExpanded = !paidExpanded },
                        expandedKey = expandedKey,
                        onToggleGroup = { key -> expandedKey = if (expandedKey == key) null else key },
                        onMarkPaid = {},
                        onReopen = {},
                        onEdit = {},
                        onSettleGroup = {},
                    )
                }
            }
        }

        assertExpandableHeader("Ana")
        assertExpandableHeader("Quitados (1)")
    }
}
