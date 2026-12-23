package com.personalorganizer.ui

import org.junit.Test
import java.io.File
import kotlin.test.assertEquals

/** Nenhum controle fixa altura abaixo de 48 dp: o alvo de toque mínimo vale para botões e segmentos. */
class TouchTargetSourceTest {
    private val smallHeight = Regex("""\.(height|heightIn\(min =|defaultMinSize\(minHeight =)\s*\(?\s*(\d+)\.dp""")

    @Test
    fun noFixedHeightBelow48dp() {
        val roots = listOf(File("app/src/main/java"), File("src/main/java"))
        val srcRoot = roots.firstOrNull { it.isDirectory }
            ?: error("Could not locate main/java directory from ${File(".").absolutePath}")

        val offenders = srcRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter {
                val p = it.invariantSeparatorsPath
                p.contains("/feature/") || p.contains("/ui/common/")
            }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { idx, line ->
                    val hit = smallHeight.find(line)?.groupValues?.get(2)?.toInt()
                    if (hit != null && hit in 36..47) "${file.name}:${idx + 1}: ${line.trim()}" else null
                }
            }
            .toList()
        assertEquals(emptyList(), offenders, "Altura de controle entre 36 e 47 dp; use 48 dp no mínimo")
    }
}
