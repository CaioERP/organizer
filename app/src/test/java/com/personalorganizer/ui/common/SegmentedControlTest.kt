package com.personalorganizer.ui.common

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SegmentedControlTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun everySegment_hasAtLeast48dpOfTouchHeight() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SegmentedControl(
                    options = listOf("Para ler", "Lidos"),
                    selected = "Para ler",
                    label = { it },
                    onSelect = {},
                )
            }
        }
        composeRule.onNodeWithText("Para ler").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Lidos").assertHeightIsAtLeast(48.dp)
    }
}
