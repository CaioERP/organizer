package com.personalorganizer.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.personalorganizer.feature.days.todayPillBorderColor
import org.junit.Test
import kotlin.test.assertTrue

class ColorContrastTest {
    private fun contrast(a: Color, b: Color): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private val schemes = listOf("light" to LightOrganizerColors, "dark" to DarkOrganizerColors)

    private fun assertAtLeast(min: Double, fg: Color, bg: Color, what: String) {
        val c = contrast(fg, bg)
        assertTrue(c >= min, "$what: contrast $c < $min")
    }

    @Test
    fun softTextIsReadableOnEverySurface() {
        schemes.forEach { (name, c) ->
            assertAtLeast(4.5, c.soft, c.paper, "$name soft/paper")
            assertAtLeast(4.5, c.soft, c.surface, "$name soft/surface")
            assertAtLeast(4.5, c.soft, c.surfaceHigh, "$name soft/surfaceHigh")
        }
    }

    @Test
    fun alertAndPositiveTextAreReadable() {
        schemes.forEach { (name, c) ->
            assertAtLeast(4.5, c.alert, c.paper, "$name alert/paper")
            assertAtLeast(4.5, c.alert, c.surface, "$name alert/surface")
            assertAtLeast(4.5, c.positive, c.paper, "$name positive/paper")
            assertAtLeast(4.5, c.positive, c.surface, "$name positive/surface")
        }
    }

    @Test
    fun actionColorsAreReadable() {
        schemes.forEach { (name, c) ->
            assertAtLeast(4.5, c.onAction, c.action, "$name onAction/action")
            assertAtLeast(4.5, c.action, c.paper, "$name action/paper")
            assertAtLeast(4.5, c.action, c.surface, "$name action/surface")
        }
    }

    @Test
    fun contentOnHighlightAndMoodIsReadable() {
        schemes.forEach { (name, c) ->
            assertAtLeast(4.5, contentColorOn(c.highlight), c.highlight, "$name highlight")
            c.mood.forEachIndexed { i, mood ->
                assertAtLeast(4.5, contentColorOn(mood), mood, "$name mood[$i]")
            }
        }
    }

    @Test
    fun overdueBadgeTextIsReadableOnItsTranslucentBackground() {
        schemes.forEach { (name, c) ->
            listOf("paper" to c.paper, "surface" to c.surface, "surfaceHigh" to c.surfaceHigh).forEach { (base, color) ->
                val badge = c.overdueBadgeBackground.compositeOver(color)
                assertAtLeast(4.5, c.overdueBadgeText, badge, "$name overdue badge on $base")
            }
        }
    }

    @Test
    fun inkOnPaperIsAtLeast7() {
        schemes.forEach { (name, c) -> assertAtLeast(7.0, c.ink, c.paper, "$name ink/paper") }
    }

    @Test
    fun controlOutlineIsVisibleOnEverySurface() {
        schemes.forEach { (name, c) ->
            assertAtLeast(3.0, c.outline, c.paper, "$name outline/paper")
            assertAtLeast(3.0, c.outline, c.surface, "$name outline/surface")
            assertAtLeast(3.0, c.outline, c.surfaceHigh, "$name outline/surfaceHigh")
        }
    }

    @Test
    fun normalMoodIsDistinctFromEmpty() {
        schemes.forEach { (name, c) ->
            assertAtLeast(1.5, c.mood[2], c.line, "$name mood[2]/line")
        }
        LightOrganizerColors.mood.forEachIndexed { i, mood ->
            assertAtLeast(2.0, LightOrganizerColors.ink, mood, "light ink/mood[$i]")
        }
        assertAtLeast(2.0, LightOrganizerColors.ink, LightOrganizerColors.paper, "light ink/paper")
    }

    /**
     * A pílula do dia de hoje (texto `paper` sobre fundo `ink`) fica sobre a célula do dia, que pode
     * ter o preenchimento de qualquer humor ou o fundo da tela. Ou o preenchimento da pílula, ou a
     * borda dela, precisa ter 3:1 contra a célula.
     */
    @Test
    fun todayPillStandsOutOnEveryDayCell() {
        schemes.forEach { (name, c) ->
            val cells = c.mood.mapIndexed { i, mood -> "mood[$i]" to mood } +
                listOf("paper" to c.paper, "surfaceHigh" to c.surfaceHigh)
            val border = todayPillBorderColor(c)
            cells.forEach { (cellName, cell) ->
                val best = maxOf(contrast(c.ink, cell), contrast(border, cell))
                assertTrue(best >= 3.0, "$name today pill on $cellName: contrast $best < 3.0")
            }
        }
    }

    @Test
    fun inverseAndErrorContainerRolesAreReadable() {
        listOf("light" to LightColors, "dark" to DarkColors).forEach { (name, s) ->
            assertAtLeast(4.5, s.inverseOnSurface, s.inverseSurface, "$name inverseOnSurface/inverseSurface")
            assertAtLeast(4.5, s.inversePrimary, s.inverseSurface, "$name inversePrimary/inverseSurface")
            assertAtLeast(4.5, s.onErrorContainer, s.errorContainer, "$name onErrorContainer/errorContainer")
        }
    }
}
