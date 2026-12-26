package com.personalorganizer.domain.workout

import com.personalorganizer.domain.workout.BodyMetric.ARM
import com.personalorganizer.domain.workout.BodyMetric.CHEST
import com.personalorganizer.domain.workout.BodyMetric.THIGH
import com.personalorganizer.domain.workout.BodyMetric.WAIST
import com.personalorganizer.domain.workout.BodyMetric.WEIGHT
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MeasurementsTest {
    @Test
    fun parse_commaAndDot() {
        assertEquals(82_500, parseMeasurement(WEIGHT, "82,5"))
        assertEquals(82_500, parseMeasurement(WEIGHT, " 82.5 "))
        assertEquals(82_000, parseMeasurement(WEIGHT, "82"))
        assertEquals(82_000, parseMeasurement(WEIGHT, "82,"))
        assertEquals(825, parseMeasurement(WAIST, "82,5"))
        assertEquals(350, parseMeasurement(ARM, "35"))
    }

    @Test
    fun parse_outOfRange_isNull() {
        assertNull(parseMeasurement(WEIGHT, "19,9"))
        assertNull(parseMeasurement(WEIGHT, "400,1"))
        assertEquals(20_000, parseMeasurement(WEIGHT, "20"))
        assertEquals(400_000, parseMeasurement(WEIGHT, "400"))
        for (metric in listOf(WAIST, ARM, CHEST, THIGH)) {
            assertNull(parseMeasurement(metric, "9"), metric.name)
            assertNull(parseMeasurement(metric, "301"), metric.name)
            assertEquals(100, parseMeasurement(metric, "10"), metric.name)
            assertEquals(3_000, parseMeasurement(metric, "300"), metric.name)
        }
    }

    @Test
    fun parse_invalidText_isNull() {
        for (text in listOf("", " ", ",", "abc", "82kg", "-82", "+82", "8e1", "82,5,1", "1 000", "9".repeat(40))) {
            assertNull(parseMeasurement(WEIGHT, text), text)
        }
    }

    @Test
    fun parse_twoDecimals_isRounded() {
        assertEquals(82_500, parseMeasurement(WEIGHT, "82,46"))
        assertEquals(82_400, parseMeasurement(WEIGHT, "82,44"))
        assertEquals(915, parseMeasurement(WAIST, "91,45"))
    }

    @Test
    fun format_dropsZeroDecimal() {
        assertEquals("82,5 kg", formatMeasurement(WEIGHT, 82_500))
        assertEquals("80 kg", formatMeasurement(WEIGHT, 80_000))
        assertEquals("100 kg", formatMeasurement(WEIGHT, 100_000))
        assertEquals("91 cm", formatMeasurement(WAIST, 910))
        assertEquals("91,5 cm", formatMeasurement(THIGH, 915))
        assertEquals("100 cm", formatMeasurement(CHEST, 1_000))
    }
}
