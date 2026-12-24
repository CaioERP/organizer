package com.personalorganizer.domain.workout

import org.junit.Test
import kotlin.test.assertEquals

class WorkoutPlanTest {
    @Test
    fun defaultTarget_perType() {
        val reps = WorkoutTarget(sets = 3, repsMin = 8, repsMax = 12, seconds = null)
        assertEquals(reps, defaultTarget(ExerciseType.LOAD_REPS))
        assertEquals(reps, defaultTarget(ExerciseType.BODYWEIGHT))
        assertEquals(WorkoutTarget(sets = 3, repsMin = null, repsMax = null, seconds = 30), defaultTarget(ExerciseType.TIME))
        assertEquals(WorkoutTarget(sets = 1, repsMin = null, repsMax = null, seconds = 1_200), defaultTarget(ExerciseType.CARDIO))
    }
}
