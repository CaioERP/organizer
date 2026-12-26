package com.personalorganizer.feature.settings

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.personalorganizer.ui.common.TimePickerDialog
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalTime
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class TimePickerDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun show(onConfirm: (LocalTime) -> Unit = {}) {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TimePickerDialog(title = "Horário", initial = LocalTime.of(8, 30), onDismiss = {}, onConfirm = onConfirm)
            }
        }
    }

    @Test
    fun stepperButtons_have48dpTouchTargetsAndDescriptions() {
        show()
        for (description in listOf(
            "Uma hora a menos", "Uma hora a mais", "Cinco minutos a menos", "Cinco minutos a mais",
        )) {
            composeRule.onNode(hasContentDescription(description) and hasClickAction())
                .assertHeightIsAtLeast(48.dp)
                .assertWidthIsAtLeast(48.dp)
        }
    }

    @Test
    fun stepperButtons_changeTheTime() {
        var confirmed: LocalTime? = null
        show { confirmed = it }
        composeRule.onNodeWithContentDescription("Uma hora a mais").performClick()
        composeRule.onNodeWithContentDescription("Cinco minutos a menos").performClick()
        composeRule.onNodeWithText("Salvar").performClick()
        assertEquals(LocalTime.of(9, 25), confirmed)
    }
}
