package com.personalorganizer.ui.common

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class EmptyStateTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun action_isShownAndClickable() {
        var clicked = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                EmptyState(
                    icon = OrganizerIcons.Dumbbell,
                    message = "Monte seu primeiro treino",
                    action = { Button(onClick = { clicked = true }) { Text("Usar um modelo") } },
                )
            }
        }
        composeRule.onNodeWithText("Monte seu primeiro treino").assertIsDisplayed()
        composeRule.onNodeWithText("Usar um modelo").assertIsDisplayed().performClick()
        assertTrue(clicked)
    }

    @Test
    fun withoutAction_onlyMessage() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                EmptyState(icon = OrganizerIcons.Dumbbell, message = "Nada por aqui")
            }
        }
        composeRule.onNodeWithText("Nada por aqui").assertIsDisplayed()
    }
}
