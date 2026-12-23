package com.personalorganizer.ui

import org.junit.Test
import java.io.File
import kotlin.test.assertEquals

/** Garante que raios e espaçamentos do código de produção seguem os tokens do tema. */
class DesignTokensSourceTest {
    private val allowedRadii = setOf(8, 16, 28)
    private val radiusRegex = Regex("""RoundedCornerShape\(\s*(\d+)\.dp""")
    private val offGridSpacingRegex = Regex("""(padding|spacedBy)\([^)]*\b(6|7|9|10|13|14|18|22)\.dp""")

    private fun productionSources(): List<File> {
        val roots = listOf(File("app/src/main/java"), File("src/main/java"))
        val srcRoot = roots.firstOrNull { it.isDirectory }
            ?: error("Could not locate main/java directory from ${File(".").absolutePath}")
        return srcRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    @Test
    fun noOffGridRadius() {
        val offenders = productionSources().flatMap { file ->
            file.readLines().mapIndexedNotNull { idx, line ->
                val bad = radiusRegex.findAll(line).any { it.groupValues[1].toInt() !in allowedRadii }
                if (bad) "${file.name}:${idx + 1}: ${line.trim()}" else null
            }
        }
        assertEquals(emptyList(), offenders, "Raios fora de 8/16/28 dp; use MaterialTheme.shapes")
    }

    @Test
    fun noOffGridSpacing() {
        val offenders = productionSources().flatMap { file ->
            file.readLines().mapIndexedNotNull { idx, line ->
                if (offGridSpacingRegex.containsMatchIn(line)) "${file.name}:${idx + 1}: ${line.trim()}" else null
            }
        }
        assertEquals(emptyList(), offenders, "Espaçamentos fora da grade 4/8/12/16/24/32/48; use Space")
    }
}
