package com.personalorganizer.feature.checkin

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.feature.checkin.questions.YesNoQuestion
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class YesNoQuestionFontScaleTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun yesCard_isNotClippedAtFontScale1_3() {
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1.3f)) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    YesNoQuestion(
                        emoji = "💧",
                        accentColor = Color(0xFF3B4CCA),
                        currentValue = null,
                        onAnswer = {},
                        noteLabel = null,
                    )
                }
            }
        }

        composeRule.onNodeWithText("Sim")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(112.dp)
    }
}
