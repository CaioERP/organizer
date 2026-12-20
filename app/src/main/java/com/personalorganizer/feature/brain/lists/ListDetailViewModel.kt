package com.personalorganizer.feature.brain.lists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.data.db.ListEntity
import com.personalorganizer.data.db.ListItemEntity
import com.personalorganizer.data.repo.ListRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ListDetailUiState(
    val list: ListEntity? = null,
    val unchecked: List<ListItemEntity> = emptyList(),
    val checked: List<ListItemEntity> = emptyList(),
)

class ListDetailViewModel(
    private val listId: Long,
    private val repo: ListRepository,
) : ViewModel() {
    val state: StateFlow<ListDetailUiState> = combine(
        repo.observeList(listId),
        repo.observeItems(listId),
    ) { list, items ->
        val (done, open) = items.partition { it.checked }
        ListDetailUiState(list = list, unchecked = open, checked = done)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ListDetailUiState(),
    )

    fun addItem(text: String) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.addItem(listId, text)
            }
        }
    }

    fun setChecked(itemId: Long, checked: Boolean) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.setChecked(itemId, checked)
            }
        }
    }

    fun deleteItem(itemId: Long) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.deleteItem(itemId)
            }
        }
    }

    fun uncheckAll() {
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.uncheckAll(listId)
            }
        }
    }

    fun updateMeta(name: String, emoji: String?, pinned: Boolean) {
        val current = state.value.list ?: return
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.saveList(listId, name, emoji, current.colorIndex, pinned)
            }
        }
    }

    fun deleteList(onDeleted: () -> Unit) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.deleteList(listId)
            }
            onDeleted()
        }
    }
}
