package com.personalorganizer.widget

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.personalorganizer.ui.theme.DarkOrganizerColors
import com.personalorganizer.ui.theme.LightOrganizerColors
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Raio do sistema, tamanhos mínimos de texto, tokens de cor e prévias dos widgets. */
class WidgetThemeTest {
    private fun moduleDir(): File =
        listOf(File("app"), File("."))
            .firstOrNull { File(it, "src/main/java").isDirectory }
            ?: error("Could not locate app module from ${File(".").absolutePath}")

    private fun widgetSources(): List<File> =
        File(moduleDir(), "src/main/java/com/personalorganizer/widget")
            .walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun res(path: String) = File(moduleDir(), "src/main/res/$path")

    private fun widgetLayouts(): List<File> =
        res("layout").listFiles { f -> f.name.startsWith("widget_") && f.extension == "xml" }!!.toList()

    private fun providerInfos(): List<File> =
        res("xml").listFiles { f -> f.name.startsWith("widget_") && f.name.endsWith("_info.xml") }!!.toList()

    private fun hex(color: Color): String =
        "#%06X".format(color.toArgb() and 0xFFFFFF)

    private fun colorsXml(night: Boolean): Map<String, String> {
        val file = res(if (night) "values-night/colors.xml" else "values/colors.xml")
        return Regex("""<color name="(\w+)">(#[0-9A-Fa-f]+)</color>""")
            .findAll(file.readText()).associate { it.groupValues[1] to it.groupValues[2].uppercase() }
    }

    // --- raio ---

    @Test
    fun cornerRadius_usesFallbackBeforeAndroid12() {
        assertEquals(WidgetRadius.Fixed(16.dp), widgetCornerRadius(26))
        assertEquals(WidgetRadius.Fixed(16.dp), widgetCornerRadius(30))
    }

    @Test
    fun cornerRadius_usesSystemResourceFromAndroid12() {
        val system = WidgetRadius.SystemResource(android.R.dimen.system_app_widget_background_radius)
        assertEquals(system, widgetCornerRadius(31))
        assertEquals(system, widgetCornerRadius(37))
    }

    @Test
    fun container_usesAppWidgetBackgroundAndNoFixedBigRadius() {
        val theme = File(moduleDir(), "src/main/java/com/personalorganizer/widget/WidgetTheme.kt").readText()
        assertTrue("appWidgetBackground()" in theme, "o contêiner precisa de appWidgetBackground()")
        assertTrue(widgetSources().none { "cornerRadius(24.dp)" in it.readText() }, "raio fixo de 24 dp")
    }

    // --- tipografia ---

    @Test
    fun noWidgetTextBelow12sp() {
        val fontSize = Regex("""fontSize\s*=\s*(\d+(?:\.\d+)?)\.sp""")
        val offenders = widgetSources().flatMap { file ->
            file.readLines().mapIndexedNotNull { idx, line ->
                val small = fontSize.findAll(line).any { it.groupValues[1].toDouble() < 12.0 }
                if (small) "${file.name}:${idx + 1}: ${line.trim()}" else null
            }
        }
        assertEquals(emptyList(), offenders, "Texto de widget abaixo de 12 sp")
    }

    @Test
    fun noWidgetPreviewTextBelow12sp() {
        val textSize = Regex("""android:textSize="(\d+(?:\.\d+)?)sp"""")
        val offenders = widgetLayouts().flatMap { file ->
            textSize.findAll(file.readText())
                .filter { it.groupValues[1].toDouble() < 12.0 }
                .map { "${file.name}: ${it.value}" }
        }
        assertEquals(emptyList(), offenders, "Texto de prévia abaixo de 12 sp")
    }

    // --- cores ---

    @Test
    fun widgetSources_haveNoHardcodedColorsOrEmoji() {
        val offenders = widgetSources().flatMap { file ->
            file.readLines().mapIndexedNotNull { idx, line ->
                if (Regex("""Color\(\s*0x""").containsMatchIn(line) || "🔥" in line) {
                    "${file.name}:${idx + 1}: ${line.trim()}"
                } else {
                    null
                }
            }
        }
        assertEquals(emptyList(), offenders, "Cores só dos tokens do tema; ícones só como drawable")
    }

    @Test
    fun widgetPalette_comesFromNewTokens() {
        val theme = File(moduleDir(), "src/main/java/com/personalorganizer/widget/WidgetTheme.kt").readText()
        for (token in listOf("action", "ink", "soft", "surface")) {
            assertTrue("LightOrganizerColors.$token" in theme, "falta LightOrganizerColors.$token")
            assertTrue("DarkOrganizerColors.$token" in theme, "falta DarkOrganizerColors.$token")
        }
        assertTrue(
            WidgetColorPalette::class.java.declaredFields.any { it.name == "surface" },
            "a paleta do widget usa o papel `surface`",
        )
    }

    @Test
    fun yesNoSwitchThumbs_haveUiComponentContrastInBothThemes() {
        fun contrast(a: Color, b: Color): Double {
            val l1 = a.luminance().toDouble()
            val l2 = b.luminance().toDouble()
            return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
        }
        for ((name, c) in listOf("claro" to LightOrganizerColors, "escuro" to DarkOrganizerColors)) {
            assertTrue(contrast(c.onAction, c.positive) >= 3.0, "$name: thumb sobre positive")
            assertTrue(contrast(c.onAction, c.soft) >= 3.0, "$name: thumb sobre soft")
        }
        val source = File(moduleDir(), "src/main/java/com/personalorganizer/widget/YesNoWidget.kt").readText()
        assertTrue("checkedThumbColor = colors.onAction" in source, "thumb ligado usa onAction")
        assertTrue("uncheckedThumbColor = colors.onAction" in source, "thumb desligado usa onAction")
    }

    @Test
    fun widgetColorResources_matchThemeTokens() {
        val light = colorsXml(night = false)
        val dark = colorsXml(night = true)
        val expected = mapOf<String, (com.personalorganizer.ui.theme.OrganizerColors) -> Color>(
            "widget_surface" to { it.surface },
            "widget_wash" to { it.surfaceHigh },
            "widget_ink" to { it.ink },
            "widget_soft" to { it.soft },
            "widget_action" to { it.action },
            "widget_on_action" to { it.onAction },
        )
        for ((name, pick) in expected) {
            assertEquals(hex(pick(LightOrganizerColors)), light[name], "claro: $name")
            assertEquals(hex(pick(DarkOrganizerColors)), dark[name], "escuro: $name")
        }
    }

    // --- ícones e prévias ---

    @Test
    fun widgetIcons_existAsVectorDrawables() {
        for (name in listOf("ic_widget_flame", "ic_widget_note", "ic_widget_link", "ic_widget_workout")) {
            val file = res("drawable/$name.xml")
            assertTrue(file.isFile, "falta drawable $name")
            val text = file.readText()
            assertTrue("<vector" in text && "android:strokeWidth=\"1.75\"" in text, "$name: traço de 1,75")
            assertTrue("android:strokeLineCap=\"round\"" in text, "$name: pontas redondas")
        }
    }

    @Test
    fun everyProvider_hasPreviewLayoutAndPreviewImage() {
        val infos = providerInfos()
        assertEquals(5, infos.size)
        for (info in infos) {
            val text = info.readText()
            val layout = Regex("""android:previewLayout="@layout/(\w+)"""").find(text)?.groupValues?.get(1)
            val image = Regex("""android:previewImage="@drawable/(\w+)"""").find(text)?.groupValues?.get(1)
            assertTrue(layout != null && res("layout/$layout.xml").isFile, "${info.name}: previewLayout")
            assertTrue(image != null && res("drawable/$image.xml").isFile, "${info.name}: previewImage")
        }
    }

    @Test
    fun previewLayouts_useColorResourcesNotLiterals() {
        val offenders = widgetLayouts().filter { Regex("""="#[0-9A-Fa-f]{6,8}"""").containsMatchIn(it.readText()) }
        assertEquals(emptyList(), offenders.map { it.name }, "Prévias devem usar @color/widget_*")
    }
}
