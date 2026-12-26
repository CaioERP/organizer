package com.personalorganizer.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ExerciseDao {
    @Query("SELECT * FROM exercises WHERE archivedAt IS NULL ORDER BY id")
    fun observeVisible(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercises WHERE archivedAt IS NOT NULL AND catalogKey IS NOT NULL ORDER BY id")
    fun observeHiddenReady(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercises WHERE id = :id")
    suspend fun get(id: Long): ExerciseEntity?

    @Query("SELECT catalogKey FROM exercises WHERE catalogKey IS NOT NULL")
    suspend fun catalogKeys(): List<String>

    @Insert
    suspend fun insert(exercise: ExerciseEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(exercises: List<ExerciseEntity>)

    @Update
    suspend fun update(exercise: ExerciseEntity)

    @Delete
    suspend fun delete(exercise: ExerciseEntity)

    @Query("SELECT EXISTS(SELECT 1 FROM workout_session_exercises WHERE exerciseId = :id)")
    suspend fun hasHistory(id: Long): Boolean

    @Query("SELECT * FROM workout_items WHERE exerciseId = :exerciseId")
    suspend fun itemsOfExercise(exerciseId: Long): List<WorkoutItemEntity>

    /** Todos os itens dos treinos montados que usam o exercício, na ordem de cada treino. */
    @Query(
        "SELECT * FROM workout_items WHERE workoutId IN " +
            "(SELECT workoutId FROM workout_items WHERE exerciseId = :exerciseId) ORDER BY workoutId, position",
    )
    suspend fun itemsOfWorkoutsUsing(exerciseId: Long): List<WorkoutItemEntity>

    @Update
    suspend fun updateItems(items: List<WorkoutItemEntity>)

    @Delete
    suspend fun deleteItems(items: List<WorkoutItemEntity>)
}
