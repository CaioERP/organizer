package com.personalorganizer.feature.brain

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.personalorganizer.data.db.ListEntity
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.feature.brain.debts.DebtEditorSheet
import com.personalorganizer.feature.brain.lists.ListEditorDialog
import com.personalorganizer.feature.brain.watch.WatchEditorSheet
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.test.assertEquals

/** Folhas e diálogos de edição precisam manter o que foi digitado quando a tela gira. */
@RunWith(RobolectricTestRunner::class)
class EditorsRotationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun listDialogKeepsTypedName() {
        val restoration = StateRestorationTester(composeRule)
        var saved: Triple<String, String?, Boolean>? = null
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ListEditorDialog(
                    initial = null,
                    onDismiss = {},
                    onSave = { name, emoji, pinned -> saved = Triple(name, emoji, pinned) },
                )
            }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Mercado")
        composeRule.onNodeWithText("Fixar no topo").performClick()

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Mercado").assertExists()
        composeRule.onNodeWithText("Salvar").performClick()
        assertEquals(Triple("Mercado", null, true), saved)
    }

    @Test
    fun editingAListKeepsEditedName() {
        val restoration = StateRestorationTester(composeRule)
        var saved: Triple<String, String?, Boolean>? = null
        val list = ListEntity(
            id = 3L,
            name = "Casa",
            emoji = null,
            colorIndex = null,
            pinned = false,
            sortOrder = 0,
            createdAt = 0L,
        )
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ListEditorDialog(
                    initial = list,
                    onDismiss = {},
                    onSave = { name, emoji, pinned -> saved = Triple(name, emoji, pinned) },
                )
            }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextReplacement("Casa nova")

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Casa nova").assertExists()
        composeRule.onNodeWithText("Salvar").performClick()
        assertEquals(Triple("Casa nova", null, false), saved)
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun watchSheetKeepsTypedTitleAndTags() {
        val restoration = StateRestorationTester(composeRule)
        var saved: List<Any?>? = null
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WatchEditorSheet(
                    editingItem = null,
                    initialTags = emptyList(),
                    availableTags = listOf("ficção"),
                    onDismiss = {},
                    onSave = { id, title, kind, note, tags -> saved = listOf(id, title, kind, note, tags) },
                )
            }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Duna")
        composeRule.onNodeWithText("ficção").performClick()

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Duna").assertExists()
        composeRule.onNodeWithText("Salvar").performClick()
        assertEquals(listOf(null, "Duna", WatchKind.MOVIE, null, listOf("ficção")), saved)
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun debtSheetKeepsTypedPersonAndAmount() {
        val restoration = StateRestorationTester(composeRule)
        var saved: List<Any?>? = null
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                DebtEditorSheet(
                    editingDebt = null,
                    knownPeople = emptyList(),
                    today = LocalDate.of(2026, 12, 19),
                    onDismiss = {},
                    onSave = { id, direction, person, cents, desc, day ->
                        saved = listOf(id, direction, person, cents, desc, day)
                    },
                )
            }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Ana")
        composeRule.onAllNodes(hasSetTextAction())[1].performTextInput("50,00")

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Ana").assertExists()
        composeRule.onNodeWithText("Salvar").performClick()
        assertEquals(
            listOf(null, DebtDirection.OWED_TO_ME, "Ana", 5000L, null, LocalDate.of(2026, 12, 19)),
            saved,
        )
    }
}
