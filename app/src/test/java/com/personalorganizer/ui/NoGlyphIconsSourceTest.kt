package com.personalorganizer.ui

import org.junit.Test
import java.io.File
import kotlin.test.assertEquals

/** Ícones são vetores de `OrganizerIcons`; nenhum glifo de texto faz papel de ícone. */
class NoGlyphIconsSourceTest {
    private val glyphLiteral = Regex("\"(←|‹|›|✕|×|⋮|⋯|⚙|⏭|⏰|✓|○|▾|▸|★|☰|→|↑|↓|\\+)\"")

    @Test
    fun noGlyphIconsInFeatureOrUiSources() {
        val roots = listOf(File("app/src/main/java"), File("src/main/java"))
        val srcRoot = roots.firstOrNull { it.isDirectory }
            ?: error("Could not locate main/java directory from ${File(".").absolutePath}")

        val offenders = srcRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter {
                val p = it.invariantSeparatorsPath
                p.contains("/feature/") || p.contains("/ui/")
            }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { idx, line ->
                    if (glyphLiteral.containsMatchIn(line)) "${file.name}:${idx + 1}: ${line.trim()}" else null
                }
            }
            .toList()
        assertEquals(emptyList(), offenders, "Glifos de texto usados como ícone; use OrganizerIcons")
    }
}
