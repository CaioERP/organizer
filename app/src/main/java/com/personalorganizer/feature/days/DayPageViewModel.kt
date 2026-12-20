package com.personalorganizer.feature.days

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.core.time.isInCheckInWindow
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.repo.OutsideCheckInWindow
import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.Category
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class DayPageUiState(
    val day: LocalDate,
    val rows: List<Pair<Category, Answer?>>,
    val completed: Boolean,
    val paused: Boolean,
    val canEdit: Boolean,
    val canPause: Boolean,
    val isFuture: Boolean,
    val today: LocalDate = day,
)

class DayPageViewModel(
    private val day: LocalDate,
    private val logicalDay: LogicalDay,
    private val checkIns: CheckInRepository,
    private val categories: CategoryRepository,
) : ViewModel() {
    private val initialToday = logicalDay.today()
    private val initialIsFuture = day.isAfter(initialToday)
    private val initialInWindow = !initialIsFuture && day.isInCheckInWindow(initialToday)
    private val refreshTick = MutableStateFlow(0L)

    val state: StateFlow<DayPageUiState> = combine(
        checkIns.observeDay(day),
        categories.observeAll(),
        refreshTick,
    ) { dayState, allCategories, _ ->
        val today = logicalDay.today()
        val isFuture = day.isAfter(today)
        val canPause = !isFuture && day.isInCheckInWindow(today)
        val canEdit = !isFuture && (canPause || dayState.completed)

        val rows = allCategories
            .filter { cat -> cat.appliesOn(day) || cat.id in dayState.answers }
            .map { cat -> cat to dayState.answers[cat.id] }

        DayPageUiState(
            day = day,
            rows = rows,
            completed = dayState.completed,
            paused = dayState.paused,
            canEdit = canEdit,
            canPause = canPause,
            isFuture = isFuture,
            today = today,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DayPageUiState(
            day = day,
            rows = emptyList(),
            completed = false,
            paused = false,
            canEdit = initialInWindow,
            canPause = initialInWindow,
            isFuture = initialIsFuture,
            today = initialToday,
        ),
    )

    fun refresh() {
        refreshTick.update { it + 1 }
    }

    fun setPaused(paused: Boolean) {
        if (!state.value.canPause) return
        viewModelScope.launch {
            try {
                checkIns.setPaused(day, paused)
            } catch (_: OutsideCheckInWindow) {
                refresh()
            }
        }
    }
}
