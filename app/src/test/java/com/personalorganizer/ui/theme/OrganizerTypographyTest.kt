package com.personalorganizer.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OrganizerTypographyTest {
    private val roles: Map<String, TextStyle> = OrganizerTypography.let {
        mapOf(
            "displayLarge" to it.displayLarge,
            "displayMedium" to it.displayMedium,
            "displaySmall" to it.displaySmall,
            "headlineLarge" to it.headlineLarge,
            "headlineMedium" to it.headlineMedium,
            "headlineSmall" to it.headlineSmall,
            "titleLarge" to it.titleLarge,
            "titleMedium" to it.titleMedium,
            "titleSmall" to it.titleSmall,
            "bodyLarge" to it.bodyLarge,
            "bodyMedium" to it.bodyMedium,
            "bodySmall" to it.bodySmall,
            "labelLarge" to it.labelLarge,
            "labelMedium" to it.labelMedium,
            "labelSmall" to it.labelSmall,
        )
    }

    @Test
    fun allFifteenRolesUseOrganizerFonts() {
        assertEquals(15, roles.size)
        val allowed = setOf(BricolageDisplay, BricolageText, AtkinsonHyperlegible)
        roles.forEach { (name, style) ->
            assertTrue(style.fontFamily in allowed, "$name uses ${style.fontFamily}")
        }
    }

    @Test
    fun noRoleBelow12sp() {
        roles.forEach { (name, style) ->
            assertTrue(style.fontSize.value >= 12f, "$name is ${style.fontSize}")
        }
    }

    @Test
    fun atkinsonOnlyRegularOrBold() {
        roles.filter { it.value.fontFamily == AtkinsonHyperlegible }.forEach { (name, style) ->
            val weight = style.fontWeight?.weight
            assertTrue(weight == 400 || weight == 700, "$name has weight $weight")
        }
    }

    @Test
    fun trackingWithinLimits() {
        roles.forEach { (name, style) ->
            val spacing = if (style.letterSpacing == TextUnit.Unspecified) 0f else style.letterSpacing.value
            assertTrue(spacing >= -0.3f && spacing <= 0.1f, "$name has tracking $spacing")
        }
    }

    @Test
    fun numericUsesTabularFigures() {
        listOf(OrganizerTextStyles.numeric, OrganizerTextStyles.numericLarge).forEach {
            assertEquals("tnum", it.fontFeatureSettings)
            assertEquals(BricolageText, it.fontFamily)
        }
        assertEquals(48.sp, OrganizerTextStyles.numericLarge.fontSize)
        assertEquals(TextUnit.Unspecified, OrganizerTextStyles.numeric.fontSize)
    }
}
