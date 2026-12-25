package com.personalorganizer.feature.training.evolution

import com.personalorganizer.domain.workout.ChartMeasure
import com.personalorganizer.domain.workout.ChartPoint
import com.personalorganizer.domain.workout.ChartSeries
import com.personalorganizer.domain.workout.ExerciseHistory
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SetOnDay
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.chartSeries
import com.personalorganizer.ui.common.LinePoint
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EvolutionTextTest {
    private val today = LocalDate.of(2026, 12, 24)

    @Test
    fun description_severalWorkouts() {
        val points = listOf(
            ChartPoint(1L, LocalDate.of(2026, 10, 2), 35_000),
            ChartPoint(2L, LocalDate.of(2026, 10, 10), 37_500),
            ChartPoint(3L, LocalDate.of(2026, 10, 18), 37_500),
            ChartPoint(4L, LocalDate.of(2026, 10, 25), 40_000),
            ChartPoint(5L, LocalDate.of(2026, 11, 2), 40_000),
            ChartPoint(6L, LocalDate.of(2026, 11, 9), 42_500),
            ChartPoint(7L, LocalDate.of(2026, 11, 16), 42_500),
            ChartPoint(8L, LocalDate.of(2026, 11, 23), 42_500),
            ChartPoint(9L, LocalDate.of(2026, 12, 1), 42_500),
            ChartPoint(10L, LocalDate.of(2026, 12, 6), 45_000),
            ChartPoint(11L, LocalDate.of(2026, 12, 12), 45_000),
            ChartPoint(12L, LocalDate.of(2026, 12, 18), 40_000),
        )
        val series = ChartSeries(ChartMeasure.LOAD, points, recordIndex = 10)

        assertEquals(
            "Maior carga por treino. De 35 kg em outubro a 45 kg em dezembro, 12 treinos. Recorde 45 kg em 12/12. Último, 40 kg.",
            chartDescription(series, today),
        )
    }

    @Test
    fun description_bestOfLastMonthIsNotRecord() {
        val series = ChartSeries(
            measure = ChartMeasure.LOAD,
            points = listOf(
                ChartPoint(1L, LocalDate.of(2026, 10, 5), 35_000),
                ChartPoint(2L, LocalDate.of(2026, 11, 10), 50_000),
                ChartPoint(3L, LocalDate.of(2026, 12, 5), 42_500),
                ChartPoint(4L, LocalDate.of(2026, 12, 18), 40_000),
            ),
            recordIndex = 1,
        )

        assertEquals(
            "Maior carga por treino. De 35 kg em outubro a 42,5 kg em dezembro, 4 treinos. Recorde 50 kg em 10/11. Último, 40 kg.",
            chartDescription(series, today),
        )
    }

    @Test
    fun description_sameMonth_usesLastDayValue() {
        val series = ChartSeries(
            measure = ChartMeasure.LOAD,
            points = listOf(
                ChartPoint(1L, LocalDate.of(2026, 12, 2), 35_000),
                ChartPoint(2L, LocalDate.of(2026, 12, 10), 45_000),
                ChartPoint(3L, LocalDate.of(2026, 12, 18), 40_000),
            ),
            recordIndex = 1,
        )

        assertEquals(
            "Maior carga por treino. De 35 kg em 02/12 a 40 kg em 18/12, 3 treinos. Recorde 45 kg em 10/12. Último, 40 kg.",
            chartDescription(series, today),
        )
    }

    @Test
    fun description_oneWorkout() {
        val series = ChartSeries(
            measure = ChartMeasure.LOAD,
            points = listOf(ChartPoint(1L, LocalDate.of(2026, 12, 12), 40_000)),
            recordIndex = 0,
        )

        assertEquals(
            "Maior carga por treino. 40 kg em 12/12, 1 treino. Faça mais um treino para ver a evolução.",
            chartDescription(series, today),
        )
    }

    @Test
    fun description_differentYears_includesYear() {
        val series = ChartSeries(
            measure = ChartMeasure.LOAD,
            points = listOf(
                ChartPoint(1L, LocalDate.of(2025, 10, 5), 35_000),
                ChartPoint(2L, LocalDate.of(2025, 11, 10), 47_500),
                ChartPoint(3L, LocalDate.of(2026, 12, 12), 45_000),
            ),
            recordIndex = 1,
        )

        val text = chartDescription(series, today)
        assertTrue("outubro de 2025" in text, text)
        assertTrue("dezembro de 2026" in text, text)
        assertTrue("10/11/2025" in text, text)
    }

    @Test
    fun mergeChartSeriesByDay_mergesSameDayWorkoutsAndUpdatesRecordIndex() {
        val day1 = LocalDate.of(2026, 12, 10)
        val day2 = LocalDate.of(2026, 12, 12)
        val day3 = LocalDate.of(2026, 12, 15)
        val history = ExerciseHistory(
            exerciseId = 1L,
            name = "Supino",
            muscle = MuscleGroup.CHEST,
            type = ExerciseType.LOAD_REPS,
            sets = listOf(
                SetOnDay(1L, day1, 1L, false, SetValues(loadGrams = 40_000, reps = 8)),
                SetOnDay(2L, day2, 2L, false, SetValues(loadGrams = 45_000, reps = 5)),
                SetOnDay(3L, day2, 3L, false, SetValues(loadGrams = 45_000, reps = 8)),
                SetOnDay(4L, day3, 4L, false, SetValues(loadGrams = 42_500, reps = 8)),
            ),
        )
        val series = chartSeries(history).single()
        val merged = mergeChartSeriesByDay(series)

        assertEquals(
            listOf(
                LinePoint(day1, 40f),
                LinePoint(day2, 45f),
                LinePoint(day3, 42.5f),
            ),
            merged.points,
        )
        assertEquals(1, merged.recordIndex)
    }

    @Test
    fun formatting_loadDecimalsDistanceAndEstimatedMax() {
        val loadFmt = formatChartMeasureValue(ChartMeasure.LOAD)
        assertEquals("40 kg", loadFmt(40f))
        assertEquals("42,5 kg", loadFmt(42.5f))
        assertEquals("42,25 kg", loadFmt(42.25f))

        val distFmt = formatChartMeasureValue(ChartMeasure.DISTANCE)
        assertEquals("3,2 km", distFmt(3.2f))
        assertEquals("5 km", distFmt(5f))

        assertEquals("53,33 kg", formatEstimatedMaxKg(53_333))
        assertEquals("42,5 kg", formatEstimatedMaxKg(42_500))
        assertEquals("40 kg", formatEstimatedMaxKg(40_000))
    }
}
