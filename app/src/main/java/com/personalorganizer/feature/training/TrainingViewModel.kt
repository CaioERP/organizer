package com.personalorganizer.feature.training

import com.personalorganizer.R
import android.content.res.Resources
import com.personalorganizer.core.workout.WorkoutRunner
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.domain.workout.WorkoutSession
import com.personalorganizer.domain.workout.isStale
import com.personalorganizer.domain.workout.suggestedWorkoutId
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.data.repo.WorkoutRepository
import com.personalorganizer.domain.workout.WorkoutSummary
import com.personalorganizer.feature.training.session.StaleWorkoutInfo
import com.personalorganizer.feature.training.session.toStaleWorkoutInfo
import com.personalorganizer.ui.common.PendingActionQueue
import com.personalorganizer.ui.common.UNDO_WINDOW_MS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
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
    val activeWorkout: ActiveWorkoutSummary? = null,
    val staleSession: StaleWorkoutInfo? = null,
    val alreadyRunningId: Long? = null,
    val starting: Boolean = false,
    val staleBusy: Boolean = false,
    val staleSaveFailed: Boolean = false,
    val hasPendingDeletion: Boolean = false,
    /** Começar ou criar um treino não gravou: a tela avisa uma vez. */
    val actionFailed: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class TrainingViewModel(
    private val workouts: WorkoutRepository,
    private val logicalDay: LogicalDay,
    private val sessions: SessionRepository? = null,
    private val runner: WorkoutRunner? = null,
    appScope: CoroutineScope? = null,
) : ViewModel() {
    private val queueScope = appScope ?: viewModelScope
    private val pendingQueue = PendingActionQueue(queueScope)
    private var creating = false
    private val starting = MutableStateFlow(false)
    private val alreadyRunningId = MutableStateFlow<Long?>(null)
    private val refreshTick = MutableStateFlow(0)
    private val staleDismissedAt = MutableStateFlow<Long?>(null)
    private val staleBusy = MutableStateFlow(false)
    private val staleSaveFailed = MutableStateFlow(false)
    private val actionFailed = MutableStateFlow(false)
    private var lastStaleAction: (suspend () -> Unit)? = null

    private val activeSessionFlow: Flow<WorkoutSession?> = sessions?.observeActiveId()
        ?.flatMapLatest { id ->
            if (id == null) flowOf(null) else sessions.observeSession(id)
        }
        ?.map { it?.takeIf { s -> s.endedAt == null } }
        ?: flowOf(null)

    private val uiFlagsFlow = combine(
        alreadyRunningId,
        starting,
        staleDismissedAt,
        staleBusy,
        combine(staleSaveFailed, actionFailed) { saveFailed, failed -> saveFailed to failed },
    ) { runningId, isStarting, dismissedAt, isStaleBusy, failures ->
        UiFlags(runningId, isStarting, dismissedAt, isStaleBusy, failures.first, failures.second)
    }

    private data class UiFlags(
        val alreadyRunningId: Long?,
        val starting: Boolean,
        val staleDismissedAt: Long?,
        val staleBusy: Boolean,
        val staleSaveFailed: Boolean,
        val actionFailed: Boolean,
    )

    val state: StateFlow<TrainingUiState> = combine(
        workouts.observeSummaries(),
        pendingQueue.hidden,
        activeSessionFlow,
        refreshTick,
        uiFlagsFlow,
    ) { list, hidden, activeSession, _, flags ->
        val visible = list.filterNot { workoutKey(it.id) in hidden }
        // O selo é recalculado sobre o que está na tela: o treino com exclusão pendente não o segura.
        val suggested = suggestedWorkoutId(visible)
        val marked = visible.map { it.copy(suggested = it.id == suggested) }
        val ordered = if (suggested == null) {
            marked
        } else {
            val top = marked.firstOrNull { it.id == suggested }
            val rest = marked.filterNot { it.id == suggested }
            if (top != null) listOf(top) + rest else marked
        }
        val stale = activeSession
            ?.takeIf { flags.staleDismissedAt != it.lastActivityAt && isStale(it, logicalDay.nowMillis()) }
            ?.toStaleWorkoutInfo()
        TrainingUiState(
            loaded = true,
            today = logicalDay.today(),
            workouts = ordered,
            activeWorkout = activeSession?.toActiveWorkoutSummary(),
            staleSession = stale,
            alreadyRunningId = flags.alreadyRunningId,
            starting = flags.starting,
            staleBusy = flags.staleBusy,
            staleSaveFailed = flags.staleSaveFailed,
            hasPendingDeletion = hidden.isNotEmpty(),
            actionFailed = flags.actionFailed,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TrainingUiState(today = logicalDay.today()),
    )

    fun refreshNow() {
        staleDismissedAt.value = null
        refreshTick.update { it + 1 }
    }

    fun startWorkout(
        workoutId: Long?,
        exerciseCount: Int?,
        onOpenBuilder: (Long) -> Unit,
        onOpenSession: (Long) -> Unit,
    ) {
        if (workoutId != null && exerciseCount == 0) {
            onOpenBuilder(workoutId)
            return
        }
        if (starting.value) return
        starting.value = true
        viewModelScope.launch {
            try {
                when (val result = runner?.start(workoutId)) {
                    is StartResult.Started -> onOpenSession(result.id)
                    is StartResult.AlreadyRunning -> alreadyRunningId.value = result.id
                    null -> Unit
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                actionFailed.value = true
            } finally {
                starting.value = false
            }
        }
    }

    fun actionFailedShown() {
        actionFailed.value = false
    }

    fun dismissAlreadyRunning() {
        alreadyRunningId.value = null
    }

    fun finishStale(sessionId: Long, endedAt: Long, onFinished: (Long) -> Unit) {
        runStaleAction {
            if (runner?.finish(sessionId, endedAt = endedAt) == true) {
                onFinished(sessionId)
            } else if (runner != null) {
                // Não encerrou: não é sucesso. Se a sessão acabou noutro lugar, o aviso some com o próximo ciclo.
                error("finish refused")
            }
        }
    }

    fun continueStale(sessionId: Long) {
        runStaleAction {
            runner?.touch(sessionId)
            refreshTick.update { it + 1 }
        }
    }

    fun discardStale(sessionId: Long) {
        runStaleAction {
            runner?.discard(sessionId)
        }
    }

    fun retryStale() {
        val action = lastStaleAction ?: return
        runStaleAction(action)
    }

    fun dismissStaleForVisit() {
        staleDismissedAt.value = state.value.activeWorkout?.lastActivityAt
        // Quem desistiu não pode ter a ação falha repetida pelo "Tentar de novo".
        lastStaleAction = null
        staleSaveFailed.value = false
    }

    private fun runStaleAction(action: suspend () -> Unit) {
        if (staleBusy.value) return
        lastStaleAction = action
        staleBusy.value = true
        staleSaveFailed.value = false
        viewModelScope.launch {
            try {
                action()
                lastStaleAction = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                staleSaveFailed.value = true
            } finally {
                staleBusy.value = false
            }
        }
    }

    fun create(name: String, onCreated: (Long) -> Unit) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || creating) return
        creating = true
        viewModelScope.launch {
            try {
                val id = workouts.create(trimmed)
                onCreated(id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                actionFailed.value = true
            } finally {
                creating = false
            }
        }
    }

    fun rename(id: Long, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        launchAction { workouts.rename(id, trimmed) }
    }

    fun duplicate(id: Long, copySuffix: String) {
        launchAction { workouts.duplicate(id, copySuffix) }
    }

    fun moveWorkout(id: Long, delta: Int) {
        if (delta == 0) return
        // O vizinho é o do cartão: o treino sugerido sobe para o topo, mas não tira ninguém do lugar na ordem.
        val visible = state.value.workouts.filterNot { it.suggested }
        val neighbour = visible.getOrNull(visible.indexOfFirst { it.id == id } + delta)?.id ?: return
        launchAction {
            pendingQueue.flush()
            workouts.swapWorkouts(id, neighbour)
        }
    }

    private fun launchAction(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                actionFailed.value = true
            }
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
