package com.personalorganizer.feature.training

import com.personalorganizer.R
import android.content.res.Resources
import com.personalorganizer.domain.workout.suggestedWorkoutId
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.repo.WorkoutRepository
import com.personalorganizer.domain.workout.WorkoutSummary
import com.personalorganizer.ui.common.PendingActionQueue
import com.personalorganizer.ui.common.UNDO_WINDOW_MS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Texto do último treino ("último hoje", "último ontem", "último há N dias", "ainda não feito"). */
fun lastDoneText(res: Resources, lastDoneDay: LocalDate?, today: LocalDate): String =
    if (lastDoneDay == null) {
        res.getString(R.string.training_meta_never_done)
    } else {
        val days = ChronoUnit.DAYS.between(lastDoneDay, today)
        when {
            days <= 0L -> res.getString(R.string.training_meta_done_today)
            days == 1L -> res.getString(R.string.training_meta_done_yesterday)
            else -> res.getQuantityString(R.plurals.training_meta_done_days_ago, days.toInt(), days.toInt())
        }
    }

/** Metadados com vírgula, sem ponto médio. */
fun workoutMetadata(res: Resources, summary: WorkoutSummary, today: LocalDate): String {
    val count = summary.exerciseCount
    val countPart = if (count == 0) {
        res.getString(R.string.training_meta_no_exercises)
    } else {
        res.getQuantityString(R.plurals.training_meta_exercises, count, count)
    }
    val last = summary.lastDoneDay
    if (last == null && count == 0) return countPart
    val lastPart = lastDoneText(res, last, today)
    return res.getString(R.string.training_meta_join, countPart, lastPart)
}

data class TrainingUiState(
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val workouts: List<WorkoutSummary> = emptyList(),
)

class TrainingViewModel(
    private val workouts: WorkoutRepository,
    private val logicalDay: LogicalDay,
    appScope: CoroutineScope? = null,
) : ViewModel() {
    private val queueScope = appScope ?: viewModelScope
    private val pendingQueue = PendingActionQueue(queueScope)
    private var creating = false

    val state: StateFlow<TrainingUiState> = combine(
        workouts.observeSummaries(),
        pendingQueue.hidden,
    ) { list, hidden ->
        val visible = list.filterNot { workoutKey(it.id) in hidden }
        // O selo é recalculado sobre o que está na tela: o treino com exclusão pendente não o segura.
        val suggested = suggestedWorkoutId(visible)
        TrainingUiState(
            loaded = true,
            today = logicalDay.today(),
            workouts = visible.map { it.copy(suggested = it.id == suggested) },
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TrainingUiState(today = logicalDay.today()),
    )

    fun create(name: String, onCreated: (Long) -> Unit) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || creating) return
        creating = true
        viewModelScope.launch {
            try {
                val id = workouts.create(trimmed)
                onCreated(id)
            } finally {
                creating = false
            }
        }
    }

    fun rename(id: Long, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch { workouts.rename(id, trimmed) }
    }

    fun duplicate(id: Long, copySuffix: String) {
        viewModelScope.launch { workouts.duplicate(id, copySuffix) }
    }

    fun moveWorkout(id: Long, delta: Int) {
        if (delta == 0) return
        viewModelScope.launch {
            pendingQueue.flush()
            workouts.moveWorkout(id, delta)
        }
    }

    fun deleteWorkout(id: Long, windowMs: Long = UNDO_WINDOW_MS) {
        pendingQueue.submit(workoutKey(id), windowMs) {
            workouts.delete(id)
        }
    }

    fun undoDelete() {
        pendingQueue.undo()
    }

    fun flushPending() {
        queueScope.launch { pendingQueue.flush() }
    }

    private fun workoutKey(id: Long): String = "workout_$id"
}
