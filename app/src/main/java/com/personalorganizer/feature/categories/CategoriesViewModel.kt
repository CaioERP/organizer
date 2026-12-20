package com.personalorganizer.feature.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.data.catalog.Catalog
import com.personalorganizer.data.catalog.CategoryTemplate
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.domain.model.Category
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CategoriesUiState(
    val active: List<Category> = emptyList(),
    val catalogInactive: List<CategoryTemplate> = emptyList(),
    val archived: List<Category> = emptyList(),
)

class CategoriesViewModel(
    private val repo: CategoryRepository,
) : ViewModel() {
    val state: StateFlow<CategoriesUiState> = repo.observeAll()
        .map { all ->
            val active = all.filter { !it.isArchived }
            val archived = all.filter { it.isArchived }
            val existingKeys = all.mapNotNull { it.catalogKey }.toSet()
            val catalogInactive = Catalog.all.filter { it.key !in existingKeys }
            CategoriesUiState(
                active = active,
                catalogInactive = catalogInactive,
                archived = archived,
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = CategoriesUiState(),
        )

    fun archive(id: Long) {
        viewModelScope.launch {
            repo.archive(id)
        }
    }

    fun unarchive(id: Long) {
        viewModelScope.launch {
            repo.unarchive(id)
        }
    }

    fun addFromCatalog(key: String) {
        viewModelScope.launch {
            repo.activateFromCatalog(listOf(key))
        }
    }

    fun move(fromIndex: Int, toIndex: Int) {
        val currentIds = state.value.active.map { it.id }.toMutableList()
        if (fromIndex !in currentIds.indices || toIndex !in currentIds.indices || fromIndex == toIndex) return
        val item = currentIds.removeAt(fromIndex)
        currentIds.add(toIndex, item)
        reorder(currentIds)
    }

    fun reorder(idsInOrder: List<Long>) {
        viewModelScope.launch {
            repo.reorder(idsInOrder)
        }
    }
}
