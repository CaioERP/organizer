package com.personalorganizer.feature.training.exercises

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.text.normalizeKey
import com.personalorganizer.data.repo.Exercise
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.WorkoutRepository
import com.personalorganizer.domain.workout.MuscleGroup
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExerciseListUiState(
    val loaded: Boolean = false,
    val isPicker: Boolean = false,
    val query: String = "",
    val selectedMuscle: MuscleGroup? = null,
    val exercises: List<Exercise> = emptyList(),
    val hiddenReady: List<Exercise> = emptyList(),
    val hiddenExpanded: Boolean = false,
    val selectedIds: List<Long> = emptyList(),
    val saving: Boolean = false,
)

class ExerciseListViewModel(
    private val exercises: ExerciseRepository,
    private val workouts: WorkoutRepository? = null,
    private val pickForWorkoutId: Long? = null,
) : ViewModel() {
    private val isPicker = pickForWorkoutId != null
    private val query = MutableStateFlow("")
    private val selectedMuscle = MutableStateFlow<MuscleGroup?>(null)
    private val hiddenExpanded = MutableStateFlow(false)
    private val selectedIds = MutableStateFlow<List<Long>>(emptyList())
    private val saving = MutableStateFlow(false)
    private var adding = false

    private data class Filters(
        val query: String,
        val muscle: MuscleGroup?,
        val hiddenExpanded: Boolean,
        val selectedIds: List<Long>,
        val saving: Boolean,
    )

    private val filters = combine(query, selectedMuscle, hiddenExpanded, selectedIds, saving) { q, m, he, sel, sav ->
        Filters(q, m, he, sel, sav)
    }

    private val hiddenSource = if (isPicker) flowOf(emptyList()) else exercises.observeHiddenReady()

    val state: StateFlow<ExerciseListUiState> = combine(
        exercises.observeVisible(),
        hiddenSource,
        filters,
    ) { visible, hidden, f ->
        val needle = normalizeKey(f.query.trim())
        val filtered = visible.filter { ex ->
            (f.muscle == null || ex.muscle == f.muscle) &&
                (needle.isEmpty() || normalizeKey(ex.name).contains(needle))
        }
        ExerciseListUiState(
            loaded = true,
            isPicker = isPicker,
            query = f.query,
            selectedMuscle = f.muscle,
            exercises = filtered,
            hiddenReady = if (isPicker) emptyList() else hidden,
            hiddenExpanded = f.hiddenExpanded,
            selectedIds = f.selectedIds,
            saving = f.saving,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ExerciseListUiState(isPicker = isPicker),
    )

    fun setQuery(value: String) {
        query.value = value
    }

    fun selectMuscle(muscle: MuscleGroup?) {
        selectedMuscle.value = muscle
    }

    fun toggleHiddenExpanded() {
        hiddenExpanded.update { !it }
    }

    fun toggleSelection(id: Long) {
        selectedIds.update { current ->
            if (id in current) current - id else current + id
        }
    }

    fun showAgain(id: Long) {
        viewModelScope.launch { exercises.setHidden(id, false) }
    }

    fun addSelected(onDone: () -> Unit) {
        val workoutId = pickForWorkoutId ?: return
        val repo = workouts ?: return
        val ids = selectedIds.value
        if (ids.isEmpty() || adding) return
        adding = true
        saving.value = true
        viewModelScope.launch {
            // Só a falha solta a trava: depois de onDone(), a tela ainda aceita toques durante a saída.
            var done = false
            try {
                repo.addExercises(workoutId, ids)
                done = true
                onDone()
            } finally {
                if (!done) {
                    adding = false
                    saving.value = false
                }
            }
        }
    }
}
