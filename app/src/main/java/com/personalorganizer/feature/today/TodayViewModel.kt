package com.personalorganizer.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.ReminderAction
import com.personalorganizer.data.repo.BrainReminderRepository
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.repo.DayOverviewRepository
import com.personalorganizer.data.repo.DayState
import com.personalorganizer.data.repo.DebtRepository
import com.personalorganizer.data.repo.DueReminder
import com.personalorganizer.data.repo.LinkRepository
import com.personalorganizer.data.repo.ListRepository
import com.personalorganizer.data.repo.NoteRepository
import com.personalorganizer.data.repo.OnThisDay
import com.personalorganizer.data.repo.OnThisDayRepository
import com.personalorganizer.data.repo.OutsideCheckInWindow
import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.data.repo.StreakRepository
import com.personalorganizer.data.repo.StreakSummary
import com.personalorganizer.data.repo.TaskRepository
import com.personalorganizer.data.repo.UpcomingDate
import com.personalorganizer.data.repo.WatchRepository
import com.personalorganizer.feature.training.ActiveWorkoutSummary
import com.personalorganizer.feature.training.toActiveWorkoutSummary
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.domain.insights.WeekDayData
import com.personalorganizer.domain.insights.WeekSummary
import com.personalorganizer.domain.insights.summarizeWeek
import com.personalorganizer.domain.streak.DayMark
import com.personalorganizer.domain.streak.Streak
import com.personalorganizer.domain.streak.StreakUnit
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.feature.brain.BrainItem
import com.personalorganizer.feature.brain.reminderKey
import com.personalorganizer.ui.common.PendingActionQueue
import com.personalorganizer.ui.common.UNDO_WINDOW_MS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

private const val UNDO_GRACE_MS = 500L

data class TodayUiState(
    val today: LocalDate,
    val day: DayState,
    val missedDays: List<LocalDate>,
    val streaks: StreakSummary,
    val onThisDay: OnThisDay? = null,
    val dueReminders: List<DueReminder> = emptyList(),
    val upcomingDates: List<UpcomingDate> = emptyList(),
    val savedToday: List<BrainItem> = emptyList(),
    /** Resumo de segunda a domingo; só vem preenchido quando hoje é domingo e a semana teve check-in. */
    val week: WeekSummary? = null,
    val activeWorkout: ActiveWorkoutSummary? = null,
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
    private val dayOverview: DayOverviewRepository? = null,
    private val sessions: SessionRepository? = null,
    // Escopo do app: a gravação pendente não pode morrer junto com a tela.
    private val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : ViewModel() {
    private val refreshTrigger = MutableStateFlow(logicalDay.today() to 0L)

    private val initialToday = refreshTrigger.value.first

    // Concluir um lembrete espera o prazo do Desfazer (mais uma folga, como no Cérebro).
    private val pendingActions = PendingActionQueue(viewModelScope, graceMs = UNDO_GRACE_MS)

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
                pendingActions.hidden,
            ) { due, dates, hidden -> due.filter { reminderKey(it.id) !in hidden } to dates }

            val baseFlow = combine(
                checkIns.observeDay(day),
                checkIns.observeMissedDays(),
                streaks.observeSummary(),
                onThisDay?.observe(day) ?: flowOf(null),
            ) { dayState, missed, streakSummary, memory ->
                listOf(dayState, missed, streakSummary, memory)
            }

            val activeWorkoutFlow = sessions?.observeActiveId()
                ?.flatMapLatest { id ->
                    if (id == null) {
                        flowOf(null)
                    } else {
                        sessions.observeSession(id).map { session ->
                            session?.takeIf { it.endedAt == null }?.toActiveWorkoutSummary()
                        }
                    }
                }
                ?: flowOf(null)

            combine(baseFlow, forTodayFlow, savedFlow, observeWeek(day), activeWorkoutFlow) { base, (due, dates), savedToday, week, activeWorkout ->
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
                    week = week,
                    activeWorkout = activeWorkout,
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

    /** Semana de segunda a [day], só quando [day] é domingo. Usa só os repositórios existentes, no aparelho. */
    private fun observeWeek(day: LocalDate): Flow<WeekSummary?> {
        val overview = dayOverview ?: return flowOf(null)
        if (day.dayOfWeek != DayOfWeek.SUNDAY) return flowOf(null)
        val start = day.minusDays(6)
        val months = listOf(YearMonth.from(start), YearMonth.from(day)).distinct()
        val calendarFlow = combine(months.map(overview::observeMonth)) { perMonth -> perMonth.toList().flatten() }
        return combine(calendarFlow, checkIns.observeDay(day)) { calendar, dayState ->
            calendar to dayState.categories.filter { it.isHabit }
        }.map { (calendar, habits) ->
            val marks = overview.habitMarksForAll(habits, start, day)
            val calendarByDate = calendar.associateBy { it.date }
            val days = (0L..6L).map { offset ->
                val date = start.plusDays(offset)
                val dayMarks = marks.values.mapNotNull { it[date] }
                val done = dayMarks.count { it == DayMark.DONE }
                val calendarDay = calendarByDate[date]
                WeekDayData(
                    date = date,
                    checkInDone = calendarDay?.checkInDone == true,
                    moodLevel = calendarDay?.moodLevel,
                    habitsDone = done,
                    habitsTotal = done + dayMarks.count { it == DayMark.MISSED },
                )
            }
            summarizeWeek(days)
        }
    }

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

    /** Marca como feito depois do prazo do Desfazer: o lembrete some na hora e [undoPending] o traz de volta. */
    fun markReminderDoneWithUndo(id: Long, expectedDueEpochDay: Long, windowMs: Long = UNDO_WINDOW_MS) {
        val repo = brainReminders ?: return
        pendingActions.submit(reminderKey(id), windowMs) {
            reminderScheduler?.cancelBrainReminder(id)
            repo.markDone(id, expectedDueEpochDay)
            reminderScheduler?.rescheduleAll()
        }
    }

    /** Desfaz a última conclusão, se ainda estiver pendente. */
    fun undoPending(): Boolean = pendingActions.undo()

    /**
     * Grava já a ação pendente, sem esperar o prazo: em segundo plano o processo pode morrer antes dele.
     * Começa na própria chamada ([CoroutineStart.UNDISPATCHED]), então o Desfazer deixa de valer na hora.
     */
    fun flushPending() {
        appScope.launch(start = CoroutineStart.UNDISPATCHED) { pendingActions.flush() }
    }

    override fun onCleared() {
        // O viewModelScope já foi cancelado aqui; sair da tela antes do prazo não pode perder a ação.
        flushPending()
        super.onCleared()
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
