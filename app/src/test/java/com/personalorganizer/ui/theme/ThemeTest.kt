package com.personalorganizer.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import com.personalorganizer.data.settings.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.math.pow
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class ThemeTest {
    @get:Rule
    val composeRule = createComposeRule()
    private fun relativeLuminance(color: Color): Double {
        fun channel(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }

    private fun wcagContrast(fg: Color, bg: Color): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun themeMode_mapsToColors() {
        assertEquals(DarkOrganizerColors, organizerColorsFor(ThemeMode.DARK, systemDark = false))
        assertEquals(LightOrganizerColors, organizerColorsFor(ThemeMode.LIGHT, systemDark = true))
        assertEquals(DarkOrganizerColors, organizerColorsFor(ThemeMode.SYSTEM, systemDark = true))
        assertEquals(LightOrganizerColors, organizerColorsFor(ThemeMode.SYSTEM, systemDark = false))
    }

    @Test
    fun darkText_hasContrastAtLeast4_5() {
        assertTrue(wcagContrast(DarkOrganizerColors.ink, DarkOrganizerColors.paper) >= 4.5)
        assertTrue(wcagContrast(DarkOrganizerColors.ink, DarkOrganizerColors.surfaceHigh) >= 4.5)
        assertTrue(wcagContrast(DarkOrganizerColors.soft, DarkOrganizerColors.paper) >= 4.5)
    }

    @Test
    fun darkMood_hasContrastAtLeast3() {
        DarkOrganizerColors.mood.forEachIndexed { idx, color ->
            val contrast = wcagContrast(color, DarkOrganizerColors.paper)
            assertTrue(contrast >= 3.0, "Mood[$idx] contrast was $contrast")
        }
    }

    @Test
    fun darkCategory_hasContrastAtLeast3() {
        DarkOrganizerColors.category.forEachIndexed { idx, color ->
            val contrast = wcagContrast(color, DarkOrganizerColors.paper)
            assertTrue(contrast >= 3.0, "Category[$idx] contrast was $contrast")
        }
    }

    @Test
    fun noDirectPaletteUsage() {
        val roots = listOf(
            File("app/src/main/java"),
            File("src/main/java"),
        )
        val srcRoot = roots.firstOrNull { it.isDirectory }
            ?: error("Could not locate main/java directory from ${File(".").absolutePath}")

        val offenders = srcRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { !it.invariantSeparatorsPath.contains("/ui/theme/") }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { idx, line ->
                    if (line.contains("Palette.")) "${file.name}:${idx + 1}: ${line.trim()}" else null
                }
            }
            .toList()

        assertEquals(emptyList(), offenders, "Direct Palette.* usages found outside ui/theme/")
    }

    @Test
    fun contentColorOn_picksContrastingContentForLightAndDarkAccents() {
        assertEquals(Color(0xFF1C2033), contentColorOn(Color(0xFFF2C94C)))
        assertEquals(Color(0xFF1C2033), contentColorOn(Color(0xFFFFA94D)))
        assertEquals(Color.White, contentColorOn(Color(0xFF5B6194)))
        assertEquals(Color.White, contentColorOn(Color(0xFF1C2033)))

        (LightOrganizerColors.category + DarkOrganizerColors.category).forEach { accent ->
            val fg = contentColorOn(accent)
            assertTrue(
                wcagContrast(fg, accent) >= 4.4,
                "Expected >= 4.4 contrast for $fg on $accent, got ${wcagContrast(fg, accent)}",
            )
        }
    }

    @Test
    fun materialOutlineRolesAreSplit() {
        val captured = mutableMapOf<ThemeMode, Pair<ColorScheme, OrganizerColors>>()
        composeRule.setContent {
            listOf(ThemeMode.LIGHT, ThemeMode.DARK).forEach { mode ->
                OrganizerTheme(mode) {
                    captured[mode] = MaterialTheme.colorScheme to MaterialTheme.organizerColors
                }
            }
        }
        composeRule.waitForIdle()
        listOf(ThemeMode.LIGHT, ThemeMode.DARK).forEach { mode ->
            val (s, o) = requireNotNull(captured[mode])
            assertEquals(o.outline, s.outline, "$mode outline")
            assertEquals(o.line, s.outlineVariant, "$mode outlineVariant")
        }
    }

    @Test
    fun noRoleFallsBackToMaterialBaseline() {
        listOf(
            Triple("light", LightColors, androidx.compose.material3.lightColorScheme()),
            Triple("dark", DarkColors, androidx.compose.material3.darkColorScheme()),
        ).forEach { (name, ours, base) ->
            val roles = listOf<Triple<String, Color, Color>>(
                Triple("inverseSurface", ours.inverseSurface, base.inverseSurface),
                Triple("inverseOnSurface", ours.inverseOnSurface, base.inverseOnSurface),
                Triple("inversePrimary", ours.inversePrimary, base.inversePrimary),
                Triple("errorContainer", ours.errorContainer, base.errorContainer),
                Triple("onErrorContainer", ours.onErrorContainer, base.onErrorContainer),
                Triple("surfaceTint", ours.surfaceTint, base.surfaceTint),
                Triple("surfaceDim", ours.surfaceDim, base.surfaceDim),
                Triple("surfaceBright", ours.surfaceBright, base.surfaceBright),
            )
            roles.forEach { (role, mine, baseline) ->
                if (mine == Color.White) return@forEach
                assertTrue(mine != baseline, "$name $role still equals the Material baseline")
            }
        }
    }

    @Test
    fun surfaceDimIsDarkerThanSurfaceBrightInBothThemes() {
        listOf("light" to LightColors, "dark" to DarkColors).forEach { (name, scheme) ->
            val dim = relativeLuminance(scheme.surfaceDim)
            val bright = relativeLuminance(scheme.surfaceBright)
            assertTrue(dim < bright, "$name: surfaceDim ($dim) should be darker than surfaceBright ($bright)")
        }
    }
}
