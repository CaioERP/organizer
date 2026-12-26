package com.personalorganizer.ui.lock

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class LockScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun backIsInterceptedInsteadOfPoppingScreens() {
        var backs = 0
        composeRule.setContent { LockScreen(onUnlock = {}, onBack = { backs++ }) }
        composeRule.waitForIdle()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        assertEquals(1, backs)
    }

    @Test
    fun returnToWorkout_showsButtonAndBackReturnsToWorkout() {
        var backs = 0
        var returns = 0
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                LockScreen(
                    onUnlock = {},
                    onBack = { backs++ },
                    onReturnToWorkout = { returns++ },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Voltar ao treino")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, returns)

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        assertEquals(2, returns)
        assertEquals(0, backs)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun fontScale2_at360dp_withReturnButton_noClipping() {
        var mode by mutableStateOf(ThemeMode.LIGHT)
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                OrganizerTheme(mode) {
                    LockScreen(
                        onUnlock = {},
                        onBack = {},
                        onReturnToWorkout = {},
                    )
                }
            }
        }
        for (target in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            mode = target
            composeRule.waitForIdle()

            val unlock = composeRule.onNodeWithText("Desbloquear")
                .performScrollTo()
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertTrue(unlock.right <= 360.dp, "Desbloquear clipped in $target: $unlock")

            val returnBtn = composeRule.onNodeWithText("Voltar ao treino")
                .performScrollTo()
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertTrue(returnBtn.right <= 360.dp, "Voltar ao treino clipped in $target: $returnBtn")
        }
    }
}
