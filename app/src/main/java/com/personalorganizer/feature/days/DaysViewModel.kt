package com.personalorganizer.feature.days

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.repo.CalendarDay
import com.personalorganizer.data.repo.DayOverviewRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

data class DaysUiState(
    val month: YearMonth,
    val days: List<CalendarDay>,
    val today: LocalDate,
)

@OptIn(ExperimentalCoroutinesApi::class)
class DaysViewModel(
    private val logicalDay: LogicalDay,
    private val dayOverview: DayOverviewRepository,
) : ViewModel() {
    private val initialToday = logicalDay.today()
    private val monthFlow = MutableStateFlow(YearMonth.from(initialToday))
    private val todayFlow = MutableStateFlow(initialToday)

    val state: StateFlow<DaysUiState> = combine(monthFlow, todayFlow) { month, today ->
        month to today
    }.flatMapLatest { (month, _) ->
        dayOverview.observeMonth(month).map { days ->
            DaysUiState(
                month = month,
                days = days,
                today = logicalDay.today(),
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DaysUiState(
            month = monthFlow.value,
            days = emptyList(),
            today = initialToday,
        ),
    )

    fun refresh() {
        todayFlow.value = logicalDay.today()
    }

    fun previousMonth() {
        monthFlow.value = monthFlow.value.minusMonths(1)
    }

    fun nextMonth() {
        monthFlow.value = monthFlow.value.plusMonths(1)
    }
}
