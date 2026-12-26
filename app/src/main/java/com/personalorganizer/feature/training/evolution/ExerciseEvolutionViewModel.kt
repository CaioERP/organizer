package com.personalorganizer.feature.training.evolution

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.R
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.HistoryRepository
import com.personalorganizer.domain.workout.ChartMeasure
import com.personalorganizer.domain.workout.ExerciseHistory
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.SetOnDay
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.bestEstimatedMax
import com.personalorganizer.domain.workout.chartSeries
import com.personalorganizer.domain.workout.formatDuration
import com.personalorganizer.domain.workout.recordSet
import com.personalorganizer.feature.training.session.setText
import com.personalorganizer.ui.common.LinePoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

data class ExerciseRecordUi(
    val labelRes: Int,
    val valueText: String,
    val dateText: String,
)

data class ExerciseChartUi(
    val measure: ChartMeasure,
    val points: List<LinePoint>,
    val recordIndex: Int?,
    val description: String,
)

data class ExerciseSetUi(
    val id: Long,
    val warmup: Boolean,
    val number: Int,
    val values: SetValues,
)

data class ExerciseSessionUi(
    val sessionId: Long,
    val day: LocalDate,
    val dateText: String,
    val sets: List<ExerciseSetUi>,
)

data class ExerciseEvolutionUiState(
    val loaded: Boolean = false,
    val exerciseName: String? = null,
    val type: ExerciseType? = null,
    val records: List<ExerciseRecordUi> = emptyList(),
    val estimatedMaxText: String? = null,
    val charts: List<ExerciseChartUi> = emptyList(),
    val sessions: List<ExerciseSessionUi> = emptyList(),
)

class ExerciseEvolutionViewModel(
    private val exerciseId: Long,
    history: HistoryRepository,
    exercises: ExerciseRepository,
    private val logicalDay: LogicalDay,
) : ViewModel() {
    private val exerciseFallback = flow { emit(exercises.get(exerciseId)) }

    val state: StateFlow<ExerciseEvolutionUiState> = combine(
        history.observeExercise(exerciseId),
        exerciseFallback,
    ) { exerciseHistory, fallback ->
        if (exerciseHistory == null || exerciseHistory.sets.isEmpty()) {
            ExerciseEvolutionUiState(
                loaded = true,
                exerciseName = exerciseHistory?.name ?: fallback?.name,
            )
        } else {
            buildUiState(exerciseHistory, logicalDay.today())
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ExerciseEvolutionUiState(),
        )
}

private fun buildUiState(history: ExerciseHistory, today: LocalDate): ExerciseEvolutionUiState {
    val records = buildRecords(history, today)
    val estimatedMax = bestEstimatedMax(history)?.let(::formatEstimatedMaxKg)
    val charts = chartSeries(history).map { series ->
        val merged = mergeChartSeriesByDay(series)
        ExerciseChartUi(
            measure = series.measure,
            points = merged.points,
            recordIndex = merged.recordIndex,
            description = chartDescription(series, today),
        )
    }
    val sessions = history.sets
        .groupBy { it.sessionId }
        .values
        .sortedWith(
            compareByDescending<List<SetOnDay>> { it.first().day }
                .thenByDescending { it.first().startedAt }
                .thenByDescending { it.first().sessionId },
        )
        .map { sets -> toSessionUi(sets, today) }

    return ExerciseEvolutionUiState(
        loaded = true,
        exerciseName = history.name,
        type = history.type,
        records = records,
        estimatedMaxText = estimatedMax,
        charts = charts,
        sessions = sessions,
    )
}

private fun buildRecords(history: ExerciseHistory, today: LocalDate): List<ExerciseRecordUi> {
    if (history.type == ExerciseType.CARDIO) {
        return buildList {
            val hasDistance = history.sets.any { !it.warmup && (it.values.distanceMeters ?: 0) > 0 }
            if (hasDistance) {
                recordSet(ExerciseType.CARDIO, history.sets)?.let { dist ->
                    val meters = dist.values.distanceMeters
                    if (meters != null && meters > 0) {
                        add(
                            ExerciseRecordUi(
                                labelRes = R.string.evolution_record_distance_label,
                                valueText = formatMeasureIntValue(ChartMeasure.DISTANCE, meters),
                                dateText = formatEvolutionDate(dist.day, today),
                            ),
                        )
                    }
                }
            }
            recordSet(ExerciseType.TIME, history.sets)?.let { time ->
                val seconds = time.values.seconds
                if (seconds != null && seconds > 0) {
                    add(
                        ExerciseRecordUi(
                            labelRes = R.string.evolution_record_time_label,
                            valueText = formatDuration(seconds),
                            dateText = formatEvolutionDate(time.day, today),
                        ),
                    )
                }
            }
        }
    }
    val record = recordSet(history.type, history.sets) ?: return emptyList()
    return listOf(
        ExerciseRecordUi(
            labelRes = R.string.session_record_badge,
            valueText = setText(history.type, record.values),
            dateText = formatEvolutionDate(record.day, today),
        ),
    )
}

private fun toSessionUi(sets: List<SetOnDay>, today: LocalDate): ExerciseSessionUi {
    val first = sets.first()
    var warmupNumber = 0
    var workNumber = 0
    val mappedSets = sets.mapIndexed { index, set ->
        val number = if (set.warmup) ++warmupNumber else ++workNumber
        ExerciseSetUi(
            id = index.toLong(),
            warmup = set.warmup,
            number = number,
            values = set.values,
        )
    }
    return ExerciseSessionUi(
        sessionId = first.sessionId,
        day = first.day,
        dateText = formatEvolutionDate(first.day, today),
        sets = mappedSets,
    )
}
