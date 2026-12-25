package com.personalorganizer.ui.common

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class ExactTimePickerDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setFields(hour: String, minute: String) {
        val fields = composeRule.onAllNodes(hasSetTextAction() and hasAnyAncestor(isDialog()))
        fields[0].performTextReplacement(hour)
        fields[1].performTextReplacement(minute)
    }

    @Test
    fun confirmsAnyExactMinute() {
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

        setFields("14", "37")
        composeRule.onNodeWithText("Salvar").assertIsEnabled().performClick()

        assertEquals(LocalTime.of(14, 37), confirmed)
    }

    @Test
    fun invalidHourOrMinute_disablesSaveAndDoesNotConfirm() {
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

        setFields("25", "15")
        composeRule.onNodeWithText("Salvar").assertIsNotEnabled()
        composeRule.onNodeWithText("Salvar").performClick()
        assertNull(confirmed)
        assertEquals(false, dismissed)

        setFields("14", "75")
        composeRule.onNodeWithText("Salvar").assertIsNotEnabled()
        composeRule.onNodeWithText("Salvar").performClick()
        assertNull(confirmed)

        setFields("14", "60")
        composeRule.onNodeWithText("Salvar").assertIsNotEnabled()
        composeRule.onNodeWithText("Salvar").performClick()
        assertNull(confirmed)

        setFields("14", "37")
        composeRule.onNodeWithText("Salvar").assertIsEnabled().performClick()
        assertEquals(LocalTime.of(14, 37), confirmed)
    }

    @Test
    fun rotation_preservesTypedTime() {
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

        setFields("14", "37")
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("Salvar").assertIsEnabled().performClick()

        assertEquals(LocalTime.of(14, 37), confirmed)
    }
}
