package com.personalorganizer.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import com.personalorganizer.ui.theme.organizerColors
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h740dp-xxhdpi")
class OrganizerOutlinedButtonTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var outline = Color.Unspecified

    private fun show(mode: ThemeMode, enabled: Boolean = true) {
        composeRule.setContent {
            OrganizerTheme(mode) {
                outline = MaterialTheme.organizerColors.outline
                Box(Modifier.width(320.dp).background(MaterialTheme.colorScheme.background)) {
                    OrganizerOutlinedButton(
                        onClick = {},
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("botao"),
                    ) { Text("Abrir") }
                }
            }
        }
    }

    /** Pixel no meio da borda esquerda, onde o contorno é reto. */
    private fun borderPixel(): Int {
        val bitmap = composeRule.onNodeWithTag("botao").captureToImage().asAndroidBitmap()
        return bitmap.getPixel(2, bitmap.height / 2)
    }

    private fun hex(argb: Int) = Integer.toHexString(argb)

    @Test
    fun border_usesTheOutlineColorInTheLightTheme() {
        show(ThemeMode.LIGHT)
        assertEquals(hex(outline.toArgb()), hex(borderPixel()))
    }

    @Test
    fun border_usesTheOutlineColorInTheDarkTheme() {
        show(ThemeMode.DARK)
        assertEquals(hex(outline.toArgb()), hex(borderPixel()))
    }

    @Test
    fun disabled_borderIsFainter() {
        show(ThemeMode.LIGHT, enabled = false)
        assertNotEquals(hex(outline.toArgb()), hex(borderPixel()))
    }

    @Test
    fun fillsTheWidthAndTakesTheMinimumHeightAsked() {
        show(ThemeMode.LIGHT)
        composeRule.onNodeWithTag("botao").assertWidthIsEqualTo(320.dp).assertHeightIsEqualTo(56.dp)
    }
}
