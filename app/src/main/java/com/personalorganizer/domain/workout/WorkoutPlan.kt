package com.personalorganizer.domain.workout

/** Alvo de um exercício num treino montado. */
data class WorkoutTarget(val sets: Int, val repsMin: Int?, val repsMax: Int?, val seconds: Int?)

fun defaultTarget(type: ExerciseType): WorkoutTarget = when (type) {
    ExerciseType.LOAD_REPS, ExerciseType.BODYWEIGHT ->
        WorkoutTarget(sets = 3, repsMin = 8, repsMax = 12, seconds = null)
    ExerciseType.TIME -> WorkoutTarget(sets = 3, repsMin = null, repsMax = null, seconds = 30)
    ExerciseType.CARDIO -> WorkoutTarget(sets = 1, repsMin = null, repsMax = null, seconds = 20 * 60)
}
