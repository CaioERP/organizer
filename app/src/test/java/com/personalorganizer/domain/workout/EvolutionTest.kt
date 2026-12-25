package com.personalorganizer.domain.workout

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EvolutionTest {
    private val sunday = LocalDate.of(2026, 12, 20)

    /** Uma série no treino [session], que é o do dia `domingo + session - 1`. */
    private fun set(
        session: Long,
        load: Int? = null,
        reps: Int? = null,
        seconds: Int? = null,
        distance: Int? = null,
        warmup: Boolean = false,
    ) = SetOnDay(
        sessionId = session,
        day = sunday.plusDays(session - 1),
        startedAt = session,
        warmup = warmup,
        values = SetValues(load, reps, seconds, distance),
    )

    private fun history(type: ExerciseType, vararg sets: SetOnDay) =
        ExerciseHistory(1, "Exercício", MuscleGroup.CHEST, type, sets.toList())

    private fun values(series: ChartSeries) = series.points.map { it.value }

    @Test
    fun load_seriesIsHighestPerWorkout() {
        val series = chartSeries(
            history(
                ExerciseType.LOAD_REPS,
                set(1, load = 40_000, reps = 10),
                set(1, load = 45_000, reps = 6),
                set(2, load = 42_500, reps = 8),
            ),
        ).single()

        assertEquals(ChartMeasure.LOAD, series.measure)
        assertEquals(listOf(45_000, 42_500), values(series))
        assertEquals(listOf(1L, 2L), series.points.map { it.sessionId })
        assertEquals(listOf(sunday, sunday.plusDays(1)), series.points.map { it.day })
        assertEquals(0, series.recordIndex)
    }

    @Test
    fun bodyweight_withoutLoad_usesReps() {
        val series = chartSeries(
            history(ExerciseType.BODYWEIGHT, set(1, reps = 8), set(1, load = 0, reps = 9), set(2, reps = 12)),
        ).single()

        assertEquals(ChartMeasure.REPS, series.measure)
        assertEquals(listOf(9, 12), values(series))
        assertEquals(1, series.recordIndex)
    }

    @Test
    fun bodyweight_withSomeLoad_usesExtraLoad() {
        val series = chartSeries(
            history(ExerciseType.BODYWEIGHT, set(1, reps = 12), set(2, load = 5_000, reps = 6)),
        ).single()

        assertEquals(ChartMeasure.EXTRA_LOAD, series.measure)
        // Sem carga extra é zero de carga extra, não falta de dado.
        assertEquals(listOf(0, 5_000), values(series))
        assertEquals(1, series.recordIndex)
    }

    @Test
    fun cardio_missingDistance_isGapNotZero() {
        val (distance, time) = chartSeries(
            history(
                ExerciseType.CARDIO,
                set(1, seconds = 600, distance = 2_000),
                set(2, seconds = 900),
                set(3, seconds = 500, distance = 2_500),
            ),
        )

        assertEquals(ChartMeasure.DISTANCE, distance.measure)
        assertEquals(listOf(2_000, null, 2_500), values(distance))
        assertEquals(2, distance.recordIndex)
        assertEquals(ChartMeasure.TIME, time.measure)
        assertEquals(listOf(600, 900, 500), values(time))
        assertEquals(1, time.recordIndex)
    }

    @Test
    fun cardio_onlyTime_hasOneSeries() {
        val series = chartSeries(history(ExerciseType.CARDIO, set(1, seconds = 600), set(2, seconds = 700))).single()

        assertEquals(ChartMeasure.TIME, series.measure)
        assertEquals(listOf(600, 700), values(series))
    }

    @Test
    fun warmup_isIgnoredEverywhere() {
        val sets = arrayOf(
            set(1, load = 100_000, reps = 12, warmup = true),
            set(2, load = 40_000, reps = 8),
        )
        val history = history(ExerciseType.LOAD_REPS, *sets)

        val series = chartSeries(history).single()
        assertEquals(listOf(40_000), values(series))
        assertEquals(listOf(2L), series.points.map { it.sessionId })
        assertEquals(sets[1], recordSet(ExerciseType.LOAD_REPS, history.sets))
        assertEquals(estimatedMaxGrams(40_000, 8), bestEstimatedMax(history))
        assertEquals(
            mapOf(MuscleGroup.CHEST to 1),
            setsByMuscle(sets.map { MuscleGroup.CHEST to it }, sunday),
        )
        assertNull(recordSet(ExerciseType.LOAD_REPS, listOf(sets[0])))
        assertEquals(emptyList(), chartSeries(history(ExerciseType.LOAD_REPS, sets[0])))
    }

    @Test
    fun record_sameLoad_moreRepsWins() {
        val best = set(2, load = 40_000, reps = 10)
        val sets = listOf(set(1, load = 40_000, reps = 8), best, set(3, load = 35_000, reps = 15))

        assertEquals(best, recordSet(ExerciseType.LOAD_REPS, sets))
        assertEquals(
            1,
            chartSeries(history(ExerciseType.LOAD_REPS, *sets.toTypedArray())).single().recordIndex,
        )
    }

    @Test
    fun record_tie_keepsFirstDay() {
        val first = set(1, load = 40_000, reps = 8)
        val later = set(2, load = 40_000, reps = 8)

        assertEquals(first, recordSet(ExerciseType.LOAD_REPS, listOf(later, first)))
        assertEquals(0, chartSeries(history(ExerciseType.LOAD_REPS, first, later)).single().recordIndex)
    }

    @Test
    fun record_cardio_isFarthest_andTimeIsAskedAsTime() {
        val farthest = set(1, seconds = 600, distance = 3_000)
        val longest = set(2, seconds = 900, distance = 2_000)

        assertEquals(farthest, recordSet(ExerciseType.CARDIO, listOf(farthest, longest)))
        assertEquals(longest, recordSet(ExerciseType.TIME, listOf(farthest, longest)))
        val short = set(1, seconds = 60)
        val long = set(2, seconds = 90)
        assertEquals(long, recordSet(ExerciseType.CARDIO, listOf(short, long)))
    }

    @Test
    fun epley_40kgx10() {
        assertEquals(53_333, estimatedMaxGrams(40_000, 10))
        assertEquals(
            53_333,
            bestEstimatedMax(history(ExerciseType.LOAD_REPS, set(1, 40_000, 10), set(2, 45_000, 2))),
        )
        assertNull(bestEstimatedMax(history(ExerciseType.BODYWEIGHT, set(1, 40_000, 10))))
    }

    @Test
    fun epley_1rep_isTheLoad() {
        assertEquals(40_000, estimatedMaxGrams(40_000, 1))
        assertNull(estimatedMaxGrams(0, 5))
        assertNull(estimatedMaxGrams(40_000, 0))
    }

    @Test
    fun epley_13reps_isNull() {
        assertNull(estimatedMaxGrams(40_000, 13))
        assertEquals(56_000, estimatedMaxGrams(40_000, 12))
    }

    @Test
    fun week_startsSunday() {
        val sets = listOf(-1L, 0L, 6L, 7L).map { offset ->
            MuscleGroup.BACK to set(1).copy(day = sunday.plusDays(offset))
        }

        assertEquals(mapOf(MuscleGroup.BACK to 2), setsByMuscle(sets, sunday))
    }

    @Test
    fun week_countsByMuscle() {
        val sets = listOf(
            MuscleGroup.CHEST to set(1),
            MuscleGroup.CHEST to set(2),
            MuscleGroup.BACK to set(2),
            MuscleGroup.ABS to set(3, warmup = true),
        )

        assertEquals(mapOf(MuscleGroup.CHEST to 2, MuscleGroup.BACK to 1), setsByMuscle(sets, sunday))
    }
}
