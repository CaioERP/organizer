package com.personalorganizer.feature.days

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.core.time.isInCheckInWindow
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.Category
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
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
)

class DayPageViewModel(
    private val day: LocalDate,
    private val logicalDay: LogicalDay,
    private val checkIns: CheckInRepository,
    private val categories: CategoryRepository,
) : ViewModel() {
    private val initialToday = logicalDay.today()
    private val initialIsFuture = day.isAfter(initialToday)
    private val initialInWindow = day.isInCheckInWindow(initialToday)

    val state: StateFlow<DayPageUiState> = combine(
        checkIns.observeDay(day),
        categories.observeAll(),
    ) { dayState, allCategories ->
        val today = logicalDay.today()
        val isFuture = day.isAfter(today)
        val canPause = !isFuture && day.isInCheckInWindow(today)
        val canEdit = if (isFuture) false else checkIns.canEditAnswers(day)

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
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = DayPageUiState(
            day = day,
            rows = emptyList(),
            completed = false,
            paused = false,
            canEdit = initialInWindow,
            canPause = initialInWindow,
            isFuture = initialIsFuture,
        ),
    )

    fun setPaused(paused: Boolean) {
        if (!state.value.canPause) return
        viewModelScope.launch {
            checkIns.setPaused(day, paused)
        }
    }
}
