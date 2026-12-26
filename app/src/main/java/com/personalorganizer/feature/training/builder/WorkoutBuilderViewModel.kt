package com.personalorganizer.feature.training.builder

import com.personalorganizer.R
import android.content.res.Resources
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
fun targetSummary(res: Resources, target: WorkoutTarget, type: ExerciseType, showRest: Boolean = true): String {
    val parts = mutableListOf<String>()
    if (target.warmupSets > 0) {
        parts += res.getString(R.string.workout_summary_warmup, target.warmupSets)
    }
    val amount = when (type) {
        ExerciseType.LOAD_REPS, ExerciseType.BODYWEIGHT -> {
            val min = target.repsMin ?: 0
            val max = target.repsMax ?: min
            if (min == max) "$min" else res.getString(R.string.workout_summary_reps_range, min, max)
        }
        ExerciseType.TIME, ExerciseType.CARDIO -> formatDuration(target.seconds ?: 0)
    }
    parts += res.getQuantityString(R.plurals.workout_summary_sets, target.sets, target.sets, amount)
    if (showRest) {
        parts += if (target.restSeconds == 0) {
            res.getString(R.string.workout_summary_no_rest)
        } else {
            res.getString(R.string.workout_summary_rest, formatDuration(target.restSeconds))
        }
    }
    return parts.joinToString(", ")
}

/** Para onde um bloco foi parar; a tela monta a frase do aviso. [position] começa em 1. */
data class MovedBlock(val name: String, val position: Int, val count: Int)

data class WorkoutBuilderUiState(
    val loaded: Boolean = false,
    val deleted: Boolean = false,
    val workoutId: Long = 0L,
    val name: String = "",
    val blocks: List<List<WorkoutItem>> = emptyList(),
    val hasPendingRemoval: Boolean = false,
    val announcement: MovedBlock? = null,
)

class WorkoutBuilderViewModel(
    private val workoutId: Long,
    private val workouts: WorkoutRepository,
    appScope: CoroutineScope? = null,
) : ViewModel() {
    private val queueScope = appScope ?: viewModelScope
    private val pendingQueue = PendingActionQueue(queueScope)
    private val announcement = MutableStateFlow<MovedBlock?>(null)
    private val moveLock = Mutex()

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
                hasPendingRemoval = hidden.isNotEmpty(),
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
        viewModelScope.launch {
            // A posição anunciada vem do banco, depois de gravar: dois toques seguidos não leem a tela antiga.
            moveLock.withLock {
                pendingQueue.flush()
                val before = blockPosition(itemId) ?: return@withLock
                workouts.moveBlock(itemId, delta)
                val after = blockPosition(itemId) ?: return@withLock
                if (after.index != before.index) {
                    announcement.value = MovedBlock(after.label, after.index + 1, after.count)
                }
            }
        }
    }

    private data class BlockPosition(val label: String, val index: Int, val count: Int)

    private suspend fun blockPosition(itemId: Long): BlockPosition? {
        val blocks = blocksOf(workouts.observeWorkout(workoutId).first()?.items.orEmpty())
        val index = blocks.indexOfFirst { block -> block.any { it.id == itemId } }
        if (index < 0) return null
        return BlockPosition(blocks[index].first { it.id == itemId }.exercise.name, index, blocks.size)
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
