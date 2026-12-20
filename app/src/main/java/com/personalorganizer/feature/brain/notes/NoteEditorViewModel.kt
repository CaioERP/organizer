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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.time.LocalDate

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
    val importingPhoto: Boolean = false,
) {
    val canSave: Boolean
        get() = !saving && (title.isNotBlank() || body.isNotBlank() || photos.isNotEmpty())
}

class NoteEditorViewModel(
    private val noteId: Long?,
    initialEpochDay: Long?,
    private val notes: NoteRepository,
    private val tags: TagRepository,
    private val photoStore: PhotoStore,
    private val logicalDay: LogicalDay,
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
    private var persisted = false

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
                    _state.update { current ->
                        current.copy(
                            title = existing.title.orEmpty(),
                            body = existing.body,
                            day = existing.day,
                            selectedTags = existing.tags,
                            photos = existing.photos + pendingAddedPhotos,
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
        pendingAddedPhotos.add(photo)
        _state.update { it.copy(photos = it.photos + photo) }
    }

    fun importPhoto(openStream: () -> InputStream?) {
        viewModelScope.launch {
            _state.update { it.copy(importingPhoto = true) }
            val stored = withContext(Dispatchers.IO) {
                runCatching {
                    openStream()?.use { input ->
                        photoStore.save(input, openStream)
                    }
                }.getOrNull()
            }
            if (stored != null) {
                addStoredPhoto(stored)
            }
            _state.update { it.copy(importingPhoto = false) }
        }
    }

    fun removePhoto(fileName: String) {
        _state.update { current ->
            current.copy(photos = current.photos.filterNot { it.fileName == fileName })
        }
        val removedPending = pendingAddedPhotos.removeAll { it.fileName == fileName }
        if (removedPending) {
            viewModelScope.launch(Dispatchers.IO) {
                photoStore.delete(fileName)
            }
        } else {
            removedExistingPhotos.add(fileName)
        }
    }

    fun save(onSaved: (Long) -> Unit) {
        val snapshot = _state.value
        if (!snapshot.canSave) return
        _state.update { it.copy(saving = true) }
        val toAdd = pendingAddedPhotos.toList()
        val toRemove = removedExistingPhotos.toList()
        viewModelScope.launch {
            val savedId = withContext(NonCancellable) {
                val id = notes.save(
                    id = noteId,
                    day = snapshot.day,
                    title = snapshot.title,
                    body = snapshot.body,
                    tags = snapshot.selectedTags,
                )
                for (fileName in toRemove) {
                    notes.removePhoto(id, fileName)
                }
                for (photo in toAdd) {
                    notes.addPhoto(id, photo)
                }
                pendingAddedPhotos.clear()
                removedExistingPhotos.clear()
                persisted = true
                id
            }
            _state.update { it.copy(saving = false) }
            onSaved(savedId)
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val id = noteId ?: return
        _state.update { it.copy(saving = true) }
        val pending = pendingAddedPhotos.toList()
        viewModelScope.launch {
            withContext(NonCancellable) {
                pending.forEach { photoStore.delete(it.fileName) }
                pendingAddedPhotos.clear()
                removedExistingPhotos.clear()
                notes.delete(id)
                persisted = true
            }
            _state.update { it.copy(saving = false) }
            onDeleted()
        }
    }

    override fun onCleared() {
        super.onCleared()
        if (!persisted && pendingAddedPhotos.isNotEmpty()) {
            val orphans = pendingAddedPhotos.toList()
            pendingAddedPhotos.clear()
            orphans.forEach { photo ->
                try {
                    photoStore.delete(photo.fileName)
                } catch (_: Throwable) {
                }
            }
        }
    }
}
