package com.personalorganizer.feature.training.body

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.repo.BodyRepository
import com.personalorganizer.data.repo.Measurement
import com.personalorganizer.domain.workout.BodyMetric
import com.personalorganizer.ui.common.PendingActionQueue
import com.personalorganizer.ui.common.UNDO_WINDOW_MS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private const val TAG = "BodyViewModel"

data class BodyUiState(
    val loaded: Boolean = false,
    val today: LocalDate,
    val latest: Map<BodyMetric, Measurement> = emptyMap(),
    /** Mais antiga primeiro. */
    val weight: List<Measurement> = emptyList(),
    val photoCount: Int = 0,
    val latestPhotoDay: LocalDate? = null,
)

data class MeasurementHistoryUiState(
    val loaded: Boolean = false,
    val today: LocalDate,
    /** Mais antiga primeiro. */
    val measurements: List<Measurement> = emptyList(),
)

/** O que a folha precisa de um dia: o que está gravado nele e o último valor anterior de cada medida. */
data class DayMeasurements(val values: Map<BodyMetric, Int>, val previous: Map<BodyMetric, Int>)

private suspend fun BodyRepository.dayMeasurements(day: LocalDate) =
    DayMeasurements(values = ofDay(day), previous = latestBefore(day))

/** O salvamento roda em [appScope]: grava mesmo que a pessoa salve e saia da tela. */
class BodyViewModel(
    private val body: BodyRepository,
    logicalDay: LogicalDay,
    private val appScope: CoroutineScope,
) : ViewModel() {
    val state: StateFlow<BodyUiState> = combine(
        body.observeLatest(),
        body.observe(BodyMetric.WEIGHT),
        body.observePhotos(),
    ) { latest, weight, photos ->
        BodyUiState(
            loaded = true,
            today = logicalDay.today(),
            latest = latest,
            weight = weight,
            photoCount = photos.size,
            latestPhotoDay = photos.firstOrNull()?.day,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BodyUiState(today = logicalDay.today()),
    )

    suspend fun loadDay(day: LocalDate): DayMeasurements = body.dayMeasurements(day)

    suspend fun save(day: LocalDate, values: Map<BodyMetric, Int?>): Boolean =
        appScope.async {
            withContext(NonCancellable) {
                try {
                    body.saveDay(day, values)
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.e(TAG, "Falha ao salvar medidas", e)
                    false
                }
            }
        }.await()
}

class MeasurementHistoryViewModel(
    private val body: BodyRepository,
    private val metric: BodyMetric,
    logicalDay: LogicalDay,
    private val appScope: CoroutineScope,
) : ViewModel() {
    private val pendingQueue = PendingActionQueue(appScope)

    val state: StateFlow<MeasurementHistoryUiState> = combine(
        body.observe(metric),
        pendingQueue.hidden,
    ) { list, hidden ->
        MeasurementHistoryUiState(
            loaded = true,
            today = logicalDay.today(),
            measurements = list.filterNot { key(it.day) in hidden },
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MeasurementHistoryUiState(today = logicalDay.today()),
    )

    fun delete(day: LocalDate, windowMs: Long = UNDO_WINDOW_MS) {
        pendingQueue.submit(key(day), windowMs) { body.delete(day, metric) }
    }

    fun undoDelete() {
        pendingQueue.undo()
    }

    fun flushPending() {
        appScope.launch { pendingQueue.flush() }
    }

    // A exclusão pendente é gravada antes de ler ou salvar um dia: depois, ela apagaria o que foi salvo.
    suspend fun loadDay(day: LocalDate): DayMeasurements {
        pendingQueue.flush()
        return body.dayMeasurements(day)
    }

    suspend fun save(day: LocalDate, values: Map<BodyMetric, Int?>): Boolean =
        appScope.async {
            withContext(NonCancellable) {
                pendingQueue.flush()
                try {
                    body.saveDay(day, values)
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.e(TAG, "Falha ao salvar correção de medida", e)
                    false
                }
            }
        }.await()

    private fun key(day: LocalDate): String = "measurement_${day.toEpochDay()}"
}
