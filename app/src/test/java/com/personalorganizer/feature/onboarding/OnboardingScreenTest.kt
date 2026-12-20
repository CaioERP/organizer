package com.personalorganizer.feature.onboarding

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.personalorganizer.data.catalog.Catalog
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OnboardingScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun continueDisabledWhenNothingSelected() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                OnboardingContent(
                    state = OnboardingState(step = 1, selected = emptySet()),
                    onToggle = {},
                    onNext = {},
                    onBack = {},
                    onCreateCustom = {},
                    onSetReminder = { _, _ -> },
                    onFinish = {},
                )
            }
        }
        composeRule.onNodeWithText("Continuar (0)")
            .assertIsDisplayed()
            .assertIsNotEnabled()
    }

    @Test
    fun continueShowsCount() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                OnboardingContent(
                    state = OnboardingState(step = 1, selected = Catalog.defaultSelection),
                    onToggle = {},
                    onNext = {},
                    onBack = {},
                    onCreateCustom = {},
                    onSetReminder = { _, _ -> },
                    onFinish = {},
                )
            }
        }
        composeRule.onNodeWithText("Continuar (4)")
            .assertIsDisplayed()
            .assertIsEnabled()
    }
}
