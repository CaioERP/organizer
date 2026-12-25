package com.personalorganizer.feature.training.session

import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SessionExercise
import com.personalorganizer.domain.workout.SessionSet
import com.personalorganizer.domain.workout.SetValues
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

class LoadGramsForPlatesTest {
    private val set = SessionSet(
        id = 1,
        warmup = false,
        values = SetValues(),
        stopwatchStartedAt = null,
        confirmedAt = null,
        round = 0,
    )
    private val exercise = SessionExercise(
        id = 1,
        exerciseId = 1,
        name = "Supino",
        muscle = MuscleGroup.entries.first(),
        type = ExerciseType.entries.first(),
        equipment = null,
        loadStepGrams = 2_500,
        note = null,
        repsMin = null,
        repsMax = null,
        targetSeconds = null,
        restSeconds = 60,
        supersetWithNext = false,
        sets = listOf(set),
        lastTime = null,
        best = null,
    )

    private fun load(draft: String): Int? =
        loadGramsForPlates(exercise, SessionUiState(drafts = mapOf(1L to SetDraft(load = draft)), chosenSetId = 1))

    @Test
    fun plates_loadAbove1000kg_isInvalid() {
        assertNull(load("9999999"))
        assertNull(load("999999"))
        assertNull(load("1000.5"))
    }

    @Test
    fun plates_loadUpTo1000kg_isKept() {
        assertEquals(1_000_000, load("1000"))
        assertEquals(42_500, load("42,5"))
    }
}
