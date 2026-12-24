package com.personalorganizer.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class WorkoutLastDoneRow(
    val workoutId: Long,
    val lastEpochDay: Long,
)

@Dao
interface WorkoutDao {
    @Query("SELECT * FROM workouts ORDER BY sortOrder, id")
    fun observeAllWorkouts(): Flow<List<WorkoutEntity>>

    @Query("SELECT * FROM workout_items ORDER BY workoutId, position, id")
    fun observeAllItems(): Flow<List<WorkoutItemEntity>>

    @Query("SELECT * FROM workouts WHERE id = :id")
    fun observeWorkout(id: Long): Flow<WorkoutEntity?>

    @Query("SELECT * FROM workout_items WHERE workoutId = :workoutId ORDER BY position, id")
    fun observeItems(workoutId: Long): Flow<List<WorkoutItemEntity>>

    @Query("SELECT * FROM exercises")
    fun observeAllExercises(): Flow<List<ExerciseEntity>>

    @Query(
        "SELECT workoutId, MAX(epochDay) AS lastEpochDay FROM workout_sessions " +
            "WHERE workoutId IS NOT NULL AND endedAt IS NOT NULL GROUP BY workoutId",
    )
    fun observeLastDoneDays(): Flow<List<WorkoutLastDoneRow>>

    @Query("SELECT * FROM workouts ORDER BY sortOrder, id")
    suspend fun getAllWorkouts(): List<WorkoutEntity>

    @Query("SELECT * FROM workouts WHERE id = :id")
    suspend fun getWorkout(id: Long): WorkoutEntity?

    @Query("SELECT * FROM workout_items WHERE workoutId = :workoutId ORDER BY position, id")
    suspend fun getItems(workoutId: Long): List<WorkoutItemEntity>

    @Query("SELECT * FROM workout_items WHERE id = :id")
    suspend fun getItem(id: Long): WorkoutItemEntity?

    @Query("SELECT * FROM exercises WHERE id IN (:ids)")
    suspend fun getExercisesByIds(ids: List<Long>): List<ExerciseEntity>

    @Query("SELECT * FROM exercises WHERE catalogKey IS NOT NULL")
    suspend fun getReadyExercises(): List<ExerciseEntity>

    @Insert
    suspend fun insertWorkout(workout: WorkoutEntity): Long

    @Update
    suspend fun updateWorkout(workout: WorkoutEntity)

    @Update
    suspend fun updateWorkouts(workouts: List<WorkoutEntity>)

    @Delete
    suspend fun deleteWorkout(workout: WorkoutEntity)

    @Insert
    suspend fun insertItems(items: List<WorkoutItemEntity>)

    @Update
    suspend fun updateItems(items: List<WorkoutItemEntity>)

    @Delete
    suspend fun deleteItem(item: WorkoutItemEntity)
}
