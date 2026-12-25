package com.personalorganizer.domain.workout

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionRulesTest {
    private val day = LocalDate.of(2026, 12, 18)

    private fun set(
        id: Long,
        load: Int? = 40_000,
        reps: Int? = 10,
        done: Boolean = false,
        warmup: Boolean = false,
    ) = SessionSet(
        id = id,
        warmup = warmup,
        values = SetValues(loadGrams = load, reps = reps),
        stopwatchStartedAt = null,
        confirmedAt = if (done) id else null,
        round = 0,
    )

    private fun exercise(
        id: Long,
        sets: List<SessionSet>,
        superset: Boolean = false,
        rest: Int = 90,
        firstRound: Int = 0,
        lastTime: List<SetValues>? = null,
        best: ExerciseBest? = null,
        type: ExerciseType = ExerciseType.LOAD_REPS,
    ) = SessionExercise(
        id = id,
        exerciseId = id,
        name = "Ex $id",
        muscle = MuscleGroup.CHEST,
        type = type,
        equipment = Equipment.BARBELL,
        loadStepGrams = 2_500,
        note = null,
        repsMin = 8,
        repsMax = 12,
        targetSeconds = null,
        restSeconds = rest,
        supersetWithNext = superset,
        sets = numbered(sets, firstRound),
        lastTime = lastTime?.let { LastTime(day, it) },
        best = best,
    )

    /** As rodadas como o repositório as numera: por tipo, a partir de [firstRound] nas séries de trabalho. */
    private fun numbered(sets: List<SessionSet>, firstRound: Int): List<SessionSet> {
        val (warmups, work) = sets.partition { it.warmup }
        return warmups.mapIndexed { index, set -> set.copy(round = index) } +
            work.mapIndexed { index, set -> set.copy(round = firstRound + index) }
    }

    private fun session(vararg exercises: SessionExercise, lastActivityAt: Long = 0) = WorkoutSession(
        id = 1,
        workoutId = null,
        name = "Treino",
        day = day,
        startedAt = 0,
        endedAt = null,
        lastActivityAt = lastActivityAt,
        exercises = exercises.toList(),
    )

    private fun values(load: Int, reps: Int) = SetValues(loadGrams = load, reps = reps)

    private fun best(load: Int = 40_000, reps: Int = 10) = ExerciseBest(load, reps, 0, 0)

    @Test
    fun superset_pairsByRound_notByIndex_withDifferentWarmups() {
        val a = exercise(
            1,
            listOf(set(1, warmup = true, done = true), set(2, warmup = true), set(3, done = true), set(4), set(5)),
            superset = true,
        )
        val c = exercise(2, listOf(set(6, done = true), set(7)), firstRound = 1)
        val s = session(a, c)

        // A série 6 é a segunda rodada: a parceira é a 4, ainda pendente.
        assertNull(restAfter(s, 6))
        assertEquals(4L, nextSetId(s, 6))
        // Do aquecimento pendente para as séries, a rodada 1 vem antes da 2.
        assertEquals(4L, nextSetId(s, 2))
    }

    @Test
    fun next_alternatesSuperset() {
        val s = session(
            exercise(1, listOf(set(11, done = true), set(12)), superset = true),
            exercise(2, listOf(set(21), set(22))),
        )
        assertEquals(21L, nextSetId(s, 11))
        val afterB = session(
            exercise(1, listOf(set(11, done = true), set(12)), superset = true),
            exercise(2, listOf(set(21, done = true), set(22))),
        )
        assertEquals(12L, nextSetId(afterB, 21))
        assertEquals(12L, nextSetId(afterB, null))
    }

    @Test
    fun next_wrapsToEarlierPending() {
        val s = session(
            exercise(1, listOf(set(11))),
            exercise(2, listOf(set(21, done = true))),
        )
        assertEquals(11L, nextSetId(s, 21))
        val later = session(
            exercise(1, listOf(set(11))),
            exercise(2, listOf(set(21, done = true))),
            exercise(3, listOf(set(31))),
        )
        assertEquals(31L, nextSetId(later, 21))
    }

    @Test
    fun next_allDone_isNull() {
        val s = session(exercise(1, listOf(set(11, done = true))))
        assertNull(nextSetId(s, 11))
        assertNull(nextSetId(s, null))
    }

    @Test
    fun rest_firstHalfOfPair_isNull() {
        val s = session(
            exercise(1, listOf(set(11)), superset = true),
            exercise(2, listOf(set(21))),
        )
        assertNull(restAfter(s, 11))
        assertNull(restAfter(s, 21))
    }

    @Test
    fun rest_secondHalf_inAnyOrder_startsOnce() {
        val aDone = session(
            exercise(1, listOf(set(11, done = true)), superset = true, rest = 30),
            exercise(2, listOf(set(21)), rest = 60),
        )
        assertEquals(60, restAfter(aDone, 21))
        val bDone = session(
            exercise(1, listOf(set(11)), superset = true, rest = 30),
            exercise(2, listOf(set(21, done = true)), rest = 60),
        )
        assertEquals(60, restAfter(bDone, 11))
    }

    @Test
    fun rest_unpairedExtraSet_starts() {
        val s = session(
            exercise(1, listOf(set(11, done = true), set(12)), superset = true, rest = 30),
            exercise(2, listOf(set(21, done = true)), rest = 60),
        )
        assertEquals(60, restAfter(s, 12))
    }

    @Test
    fun rest_warmup_isNull() {
        val s = session(exercise(1, listOf(set(11, warmup = true), set(12))))
        assertNull(restAfter(s, 11))
        assertEquals(90, restAfter(s, 12))
    }

    @Test
    fun rest_zero_isNull() {
        assertNull(restAfter(session(exercise(1, listOf(set(11)), rest = 0)), 11))
    }

    @Test
    fun record_requiresHistory() {
        assertEquals(emptyMap(), recordsOf(exercise(1, listOf(set(11, 100_000, 20, done = true)))))
    }

    @Test
    fun record_sameLoadMoreReps() {
        val e = exercise(1, listOf(set(11, 40_000, 11, done = true)), best = best())
        assertEquals(mapOf(11L to RecordKind.REPS), recordsOf(e))
    }

    @Test
    fun record_higherLoadFewerReps() {
        val e = exercise(1, listOf(set(11, 42_500, 6, done = true), set(12, 37_500, 20, done = true)), best = best())
        assertEquals(mapOf(11L to RecordKind.LOAD), recordsOf(e))
    }

    @Test
    fun record_secondEqualSetToday_isNotRecord() {
        val e = exercise(1, listOf(set(11, 42_500, 10, done = true), set(12, 42_500, 10, done = true)), best = best())
        assertEquals(mapOf(11L to RecordKind.LOAD), recordsOf(e))
    }

    @Test
    fun record_warmup_neverCounts() {
        val e = exercise(
            1,
            listOf(set(11, 100_000, 10, done = true, warmup = true), set(12, 42_500, 10, done = true)),
            best = best(),
        )
        assertEquals(mapOf(12L to RecordKind.LOAD), recordsOf(e))
    }

    @Test
    fun record_cardio_distanceComesFirst() {
        val cardio = SessionSet(11, false, SetValues(seconds = 700, distanceMeters = 3_000), null, 11, 0)
        val e = exercise(1, listOf(cardio), best = ExerciseBest(0, 0, 600, 2_000), type = ExerciseType.CARDIO)
        assertEquals(mapOf(11L to RecordKind.DISTANCE), recordsOf(e))
    }

    private val top = listOf(values(40_000, 12), values(40_000, 12), values(40_000, 12))

    @Test
    fun suggestion_allAtTop() {
        val e = exercise(1, listOf(set(11), set(12), set(13)), lastTime = top)
        assertEquals(42_500, suggestedLoadGrams(e))
    }

    @Test
    fun suggestion_oneBelowTop_isNull() {
        val e = exercise(1, listOf(set(11), set(12), set(13)), lastTime = top.dropLast(1) + values(40_000, 11))
        assertNull(suggestedLoadGrams(e))
    }

    @Test
    fun suggestion_fewerSetsLastTime_isNull() {
        val e = exercise(1, listOf(set(11), set(12), set(13)), lastTime = top.take(2))
        assertNull(suggestedLoadGrams(e))
    }

    @Test
    fun suggestion_goneAfterApplying() {
        val applied = exercise(1, listOf(set(11, 42_500), set(12, 42_500), set(13, 42_500)), lastTime = top)
        assertNull(suggestedLoadGrams(applied))
        val allDone = exercise(1, listOf(set(11, done = true), set(12, done = true), set(13, done = true)), lastTime = top)
        assertNull(suggestedLoadGrams(allDone))
    }

    @Test
    fun volume_ignoresWarmupAndUnconfirmed() {
        val s = session(
            exercise(1, listOf(set(11, done = true, warmup = true), set(12, 40_000, 10, done = true), set(13))),
            exercise(2, listOf(set(21, null, 15, done = true))),
        )
        assertEquals(400_000L, volumeGrams(s))
    }

    @Test
    fun stale_afterFourHours_andClockMovedBack_isNot() {
        val s = session(lastActivityAt = 1_000_000_000L)
        assertFalse(isStale(s, 1_000_000_000L + STALE_AFTER_MS - 1))
        assertTrue(isStale(s, 1_000_000_000L + STALE_AFTER_MS))
        assertFalse(isStale(s, 1_000_000_000L - STALE_AFTER_MS))
    }

    @Test
    fun missingValue_perType() {
        assertEquals(MissingValue.LOAD, missingValue(ExerciseType.LOAD_REPS, SetValues(reps = 5)))
        assertEquals(MissingValue.REPS, missingValue(ExerciseType.LOAD_REPS, SetValues(loadGrams = 0, reps = 0)))
        assertNull(missingValue(ExerciseType.LOAD_REPS, SetValues(loadGrams = 0, reps = 1)))
        assertEquals(MissingValue.REPS, missingValue(ExerciseType.BODYWEIGHT, SetValues()))
        assertNull(missingValue(ExerciseType.BODYWEIGHT, SetValues(reps = 1)))
        assertEquals(MissingValue.TIME, missingValue(ExerciseType.TIME, SetValues(seconds = 0)))
        assertEquals(MissingValue.TIME, missingValue(ExerciseType.CARDIO, SetValues()))
        assertNull(missingValue(ExerciseType.CARDIO, SetValues(distanceMeters = 1)))
        assertNull(missingValue(ExerciseType.CARDIO, SetValues(seconds = 1)))
    }
}
