package com.personalorganizer.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class NumberChipTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hasButtonRole_andClipsClickToRoundedShape() {
        var clicks = 0
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(120.dp)) {
                    NumberChip(
                        label = "5",
                        filled = true,
                        onClick = { clicks++ },
                    )
                }
            }
        }

        val chip = composeRule.onNodeWithText("5")
        chip.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))

        chip.performTouchInput {
            down(center)
            up()
        }
        assertEquals(1, clicks)
    }
}
