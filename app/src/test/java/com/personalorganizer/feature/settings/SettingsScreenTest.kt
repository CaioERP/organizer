package com.personalorganizer.feature.settings

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.personalorganizer.data.settings.Settings
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.data.settings.WorkoutAlert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class SettingsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun render(
        state: SettingsUiState,
        onBack: (() -> Unit)? = {},
        onSetUserName: (String) -> Unit = {},
        onSetWorkoutAlert: (WorkoutAlert) -> Unit = {},
        onSetWorkoutKeepScreenOn: (Boolean) -> Unit = {},
        advancedSection: (@androidx.compose.runtime.Composable () -> Unit)? = null,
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
                    onSetWorkoutAlert = onSetWorkoutAlert,
                    onSetWorkoutKeepScreenOn = onSetWorkoutKeepScreenOn,
                    onOpenNotificationSettings = {},
                    onOpenExactAlarmSettings = {},
                    advancedSection = advancedSection,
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
    @Config(qualifiers = "w360dp-h800dp")
    fun weekdayToggles_are48dp() {
        render(
            SettingsUiState(
                settings = Settings(onboardingDone = true, reminderDays = setOf(java.time.DayOfWeek.MONDAY)),
            ),
        )
        listOf("domingo", "segunda", "terça", "quarta", "quinta", "sexta", "sábado").forEach { name ->
            composeRule.onNodeWithContentDescription(name)
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
                .assert(isToggleable())
        }
    }

    @Test
    fun timeRow_wholeRowOpensPicker() {
        render(SettingsUiState(settings = Settings(onboardingDone = true)))
        composeRule.onNodeWithText("Lembrete diário").performScrollTo().performClick()
        composeRule.onNodeWithText("Salvar").assertIsDisplayed()
    }

    @Test
    fun secondReminder_renamed() {
        render(SettingsUiState(settings = Settings(onboardingDone = true)))
        composeRule.onNodeWithText("Segundo aviso").performScrollTo().assertIsDisplayed()
        composeRule
            .onNodeWithText("Se o dia ainda estiver vazio, aviso de novo às 22:30.")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Lembrete de resgate").assertDoesNotExist()
    }

    @Test
    fun advancedSection_collapsedByDefault() {
        render(
            SettingsUiState(settings = Settings(onboardingDone = true)),
            advancedSection = { Text("Token do GitHub (só para repositório privado)") },
        )
        composeRule.onNodeWithText("Token do GitHub (só para repositório privado)").assertDoesNotExist()
        composeRule.onNodeWithText("Versão 0.1.0").assertDoesNotExist()
        composeRule.onNodeWithText("Avançado").performScrollTo().performClick()
        composeRule.onNodeWithText("Token do GitHub (só para repositório privado)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Versão 0.1.0").performScrollTo().assertIsDisplayed()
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

    @Test
    fun screenTitleIsAHeading() {
        render(SettingsUiState(settings = Settings(onboardingDone = true)))
        composeRule.onNode(hasText("Ajustes") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
    }

    @Test
    fun workoutSection_changesAlertAndKeepScreenOn() {
        var alert: WorkoutAlert? = null
        var keepOn: Boolean? = null
        render(
            SettingsUiState(settings = Settings(onboardingDone = true)),
            onSetWorkoutAlert = { alert = it },
            onSetWorkoutKeepScreenOn = { keepOn = it },
        )
        composeRule.onNodeWithText("Treino").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Aviso do descanso").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Os dois").performScrollTo().assertIsSelected()
        composeRule.onNodeWithText("Som").performScrollTo().performClick()
        composeRule.onNodeWithText("Só durante o treino").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Manter a tela ligada").performScrollTo()
            .assert(isToggleable()).assertIsOff().performClick()
        composeRule.waitForIdle()
        kotlin.test.assertEquals(WorkoutAlert.SOUND, alert)
        kotlin.test.assertEquals(true, keepOn)
    }
}
