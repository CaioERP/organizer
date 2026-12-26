package com.personalorganizer.feature.training.evolution

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.repo.HistoryRepository
import com.personalorganizer.domain.workout.ExerciseHistoryRow
import com.personalorganizer.domain.workout.MuscleGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

data class MuscleWeekSetsUi(
    val muscle: MuscleGroup,
    val sets: Int,
)

data class EvolutionUiState(
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val weekSets: List<MuscleWeekSetsUi> = emptyList(),
    val maxWeekSets: Int = 0,
    val exercises: List<ExerciseHistoryRow> = emptyList(),
)

class EvolutionViewModel(
    history: HistoryRepository,
    private val logicalDay: LogicalDay,
) : ViewModel() {
    val state: StateFlow<EvolutionUiState> = combine(
        history.observeWeekSets(),
        history.observeExercisesDone(),
    ) { weekMap, exercises ->
        val weekRows = weekMuscleRows(weekMap)
        EvolutionUiState(
            loaded = true,
            today = logicalDay.today(),
            weekSets = weekRows,
            maxWeekSets = weekRows.maxOfOrNull { it.sets } ?: 0,
            exercises = exercises,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = EvolutionUiState(today = logicalDay.today()),
        )
}

internal fun weekMuscleRows(weekMap: Map<MuscleGroup, Int>): List<MuscleWeekSetsUi> =
    weekMap.entries
        .filter { it.value > 0 }
        .sortedWith(compareByDescending<Map.Entry<MuscleGroup, Int>> { it.value }.thenBy { it.key.ordinal })
        .map { MuscleWeekSetsUi(it.key, it.value) }
