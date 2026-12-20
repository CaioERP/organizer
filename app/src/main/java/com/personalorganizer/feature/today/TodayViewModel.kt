package com.personalorganizer.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.repo.DayState
import com.personalorganizer.data.repo.LinkRepository
import com.personalorganizer.data.repo.NoteRepository
import com.personalorganizer.data.repo.OnThisDay
import com.personalorganizer.data.repo.OnThisDayRepository
import com.personalorganizer.data.repo.OutsideCheckInWindow
import com.personalorganizer.data.repo.StreakRepository
import com.personalorganizer.data.repo.StreakSummary
import com.personalorganizer.data.repo.TaskRepository
import com.personalorganizer.domain.streak.Streak
import com.personalorganizer.domain.streak.StreakUnit
import com.personalorganizer.feature.brain.BrainItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class TodayUiState(
    val today: LocalDate,
    val day: DayState,
    val missedDays: List<LocalDate>,
    val streaks: StreakSummary,
    val onThisDay: OnThisDay? = null,
    val savedToday: List<BrainItem> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(
    private val logicalDay: LogicalDay,
    private val checkIns: CheckInRepository,
    private val streaks: StreakRepository,
    private val onThisDay: OnThisDayRepository? = null,
    private val notes: NoteRepository? = null,
    private val links: LinkRepository? = null,
    private val tasks: TaskRepository? = null,
) : ViewModel() {
    private val refreshTrigger = MutableStateFlow(logicalDay.today() to 0L)

    private val initialToday = refreshTrigger.value.first

    val state: StateFlow<TodayUiState> = refreshTrigger
        .flatMapLatest { (day, _) ->
            val savedFlow = combine(
                notes?.observeByDay(day) ?: flowOf(emptyList()),
                links?.observeByDay(day) ?: flowOf(emptyList()),
                tasks?.observeCompletedOn(day) ?: flowOf(emptyList()),
            ) { dayNotes, dayLinks, dayTasks ->
                (dayNotes.map(BrainItem::NoteItem) +
                    dayLinks.map(BrainItem::LinkItem) +
                    dayTasks.map(BrainItem::TaskDone))
                    .sortedByDescending { it.sortKey }
            }

            combine(
                checkIns.observeDay(day),
                checkIns.observeMissedDays(),
                streaks.observeSummary(),
                onThisDay?.observe(day) ?: flowOf(null),
                savedFlow,
            ) { dayState, missed, streakSummary, memory, savedToday ->
                TodayUiState(
                    today = day,
                    day = dayState,
                    missedDays = missed,
                    streaks = streakSummary,
                    onThisDay = memory,
                    savedToday = savedToday,
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TodayUiState(
                today = initialToday,
                day = DayState(initialToday, emptyList(), emptyMap(), completed = false, paused = false),
                missedDays = emptyList(),
                streaks = StreakSummary(Streak(0, 0, StreakUnit.DAYS), emptyList()),
            ),
        )

    fun refreshToday() {
        refreshTrigger.update { (_, tick) -> logicalDay.today() to (tick + 1) }
    }

    fun setPaused(paused: Boolean) {
        val currentDay = refreshTrigger.value.first
        viewModelScope.launch {
            try {
                checkIns.setPaused(currentDay, paused)
            } catch (_: OutsideCheckInWindow) {
                refreshToday()
            }
        }
    }

    fun saveTask(
        id: Long?,
        title: String,
        note: String?,
        important: Boolean,
        tags: List<String>,
    ) {
        val repo = tasks ?: return
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.save(id, title, note, important, tags)
            }
        }
    }
}
