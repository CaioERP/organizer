package com.personalorganizer.ui.common

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class LineChartTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val description = "Maior carga por treino. De 35 kg em outubro a 45 kg em dezembro."
    private val trend = listOf(
        LinePoint(LocalDate.of(2026, 10, 1), 35f),
        LinePoint(LocalDate.of(2026, 10, 20), 40f),
        LinePoint(LocalDate.of(2026, 11, 15), 45f),
        LinePoint(LocalDate.of(2026, 12, 12), 40f),
    )

    private fun show(points: List<LinePoint>, fontScale: Float = 1f, hint: String? = null) {
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    LineChart(
                        title = "Maior carga por treino (kg)",
                        points = points,
                        recordIndex = if (points.size > 2) 2 else null,
                        formatValue = { "${it.toInt()} kg" },
                        description = description,
                        singlePointHint = hint,
                    )
                }
            }
        }
    }

    private fun dateLabels(): List<ChartLabel> = composeRule
        .onNode(SemanticsMatcher.keyIsDefined(LineChartDateLabels), useUnmergedTree = true)
        .fetchSemanticsNode()
        .config[LineChartDateLabels]

    private fun assertNoOverlap(labels: List<ChartLabel>) {
        labels.zipWithNext { a, b -> assertTrue(a.right < b.left, "sobrepostos: $labels") }
    }

    @Test
    fun chart_isOneNodeWithDescription() {
        show(trend)
        val node = composeRule.onNodeWithContentDescription(description).fetchSemanticsNode()
        assertEquals(0, node.children.size)
        composeRule.onNodeWithText("Maior carga por treino (kg)").assertDoesNotExist()
        val root = composeRule.onRoot().fetchSemanticsNode()
        assertEquals(1, root.children.size)
        assertEquals(null, root.children.single().config.getOrNull(SemanticsProperties.Text))
    }

    @Test
    fun chart_singlePoint_showsHintAndValue() {
        show(listOf(LinePoint(LocalDate.of(2026, 12, 12), 40f)), hint = "Faça mais um treino")
        composeRule.onNodeWithText("Faça mais um treino", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("40 kg, 12/12/2026", useUnmergedTree = true).assertExists()
        assertEquals(listOf("12/12"), dateLabels().map { it.text })
    }

    @Test
    fun chart_severalPoints_hideTheSinglePointHint() {
        show(trend, hint = "Faça mais um treino")
        composeRule.onNodeWithText("Faça mais um treino", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun chart_normalFont_showsUpToFourDates() {
        show(trend)
        val labels = dateLabels()
        assertEquals(4, labels.size, "$labels")
        assertEquals("01/10", labels.first().text)
        assertEquals("12/12", labels.last().text)
        assertNoOverlap(labels)
    }

    @Test
    fun chart_font13_showsOnlyFirstAndLastDate() {
        show(trend, fontScale = 1.3f)
        assertEquals(listOf("01/10", "12/12"), dateLabels().map { it.text })
        assertNoOverlap(dateLabels())
    }

    @Test
    fun chart_font2_showsOnlyFirstAndLastDate() {
        show(trend, fontScale = 2f)
        assertEquals(listOf("01/10", "12/12"), dateLabels().map { it.text })
        assertNoOverlap(dateLabels())
    }

    @Test
    fun chart_tap_showsNearestValue() {
        show(trend)
        composeRule.onAllNodesWithText("40 kg, 12/12/2026", useUnmergedTree = true).assertCountEquals(0)
        val chart = composeRule.onNodeWithContentDescription(description)

        chart.performTouchInput { click(Offset(width * 0.15f, height * 0.6f)) }
        composeRule.onNodeWithText("35 kg, 01/10/2026", useUnmergedTree = true).assertExists()

        chart.performTouchInput { advanceEventTime(1_000); click(Offset(width * 0.9f, height * 0.6f)) }
        composeRule.onNodeWithText("40 kg, 12/12/2026", useUnmergedTree = true).assertExists()

        chart.performTouchInput { advanceEventTime(1_000); click(Offset(width * 0.9f, height * 0.6f)) }
        composeRule.onAllNodesWithText("40 kg, 12/12/2026", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun chart_onlyNan_drawsNothing() {
        show(listOf(LinePoint(LocalDate.of(2026, 12, 12), Float.NaN)))
        composeRule.onNodeWithContentDescription(description).assertDoesNotExist()
        assertEquals(0, composeRule.onRoot().fetchSemanticsNode().children.size)
    }

    @Test
    fun chart_nanAlongsideFinite_ignoresNan() {
        show(
            listOf(
                LinePoint(LocalDate.of(2026, 12, 10), Float.POSITIVE_INFINITY),
                LinePoint(LocalDate.of(2026, 12, 12), 40f),
            ),
            hint = "Faça mais um treino",
        )
        composeRule.onNodeWithText("40 kg, 12/12/2026", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Faça mais um treino", useUnmergedTree = true).assertExists()
    }

    @Test
    fun chart_empty_drawsNothing() {
        show(listOf(LinePoint(LocalDate.of(2026, 12, 12), null)))
        composeRule.onNodeWithContentDescription(description).assertDoesNotExist()
        assertEquals(0, composeRule.onRoot().fetchSemanticsNode().children.size)
    }
}
