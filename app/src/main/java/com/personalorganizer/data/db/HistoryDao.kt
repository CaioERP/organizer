package com.personalorganizer.data.db

import androidx.room.Dao
import androidx.room.Query
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import kotlinx.coroutines.flow.Flow

/** Uma série de um treino encerrado. */
data class DoneSetRow(
    val exerciseId: Long,
    /** Nome, grupo e tipo do exercício como estão hoje na lista. */
    val name: String,
    val muscle: MuscleGroup,
    val type: ExerciseType,
    /** O grupo copiado no treino, que editar o exercício não muda. */
    val sessionMuscle: MuscleGroup,
    val sessionId: Long,
    val epochDay: Long,
    val startedAt: Long,
    val warmup: Boolean,
    val loadGrams: Int?,
    val reps: Int?,
    val seconds: Int?,
    val distanceMeters: Int?,
)

/** Uma série confirmada de um treino encerrado, com os rótulos gravados naquele treino. */
data class ExportSetRow(
    val sessionExerciseId: Long,
    val epochDay: Long,
    val workoutName: String,
    val exerciseName: String,
    val muscle: MuscleGroup,
    val type: ExerciseType,
    val warmup: Boolean,
    val loadGrams: Int?,
    val reps: Int?,
    val seconds: Int?,
    val distanceMeters: Int?,
)

private const val DONE_SETS =
    "SELECT e.exerciseId AS exerciseId, x.name AS name, x.muscle AS muscle, x.type AS type, " +
        "e.muscle AS sessionMuscle, w.id AS sessionId, w.epochDay AS epochDay, w.startedAt AS startedAt, " +
        "s.warmup AS warmup, s.loadGrams AS loadGrams, s.reps AS reps, s.seconds AS seconds, " +
        "s.distanceMeters AS distanceMeters " +
        "FROM workout_sets s " +
        "JOIN workout_session_exercises e ON e.id = s.sessionExerciseId " +
        "JOIN workout_sessions w ON w.id = e.sessionId " +
        "JOIN exercises x ON x.id = e.exerciseId " +
        "WHERE s.confirmedAt IS NOT NULL AND w.endedAt IS NOT NULL"

private const val OLDEST_FIRST = " ORDER BY w.epochDay, w.startedAt, w.id, e.position, s.position, s.id"

/** Leituras do histórico: só treinos encerrados. As correções usam o [SessionDao]. */
@Dao
interface HistoryDao {
    @Query("SELECT * FROM workout_sessions WHERE endedAt IS NOT NULL ORDER BY epochDay DESC, startedAt DESC, id DESC")
    fun observeSessions(): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT DISTINCT epochDay FROM workout_sessions WHERE endedAt IS NOT NULL AND epochDay BETWEEN :fromDay AND :toDay")
    fun observeDaysWithWorkout(fromDay: Long, toDay: Long): Flow<List<Long>>

    @Query("SELECT * FROM workout_sessions WHERE endedAt IS NOT NULL AND epochDay = :epochDay ORDER BY startedAt ASC, id ASC")
    fun observeSessionsOn(epochDay: Long): Flow<List<WorkoutSessionEntity>>

    @Query(DONE_SETS + OLDEST_FIRST)
    fun observeSets(): Flow<List<DoneSetRow>>

    @Query("$DONE_SETS AND e.exerciseId = :exerciseId$OLDEST_FIRST")
    fun observeSetsOfExercise(exerciseId: Long): Flow<List<DoneSetRow>>

    @Query("$DONE_SETS AND w.epochDay BETWEEN :fromDay AND :toDay$OLDEST_FIRST")
    fun observeSetsBetween(fromDay: Long, toDay: Long): Flow<List<DoneSetRow>>

    @Query(
        "SELECT e.id AS sessionExerciseId, w.epochDay AS epochDay, w.name AS workoutName, " +
            "e.name AS exerciseName, e.muscle AS muscle, e.type AS type, s.warmup AS warmup, " +
            "s.loadGrams AS loadGrams, s.reps AS reps, s.seconds AS seconds, s.distanceMeters AS distanceMeters " +
            "FROM workout_sets s " +
            "JOIN workout_session_exercises e ON e.id = s.sessionExerciseId " +
            "JOIN workout_sessions w ON w.id = e.sessionId " +
            "WHERE s.confirmedAt IS NOT NULL AND w.endedAt IS NOT NULL " +
            "ORDER BY w.epochDay, w.startedAt, w.id, e.position, e.id, s.position, s.id",
    )
    suspend fun getExportSets(): List<ExportSetRow>
}
