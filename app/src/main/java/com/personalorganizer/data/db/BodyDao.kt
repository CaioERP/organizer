package com.personalorganizer.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.personalorganizer.domain.workout.BodyMetric
import kotlinx.coroutines.flow.Flow

@Dao
interface BodyDao {
    @Query("SELECT * FROM body_measurements WHERE metric = :metric ORDER BY epochDay")
    fun observe(metric: BodyMetric): Flow<List<BodyMeasurementEntity>>

    /** A de dia mais recente de cada medida. */
    @Query(
        "SELECT * FROM body_measurements AS m WHERE epochDay = " +
            "(SELECT MAX(epochDay) FROM body_measurements WHERE metric = m.metric)",
    )
    fun observeLatest(): Flow<List<BodyMeasurementEntity>>

    @Query("SELECT * FROM body_measurements WHERE epochDay = :epochDay")
    suspend fun ofDay(epochDay: Long): List<BodyMeasurementEntity>

    /** A mais recente de cada medida antes de [epochDay]. */
    @Query(
        "SELECT * FROM body_measurements AS m WHERE epochDay = " +
            "(SELECT MAX(epochDay) FROM body_measurements WHERE metric = m.metric AND epochDay < :epochDay)",
    )
    suspend fun latestBefore(epochDay: Long): List<BodyMeasurementEntity>

    /** Há uma linha por dia e medida: regravar o dia substitui. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(measurement: BodyMeasurementEntity)

    @Query("DELETE FROM body_measurements WHERE epochDay = :epochDay AND metric = :metric")
    suspend fun delete(epochDay: Long, metric: BodyMetric)

    @Query("SELECT * FROM progress_photos ORDER BY epochDay DESC, createdAt DESC, id DESC")
    fun observePhotos(): Flow<List<ProgressPhotoEntity>>

    @Query("SELECT * FROM progress_photos WHERE id = :id")
    suspend fun photo(id: Long): ProgressPhotoEntity?

    @Insert
    suspend fun insertPhoto(photo: ProgressPhotoEntity): Long

    @Query("UPDATE progress_photos SET epochDay = :epochDay WHERE id = :id")
    suspend fun movePhoto(id: Long, epochDay: Long)

    @Query("DELETE FROM progress_photos WHERE id = :id")
    suspend fun deletePhoto(id: Long)

    /** Todos os arquivos das pastas de mídia dos treinos que o banco cita. A varredura apaga o resto. */
    @Query(
        "SELECT mediaValue FROM exercises WHERE mediaKind IN ('PHOTO', 'VIDEO') AND mediaValue IS NOT NULL " +
            "UNION SELECT fileName FROM progress_photos",
    )
    suspend fun citedMediaFiles(): List<String>
}
