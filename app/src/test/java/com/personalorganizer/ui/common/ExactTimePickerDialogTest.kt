package com.personalorganizer.ui.common

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class ExactTimePickerDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun hourField() = composeRule.onNode(hasText("Hora") and hasSetTextAction() and hasAnyAncestor(isDialog()))
    private fun minuteField() = composeRule.onNode(hasText("Minuto") and hasSetTextAction() and hasAnyAncestor(isDialog()))

    private fun setFields(hour: String, minute: String) {
        hourField().performTextReplacement(hour)
        minuteField().performTextReplacement(minute)
    }

    @Test
    fun initialValuesHaveTwoDigits_andTouchTargetsMeet48dp() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExactTimePickerDialog(
                    title = "Horário",
                    initial = LocalTime.of(9, 5),
                    onDismiss = {},
                    onConfirm = {},
                )
            }
        }

        hourField().assertTextContains("09").assertHeightIsAtLeast(48.dp)
        minuteField().assertTextContains("05").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Cancelar").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Salvar").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun confirmsAnyExactMinute_andSingleDigitWorks() {
        var confirmed: LocalTime? = null
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExactTimePickerDialog(
                    title = "Horário",
                    initial = LocalTime.of(9, 0),
                    onDismiss = {},
                    onConfirm = { confirmed = it },
                )
            }
        }

        setFields("9", "5")
        composeRule.onNodeWithText("Salvar").assertIsEnabled().performClick()
        assertEquals(LocalTime.of(9, 5), confirmed)

        confirmed = null
        setFields("14", "37")
        composeRule.onNodeWithText("Salvar").assertIsEnabled().performClick()
        assertEquals(LocalTime.of(14, 37), confirmed)
    }

    @Test
    fun confirmsMidnightAndEndOfDay() {
        var confirmed: LocalTime? = null
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExactTimePickerDialog(
                    title = "Horário",
                    initial = LocalTime.of(12, 30),
                    onDismiss = {},
                    onConfirm = { confirmed = it },
                )
            }
        }

        setFields("00", "00")
        composeRule.onNodeWithText("Salvar").assertIsEnabled().performClick()
        assertEquals(LocalTime.of(0, 0), confirmed)

        confirmed = null
        setFields("23", "59")
        composeRule.onNodeWithText("Salvar").assertIsEnabled().performClick()
        assertEquals(LocalTime.of(23, 59), confirmed)
    }

    @Test
    fun emptyFieldsDisableSaveWithoutError_andOutOfRangeShowsRangeError() {
        var confirmed: LocalTime? = null
        var dismissed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExactTimePickerDialog(
                    title = "Horário",
                    initial = LocalTime.of(9, 15),
                    onDismiss = { dismissed = true },
                    onConfirm = { confirmed = it },
                )
            }
        }

        // Hora vazia: sem erro de faixa, mas Salvar fica desativado e não grava 00:15.
        setFields("", "15")
        composeRule.onNodeWithText("De 0 a 23").assertDoesNotExist()
        composeRule.onNodeWithText("Salvar").assertIsNotEnabled().performClick()
        assertNull(confirmed)

        // Minuto vazio: sem erro de faixa, mas Salvar fica desativado e não grava 14:00.
        setFields("14", "")
        composeRule.onNodeWithText("De 0 a 59").assertDoesNotExist()
        composeRule.onNodeWithText("Salvar").assertIsNotEnabled().performClick()
        assertNull(confirmed)

        // Hora fora da faixa ("25"): marca erro "De 0 a 23" e bloqueia Salvar.
        setFields("25", "15")
        composeRule.onNodeWithText("De 0 a 23").assertExists()
        composeRule.onNodeWithText("Salvar").assertIsNotEnabled().performClick()
        assertNull(confirmed)

        // Minuto fora da faixa ("60"): marca erro "De 0 a 59" e bloqueia Salvar.
        setFields("14", "60")
        composeRule.onNodeWithText("De 0 a 59").assertExists()
        composeRule.onNodeWithText("Salvar").assertIsNotEnabled().performClick()
        assertNull(confirmed)
        assertFalse(dismissed)

        setFields("14", "37")
        composeRule.onNodeWithText("De 0 a 23").assertDoesNotExist()
        composeRule.onNodeWithText("De 0 a 59").assertDoesNotExist()
        composeRule.onNodeWithText("Salvar").assertIsEnabled().performClick()
        assertEquals(LocalTime.of(14, 37), confirmed)
    }

    @Test
    fun lettersAndThirdDigitAreIgnored_andFocusSelectsTextToOverwrite() {
        var confirmed: LocalTime? = null
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExactTimePickerDialog(
                    title = "Horário",
                    initial = LocalTime.of(9, 5),
                    onDismiss = {},
                    onConfirm = { confirmed = it },
                )
            }
        }

        // Ao focar "09", o texto é selecionado para digitar por cima; "ab" é ignorado e o 3º dígito também.
        hourField().performClick()
        hourField().performTextInput("14a5")
        hourField().assertTextContains("14")

        minuteField().performClick()
        minuteField().performTextInput("37x9")
        minuteField().assertTextContains("37")

        composeRule.onNodeWithText("Salvar").assertIsEnabled().performClick()
        assertEquals(LocalTime.of(14, 37), confirmed)
    }

    @Test
    fun imeDoneOnMinuteDoesNotConfirm() {
        var confirmed: LocalTime? = null
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExactTimePickerDialog(
                    title = "Horário",
                    initial = LocalTime.of(9, 5),
                    onDismiss = {},
                    onConfirm = { confirmed = it },
                )
            }
        }

        hourField().performTextReplacement("14")
        hourField().performImeAction()
        minuteField().performTextReplacement("37")
        minuteField().performImeAction()

        assertNull(confirmed)
        composeRule.onNodeWithText("Salvar").assertIsEnabled()
    }

    @Test
    fun rotation_preservesValidInvalidAndEmptyInputs() {
        var confirmed: LocalTime? = null
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExactTimePickerDialog(
                    title = "Horário",
                    initial = LocalTime.of(9, 0),
                    onDismiss = {},
                    onConfirm = { confirmed = it },
                )
            }
        }

        // "25" + rotação: volta "25", erro e Salvar inativo (não pode gravar 02:xx).
        setFields("25", "15")
        restoration.emulateSavedInstanceStateRestore()
        hourField().assertTextContains("25")
        composeRule.onNodeWithText("De 0 a 23").assertExists()
        composeRule.onNodeWithText("Salvar").assertIsNotEnabled().performClick()
        assertNull(confirmed)

        // Vazio + rotação: volta vazio, sem erro, Salvar inativo.
        setFields("", "15")
        restoration.emulateSavedInstanceStateRestore()
        hourField().assertTextContains("")
        composeRule.onNodeWithText("De 0 a 23").assertDoesNotExist()
        composeRule.onNodeWithText("Salvar").assertIsNotEnabled().performClick()
        assertNull(confirmed)

        // Válido + rotação: restaura "14:37" e grava 14:37.
        setFields("14", "37")
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("Salvar").assertIsEnabled().performClick()
        assertEquals(LocalTime.of(14, 37), confirmed)
    }
}
