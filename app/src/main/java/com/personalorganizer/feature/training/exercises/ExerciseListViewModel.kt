package com.personalorganizer.feature.training.exercises

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.text.normalizeKey
import com.personalorganizer.core.workout.WorkoutRunner
import com.personalorganizer.data.repo.Exercise
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.data.repo.WorkoutRepository
import com.personalorganizer.domain.workout.MuscleGroup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "ExerciseListViewModel"

sealed interface ExercisePick {
    data object Library : ExercisePick
    data class ForWorkout(val workoutId: Long) : ExercisePick
    data class ForSession(val sessionId: Long) : ExercisePick
    data object ForHistory : ExercisePick
    /** Escolha única, filtrada pelo grupo do exercício atual, "Vale só para hoje". */
    data class Swap(val sessionExerciseId: Long) : ExercisePick
}

data class ExerciseListUiState(
    val loaded: Boolean = false,
    val pick: ExercisePick = ExercisePick.Library,
    val query: String = "",
    val selectedMuscle: MuscleGroup? = null,
    val exercises: List<Exercise> = emptyList(),
    val hiddenReady: List<Exercise> = emptyList(),
    val hiddenExpanded: Boolean = false,
    val selectedIds: List<Long> = emptyList(),
    val currentExerciseId: Long? = null,
    val saving: Boolean = false,
    /** A gravação de adicionar ou trocar falhou: a seleção fica e o botão volta a valer. */
    val saveFailed: Boolean = false,
    val closed: Boolean = false,
) {
    val isPicker: Boolean get() = pick is ExercisePick.ForWorkout || pick is ExercisePick.ForSession || pick is ExercisePick.ForHistory
    val isSwap: Boolean get() = pick is ExercisePick.Swap
}

class ExerciseListViewModel(
    private val exercises: ExerciseRepository,
    private val sessions: SessionRepository,
    private val runner: WorkoutRunner,
    private val workouts: WorkoutRepository? = null,
    private val pick: ExercisePick = ExercisePick.Library,
) : ViewModel() {
    private val query = MutableStateFlow("")
    private val selectedMuscle = MutableStateFlow<MuscleGroup?>(null)
    private val hiddenExpanded = MutableStateFlow(false)
    private val selectedIds = MutableStateFlow<List<Long>>(emptyList())
    private val saving = MutableStateFlow(false)
    private val saveFailed = MutableStateFlow(false)
    private val swapReady = MutableStateFlow(pick !is ExercisePick.Swap)
    private val currentExerciseId = MutableStateFlow<Long?>(null)
    private val closed = MutableStateFlow(false)
    private var muscleInitialized = pick !is ExercisePick.Swap
    private var adding = false

    init {
        if (pick is ExercisePick.Swap) {
            viewModelScope.launch {
                try {
                    val info = sessions.swapInfo(pick.sessionExerciseId)
                    if (info == null) {
                        closed.value = true
                    } else {
                        currentExerciseId.value = info.exerciseId
                        if (!muscleInitialized) {
                            selectedMuscle.value = info.muscle
                            muscleInitialized = true
                        }
                    }
                    swapReady.value = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Falha ao carregar exercício para troca", e)
                    saveFailed.value = true
                }
            }
        }
    }

    private data class Filters(
        val query: String,
        val muscle: MuscleGroup?,
        val hiddenExpanded: Boolean,
        val selectedIds: List<Long>,
        val saving: Boolean,
        val saveFailed: Boolean,
    )

    private data class SwapMeta(
        val ready: Boolean,
        val currentExerciseId: Long?,
        val closed: Boolean,
    )

    private val filters = combine(query, selectedMuscle, hiddenExpanded, selectedIds, combine(saving, saveFailed) { sav, fail -> sav to fail }) { q, m, he, sel, flags ->
        Filters(q, m, he, sel, flags.first, flags.second)
    }

    private val swapMeta = combine(swapReady, currentExerciseId, closed, ::SwapMeta)

    private val hiddenSource = if (pick == ExercisePick.Library) exercises.observeHiddenReady() else flowOf(emptyList())

    val state: StateFlow<ExerciseListUiState> = combine(
        exercises.observeVisible(),
        hiddenSource,
        filters,
        swapMeta,
    ) { visible, hidden, f, meta ->
        if (!meta.ready) {
            return@combine ExerciseListUiState(
                loaded = false,
                pick = pick,
                query = f.query,
                selectedMuscle = f.muscle,
                saveFailed = f.saveFailed,
                closed = meta.closed,
            )
        }
        val needle = normalizeKey(f.query.trim())
        val filtered = visible.filter { ex ->
            (f.muscle == null || ex.muscle == f.muscle) &&
                (needle.isEmpty() || normalizeKey(ex.name).contains(needle))
        }
        ExerciseListUiState(
            loaded = true,
            pick = pick,
            query = f.query,
            selectedMuscle = f.muscle,
            exercises = filtered,
            hiddenReady = if (pick == ExercisePick.Library) hidden else emptyList(),
            hiddenExpanded = f.hiddenExpanded,
            selectedIds = f.selectedIds,
            currentExerciseId = meta.currentExerciseId,
            saving = f.saving,
            saveFailed = f.saveFailed,
            closed = meta.closed,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ExerciseListUiState(pick = pick),
    )

    fun setQuery(value: String) {
        query.value = value
    }

    fun selectMuscle(muscle: MuscleGroup?) {
        muscleInitialized = true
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
        saveFailed.value = false
        viewModelScope.launch {
            try {
                exercises.setHidden(id, false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Falha ao reexibir exercício", e)
                // O banco falhou: a tela mostra o erro em vez de derrubar o app.
                saveFailed.value = true
            }
        }
    }

    fun addSelected(onDone: () -> Unit) {
        val ids = selectedIds.value
        if (ids.isEmpty() || adding) return
        val action: (suspend () -> Unit) = when (pick) {
            is ExercisePick.ForWorkout -> {
                val repo = workouts ?: return
                { repo.addExercises(pick.workoutId, ids) }
            }
            is ExercisePick.ForSession -> {
                { runner.addExercises(pick.sessionId, ids) }
            }
            ExercisePick.Library, ExercisePick.ForHistory, is ExercisePick.Swap -> return
        }
        commitAndLeave(action, onDone)
    }

    fun confirmPicked(onPicked: (List<Long>) -> Unit) {
        if (pick !is ExercisePick.ForHistory) return
        val ids = selectedIds.value
        if (ids.isEmpty() || adding) return
        adding = true
        saving.value = true
        onPicked(ids)
    }

    fun pickSingle(exerciseId: Long, onDone: () -> Unit) {
        if (pick !is ExercisePick.Swap) return
        if (exerciseId == currentExerciseId.value || adding) return
        commitAndLeave(
            action = { runner.swap(pick.sessionExerciseId, exerciseId) },
            onDone = onDone,
        )
    }

    private fun commitAndLeave(action: suspend () -> Unit, onDone: () -> Unit) {
        adding = true
        saving.value = true
        saveFailed.value = false
        viewModelScope.launch {
            // Só a falha solta a trava: depois de onDone(), a tela ainda aceita toques durante a saída.
            var done = false
            try {
                // Sair da escolha limpa este ViewModel: a gravação já pedida termina e qualquer erro é registrado.
                withContext(NonCancellable) { action() }
                done = true
                if (coroutineContext.isActive) onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Falha ao gravar escolha de exercício", e)
                // O banco falhou: a tela mostra o erro, mantém a seleção e deixa tentar de novo.
                saveFailed.value = true
            } finally {
                if (!done) {
                    adding = false
                    saving.value = false
                }
            }
        }
    }
}
