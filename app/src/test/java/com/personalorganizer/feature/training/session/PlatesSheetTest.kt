package com.personalorganizer.feature.training.session

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.settings.DEFAULT_BAR_GRAMS
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.ui.theme.OrganizerTheme
import com.personalorganizer.data.settings.ThemeMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
class PlatesSheetTest {
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val fixture by lazy { SessionFixture().also { closeAfterUi.onClose(it::close) } }

    @Test
    fun plates_inexact_showsNearest() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                PlatesSheet(
                    exerciseName = "Supino reto",
                    loadGrams = 41_000,
                    barGrams = 20_000,
                    onBarGramsChange = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithText("Cada lado: 10 kg", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("O mais próximo é 40 kg", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun plates_barChange_persists() {
        composeRule.setContent {
            val settings by fixture.container.settings.settings.collectAsState(initial = null)
            val scope = rememberCoroutineScope()
            OrganizerTheme(ThemeMode.LIGHT) {
                settings?.let { loaded ->
                    PlatesSheet(
                        exerciseName = "Supino reto",
                        loadGrams = 40_000,
                        barGrams = loaded.barGrams,
                        onBarGramsChange = { grams ->
                            scope.launch { fixture.container.settings.setBarGrams(grams) }
                        },
                        onDismiss = {},
                    )
                }
            }
        }
        composeRule.waitUntil(5_000) {
            runBlocking { fixture.container.settings.settings.first().barGrams == DEFAULT_BAR_GRAMS }
        }
        composeRule.onNodeWithText("Cada lado: 10 kg", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Diminuir Barra").performClick()
        composeRule.waitUntil(5_000) {
            runBlocking { fixture.container.settings.settings.first().barGrams == 19_500 }
        }
        composeRule.onNodeWithText("19,5 kg", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("O mais próximo é 39,5 kg", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun plates_noSetWithLoad_showsPrompt() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                PlatesSheet(
                    exerciseName = "Supino reto",
                    loadGrams = null,
                    barGrams = 20_000,
                    onBarGramsChange = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithText("Informe a carga da série para ver as anilhas").assertIsDisplayed()
    }

    @Test
    fun plates_talksAsOneSentence_andBarStepperHasValue() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                PlatesSheet(
                    exerciseName = "Supino reto",
                    loadGrams = 41_000,
                    barGrams = 20_000,
                    onBarGramsChange = {},
                    onDismiss = {},
                )
            }
        }
        val sentence = composeRule.onNode(
            hasContentDescription("Cada lado: 10 quilos, o mais próximo é 40 quilos"),
        )
        sentence.assertExists()
        assertEquals(
            "Barra, 20 kg",
            composeRule.onNodeWithText("20 kg", useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[SemanticsProperties.ContentDescription]
                .single(),
        )
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(fontScale = 2f, qualifiers = "w360dp-h740dp")
    fun plates_font2_at360dp_staysReachable() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                PlatesSheet(
                    exerciseName = "Supino reto com barra longa",
                    loadGrams = 62_500,
                    barGrams = 20_000,
                    onBarGramsChange = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithText("Cada lado: 20 + 1,25 kg", useUnmergedTree = true).assertIsDisplayed()
        val close = composeRule.onNodeWithText("Fechar").performScrollTo()
        close.assertIsDisplayed()
        assertTrue(close.getUnclippedBoundsInRoot().right <= 360.dp)
    }
}
