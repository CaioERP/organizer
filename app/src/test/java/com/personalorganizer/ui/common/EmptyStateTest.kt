package com.personalorganizer.ui.common

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EmptyStateTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun showsTheMessage() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                EmptyState(icon = OrganizerIcons.Task, message = "Sem tarefas. Toque em + para anotar a primeira.")
            }
        }
        composeRule.onNodeWithText("Sem tarefas. Toque em + para anotar a primeira.").assertIsDisplayed()
    }
}
