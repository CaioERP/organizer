package com.personalorganizer.feature.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.core.time.weekStart
import com.personalorganizer.data.repo.DayOverviewRepository
import com.personalorganizer.data.repo.StreakRepository
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.streak.DayMark
import com.personalorganizer.domain.streak.Streak
import com.personalorganizer.domain.streak.StreakUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

/** Semanas (domingo a sábado) mostradas no calendário de humor. */
const val MOOD_WEEKS = 5

/** Primeiro dia da grade de humor: o domingo de quatro semanas antes da semana de [today]. */
fun moodGridStart(today: LocalDate): LocalDate = today.weekStart().minusWeeks((MOOD_WEEKS - 1).toLong())

data class HabitRow(
    val category: Category,
    val last14: List<DayMark>,
    val streak: Streak,
)

data class ProgressUiState(
    val today: LocalDate,
    val checkIn: Streak,
    val moodStrip: List<Int?>,
    val habits: List<HabitRow>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ProgressViewModel(
    private val logicalDay: LogicalDay,
    private val streaks: StreakRepository,
    private val dayOverview: DayOverviewRepository,
) : ViewModel() {
    private val todayFlow = MutableStateFlow(logicalDay.today())

    val state: StateFlow<ProgressUiState> = todayFlow
        .flatMapLatest { today ->
            streaks.observeSummary().map { summary ->
                val moodStrip = if (summary.humorActive) {
                    val gridStart = moodGridStart(today)
                    val levels = dayOverview.moodLevels(gridStart, today)
                    (0L until MOOD_WEEKS * 7L).map { offset -> levels[gridStart.plusDays(offset)] }
                } else {
                    emptyList()
                }

                val from14 = today.minusDays(13)
                val marksByCategory = dayOverview.habitMarksForAll(
                    categories = summary.habits.map { it.category },
                    from = from14,
                    to = today,
                )
                val habitRows = summary.habits.map { habitStreak ->
                    val marks = marksByCategory[habitStreak.category.id].orEmpty()
                    val last14 = (0L..13L).map { offset -> marks[from14.plusDays(offset)] ?: DayMark.SKIP }
                    HabitRow(
                        category = habitStreak.category,
                        last14 = last14,
                        streak = habitStreak.streak,
                    )
                }

                ProgressUiState(
                    today = today,
                    checkIn = summary.checkIn,
                    moodStrip = moodStrip,
                    habits = habitRows,
                )
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ProgressUiState(
                today = logicalDay.today(),
                checkIn = Streak(current = 0, best = 0, unit = StreakUnit.DAYS),
                moodStrip = emptyList(),
                habits = emptyList(),
            ),
        )

    fun refresh() {
        todayFlow.value = logicalDay.today()
    }
}
