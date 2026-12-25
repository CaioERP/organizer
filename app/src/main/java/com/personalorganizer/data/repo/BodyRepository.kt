package com.personalorganizer.data.repo

import androidx.room.withTransaction
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.BodyMeasurementEntity
import com.personalorganizer.data.db.ProgressPhotoEntity
import com.personalorganizer.data.media.StagedMedia
import com.personalorganizer.data.media.WorkoutMediaStore
import com.personalorganizer.domain.workout.BodyMetric
import com.personalorganizer.domain.workout.ExerciseMediaKind
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.LocalDate

/** [value] em gramas para o peso e em milímetros para as circunferências. */
data class Measurement(val day: LocalDate, val metric: BodyMetric, val value: Int)

data class ProgressPhoto(val id: Long, val day: LocalDate, val fileName: String)

/** Medidas do corpo e fotos de progresso. */
class BodyRepository(
    private val db: AppDatabase,
    private val media: WorkoutMediaStore,
    private val clock: Clock,
) {
    private val dao = db.body()

    /** Mais antiga primeiro. */
    fun observe(metric: BodyMetric): Flow<List<Measurement>> =
        dao.observe(metric).map { rows -> rows.map { it.toMeasurement() } }

    fun observeLatest(): Flow<Map<BodyMetric, Measurement>> =
        dao.observeLatest().map { rows -> rows.associate { it.metric to it.toMeasurement() } }

    suspend fun ofDay(day: LocalDate): Map<BodyMetric, Int> =
        dao.ofDay(day.toEpochDay()).associate { it.metric to it.value }

    suspend fun latestBefore(day: LocalDate): Map<BodyMetric, Int> =
        dao.latestBefore(day.toEpochDay()).associate { it.metric to it.value }

    /** Um valor nulo apaga a medida do dia; uma medida ausente do mapa fica como está. */
    suspend fun saveDay(day: LocalDate, values: Map<BodyMetric, Int?>) {
        val epochDay = day.toEpochDay()
        db.withTransaction {
            for ((metric, value) in values) {
                if (value == null) {
                    dao.delete(epochDay, metric)
                } else {
                    dao.put(BodyMeasurementEntity(epochDay = epochDay, metric = metric, value = value))
                }
            }
        }
    }

    suspend fun delete(day: LocalDate, metric: BodyMetric) = dao.delete(day.toEpochDay(), metric)

    /** Dia mais recente primeiro; no mesmo dia, a adicionada por último. */
    fun observePhotos(): Flow<List<ProgressPhoto>> = dao.observePhotos().map { rows ->
        rows.map { ProgressPhoto(it.id, LocalDate.ofEpochDay(it.epochDay), it.fileName) }
    }

    /** Lança [com.personalorganizer.data.media.MediaQuotaException]; [staged] continua lá para descartar. */
    suspend fun addPhoto(day: LocalDate, staged: StagedMedia) {
        require(staged.kind == ExerciseMediaKind.PHOTO) { "Foto de progresso precisa ser uma foto" }
        media.commitProgress(staged) { name ->
            dao.insertPhoto(
                ProgressPhotoEntity(epochDay = day.toEpochDay(), fileName = name, createdAt = clock.millis()),
            )
        }
    }

    suspend fun movePhoto(id: Long, day: LocalDate) = dao.movePhoto(id, day.toEpochDay())

    /** Primeiro a linha, depois o arquivo: uma linha nunca aponta para uma foto apagada. */
    suspend fun deletePhoto(id: Long) = withContext(NonCancellable) {
        val photo = dao.photo(id) ?: return@withContext
        dao.deletePhoto(id)
        media.deleteProgress(photo.fileName)
    }

    private fun BodyMeasurementEntity.toMeasurement() = Measurement(LocalDate.ofEpochDay(epochDay), metric, value)
}
