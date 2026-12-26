package com.personalorganizer.ui.common

import org.junit.Test
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LineChartGeometryTest {

    private val start: LocalDate = LocalDate.of(2026, 10, 1)

    private fun points(vararg values: Float?): List<LinePoint> =
        values.mapIndexed { index, value -> LinePoint(start.plusDays(index.toLong()), value) }

    private fun oneDecimal(value: Float) = String.format(Locale.ROOT, "%.1f", value)

    private fun assertRound(ticks: List<Float>) {
        assertTrue(ticks.size in 3..4, "quantidade: $ticks")
        // Pela escrita decimal, para a imprecisão do Float não entrar na conta.
        val exact = ticks.map { it.toString().toDouble() }
        val step = exact[1] - exact[0]
        val mantissa = step / Math.pow(10.0, Math.floor(Math.log10(step) + 1e-6))
        assertTrue(listOf(1.0, 2.0, 2.5, 5.0).any { abs(it - mantissa) < 1e-3 }, "passo $step em $ticks")
        exact.zipWithNext().forEach { (a, b) -> assertEquals(step, b - a, step * 1e-3) }
    }

    @Test
    fun ticks_35to45() {
        assertEquals(listOf(35f, 40f, 45f), axisTicks(listOf(35f, 37.5f, 45f, 40f)))
    }

    @Test
    fun ticks_equalValues_haveRoom() {
        listOf(40f, 37f, 40.5f, 42.5f, 1000f).forEach { value ->
            val ticks = axisTicks(listOf(value, value, value))
            assertRound(ticks)
            assertEquals(3, ticks.size, "$ticks")
            assertEquals(value, ticks[1], "linha no meio: $ticks")
        }
        assertEquals(axisTicks(listOf(40f)), axisTicks(listOf(40f, 40f)))
    }

    @Test
    fun ticks_equalBrokenValues_keepRoomAndDistinctLabels() {
        listOf(82.33f, 53.333f, 82.35f, 40.1f).forEach { value ->
            val ticks = axisTicks(listOf(value, value, value))
            assertRound(ticks)
            assertEquals(3, ticks.size, "$ticks")
            assertTrue(ticks.first() < value && value < ticks.last(), "cobre $value: $ticks")
            assertTrue((ticks.last() - ticks.first()) >= value * 0.04f, "folga ~5% para $value: $ticks")
            assertEquals(3, ticks.map(::oneDecimal).toSet().size, "rótulos distintos (1 casa): $ticks")
            assertEquals(3, ticks.map { it.roundToInt() }.toSet().size, "rótulos distintos (inteiros): $ticks")
        }
    }

    @Test
    fun ticks_smallRange_neverRepeatLabels() {
        val ticks = axisTicks(listOf(40f, 40.5f))
        assertRound(ticks)
        assertEquals(ticks.size, ticks.map(::oneDecimal).toSet().size, "$ticks")
        assertTrue(ticks.first() <= 40f && ticks.last() >= 40.5f)
    }

    @Test
    fun ticks_integerValues_stayIntegers() {
        listOf(listOf(8f, 9f), listOf(1f), listOf(0f, 10f), listOf(3f, 4f, 5f)).forEach { values ->
            val ticks = axisTicks(values)
            assertRound(ticks)
            ticks.forEach { assertEquals(0f, it % 1f, "$values -> $ticks") }
        }
    }

    @Test
    fun ticks_neverNegative() {
        listOf(listOf(0f), listOf(0f, 0f), listOf(0.5f), listOf(0f, 1f), listOf(1f, 100f), listOf(-3f, 5f))
            .forEach { values ->
                val ticks = axisTicks(values)
                assertRound(ticks)
                assertTrue(ticks.first() >= 0f, "$values -> $ticks")
                assertTrue(ticks.last() >= values.max(), "$values -> $ticks")
            }
    }

    @Test
    fun ticks_extremeRanges_coverAndStayDistinct() {
        listOf(
            listOf(0.0001f, 0.0002f),
            listOf(0f, 3_000_000f),
            listOf(1_000_000_000f, 1_000_000_064f),
            listOf(123_456_789f),
            listOf(99.99f, 100f),
        ).forEach { values ->
            val ticks = axisTicks(values)
            assertTrue(ticks.size in 3..4, "$values -> $ticks")
            assertEquals(ticks.size, ticks.toSet().size, "$values -> $ticks")
            assertTrue(ticks.first() <= values.min() && ticks.last() >= values.max(), "$values -> $ticks")
        }
    }

    @Test
    fun ticks_noValues_areEmpty() {
        assertEquals(emptyList(), axisTicks(emptyList()))
        assertEquals(emptyList(), axisTicks(listOf(Float.NaN, Float.POSITIVE_INFINITY)))
    }

    @Test
    fun x_isProportionalToDate() {
        val last = start.plusDays(100)
        assertEquals(0f, xFraction(start, start, last))
        assertEquals(0.1f, xFraction(start.plusDays(10), start, last), 1e-6f)
        assertEquals(1f, xFraction(last, start, last))
    }

    @Test
    fun x_singleDay_isCentered() {
        assertEquals(0.5f, xFraction(start, start, start))
    }

    @Test
    fun segments_breakOnMissing() {
        assertEquals(listOf(listOf(0, 1), listOf(3, 4)), segments(points(1f, 2f, null, 4f, 5f)))
        assertEquals(listOf(listOf(0), listOf(3)), segments(points(1f, Float.NaN, Float.POSITIVE_INFINITY, 4f)))
        assertEquals(emptyList(), segments(points(null, Float.NaN, Float.NEGATIVE_INFINITY)))
    }

    @Test
    fun visibleDots_ignoreNonFiniteValues() {
        val data = points(1f, Float.NaN, Float.POSITIVE_INFINITY)
        assertEquals(setOf(0), visibleDots(data, recordIndex = 1))
    }

    @Test
    fun segment_ofOnePoint_isStillDrawn() {
        val data = points(null, 2f, null, 4f, 5f)
        assertEquals(listOf(listOf(1), listOf(3, 4)), segments(data))

        // Muitos pontos: o isolado não tem linha, então o ponto precisa continuar lá.
        val many = points(*Array(40) { if (it == 9 || it == 11) null else it.toFloat() })
        assertTrue(10 in visibleDots(many, recordIndex = null))
    }

    @Test
    fun dots_over30_keepRecordAndLast() {
        val thirty = points(*Array(30) { it.toFloat() })
        assertEquals((0..29).toSet(), visibleDots(thirty, recordIndex = 5))

        val many = points(*Array(31) { it.toFloat() })
        assertEquals(setOf(5, 30), visibleDots(many, recordIndex = 5))
        assertEquals(setOf(30), visibleDots(many, recordIndex = null))

        val trailingGap = points(*Array(33) { if (it == 32) null else it.toFloat() })
        assertEquals(setOf(31), visibleDots(trailingGap, recordIndex = 32))
    }

    @Test
    fun timeAxisTicks_roundsToTimeUnits() {
        assertEquals(
            listOf(1200f, 1800f, 2400f, 3000f),
            axisTicks(listOf(1200f, 3000f), AxisScale.TIME_SECONDS),
        )
        assertEquals(
            listOf(1200f, 1500f, 1800f),
            axisTicks(listOf(1200f, 1800f), AxisScale.TIME_SECONDS),
        )
        assertEquals(
            listOf(1140f, 1200f, 1260f),
            axisTicks(listOf(1200f), AxisScale.TIME_SECONDS),
        )
        assertEquals(
            listOf(44f, 45f, 46f),
            axisTicks(listOf(45f), AxisScale.TIME_SECONDS),
        )
        assertEquals(
            listOf(30f, 60f, 90f),
            axisTicks(listOf(30f, 90f), AxisScale.TIME_SECONDS),
        )
        assertEquals(
            listOf(0f, 1f, 2f),
            axisTicks(listOf(0f, 1f), AxisScale.TIME_SECONDS),
        )
        assertEquals(
            listOf(36_000f, 54_000f, 72_000f),
            axisTicks(listOf(36_000f, 72_000f), AxisScale.TIME_SECONDS),
        )
        assertEquals(
            listOf(36_000f, 72_000f, 108_000f, 144_000f),
            axisTicks(listOf(36_000f, 144_000f), AxisScale.TIME_SECONDS),
        )
    }
}
