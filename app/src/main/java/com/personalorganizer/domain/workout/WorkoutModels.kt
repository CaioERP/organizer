package com.personalorganizer.domain.workout

enum class MuscleGroup { CHEST, BACK, SHOULDERS, BICEPS, TRICEPS, QUADS, HAMSTRINGS, GLUTES, CALVES, ABS, CARDIO }
enum class ExerciseType { LOAD_REPS, BODYWEIGHT, TIME, CARDIO }
enum class Equipment { BARBELL, DUMBBELL, MACHINE, OTHER }
enum class ExerciseMediaKind { PHOTO, VIDEO, LINK }
enum class BodyMetric { WEIGHT, WAIST, ARM, CHEST, THIGH }

const val DEFAULT_REST_SECONDS = 90
const val DEFAULT_LOAD_STEP_GRAMS = 2_500
const val DUMBBELL_LOAD_STEP_GRAMS = 2_000
