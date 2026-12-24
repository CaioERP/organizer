package com.personalorganizer.ui.lock

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.feature.brain.debts.DebtEditorSheet
import com.personalorganizer.feature.checkin.questions.NumberQuestion
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.test.assertEquals

/** Com o app coberto, nada dele pode existir: folhas e diálogos abrem janelas próprias, acima da tela de bloqueio. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp")
class LockGateTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** Abre uma folha como o Cérebro faz: um sinal salvo decide se ela está na composição. */
    @Composable
    private fun HostWithSheet() {
        var showSheet by rememberSaveable { mutableStateOf(false) }
        Button(onClick = { showSheet = true }) { Text("Abrir dívida") }
        if (showSheet) {
            DebtEditorSheet(
                editingDebt = null,
                knownPeople = emptyList(),
                today = LocalDate.of(2026, 12, 19),
                onDismiss = { showSheet = false },
                onSave = { _, _, _, _, _, _ -> },
            )
        }
    }

    private fun openSheetAndType() {
        composeRule.onNodeWithText("Abrir dívida").performClick()
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Ana")
        composeRule.waitForIdle()
    }

    @Test
    fun coveringRemovesTheSheetAndUncoveringBringsItBack() {
        var covered by mutableStateOf(false)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                LockGate(covered = covered) { HostWithSheet() }
            }
        }
        openSheetAndType()

        covered = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ana").assertDoesNotExist()
        composeRule.onNodeWithText("Salvar").assertDoesNotExist()

        covered = false
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ana").assertExists()
    }

    @Test
    fun restoredWhileCoveredTheSheetOnlyReturnsAfterUncovering() {
        val restoration = StateRestorationTester(composeRule)
        var startCovered = false
        lateinit var covered: MutableState<Boolean>
        restoration.setContent {
            covered = remember { mutableStateOf(startCovered) }
            OrganizerTheme(ThemeMode.LIGHT) {
                LockGate(covered = covered.value) { HostWithSheet() }
            }
        }
        openSheetAndType()

        // O processo volta já bloqueado.
        startCovered = true
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("Ana").assertDoesNotExist()
        composeRule.onNodeWithText("Salvar").assertDoesNotExist()

        // Outra gravação de estado ainda coberto não pode perder o que estava guardado.
        restoration.emulateSavedInstanceStateRestore()

        covered.value = false
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ana").assertExists()
    }

    @Test
    fun contentIsNotComposedWhileItStartsCovered() {
        var compositions = 0
        composeRule.setContent {
            LockGate(covered = true) { compositions++ }
        }
        composeRule.waitForIdle()

        assertEquals(0, compositions)
    }

    @Test
    fun partiallyTypedCheckInNumberSurvivesCovering() {
        var covered by mutableStateOf(false)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                LockGate(covered = covered) {
                    // Só existe no campo: texto que ainda não é número não vai para o banco.
                    NumberQuestion(
                        categoryId = 1L,
                        question = "Quantos km?",
                        config = CategoryConfig.Number(unit = "km", goal = null),
                        currentValue = null,
                        onAnswer = {},
                        onClear = {},
                    )
                }
            }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("7,")

        covered = true
        composeRule.waitForIdle()
        covered = false
        composeRule.waitForIdle()

        composeRule.onNodeWithText("7,").assertExists()
    }
}
