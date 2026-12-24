package com.personalorganizer.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.personalorganizer.domain.workout.BodyMetric
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseMediaKind
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup

@Entity(tableName = "exercises", indices = [Index("catalogKey", unique = true)])
data class ExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val catalogKey: String?,
    val name: String,
    val muscle: MuscleGroup,
    val type: ExerciseType,
    val equipment: Equipment?,
    val loadStepGrams: Int,
    val note: String?,
    val defaultRestSeconds: Int,
    val mediaKind: ExerciseMediaKind?,
    /** Nome do arquivo em `exercise_media/` (PHOTO, VIDEO) ou a URL (LINK). */
    val mediaValue: String?,
    val archivedAt: Long?,
    val createdAt: Long,
)

@Entity(tableName = "workouts")
data class WorkoutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int,
    val createdAt: Long,
)

@Entity(
    tableName = "workout_items",
    foreignKeys = [
        ForeignKey(WorkoutEntity::class, ["id"], ["workoutId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(ExerciseEntity::class, ["id"], ["exerciseId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("workoutId"), Index("exerciseId")],
)
data class WorkoutItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutId: Long,
    val exerciseId: Long,
    val position: Int,
    /** Séries de trabalho, sem contar as de aquecimento. */
    val sets: Int,
    val warmupSets: Int,
    val targetRepsMin: Int?,
    val targetRepsMax: Int?,
    val targetSeconds: Int?,
    val restSeconds: Int,
    val supersetWithNext: Boolean,
)

@Entity(
    tableName = "workout_sessions",
    foreignKeys = [ForeignKey(WorkoutEntity::class, ["id"], ["workoutId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("workoutId"), Index("epochDay"), Index("endedAt")],
)
data class WorkoutSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutId: Long?,
    val name: String,
    val epochDay: Long,
    val startedAt: Long,
    val endedAt: Long?,
    val lastActivityAt: Long,
)

@Entity(
    tableName = "workout_session_exercises",
    foreignKeys = [
        ForeignKey(WorkoutSessionEntity::class, ["id"], ["sessionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(ExerciseEntity::class, ["id"], ["exerciseId"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index("sessionId"), Index("exerciseId")],
)
data class WorkoutSessionExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseId: Long,
    val position: Int,
    val name: String,
    val muscle: MuscleGroup,
    val type: ExerciseType,
    val targetRepsMin: Int?,
    val targetRepsMax: Int?,
    val targetSeconds: Int?,
    val restSeconds: Int,
    val supersetWithNext: Boolean,
)

@Entity(
    tableName = "workout_sets",
    foreignKeys = [
        ForeignKey(WorkoutSessionExerciseEntity::class, ["id"], ["sessionExerciseId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("sessionExerciseId")],
)
data class WorkoutSetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionExerciseId: Long,
    val position: Int,
    val warmup: Boolean,
    val loadGrams: Int?,
    val reps: Int?,
    val seconds: Int?,
    val distanceMeters: Int?,
    /** Início do cronômetro do cardio, para ele sobreviver ao app fechado. */
    val stopwatchStartedAt: Long?,
    val confirmedAt: Long?,
)

@Entity(tableName = "body_measurements", indices = [Index("epochDay", "metric", unique = true)])
data class BodyMeasurementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val metric: BodyMetric,
    /** Gramas em WEIGHT; milímetros nas outras. */
    val value: Int,
)

@Entity(tableName = "progress_photos", indices = [Index("epochDay")])
data class ProgressPhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val fileName: String,
    val createdAt: Long,
)
