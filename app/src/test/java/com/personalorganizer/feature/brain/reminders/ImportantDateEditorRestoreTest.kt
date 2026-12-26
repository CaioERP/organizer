package com.personalorganizer.feature.brain.reminders

import com.personalorganizer.testing.CloseAfterUiRule
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class ImportantDateEditorRestoreTest {
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    /**
     * "Salvando" é um estado transitório do que a tela está fazendo agora: se for restaurado depois de uma
     * recriação, "Salvar" fica desabilitado para sempre, porque a gravação que o ligou já não existe.
     */
    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun saveButtonIsEnabledAgainAfterTheScreenIsRecreatedMidSave() {
        val container = closeAfterUi.register(AppContainer(ApplicationProvider.getApplicationContext()))
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ImportantDateEditorScreen(id = null, container = container, onClose = {})
            }
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Aniversário da Ana")
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.onNodeWithText("Salvar").assertIsNotEnabled()

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Aniversário da Ana").assertExists()
        composeRule.waitUntil(5_000) {
            runCatching { composeRule.onNodeWithText("Salvar").assertIsEnabled() }.isSuccess
        }
        composeRule.onNodeWithText("Salvar").assertIsEnabled()
    }
}
