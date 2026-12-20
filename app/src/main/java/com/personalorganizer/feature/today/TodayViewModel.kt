package com.personalorganizer.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.repo.DayState
import com.personalorganizer.data.repo.OnThisDay
import com.personalorganizer.data.repo.OnThisDayRepository
import com.personalorganizer.data.repo.StreakRepository
import com.personalorganizer.data.repo.StreakSummary
import com.personalorganizer.domain.streak.Streak
import com.personalorganizer.domain.streak.StreakUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class TodayUiState(
    val today: LocalDate,
    val day: DayState,
    val missedDays: List<LocalDate>,
    val streaks: StreakSummary,
    val onThisDay: OnThisDay? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(
    private val logicalDay: LogicalDay,
    private val checkIns: CheckInRepository,
    private val streaks: StreakRepository,
    private val onThisDay: OnThisDayRepository? = null,
) : ViewModel() {
    private val todayFlow = MutableStateFlow(logicalDay.today())

    private val initialToday = todayFlow.value

    val state: StateFlow<TodayUiState> = todayFlow
        .flatMapLatest { day ->
            combine(
                checkIns.observeDay(day),
                checkIns.observeMissedDays(),
                streaks.observeSummary(),
            ) { dayState, missed, streakSummary ->
                TodayUiState(
                    today = day,
                    day = dayState,
                    missedDays = missed,
                    streaks = streakSummary,
                    onThisDay = onThisDay?.find(day),
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = TodayUiState(
                today = initialToday,
                day = DayState(initialToday, emptyList(), emptyMap(), completed = false, paused = false),
                missedDays = emptyList(),
                streaks = StreakSummary(Streak(0, 0, StreakUnit.DAYS), emptyList()),
            ),
        )

    fun refreshToday() {
        todayFlow.value = logicalDay.today()
    }

    fun setPaused(paused: Boolean) {
        val currentDay = todayFlow.value
        viewModelScope.launch {
            checkIns.setPaused(currentDay, paused)
        }
    }
}
