package com.personalorganizer.feature.training.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.repo.HistoryEntry
import com.personalorganizer.data.repo.HistoryRepository
import com.personalorganizer.ui.common.PendingActionQueue
import com.personalorganizer.ui.common.UNDO_WINDOW_MS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

data class HistoryMonthGroup(
    val month: YearMonth,
    val entries: List<HistoryEntry>,
)

data class HistoryUiState(
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val groups: List<HistoryMonthGroup> = emptyList(),
    val hasPendingDeletion: Boolean = false,
)

class HistoryViewModel(
    private val history: HistoryRepository,
    private val logicalDay: LogicalDay,
    appScope: CoroutineScope? = null,
) : ViewModel() {
    private val queueScope = appScope ?: viewModelScope
    private val pendingQueue = PendingActionQueue(queueScope)

    val state: StateFlow<HistoryUiState> = combine(
        history.observeEntries(),
        pendingQueue.hidden,
    ) { entries, hidden ->
        val visible = entries.filterNot { sessionKey(it.id) in hidden }
        val grouped = visible
            .groupBy { YearMonth.from(it.day) }
            .map { (month, list) -> HistoryMonthGroup(month, list) }
        HistoryUiState(
            loaded = true,
            today = logicalDay.today(),
            groups = grouped,
            hasPendingDeletion = hidden.isNotEmpty(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HistoryUiState(today = logicalDay.today()),
    )

    fun deleteSession(id: Long, windowMs: Long = UNDO_WINDOW_MS) {
        pendingQueue.submit(sessionKey(id), windowMs) {
            history.delete(id)
        }
    }

    fun undoDelete(): Boolean = pendingQueue.undo()

    fun flushPending() {
        queueScope.launch(start = CoroutineStart.UNDISPATCHED) {
            pendingQueue.flush()
        }
    }

    private fun sessionKey(id: Long): String = "history_session_$id"
}
