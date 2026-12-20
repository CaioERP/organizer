package com.personalorganizer.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, id ASC")
    suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: Long): CategoryEntity?

    @Query("SELECT * FROM categories WHERE catalogKey = :key")
    suspend fun getByKey(key: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(e: CategoryEntity): Long

    @Update
    suspend fun update(vararg e: CategoryEntity)

    @Delete
    suspend fun delete(e: CategoryEntity)
}

@Dao
interface EntryDao {
    @Query("SELECT * FROM entries WHERE epochDay = :epochDay")
    fun observeDay(epochDay: Long): Flow<List<EntryEntity>>

    @Query("SELECT * FROM entries WHERE epochDay = :epochDay")
    suspend fun getDay(epochDay: Long): List<EntryEntity>

    @Query("SELECT * FROM entries WHERE epochDay = :epochDay AND categoryId = :categoryId")
    suspend fun get(epochDay: Long, categoryId: Long): EntryEntity?

    @Query("SELECT * FROM entries WHERE categoryId = :categoryId ORDER BY epochDay ASC")
    suspend fun getForCategory(categoryId: Long): List<EntryEntity>

    @Query("SELECT * FROM entries")
    fun observeAll(): Flow<List<EntryEntity>>

    @Upsert
    suspend fun upsert(e: EntryEntity)
}

@Dao
interface DayDao {
    @Query("SELECT * FROM days WHERE epochDay = :epochDay")
    fun observe(epochDay: Long): Flow<DayEntity?>

    @Query("SELECT * FROM days WHERE epochDay = :epochDay")
    suspend fun get(epochDay: Long): DayEntity?

    @Query("SELECT * FROM days")
    suspend fun getAll(): List<DayEntity>

    @Query("SELECT * FROM days")
    fun observeAll(): Flow<List<DayEntity>>

    @Upsert
    suspend fun upsert(e: DayEntity)
}

@Dao
interface StreakRecordDao {
    @Query("SELECT * FROM streak_records WHERE `key` = :key")
    suspend fun get(key: String): StreakRecordEntity?

    @Upsert
    suspend fun upsert(e: StreakRecordEntity)
}
