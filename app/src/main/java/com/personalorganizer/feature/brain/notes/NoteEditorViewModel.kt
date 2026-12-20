package com.personalorganizer.feature.brain.notes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.text.normalizeKey
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.photos.PhotoStore
import com.personalorganizer.data.photos.StoredPhoto
import com.personalorganizer.data.repo.NoteRepository
import com.personalorganizer.data.repo.TagRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.time.LocalDate
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

data class NoteEditorUiState(
    val isEditing: Boolean = false,
    val title: String = "",
    val body: String = "",
    val day: LocalDate,
    val today: LocalDate,
    val selectedTags: List<String> = emptyList(),
    val availableTags: List<String> = emptyList(),
    val photos: List<StoredPhoto> = emptyList(),
    val saving: Boolean = false,
    val importingCount: Int = 0,
) {
    val importingPhoto: Boolean get() = importingCount > 0

    val canSave: Boolean
        get() = !saving && importingCount == 0 && (title.isNotBlank() || body.isNotBlank() || photos.isNotEmpty())
}

class NoteEditorViewModel(
    private val noteId: Long?,
    initialEpochDay: Long?,
    private val notes: NoteRepository,
    private val tags: TagRepository,
    private val photoStore: PhotoStore,
    private val logicalDay: LogicalDay,
    private val extraSaveContext: CoroutineContext = EmptyCoroutineContext,
) : ViewModel() {
    private val today: LocalDate = logicalDay.today()
    private val initialDay: LocalDate = initialEpochDay?.let(LocalDate::ofEpochDay) ?: today

    private val _state = MutableStateFlow(
        NoteEditorUiState(
            isEditing = noteId != null,
            day = initialDay,
            today = today,
        ),
    )
    val state: StateFlow<NoteEditorUiState> = _state.asStateFlow()

    private val pendingAddedPhotos = mutableListOf<StoredPhoto>()
    private val removedExistingPhotos = mutableSetOf<String>()
    private val lock = Any()
    private var persisted = false
    private var cleared = false

    init {
        viewModelScope.launch {
            tags.observeAll().collect { list ->
                _state.update { it.copy(availableTags = list.map { t -> t.name }) }
            }
        }
        if (noteId != null) {
            viewModelScope.launch {
                val existing = notes.get(noteId)
                if (existing != null) {
                    val pendingSnapshot = synchronized(lock) { pendingAddedPhotos.toList() }
                    _state.update { current ->
                        current.copy(
                            title = existing.title.orEmpty(),
                            body = existing.body,
                            day = existing.day,
                            selectedTags = existing.tags,
                            photos = existing.photos + pendingSnapshot,
                        )
                    }
                }
            }
        }
    }

    fun setTitle(value: String) {
        _state.update { it.copy(title = value) }
    }

    fun setBody(value: String) {
        _state.update { it.copy(body = value) }
    }

    fun setDay(day: LocalDate) {
        _state.update { it.copy(day = day) }
    }

    fun toggleTag(tag: String) {
        val key = normalizeKey(tag)
        if (key.isEmpty()) return
        _state.update { current ->
            val exists = current.selectedTags.any { normalizeKey(it) == key }
            val next = if (exists) {
                current.selectedTags.filterNot { normalizeKey(it) == key }
            } else {
                current.selectedTags + tag.trim()
            }
            current.copy(selectedTags = next)
        }
    }

    fun addTag(tag: String) {
        val trimmed = tag.trim()
        val key = normalizeKey(trimmed)
        if (key.isEmpty()) return
        _state.update { current ->
            val canonical = current.availableTags.firstOrNull { normalizeKey(it) == key } ?: trimmed
            if (current.selectedTags.any { normalizeKey(it) == key }) {
                current
            } else {
                current.copy(selectedTags = current.selectedTags + canonical)
            }
        }
    }

    fun addStoredPhoto(photo: StoredPhoto) {
        synchronized(lock) { pendingAddedPhotos.add(photo) }
        _state.update { it.copy(photos = it.photos + photo) }
    }

    /** Registers an imported photo unless the editor is already saved/closed. */
    private fun registerImported(photo: StoredPhoto): Boolean = synchronized(lock) {
        if (persisted || cleared) {
            false
        } else {
            pendingAddedPhotos.add(photo)
            true
        }
    }

    /**
     * Imports one photo. Several imports may be in flight (multi-select); [importingCount] keeps
     * Save disabled until all of them finish. [onFinished] always runs on IO once the stream has been
     * consumed (also when cancelled), so callers can delete temp files there.
     *
     * If the import is cancelled, or the editor was saved/cleared while it ran, the stored file is
     * deleted instead of being left behind in `filesDir/photos`.
     */
    fun importPhoto(onFinished: () -> Unit = {}, openStream: () -> InputStream?) {
        _state.update { it.copy(importingCount = it.importingCount + 1) }
        viewModelScope.launch {
            var stored: StoredPhoto? = null
            try {
                withContext(Dispatchers.IO) {
                    stored = try {
                        openStream()?.use { input -> photoStore.save(input, openStream) }
                    } catch (_: Exception) {
                        null
                    }
                }
            } finally {
                val photo = stored
                val cancelled = !isActive
                withContext(NonCancellable + Dispatchers.IO) {
                    val keep = photo != null && !cancelled && registerImported(photo)
                    if (photo != null && !keep) {
                        try {
                            photoStore.delete(photo.fileName)
                        } catch (_: Exception) {
                        }
                    }
                    try {
                        onFinished()
                    } catch (_: Exception) {
                    }
                    _state.update { current ->
                        current.copy(
                            photos = if (keep && photo != null) current.photos + photo else current.photos,
                            importingCount = (current.importingCount - 1).coerceAtLeast(0),
                        )
                    }
                }
            }
        }
    }

    fun removePhoto(fileName: String) {
        _state.update { current ->
            current.copy(photos = current.photos.filterNot { it.fileName == fileName })
        }
        val removedPending = synchronized(lock) { pendingAddedPhotos.removeAll { it.fileName == fileName } }
        if (removedPending) {
            viewModelScope.launch(Dispatchers.IO) {
                photoStore.delete(fileName)
            }
        } else {
            synchronized(lock) { removedExistingPhotos.add(fileName) }
        }
    }

    fun save(onSaved: (Long) -> Unit) {
        val snapshot = _state.value
        if (!snapshot.canSave) return
        _state.update { it.copy(saving = true) }
        // Take ownership of the pending photos synchronously, before anything can suspend: from
        // here on onCleared() must not delete them, and late imports must discard themselves.
        val (toAdd, toRemove) = synchronized(lock) {
            val added = pendingAddedPhotos.toList()
            val removed = removedExistingPhotos.toList()
            pendingAddedPhotos.clear()
            removedExistingPhotos.clear()
            persisted = true
            added to removed
        }
        val remainingToAdd = toAdd.toMutableList()
        val remainingToRemove = toRemove.toMutableList()
        viewModelScope.launch(extraSaveContext) {
            val savedId = try {
                withContext(NonCancellable) {
                    val id = notes.save(
                        id = noteId,
                        day = snapshot.day,
                        title = snapshot.title,
                        body = snapshot.body,
                        tags = snapshot.selectedTags,
                    )
                    while (remainingToRemove.isNotEmpty()) {
                        val fileName = remainingToRemove.first()
                        notes.removePhoto(id, fileName)
                        remainingToRemove.removeAt(0)
                    }
                    while (remainingToAdd.isNotEmpty()) {
                        val photo = remainingToAdd.first()
                        notes.addPhoto(id, photo)
                        remainingToAdd.removeAt(0)
                    }
                    id
                }
            } catch (e: Throwable) {
                synchronized(lock) {
                    pendingAddedPhotos.addAll(remainingToAdd)
                    removedExistingPhotos.addAll(remainingToRemove)
                    persisted = false
                }
                _state.update { it.copy(saving = false) }
                throw e
            }
            _state.update { it.copy(saving = false) }
            onSaved(savedId)
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val id = noteId ?: return
        _state.update { it.copy(saving = true) }
        val pending = synchronized(lock) {
            val taken = pendingAddedPhotos.toList()
            pendingAddedPhotos.clear()
            removedExistingPhotos.clear()
            persisted = true
            taken
        }
        viewModelScope.launch {
            withContext(NonCancellable) {
                pending.forEach { photoStore.delete(it.fileName) }
                notes.delete(id)
            }
            _state.update { it.copy(saving = false) }
            onDeleted()
        }
    }

    override fun onCleared() {
        super.onCleared()
        val orphans = synchronized(lock) {
            cleared = true
            if (persisted) {
                emptyList()
            } else {
                pendingAddedPhotos.toList().also { pendingAddedPhotos.clear() }
            }
        }
        orphans.forEach { photo ->
            try {
                photoStore.delete(photo.fileName)
            } catch (_: Throwable) {
            }
        }
    }
}
