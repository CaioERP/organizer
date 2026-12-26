package com.personalorganizer.ui.common

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class NumberStepperTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun buttons_haveLabelInDescription() {
        var count = 3
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                NumberStepper(
                    label = "Séries",
                    valueText = count.toString(),
                    onDecrease = { count-- },
                    onIncrease = { count++ },
                    canDecrease = true,
                    canIncrease = true,
                )
            }
        }
        composeRule.onNodeWithContentDescription("Diminuir Séries").assertIsDisplayed().performClick()
        assertEquals(2, count)
        composeRule.onNodeWithContentDescription("Aumentar Séries").assertIsDisplayed().performClick()
        assertEquals(3, count)
        val valueNode = composeRule.onNodeWithContentDescription("Séries, 3").fetchSemanticsNode()
        assertEquals(LiveRegionMode.Polite, valueNode.config.getOrNull(SemanticsProperties.LiveRegion))
    }

    @Test
    fun disabledAtLimits() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                NumberStepper(
                    label = "Séries",
                    valueText = "1",
                    onDecrease = {},
                    onIncrease = {},
                    canDecrease = false,
                    canIncrease = false,
                )
            }
        }
        composeRule.onNodeWithContentDescription("Diminuir Séries").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Aumentar Séries").assertIsNotEnabled()
    }

    @Test
    fun error_isShownAndAnnounced() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                NumberStepper(
                    label = "Mínimo",
                    valueText = "12",
                    onDecrease = {},
                    onIncrease = {},
                    canDecrease = true,
                    canIncrease = true,
                    error = "O mínimo não pode passar do máximo",
                )
            }
        }
        val errorNode = composeRule.onNodeWithText("O mínimo não pode passar do máximo")
            .assertIsDisplayed()
            .fetchSemanticsNode()
        assertEquals(LiveRegionMode.Polite, errorNode.config.getOrNull(SemanticsProperties.LiveRegion))
    }

    @Test
    fun targets_areAtLeast48dp() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                NumberStepper(
                    label = "Séries",
                    valueText = "3",
                    onDecrease = {},
                    onIncrease = {},
                    canDecrease = true,
                    canIncrease = true,
                )
            }
        }
        listOf("Diminuir Séries", "Aumentar Séries").forEach { cd ->
            val bounds = composeRule.onNodeWithContentDescription(cd).getBoundsInRoot()
            assertTrue(bounds.right - bounds.left >= 48.dp, "$cd width: ${bounds.right - bounds.left}")
            assertTrue(bounds.bottom - bounds.top >= 48.dp, "$cd height: ${bounds.bottom - bounds.top}")
        }
    }
}
