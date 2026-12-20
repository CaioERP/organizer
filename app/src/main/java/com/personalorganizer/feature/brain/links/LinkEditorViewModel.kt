package com.personalorganizer.feature.brain.links

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.text.extractUrl
import com.personalorganizer.core.text.normalizeKey
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.repo.LinkRepository
import com.personalorganizer.data.repo.TagRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class LinkEditorUiState(
    val isEditing: Boolean = false,
    val url: String = "",
    val description: String = "",
    val title: String = "",
    val day: LocalDate,
    val today: LocalDate,
    val selectedTags: List<String> = emptyList(),
    val availableTags: List<String> = emptyList(),
    val saving: Boolean = false,
) {
    val canSave: Boolean
        get() = !saving && extractUrl(url) != null
}

class LinkEditorViewModel(
    private val linkId: Long?,
    prefillText: String?,
    initialEpochDay: Long?,
    private val links: LinkRepository,
    private val tags: TagRepository,
    logicalDay: LogicalDay,
) : ViewModel() {
    private val today: LocalDate = logicalDay.today()
    private val initialDay: LocalDate = initialEpochDay?.let(LocalDate::ofEpochDay) ?: today

    private val _state: MutableStateFlow<LinkEditorUiState>
    val state: StateFlow<LinkEditorUiState>

    init {
        var initUrl = ""
        var initDesc = ""
        if (linkId == null && !prefillText.isNullOrBlank()) {
            val extracted = extractUrl(prefillText)
            if (extracted != null) {
                initUrl = extracted
            } else {
                initDesc = prefillText.trim()
            }
        }
        _state = MutableStateFlow(
            LinkEditorUiState(
                isEditing = linkId != null,
                url = initUrl,
                description = initDesc,
                day = initialDay,
                today = today,
            ),
        )
        state = _state.asStateFlow()

        viewModelScope.launch {
            tags.observeAll().collect { list ->
                _state.update { it.copy(availableTags = list.map { t -> t.name }) }
            }
        }
        if (linkId != null) {
            viewModelScope.launch {
                val existing = links.get(linkId)
                if (existing != null) {
                    _state.update { current ->
                        current.copy(
                            url = existing.url,
                            description = existing.description,
                            title = existing.title.orEmpty(),
                            day = existing.day,
                            selectedTags = existing.tags,
                        )
                    }
                }
            }
        }
    }

    fun setUrl(value: String) {
        _state.update { it.copy(url = value) }
    }

    fun setDescription(value: String) {
        _state.update { it.copy(description = value) }
    }

    fun setTitle(value: String) {
        _state.update { it.copy(title = value) }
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

    fun save(onSaved: (Long) -> Unit) {
        val snapshot = _state.value
        val validUrl = extractUrl(snapshot.url) ?: return
        if (snapshot.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val savedId = withContext(NonCancellable) {
                links.save(
                    id = linkId,
                    day = snapshot.day,
                    url = validUrl,
                    title = snapshot.title.trim().takeIf { it.isNotEmpty() },
                    description = snapshot.description,
                    tags = snapshot.selectedTags,
                )
            }
            _state.update { it.copy(saving = false) }
            onSaved(savedId)
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val id = linkId ?: return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            withContext(NonCancellable) {
                links.delete(id)
            }
            _state.update { it.copy(saving = false) }
            onDeleted()
        }
    }
}
