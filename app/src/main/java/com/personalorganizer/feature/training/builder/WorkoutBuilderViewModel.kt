package com.personalorganizer.feature.training.builder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.data.repo.WorkoutRepository
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.WorkoutItem
import com.personalorganizer.domain.workout.WorkoutTarget
import com.personalorganizer.domain.workout.blocksOf
import com.personalorganizer.domain.workout.formatDuration
import com.personalorganizer.ui.common.PendingActionQueue
import com.personalorganizer.ui.common.UNDO_WINDOW_MS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Resumo do alvo de um exercício no treino montado (vírgula, sem ponto médio). */
fun targetSummary(target: WorkoutTarget, type: ExerciseType): String {
    val parts = mutableListOf<String>()
    if (target.warmupSets > 0) {
        parts += "${target.warmupSets} de aquecimento"
    }
    val seriesWord = if (target.sets == 1) "série" else "séries"
    parts += when (type) {
        ExerciseType.LOAD_REPS, ExerciseType.BODYWEIGHT -> {
            val min = target.repsMin ?: 0
            val max = target.repsMax ?: min
            if (min == max) {
                "${target.sets} $seriesWord de $min"
            } else {
                "${target.sets} $seriesWord de $min a $max"
            }
        }
        ExerciseType.TIME, ExerciseType.CARDIO -> {
            val duration = formatDuration(target.seconds ?: 0)
            "${target.sets} $seriesWord de $duration"
        }
    }
    parts += if (target.restSeconds == 0) {
        "sem descanso"
    } else {
        "descanso ${formatDuration(target.restSeconds)}"
    }
    return parts.joinToString(", ")
}

data class WorkoutBuilderUiState(
    val loaded: Boolean = false,
    val deleted: Boolean = false,
    val workoutId: Long = 0L,
    val name: String = "",
    val blocks: List<List<WorkoutItem>> = emptyList(),
    val announcement: String? = null,
)

class WorkoutBuilderViewModel(
    private val workoutId: Long,
    private val workouts: WorkoutRepository,
    appScope: CoroutineScope? = null,
) : ViewModel() {
    private val queueScope = appScope ?: viewModelScope
    private val pendingQueue = PendingActionQueue(queueScope)
    private val announcement = MutableStateFlow<String?>(null)

    val state: StateFlow<WorkoutBuilderUiState> = combine(
        workouts.observeWorkout(workoutId),
        pendingQueue.hidden,
        announcement,
    ) { workout, hidden, announced ->
        if (workout == null) {
            WorkoutBuilderUiState(loaded = true, deleted = true, workoutId = workoutId, announcement = announced)
        } else {
            val visibleBlocks = blocksOf(workout.items).mapNotNull { block ->
                val survivors = block.filterNot { itemKey(it.id) in hidden }
                when (survivors.size) {
                    2 -> listOf(survivors[0].copy(supersetWithNext = true), survivors[1].copy(supersetWithNext = false))
                    1 -> listOf(survivors[0].copy(supersetWithNext = false))
                    else -> null
                }
            }
            WorkoutBuilderUiState(
                loaded = true,
                deleted = false,
                workoutId = workout.id,
                name = workout.name,
                blocks = visibleBlocks,
                announcement = announced,
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WorkoutBuilderUiState(workoutId = workoutId),
    )

    fun rename(newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch { workouts.rename(workoutId, trimmed) }
    }

    fun updateTarget(itemId: Long, target: WorkoutTarget) {
        viewModelScope.launch { workouts.updateTarget(itemId, target) }
    }

    fun moveBlock(itemId: Long, delta: Int) {
        if (delta == 0) return
        val currentBlocks = state.value.blocks
        val blockIndex = currentBlocks.indexOfFirst { block -> block.any { it.id == itemId } }
        val targetIndex = blockIndex + delta
        if (blockIndex < 0 || targetIndex !in currentBlocks.indices) return
        val label = currentBlocks[blockIndex].firstOrNull { it.id == itemId }?.exercise?.name
            ?: currentBlocks[blockIndex].first().exercise.name
        announcement.value = "$label, posição ${targetIndex + 1} de ${currentBlocks.size}"
        viewModelScope.launch {
            pendingQueue.flush()
            workouts.moveBlock(itemId, delta)
        }
    }

    fun joinWithNext(itemId: Long) {
        viewModelScope.launch {
            pendingQueue.flush()
            workouts.joinWithNext(itemId)
        }
    }

    fun split(itemId: Long) {
        viewModelScope.launch {
            pendingQueue.flush()
            workouts.split(itemId)
        }
    }

    fun removeItem(itemId: Long, windowMs: Long = UNDO_WINDOW_MS) {
        pendingQueue.submit(itemKey(itemId), windowMs) {
            workouts.removeItem(itemId)
        }
    }

    fun undoRemove() {
        pendingQueue.undo()
    }

    fun flushPending() {
        queueScope.launch { pendingQueue.flush() }
    }

    fun clearAnnouncement() {
        announcement.value = null
    }

    private fun itemKey(id: Long): String = "workout_item_$id"
}
