package com.personalorganizer.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.ReminderAction
import com.personalorganizer.data.repo.BrainReminderRepository
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.repo.DayState
import com.personalorganizer.data.repo.DebtRepository
import com.personalorganizer.data.repo.DueReminder
import com.personalorganizer.data.repo.LinkRepository
import com.personalorganizer.data.repo.ListRepository
import com.personalorganizer.data.repo.NoteRepository
import com.personalorganizer.data.repo.OnThisDay
import com.personalorganizer.data.repo.OnThisDayRepository
import com.personalorganizer.data.repo.OutsideCheckInWindow
import com.personalorganizer.data.repo.StreakRepository
import com.personalorganizer.data.repo.StreakSummary
import com.personalorganizer.data.repo.TaskRepository
import com.personalorganizer.data.repo.UpcomingDate
import com.personalorganizer.data.repo.WatchRepository
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.domain.streak.Streak
import com.personalorganizer.domain.streak.StreakUnit
import com.personalorganizer.domain.watch.WatchKind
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
    val dueReminders: List<DueReminder> = emptyList(),
    val upcomingDates: List<UpcomingDate> = emptyList(),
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
    private val brainReminders: BrainReminderRepository? = null,
    private val lists: ListRepository? = null,
    private val watchItems: WatchRepository? = null,
    private val debts: DebtRepository? = null,
    private val reminderScheduler: ReminderScheduling? = null,
) : ViewModel() {
    private val refreshTrigger = MutableStateFlow(logicalDay.today() to 0L)

    private val initialToday = refreshTrigger.value.first

    val state: StateFlow<TodayUiState> = refreshTrigger
        .flatMapLatest { (day, _) ->
            val savedCoreFlow = combine(
                notes?.observeByDay(day) ?: flowOf(emptyList()),
                links?.observeByDay(day) ?: flowOf(emptyList()),
                tasks?.observeCompletedOn(day) ?: flowOf(emptyList()),
            ) { dayNotes, dayLinks, dayTasks ->
                dayNotes.map(BrainItem::NoteItem) +
                    dayLinks.map(BrainItem::LinkItem) +
                    dayTasks.map(BrainItem::TaskDone)
            }

            val savedExtraFlow = combine(
                brainReminders?.observeLogsOn(day) ?: flowOf(emptyList()),
                watchItems?.observeFinishedOn(day) ?: flowOf(emptyList()),
                debts?.observeOn(day) ?: flowOf(emptyList()),
            ) { remLogs, finishedWatch, dayDebts ->
                val remItems = remLogs
                    .filter { (log, _) -> log.action == ReminderAction.DONE }
                    .map { (log, title) ->
                        BrainItem.ReminderItem(log.reminderId, title, null, day, log.at)
                    }
                val watchBrain = finishedWatch.map { w ->
                    BrainItem.WatchItem(w, day, w.id)
                }
                val debtBrain = dayDebts.map { d ->
                    BrainItem.DebtItem(d, day, d.id)
                }
                remItems + watchBrain + debtBrain
            }

            val savedFlow = combine(savedCoreFlow, savedExtraFlow) { core, extra ->
                (core + extra).sortedByDescending { it.sortKey }
            }

            val forTodayFlow = combine(
                brainReminders?.observeDueOrOverdue(day) ?: flowOf(emptyList()),
                brainReminders?.observeDatesInAlertWindow(day) ?: flowOf(emptyList()),
            ) { due, dates -> due to dates }

            val baseFlow = combine(
                checkIns.observeDay(day),
                checkIns.observeMissedDays(),
                streaks.observeSummary(),
                onThisDay?.observe(day) ?: flowOf(null),
            ) { dayState, missed, streakSummary, memory ->
                listOf(dayState, missed, streakSummary, memory)
            }

            combine(baseFlow, forTodayFlow, savedFlow) { base, (due, dates), savedToday ->
                @Suppress("UNCHECKED_CAST")
                TodayUiState(
                    today = day,
                    day = base[0] as DayState,
                    missedDays = base[1] as List<LocalDate>,
                    streaks = base[2] as StreakSummary,
                    onThisDay = base[3] as OnThisDay?,
                    dueReminders = due,
                    upcomingDates = dates,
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

    fun markReminderDone(id: Long) {
        val repo = brainReminders ?: return
        viewModelScope.launch {
            withContext(NonCancellable) {
                reminderScheduler?.cancelBrainReminder(id)
                repo.markDone(id)
                reminderScheduler?.rescheduleAll()
            }
        }
    }

    fun createList(name: String, emoji: String?, pinned: Boolean, onCreated: (Long) -> Unit) {
        val repo = lists ?: return
        viewModelScope.launch {
            val id = withContext(NonCancellable) {
                repo.saveList(null, name, emoji, null, pinned)
            }
            onCreated(id)
        }
    }

    fun saveWatchItem(id: Long?, title: String, kind: WatchKind, note: String?, tags: List<String>) {
        val repo = watchItems ?: return
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.save(id, title, kind, note, tags)
            }
        }
    }

    fun saveDebt(
        id: Long?,
        direction: DebtDirection,
        person: String,
        amountCents: Long,
        description: String?,
        day: LocalDate,
    ) {
        val repo = debts ?: return
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.save(id, direction, person, amountCents, description, day)
            }
        }
    }
}
