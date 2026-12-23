package com.personalorganizer.feature.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.personalorganizer.data.settings.Settings
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun render(
        state: SettingsUiState,
        onBack: (() -> Unit)? = {},
        onSetUserName: (String) -> Unit = {},
    ) {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SettingsContent(
                    state = state,
                    versionName = "0.1.0",
                    onBack = onBack,
                    onSetUserName = onSetUserName,
                    onOpenCategories = {},
                    onSetReminder = { _, _ -> },
                    onSetRescue = { _, _ -> },
                    onSetTheme = {},
                    onOpenNotificationSettings = {},
                    onOpenExactAlarmSettings = {},
                )
            }
        }
    }

    @Test
    fun showsExactAlarmWarning_whenNotAllowed() {
        render(
            SettingsUiState(
                settings = Settings(onboardingDone = true),
                exactAlarmAllowed = false,
                notificationsAllowed = true,
            ),
        )
        composeRule
            .onNodeWithText("Para o lembrete tocar no minuto certo, permita alarmes exatos.")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Permitir").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun hidesExactAlarmWarning_whenAllowed() {
        render(
            SettingsUiState(
                settings = Settings(onboardingDone = true),
                exactAlarmAllowed = true,
                notificationsAllowed = true,
            ),
        )
        composeRule
            .onNodeWithText("Para o lembrete tocar no minuto certo, permita alarmes exatos.")
            .assertDoesNotExist()
    }

    @Test
    fun showsNotificationsWarning_whenDenied() {
        render(
            SettingsUiState(
                settings = Settings(onboardingDone = true),
                exactAlarmAllowed = true,
                notificationsAllowed = false,
            ),
        )
        composeRule
            .onNodeWithText("As notificações estão desligadas para este app.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Abrir configurações").assertIsDisplayed()
    }

    @Test
    fun noDaysSelected_showsDailyOff() {
        render(
            SettingsUiState(
                settings = Settings(onboardingDone = true, reminderDays = emptySet()),
                exactAlarmAllowed = true,
                notificationsAllowed = true,
            ),
        )
        composeRule.onNodeWithText("Lembrete diário desligado").assertIsDisplayed()
    }


    @Test
    fun withoutOnBack_noBackArrow() {
        render(SettingsUiState(settings = Settings(onboardingDone = true)), onBack = null)
        composeRule.onNodeWithContentDescription("Voltar").assertDoesNotExist()
    }

    @Test
    fun withOnBack_showsBackArrow() {
        render(SettingsUiState(settings = Settings(onboardingDone = true)))
        composeRule.onNodeWithContentDescription("Voltar").assertIsDisplayed()
    }

    @Test
    fun nameField_typingCallsCallback() {
        var saved: String? = null
        render(
            SettingsUiState(settings = Settings(onboardingDone = true)),
            onSetUserName = { saved = it },
        )
        composeRule.onNodeWithText("Seu nome").assertIsDisplayed()
        composeRule.onNodeWithText("Seu nome").performTextInput("Ana")
        composeRule.waitForIdle()
        kotlin.test.assertEquals("Ana", saved)
    }
}
