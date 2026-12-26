package com.personalorganizer.feature.training.body

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.media.MediaQuotaException
import com.personalorganizer.data.media.StageResult
import com.personalorganizer.data.media.StagedMedia
import com.personalorganizer.data.media.WorkoutMediaStore
import com.personalorganizer.data.repo.BodyRepository
import com.personalorganizer.data.repo.ProgressPhoto
import com.personalorganizer.ui.common.PendingActionQueue
import com.personalorganizer.ui.common.UNDO_WINDOW_MS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

const val MAX_GALLERY_BATCH = 10

data class ProgressPhotoGroup(
    val day: LocalDate,
    val photos: List<ProgressPhoto>,
)

sealed interface ProgressPhotosNotice {
    data class PartialFailure(val count: Int) : ProgressPhotosNotice
    data class QuotaExceeded(val failedCount: Int = 0) : ProgressPhotosNotice
    data class NoSpace(val failedCount: Int = 0) : ProgressPhotosNotice
    data object BatchLimit : ProgressPhotosNotice

    /** Além de [cause], a escolha passou do limite e o que sobrou nem foi tentado. */
    data class FailedOverLimit(val cause: ProgressPhotosNotice) : ProgressPhotosNotice
}

data class ProgressPhotosUiState(
    val loaded: Boolean = false,
    val today: LocalDate,
    val groups: List<ProgressPhotoGroup> = emptyList(),
    val totalCount: Int = 0,
    val usedBytes: Long = 0L,
    val importing: Boolean = false,
    val notice: ProgressPhotosNotice? = null,
)

class ProgressPhotosViewModel(
    private val body: BodyRepository,
    private val workoutMedia: WorkoutMediaStore,
    private val logicalDay: LogicalDay,
    private val appContext: Context,
    private val appScope: CoroutineScope,
) : ViewModel() {
    private val pendingQueue = PendingActionQueue(appScope)
    private val importingCount = MutableStateFlow(0)
    private val usedBytes = MutableStateFlow(0L)
    private val notice = MutableStateFlow<ProgressPhotosNotice?>(null)

    val state: StateFlow<ProgressPhotosUiState> = combine(
        body.observePhotos(),
        pendingQueue.hidden,
        usedBytes,
        importingCount,
        notice,
    ) { photos, hidden, bytes, importing, currentNotice ->
        val visible = photos.filterNot { key(it.id) in hidden }
        val grouped = visible
            .groupBy { it.day }
            .entries
            .map { (day, items) -> ProgressPhotoGroup(day, items) }
        ProgressPhotosUiState(
            loaded = true,
            today = logicalDay.today(),
            groups = grouped,
            totalCount = visible.size,
            usedBytes = bytes,
            importing = importing > 0,
            notice = currentNotice,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ProgressPhotosUiState(today = logicalDay.today()),
    )

    init {
        viewModelScope.launch {
            body.observePhotos().collect {
                usedBytes.value = workoutMedia.usedBytes()
            }
        }
    }

    fun refreshUsage() {
        viewModelScope.launch {
            usedBytes.value = workoutMedia.usedBytes()
        }
    }

    fun clearNotice() {
        notice.value = null
    }

    fun importCameraPhoto(path: String?, success: Boolean, day: LocalDate) {
        val file = path?.let(::File)
        if (!success || file == null || !file.exists()) {
            file?.delete()
            if (success) notice.value = ProgressPhotosNotice.PartialFailure(1)
            return
        }
        importingCount.update { it + 1 }
        appScope.launch {
            try {
                val outcome = when (val staged = workoutMedia.stagePhotoFile(file)) {
                    is StageResult.Ready -> commitStaged(staged.media, day)
                    StageResult.NoSpace -> AddOutcome.NoSpace
                    StageResult.VideoTooLarge, StageResult.Unreadable -> AddOutcome.Failed
                }
                outcome.toNotice(failedCount = if (outcome == AddOutcome.Ok) 0 else 1)
                    ?.let { notice.value = it }
            } finally {
                withContext(NonCancellable + Dispatchers.IO) {
                    file.delete()
                    usedBytes.value = workoutMedia.usedBytes()
                    importingCount.update { (it - 1).coerceAtLeast(0) }
                }
            }
        }
    }

    fun importGalleryPhotos(uris: List<Uri>, day: LocalDate) {
        val truncated = uris.size > MAX_GALLERY_BATCH
        val batch = uris.take(MAX_GALLERY_BATCH)
        if (batch.isEmpty()) return
        importingCount.update { it + 1 }
        appScope.launch {
            var added = 0
            var quota = false
            var noSpace = false
            var failed = 0
            try {
                for (uri in batch) {
                    when (tryAdd(uri, day)) {
                        AddOutcome.Ok -> added++
                        AddOutcome.Quota -> {
                            quota = true
                            failed++
                        }
                        AddOutcome.NoSpace -> {
                            noSpace = true
                            failed++
                        }
                        AddOutcome.Failed -> failed++
                    }
                }
                val batchFailedCount = if (added > 0 || failed > 1) failed else 0
                val failure = when {
                    quota -> ProgressPhotosNotice.QuotaExceeded(batchFailedCount)
                    noSpace -> ProgressPhotosNotice.NoSpace(batchFailedCount)
                    failed > 0 -> ProgressPhotosNotice.PartialFailure(failed)
                    else -> null
                }
                val resultNotice = when {
                    !truncated -> failure
                    failure == null -> ProgressPhotosNotice.BatchLimit
                    else -> ProgressPhotosNotice.FailedOverLimit(failure)
                }
                if (resultNotice != null) notice.value = resultNotice
            } finally {
                withContext(NonCancellable + Dispatchers.IO) {
                    usedBytes.value = workoutMedia.usedBytes()
                    importingCount.update { (it - 1).coerceAtLeast(0) }
                }
            }
        }
    }

    fun deletePhoto(id: Long, windowMs: Long = UNDO_WINDOW_MS) {
        pendingQueue.submit(key(id), windowMs) {
            body.deletePhoto(id)
            usedBytes.value = workoutMedia.usedBytes()
        }
    }

    fun undoDelete() {
        pendingQueue.undo()
    }

    fun flushPending() {
        appScope.launch { pendingQueue.flush() }
    }

    private suspend fun tryAdd(uri: Uri, day: LocalDate): AddOutcome {
        return when (val staged = workoutMedia.stage(uri, appContext.contentResolver)) {
            is StageResult.Ready -> commitStaged(staged.media, day)
            StageResult.NoSpace -> AddOutcome.NoSpace
            StageResult.VideoTooLarge, StageResult.Unreadable -> AddOutcome.Failed
        }
    }

    private suspend fun commitStaged(staged: StagedMedia, day: LocalDate): AddOutcome {
        return try {
            body.addPhoto(day, staged)
            AddOutcome.Ok
        } catch (_: MediaQuotaException) {
            workoutMedia.discard(staged)
            AddOutcome.Quota
        } catch (e: CancellationException) {
            workoutMedia.discard(staged)
            throw e
        } catch (_: Throwable) {
            workoutMedia.discard(staged)
            AddOutcome.Failed
        }
    }

    private fun AddOutcome.toNotice(failedCount: Int): ProgressPhotosNotice? = when (this) {
        AddOutcome.Ok -> null
        AddOutcome.Quota -> ProgressPhotosNotice.QuotaExceeded()
        AddOutcome.NoSpace -> ProgressPhotosNotice.NoSpace()
        AddOutcome.Failed -> ProgressPhotosNotice.PartialFailure(failedCount)
    }

    private enum class AddOutcome { Ok, Quota, NoSpace, Failed }

    private fun key(id: Long): String = "progress_photo_$id"
}
