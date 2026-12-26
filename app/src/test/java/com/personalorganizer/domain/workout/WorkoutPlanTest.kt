package com.personalorganizer.domain.workout

import com.personalorganizer.data.repo.Exercise
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WorkoutPlanTest {
    private fun item(id: Long, supersetWithNext: Boolean = false) = WorkoutItem(
        id = id,
        exercise = Exercise(
            id = id,
            catalogKey = null,
            name = "Ex $id",
            muscle = MuscleGroup.CHEST,
            type = ExerciseType.LOAD_REPS,
            equipment = Equipment.BARBELL,
            loadStepGrams = DEFAULT_LOAD_STEP_GRAMS,
            note = null,
            defaultRestSeconds = DEFAULT_REST_SECONDS,
            mediaKind = null,
            mediaValue = null,
            archived = false,
        ),
        target = defaultTarget(ExerciseType.LOAD_REPS, DEFAULT_REST_SECONDS),
        supersetWithNext = supersetWithNext,
    )

    private fun summary(id: Long, count: Int = 3, lastDone: LocalDate? = null) =
        WorkoutSummary(id = id, name = "T$id", exerciseCount = count, lastDoneDay = lastDone, suggested = false)

    @Test
    fun defaultTarget_perType() {
        val reps = WorkoutTarget(sets = 3, warmupSets = 0, repsMin = 8, repsMax = 12, seconds = null, restSeconds = 60)
        assertEquals(reps, defaultTarget(ExerciseType.LOAD_REPS, 60))
        assertEquals(reps, defaultTarget(ExerciseType.BODYWEIGHT, 60))
        assertEquals(
            WorkoutTarget(sets = 3, warmupSets = 0, repsMin = null, repsMax = null, seconds = 30, restSeconds = 45),
            defaultTarget(ExerciseType.TIME, 45),
        )
        assertEquals(
            WorkoutTarget(sets = 1, warmupSets = 0, repsMin = null, repsMax = null, seconds = 1_200, restSeconds = 90),
            defaultTarget(ExerciseType.CARDIO, 90),
        )
    }

    @Test
    fun blocksOf_groupsPairs() {
        val a = item(1, supersetWithNext = true)
        val b = item(2, supersetWithNext = false)
        val c = item(3, supersetWithNext = false)
        val d = item(4, supersetWithNext = true)
        val e = item(5, supersetWithNext = false)

        val blocks = blocksOf(listOf(a, b, c, d, e))

        assertEquals(listOf(listOf(1L, 2L), listOf(3L), listOf(4L, 5L)), blocks.map { it.map(WorkoutItem::id) })
    }

    @Test
    fun blocksOf_trailingFlagOnLastItem_isIgnored() {
        val a = item(1, supersetWithNext = false)
        val b = item(2, supersetWithNext = true)

        val blocks = blocksOf(listOf(a, b))

        assertEquals(listOf(listOf(1L), listOf(2L)), blocks.map { it.map(WorkoutItem::id) })
    }

    @Test
    fun suggested_neverDoneFirst() {
        val list = listOf(
            summary(1, lastDone = LocalDate.of(2026, 12, 1)),
            summary(2, lastDone = null),
            summary(3, lastDone = LocalDate.of(2026, 11, 1)),
        )
        assertEquals(2L, suggestedWorkoutId(list))
    }

    @Test
    fun suggested_oldestDone() {
        val list = listOf(
            summary(1, lastDone = LocalDate.of(2026, 12, 10)),
            summary(2, lastDone = LocalDate.of(2026, 12, 2)),
            summary(3, lastDone = LocalDate.of(2026, 12, 8)),
        )
        assertEquals(2L, suggestedWorkoutId(list))
    }

    @Test
    fun suggested_tieUsesListOrder() {
        val day = LocalDate.of(2026, 12, 10)
        assertEquals(10L, suggestedWorkoutId(listOf(summary(10, lastDone = day), summary(20, lastDone = day))))
        assertEquals(10L, suggestedWorkoutId(listOf(summary(10, lastDone = null), summary(20, lastDone = null))))
    }

    @Test
    fun suggested_emptyWorkoutIsSkipped() {
        val list = listOf(
            summary(1, count = 0, lastDone = null),
            summary(2, count = 4, lastDone = LocalDate.of(2026, 12, 10)),
        )
        assertEquals(2L, suggestedWorkoutId(list))
        assertNull(suggestedWorkoutId(listOf(summary(1, count = 0, lastDone = null))))
    }

    @Test
    fun suggested_noWorkouts_isNull() {
        assertNull(suggestedWorkoutId(emptyList()))
    }
}
