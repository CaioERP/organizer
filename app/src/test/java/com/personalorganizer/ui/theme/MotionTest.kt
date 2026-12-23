package com.personalorganizer.ui.theme

import androidx.compose.animation.core.EaseOutCubic
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertSame

class MotionTest {
    @Test
    fun durationsAreTheThreeTokens() {
        assertEquals(120, Motion.SHORT)
        assertEquals(220, Motion.MEDIUM)
        assertEquals(320, Motion.LONG)
    }

    @Test
    fun enterUsesEaseOutCubic() {
        assertSame(EaseOutCubic, Motion.enter)
    }

    @Test
    fun tweenCarriesDurationAndEasing() {
        val spec = Motion.tween<Float>(Motion.MEDIUM)
        assertEquals(Motion.MEDIUM, spec.durationMillis)
        assertSame(Motion.enter, spec.easing)
    }

    /** Durações só pelos tokens: nenhum `tween(` com número literal fora de Motion.kt. */
    @Test
    fun noLiteralTweenDurationOutsideMotion() {
        val roots = listOf(File("app/src/main/java"), File("src/main/java"))
        val srcRoot = roots.firstOrNull { it.isDirectory }
            ?: error("Could not locate main/java directory from ${File(".").absolutePath}")
        val literalTween = Regex("""\btween\(\s*(durationMillis\s*=\s*)?\d""")
        val offenders = srcRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "Motion.kt" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { idx, line ->
                    if (literalTween.containsMatchIn(line)) "${file.name}:${idx + 1}: ${line.trim()}" else null
                }
            }
            .toList()
        assertEquals(emptyList(), offenders, "Use Motion.tween(Motion.SHORT/MEDIUM/LONG)")
    }
}
