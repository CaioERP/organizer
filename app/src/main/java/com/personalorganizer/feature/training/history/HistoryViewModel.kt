package com.personalorganizer.feature.training.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.repo.HistoryEntry
import com.personalorganizer.data.repo.HistoryRepository
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.writeWorkoutCsv
import com.personalorganizer.ui.common.PendingActionQueue
import com.personalorganizer.ui.common.UNDO_WINDOW_MS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDate
import java.time.YearMonth

enum class HistoryExportMessage { Done, Failed }

data class HistoryMonthGroup(
    val month: YearMonth,
    val entries: List<HistoryEntry>,
)

data class HistoryUiState(
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val groups: List<HistoryMonthGroup> = emptyList(),
    val hasPendingDeletion: Boolean = false,
    val deleteFailed: Boolean = false,
    val exporting: Boolean = false,
    val exportMessage: HistoryExportMessage? = null,
)

class HistoryViewModel(
    private val history: HistoryRepository,
    private val logicalDay: LogicalDay,
    appScope: CoroutineScope? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val queueScope = appScope ?: viewModelScope
    private val deleteFailed = MutableStateFlow(false)
    private val pendingQueue = PendingActionQueue(
        queueScope,
        onError = { _ -> deleteFailed.value = true },
    )
    private val exporting = MutableStateFlow(false)
    private val exportMessage = MutableStateFlow<HistoryExportMessage?>(null)

    val state: StateFlow<HistoryUiState> = combine(
        history.observeEntries(),
        pendingQueue.hidden,
        deleteFailed,
        exporting,
        exportMessage,
    ) { entries, hidden, failedToDelete, isExporting, message ->
        val visible = entries.filterNot { sessionKey(it.id) in hidden }
        val grouped = visible
            .groupBy { YearMonth.from(it.day) }
            .map { (month, list) -> HistoryMonthGroup(month, list) }
        HistoryUiState(
            loaded = true,
            today = logicalDay.today(),
            groups = grouped,
            hasPendingDeletion = hidden.isNotEmpty(),
            deleteFailed = failedToDelete,
            exporting = isExporting,
            exportMessage = message,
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

    fun export(
        muscleLabel: (MuscleGroup) -> String,
        typeLabel: (ExerciseType) -> String,
        open: () -> OutputStream?,
        documentSize: () -> Long? = { null },
        deleteDocument: () -> Unit = {},
    ) {
        if (exporting.value) return
        exporting.value = true
        exportMessage.value = null
        viewModelScope.launch {
            var opened = false
            var written = false
            suspend fun cleanupIncompleteDocument() {
                try {
                    withContext(NonCancellable + io) {
                        if (!written && (opened || documentSize() == 0L)) {
                            deleteDocument()
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            val outcome = try {
                withContext(io) {
                    val rows = history.exportRows(muscleLabel, typeLabel)
                    val out = open() ?: throw IOException("sem destino")
                    opened = true
                    out.use { stream -> writeWorkoutCsv(rows.asSequence(), stream) }
                    // Escrito e fechado por inteiro: um cancelamento depois daqui não apaga o arquivo.
                    written = true
                }
                HistoryExportMessage.Done
            } catch (e: CancellationException) {
                cleanupIncompleteDocument()
                throw e
            } catch (_: Throwable) {
                cleanupIncompleteDocument()
                HistoryExportMessage.Failed
            } finally {
                exporting.value = false
            }
            exportMessage.value = outcome
        }
    }

    fun reportExportFailed() {
        exportMessage.value = HistoryExportMessage.Failed
    }

    fun consumeExportMessage() {
        exportMessage.value = null
    }

    fun consumeDeleteFailed() {
        deleteFailed.value = false
    }

    private fun sessionKey(id: Long): String = "history_session_$id"
}
