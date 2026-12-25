package com.personalorganizer.feature.days

import androidx.compose.ui.graphics.vector.ImageVector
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

data class DaySummaryItem(
    val title: String,
    val icon: ImageVector,
)

/** Resumo do dia selecionado: humor, hábitos respondidos e até 3 itens do dia. */
data class DaySummary(
    val date: LocalDate,
    val moodLevel: Int?,
    val answered: Int,
    val total: Int,
    val items: List<DaySummaryItem>,
)

data class DaysUiState(
    val month: YearMonth,
    val days: List<CalendarDay>,
    val today: LocalDate,
    val selected: LocalDate? = null,
    val summary: DaySummary? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class DaysViewModel(
    private val logicalDay: LogicalDay,
    private val dayOverview: DayOverviewRepository,
    private val summaryFor: (LocalDate) -> Flow<DaySummary?> = { flowOf(null) },
) : ViewModel() {
    private val initialToday = logicalDay.today()
    private val monthFlow = MutableStateFlow(YearMonth.from(initialToday))
    private val todayFlow = MutableStateFlow(initialToday)
    private val selectedFlow = MutableStateFlow<LocalDate?>(null)

    val state: StateFlow<DaysUiState> = combine(monthFlow, todayFlow, selectedFlow) { month, _, selected ->
        month to selected
    }.flatMapLatest { (month, selected) ->
        val summary = if (selected != null) summaryFor(selected) else flowOf(null)
        combine(dayOverview.observeMonth(month), summary) { days, daySummary ->
            DaysUiState(
                month = month,
                days = days,
                today = logicalDay.today(),
                selected = selected,
                summary = daySummary?.let { s ->
                    s.copy(moodLevel = s.moodLevel ?: days.firstOrNull { it.date == selected }?.moodLevel)
                },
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

    /**
     * Toque em um dia: o primeiro seleciona (mostra o resumo), o segundo no mesmo dia
     * devolve true para abrir a página. Dias futuros abrem direto se tiverem marcadores.
     */
    fun onDayTap(date: LocalDate): Boolean {
        if (date.isAfter(logicalDay.today())) {
            return state.value.days.firstOrNull { it.date == date }?.hasMarkers == true
        }
        if (selectedFlow.value == date) return true
        selectedFlow.value = date
        return false
    }

    fun previousMonth() {
        selectedFlow.value = null
        monthFlow.value = monthFlow.value.minusMonths(1)
    }

    fun nextMonth() {
        selectedFlow.value = null
        monthFlow.value = monthFlow.value.plusMonths(1)
    }
}
