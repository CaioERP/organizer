package com.personalorganizer.feature.training

import androidx.annotation.StringRes
import com.personalorganizer.R
import com.personalorganizer.domain.workout.BodyMetric
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup

@get:StringRes
val MuscleGroup.labelRes: Int
    get() = when (this) {
        MuscleGroup.CHEST -> R.string.muscle_chest
        MuscleGroup.BACK -> R.string.muscle_back
        MuscleGroup.SHOULDERS -> R.string.muscle_shoulders
        MuscleGroup.BICEPS -> R.string.muscle_biceps
        MuscleGroup.TRICEPS -> R.string.muscle_triceps
        MuscleGroup.QUADS -> R.string.muscle_quads
        MuscleGroup.HAMSTRINGS -> R.string.muscle_hamstrings
        MuscleGroup.GLUTES -> R.string.muscle_glutes
        MuscleGroup.CALVES -> R.string.muscle_calves
        MuscleGroup.ABS -> R.string.muscle_abs
        MuscleGroup.CARDIO -> R.string.muscle_cardio
    }

@get:StringRes
val ExerciseType.labelRes: Int
    get() = when (this) {
        ExerciseType.LOAD_REPS -> R.string.exercise_type_load_reps
        ExerciseType.BODYWEIGHT -> R.string.exercise_type_bodyweight
        ExerciseType.TIME -> R.string.exercise_type_time
        ExerciseType.CARDIO -> R.string.exercise_type_cardio
    }

@get:StringRes
val Equipment.labelRes: Int
    get() = when (this) {
        Equipment.BARBELL -> R.string.equipment_barbell
        Equipment.DUMBBELL -> R.string.equipment_dumbbell
        Equipment.MACHINE -> R.string.equipment_machine
        Equipment.OTHER -> R.string.equipment_other
    }

@get:StringRes
val BodyMetric.labelRes: Int
    get() = when (this) {
        BodyMetric.WEIGHT -> R.string.body_weight
        BodyMetric.WAIST -> R.string.body_waist
        BodyMetric.ARM -> R.string.body_arm
        BodyMetric.CHEST -> R.string.body_chest
        BodyMetric.THIGH -> R.string.body_thigh
    }
