package com.personalorganizer.feature.training.session

import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.LastTime
import com.personalorganizer.domain.workout.RecordKind
import com.personalorganizer.domain.workout.SetValues
import java.time.LocalDate
import kotlin.test.assertEquals
import org.junit.Test

class SessionTextTest {
    private val today = LocalDate.of(2026, 12, 24)

    private fun load(grams: Int?, reps: Int?) = SetValues(loadGrams = grams, reps = reps)

    private fun last(vararg sets: SetValues, day: LocalDate = LocalDate.of(2026, 12, 18)) = LastTime(day, sets.toList())

    @Test
    fun setText_loadAndReps() {
        assertEquals("40 kg × 10", setText(ExerciseType.LOAD_REPS, load(40_000, 10)))
        assertEquals("– × 8", setText(ExerciseType.LOAD_REPS, load(null, 8)))
        assertEquals("42,5 kg × –", setText(ExerciseType.LOAD_REPS, load(42_500, null)))
    }

    @Test
    fun setText_bodyweight_omitsEmptyLoad() {
        assertEquals("8 reps", setText(ExerciseType.BODYWEIGHT, load(null, 8)))
        assertEquals("10 kg × 8", setText(ExerciseType.BODYWEIGHT, load(10_000, 8)))
        assertEquals("–", setText(ExerciseType.BODYWEIGHT, SetValues()))
    }

    @Test
    fun setText_timeAndCardio() {
        assertEquals("45 s", setText(ExerciseType.TIME, SetValues(seconds = 45)))
        assertEquals("20min, 3,2 km", setText(ExerciseType.CARDIO, SetValues(seconds = 1_200, distanceMeters = 3_200)))
        assertEquals("3,25 km", setText(ExerciseType.CARDIO, SetValues(distanceMeters = 3_250)))
        assertEquals("–", setText(ExerciseType.CARDIO, SetValues()))
    }

    @Test
    fun description_followsTheTable() {
        assertEquals(
            "Série 3, 40 quilos, 10 repetições, não confirmada",
            setDescription("Série 3", ExerciseType.LOAD_REPS, load(40_000, 10), confirmed = false, record = null),
        )
        assertEquals(
            "Aquecimento 1, 20 quilos, 12 repetições, confirmada",
            setDescription("Aquecimento 1", ExerciseType.LOAD_REPS, load(20_000, 12), confirmed = true, record = null),
        )
        assertEquals(
            "Série 1, 42,5 quilos, 8 repetições, confirmada, recorde de carga",
            setDescription("Série 1", ExerciseType.LOAD_REPS, load(42_500, 8), confirmed = true, record = RecordKind.LOAD),
        )
    }

    @Test
    fun description_singularAndMissingValues() {
        assertEquals(
            "Série 1, 1 quilo, 1 repetição, não confirmada",
            setDescription("Série 1", ExerciseType.LOAD_REPS, load(1_000, 1), confirmed = false, record = null),
        )
        assertEquals(
            "Série 1, sem carga, sem repetições, não confirmada",
            setDescription("Série 1", ExerciseType.LOAD_REPS, SetValues(), confirmed = false, record = null),
        )
        assertEquals(
            "Série 1, 10 repetições, confirmada, recorde de repetições",
            setDescription("Série 1", ExerciseType.BODYWEIGHT, load(null, 10), confirmed = true, record = RecordKind.REPS),
        )
    }

    @Test
    fun description_timeAndCardio() {
        assertEquals(
            "Série 1, 1 minuto e 5 segundos, confirmada, recorde de tempo",
            setDescription("Série 1", ExerciseType.TIME, SetValues(seconds = 65), confirmed = true, record = RecordKind.TIME),
        )
        assertEquals(
            "Série 1, 20 minutos, 3,2 quilômetros, confirmada, recorde de distância",
            setDescription(
                "Série 1",
                ExerciseType.CARDIO,
                SetValues(seconds = 1_200, distanceMeters = 3_200),
                confirmed = true,
                record = RecordKind.DISTANCE,
            ),
        )
    }

    @Test
    fun lastTime_sameLoad_listsReps() {
        assertEquals(
            "Última vez (18/12): 40 kg × 10, 10, 8",
            lastTimeText(last(load(40_000, 10), load(40_000, 10), load(40_000, 8)), ExerciseType.LOAD_REPS, today),
        )
    }

    @Test
    fun lastTime_differentLoads_listsEachSet() {
        assertEquals(
            "Última vez (18/12): 40 kg × 10, 42,5 kg × 8",
            lastTimeText(last(load(40_000, 10), load(42_500, 8)), ExerciseType.LOAD_REPS, today),
        )
    }

    @Test
    fun lastTime_anotherYear_showsIt() {
        assertEquals(
            "Última vez (18/12/2025): 40 kg × 10",
            lastTimeText(last(load(40_000, 10), day = LocalDate.of(2025, 12, 18)), ExerciseType.LOAD_REPS, today),
        )
    }

    @Test
    fun lastTime_withoutHistory() {
        assertEquals("Primeira vez neste exercício", lastTimeText(null, ExerciseType.LOAD_REPS, today))
    }

    @Test
    fun lastTime_otherTypes() {
        assertEquals(
            "Última vez (18/12): 10, 8 reps",
            lastTimeText(last(load(null, 10), load(null, 8)), ExerciseType.BODYWEIGHT, today),
        )
        assertEquals(
            "Última vez (18/12): 45 s, 1min",
            lastTimeText(last(SetValues(seconds = 45), SetValues(seconds = 60)), ExerciseType.TIME, today),
        )
    }

    @Test
    fun timedAndCardioHelpers() {
        assertEquals("45 s", timedTargetText(45))
        assertEquals("1min30", timedTargetText(90))
        assertEquals("1:30", stopwatchClockText(90))
        assertEquals("24:00:00", stopwatchClockText(86_400))
        assertEquals("3,2", distanceInputText(3_200))
        assertEquals("3,25", distanceInputText(3_250))
        assertEquals("minutos, vazios", minutesFieldDescription(""))
        assertEquals("minutos, 1 minuto", minutesFieldDescription("1"))
        assertEquals("segundos, 30 segundos", secondsFieldDescription("30"))
        assertEquals("distância, vazia", distanceFieldDescription(""))
        assertEquals("distância, 3,2 quilômetros", distanceFieldDescription("3.2"))
    }
}
