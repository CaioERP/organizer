package com.personalorganizer.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Uma série confirmada de um treino encerrado, com o exercício e o dia dele. */
data class HistorySetRow(
    val exerciseId: Long,
    val sessionId: Long,
    val epochDay: Long,
    val warmup: Boolean,
    val loadGrams: Int?,
    val reps: Int?,
    val seconds: Int?,
    val distanceMeters: Int?,
)

@Dao
interface SessionDao {
    @Query("SELECT id FROM workout_sessions WHERE endedAt IS NULL ORDER BY startedAt DESC, id DESC LIMIT 1")
    fun observeActiveId(): Flow<Long?>

    @Query("SELECT id FROM workout_sessions WHERE endedAt IS NULL ORDER BY startedAt DESC, id DESC LIMIT 1")
    suspend fun activeId(): Long?

    @Query("SELECT * FROM workout_sessions WHERE endedAt IS NULL AND startedAt <= :startedUpTo")
    suspend fun openSessions(startedUpTo: Long): List<WorkoutSessionEntity>

    @Query("SELECT * FROM workout_sessions WHERE id = :id")
    suspend fun getSession(id: Long): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_session_exercises WHERE sessionId = :sessionId ORDER BY position, id")
    suspend fun getExercises(sessionId: Long): List<WorkoutSessionExerciseEntity>

    @Query("SELECT * FROM workout_session_exercises WHERE id = :id")
    suspend fun getExercise(id: Long): WorkoutSessionExerciseEntity?

    @Query(
        "SELECT s.* FROM workout_sets s JOIN workout_session_exercises e ON e.id = s.sessionExerciseId " +
            "WHERE e.sessionId = :sessionId ORDER BY e.position, e.id, s.position, s.id",
    )
    suspend fun getSets(sessionId: Long): List<WorkoutSetEntity>

    @Query("SELECT * FROM workout_sets WHERE sessionExerciseId = :sessionExerciseId ORDER BY position, id")
    suspend fun getSetsOfExercise(sessionExerciseId: Long): List<WorkoutSetEntity>

    @Query("SELECT * FROM workout_sets WHERE id = :id")
    suspend fun getSet(id: Long): WorkoutSetEntity?

    /** Histórico anterior ao treino que começou em ([epochDay], [startedAt]), do mais antigo ao mais novo. */
    @Query(
        "SELECT e.exerciseId AS exerciseId, w.id AS sessionId, w.epochDay AS epochDay, s.warmup AS warmup, " +
            "s.loadGrams AS loadGrams, s.reps AS reps, s.seconds AS seconds, s.distanceMeters AS distanceMeters " +
            "FROM workout_sets s " +
            "JOIN workout_session_exercises e ON e.id = s.sessionExerciseId " +
            "JOIN workout_sessions w ON w.id = e.sessionId " +
            "WHERE e.exerciseId IN (:exerciseIds) AND s.confirmedAt IS NOT NULL AND w.endedAt IS NOT NULL " +
            "AND (w.epochDay < :epochDay OR (w.epochDay = :epochDay AND w.startedAt < :startedAt)) " +
            "ORDER BY w.epochDay, w.startedAt, w.id, e.position, s.position, s.id",
    )
    suspend fun history(exerciseIds: List<Long>, epochDay: Long, startedAt: Long): List<HistorySetRow>

    @Insert
    suspend fun insertSession(session: WorkoutSessionEntity): Long

    @Update
    suspend fun updateSession(session: WorkoutSessionEntity)

    @Delete
    suspend fun deleteSession(session: WorkoutSessionEntity)

    @Insert
    suspend fun insertExercise(exercise: WorkoutSessionExerciseEntity): Long

    @Update
    suspend fun updateExercises(exercises: List<WorkoutSessionExerciseEntity>)

    @Delete
    suspend fun deleteExercise(exercise: WorkoutSessionExerciseEntity)

    @Insert
    suspend fun insertSets(sets: List<WorkoutSetEntity>)

    @Update
    suspend fun updateSets(sets: List<WorkoutSetEntity>)

    @Delete
    suspend fun deleteSets(sets: List<WorkoutSetEntity>)
}
