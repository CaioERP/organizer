package com.personalorganizer.feature.brain

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.DebtEntity
import com.personalorganizer.data.db.LinkStatus
import com.personalorganizer.data.db.ListEntity
import com.personalorganizer.data.db.ReminderEntity
import com.personalorganizer.data.db.WatchItemEntity
import com.personalorganizer.data.repo.BrainReminderRepository
import com.personalorganizer.data.repo.BrainSearch
import com.personalorganizer.data.repo.DebtRepository
import com.personalorganizer.data.repo.DebtSummary
import com.personalorganizer.data.repo.PersonDebts
import com.personalorganizer.data.repo.Link
import com.personalorganizer.data.repo.LinkRepository
import com.personalorganizer.data.repo.ListRepository
import com.personalorganizer.data.repo.NoteRepository
import com.personalorganizer.data.repo.TagRepository
import com.personalorganizer.data.repo.TaskItem
import com.personalorganizer.data.repo.TaskRepository
import com.personalorganizer.data.repo.UpcomingDate
import com.personalorganizer.data.repo.WatchRepository
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.domain.watch.WatchStatus
import com.personalorganizer.feature.brain.reminders.RemindersSubTab
import com.personalorganizer.ui.common.PendingActionQueue
import com.personalorganizer.ui.common.UNDO_WINDOW_MS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class BrainUiState(
    val today: LocalDate,
    val filter: BrainFilter = BrainFilter.ALL,
    val linkFilter: LinkFilter = LinkFilter.TO_READ,
    val remindersSubTab: RemindersSubTab = RemindersSubTab.REMINDERS,
    val watchStatusFilter: WatchStatus? = null,
    val watchKindFilter: WatchKind? = null,
    val query: String = "",
    val feed: List<Pair<LocalDate, List<BrainItem>>> = emptyList(),
    val pendingTasks: List<TaskItem> = emptyList(),
    val completedTasks: List<TaskItem> = emptyList(),
    val reminders: List<ReminderEntity> = emptyList(),
    val dates: List<UpcomingDate> = emptyList(),
    val lists: List<Pair<ListEntity, Pair<Int, Int>>> = emptyList(),
    val watchItems: List<WatchItemEntity> = emptyList(),
    val debtSummary: DebtSummary = DebtSummary(0L, 0L, emptyList()),
    val openDebts: List<DebtEntity> = emptyList(),
    val debtGroups: List<PersonDebts> = emptyList(),
    val paidDebts: List<DebtEntity> = emptyList(),
    val availableTags: List<String> = emptyList(),
    /** Chaves (`task_1`, `rem_2`, `debt_3`) de itens deslizados que aguardam o Desfazer. */
    val hiddenKeys: Set<String> = emptySet(),
    /** `false` até as listas chegarem do banco; evita fechar uma folha restaurada antes de saber se o item existe. */
    val loaded: Boolean = false,
)

internal fun taskKey(id: Long) = "task_$id"
internal fun reminderKey(id: Long) = "rem_$id"
internal fun debtKey(id: Long) = "debt_$id"

private data class BrainControls(
    val filter: BrainFilter,
    val linkFilter: LinkFilter,
    val remindersSubTab: RemindersSubTab,
    val watchStatus: WatchStatus?,
    val watchKind: WatchKind?,
    val query: String,
    val today: LocalDate,
)

private data class BrainData(
    val notes: List<com.personalorganizer.data.repo.Note>,
    val links: List<Link>,
    val pendingTasks: List<TaskItem>,
    val completedTasks: List<TaskItem>,
    val availableTags: List<String>,
)

private data class BrainBData(
    val reminders: List<ReminderEntity> = emptyList(),
    val dates: List<UpcomingDate> = emptyList(),
    val lists: List<Pair<ListEntity, Pair<Int, Int>>> = emptyList(),
    val watchItems: List<WatchItemEntity> = emptyList(),
    val debtSummary: DebtSummary = DebtSummary(0L, 0L, emptyList()),
    val openDebts: List<DebtEntity> = emptyList(),
    val debtGroups: List<PersonDebts> = emptyList(),
    val paidDebts: List<DebtEntity> = emptyList(),
)

private const val UNDO_GRACE_MS = 500L

class BrainViewModel(
    private val notes: NoteRepository,
    private val links: LinkRepository,
    private val tasks: TaskRepository,
    private val tags: TagRepository,
    private val search: BrainSearch,
    private val logicalDay: LogicalDay,
    private val brainReminders: BrainReminderRepository? = null,
    private val lists: ListRepository? = null,
    private val watchItems: WatchRepository? = null,
    private val debts: DebtRepository? = null,
    private val reminderScheduler: ReminderScheduling? = null,
    // Escopo do app: a gravação pendente não pode morrer junto com a tela.
    private val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : ViewModel() {
    private val filterFlow = MutableStateFlow(BrainFilter.ALL)
    private val linkFilterFlow = MutableStateFlow(LinkFilter.TO_READ)
    private val remindersSubTabFlow = MutableStateFlow(RemindersSubTab.REMINDERS)
    private val watchStatusFlow = MutableStateFlow<WatchStatus?>(null)
    private val watchKindFlow = MutableStateFlow<WatchKind?>(null)
    private val queryFlow = MutableStateFlow("")
    private val todayFlow = MutableStateFlow(logicalDay.today())

    // O prazo da fila passa um pouco do tempo do snackbar, para um Desfazer no último instante ainda valer.
    private val pendingActions = PendingActionQueue(viewModelScope, graceMs = UNDO_GRACE_MS)

    private val controlsFlow = combine(
        combine(filterFlow, linkFilterFlow, remindersSubTabFlow) { f, lf, rst -> Triple(f, lf, rst) },
        combine(watchStatusFlow, watchKindFlow, queryFlow, todayFlow) { ws, wk, q, t ->
            listOf(ws, wk, q, t)
        },
    ) { (filter, linkFilter, remindersSubTab), rest ->
        @Suppress("UNCHECKED_CAST")
        BrainControls(
            filter = filter,
            linkFilter = linkFilter,
            remindersSubTab = remindersSubTab,
            watchStatus = rest[0] as WatchStatus?,
            watchKind = rest[1] as WatchKind?,
            query = rest[2] as String,
            today = rest[3] as LocalDate,
        )
    }

    private val dataFlow = combine(
        notes.observeAll(),
        links.observeAll(),
        tasks.observePending(),
        tasks.observeCompleted(),
        tags.observeAll(),
    ) { allNotes, allLinks, pending, completed, allTags ->
        BrainData(
            notes = allNotes,
            links = allLinks,
            pendingTasks = pending,
            completedTasks = completed,
            availableTags = allTags.map { it.name },
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val watchFlow: Flow<List<WatchItemEntity>> = combine(watchStatusFlow, watchKindFlow) { s, k -> s to k }
        .flatMapLatest { (s, k) -> watchItems?.observe(s, k) ?: flowOf(emptyList()) }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val brainBDataFlow: Flow<BrainBData> = combine(
        combine(
            brainReminders?.observeReminders() ?: flowOf(emptyList()),
            todayFlow.flatMapLatest { t -> brainReminders?.observeDatesOn(t) ?: flowOf(emptyList()) },
            lists?.observeLists() ?: flowOf(emptyList()),
        ) { r, d, l -> Triple(r, d, l) },
        combine(
            watchFlow,
            debts?.observeSummary() ?: flowOf(DebtSummary(0L, 0L, emptyList())),
            debts?.observeOpen() ?: flowOf(emptyList()),
            debts?.observePaid() ?: flowOf(emptyList()),
            debts?.observeByPerson() ?: flowOf(emptyList()),
        ) { w, ds, od, pd, dg -> listOf(w, ds, od, pd, dg) },
    ) { (r, d, l), rest ->
        @Suppress("UNCHECKED_CAST")
        BrainBData(
            reminders = r,
            dates = d,
            lists = l,
            watchItems = rest[0] as List<WatchItemEntity>,
            debtSummary = rest[1] as DebtSummary,
            openDebts = rest[2] as List<DebtEntity>,
            paidDebts = rest[3] as List<DebtEntity>,
            debtGroups = rest[4] as List<PersonDebts>,
        )
    }

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    private val searchResultsFlow: Flow<List<BrainItem>> = queryFlow
        .debounce { query -> if (query.isBlank()) 0L else 250L }
        .flatMapLatest { query ->
            if (query.isBlank()) {
                flowOf(emptyList())
            } else {
                combine(dataFlow, brainBDataFlow) { _, _ -> search.search(query) }
            }
        }
        .flowOn(Dispatchers.IO)

    val state: StateFlow<BrainUiState> = combine(
        controlsFlow,
        dataFlow,
        brainBDataFlow,
        searchResultsFlow,
        pendingActions.hidden,
    ) { controls, data, bData, searchResults, hidden ->
        val feedItems = if (controls.query.isNotBlank()) {
            searchResults
        } else {
            when (controls.filter) {
                BrainFilter.ALL -> {
                    data.notes.map(BrainItem::NoteItem) +
                        data.links.map(BrainItem::LinkItem) +
                        data.completedTasks.map(BrainItem::TaskDone)
                }
                BrainFilter.NOTES -> data.notes.map(BrainItem::NoteItem)
                BrainFilter.LINKS -> {
                    val filtered = when (controls.linkFilter) {
                        LinkFilter.TO_READ -> data.links.filter { it.status == LinkStatus.TO_READ }
                        LinkFilter.READ -> data.links.filter { it.status == LinkStatus.READ }
                        LinkFilter.ALL -> data.links
                    }
                    filtered.map(BrainItem::LinkItem)
                }
                BrainFilter.TASKS,
                BrainFilter.REMINDERS,
                BrainFilter.LISTS,
                BrainFilter.WATCH,
                BrainFilter.DEBTS,
                -> emptyList()
            }
        }

        val grouped = feedItems
            .groupBy { it.day }
            .entries
            .sortedByDescending { it.key }
            .map { (day, items) ->
                day to items.sortedByDescending { it.sortKey }
            }

        BrainUiState(
            today = controls.today,
            filter = controls.filter,
            linkFilter = controls.linkFilter,
            remindersSubTab = controls.remindersSubTab,
            watchStatusFilter = controls.watchStatus,
            watchKindFilter = controls.watchKind,
            query = controls.query,
            feed = grouped,
            pendingTasks = data.pendingTasks,
            completedTasks = data.completedTasks,
            reminders = bData.reminders,
            dates = bData.dates,
            lists = bData.lists,
            watchItems = bData.watchItems,
            debtSummary = bData.debtSummary,
            openDebts = bData.openDebts,
            debtGroups = bData.debtGroups,
            paidDebts = bData.paidDebts,
            availableTags = data.availableTags,
            hiddenKeys = hidden,
            loaded = true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BrainUiState(today = todayFlow.value),
    )

    fun refreshToday() {
        todayFlow.value = logicalDay.today()
    }

    fun setFilter(filter: BrainFilter) {
        filterFlow.value = filter
        queryFlow.value = ""
    }

    fun setLinkFilter(filter: LinkFilter) {
        linkFilterFlow.value = filter
    }

    fun setRemindersSubTab(subTab: RemindersSubTab) {
        remindersSubTabFlow.value = subTab
    }

    fun setWatchStatus(status: WatchStatus?) {
        watchStatusFlow.value = status
    }

    fun setWatchKind(kind: WatchKind?) {
        watchKindFlow.value = kind
    }

    fun setQuery(query: String) {
        queryFlow.value = query
    }

    fun toggleLinkStatus(link: Link) {
        val next = if (link.status == LinkStatus.TO_READ) LinkStatus.READ else LinkStatus.TO_READ
        viewModelScope.launch {
            withContext(NonCancellable) {
                links.setStatus(link.id, next)
            }
        }
    }

    fun toggleTaskComplete(task: TaskItem) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                if (task.completedDay == null) {
                    tasks.complete(task.id)
                } else {
                    tasks.reopen(task.id)
                }
            }
        }
    }

    fun saveTask(id: Long?, title: String, note: String?, important: Boolean, tags: List<String>) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                tasks.save(id, title, note, important, tags)
            }
        }
    }

    fun deleteTask(id: Long) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                tasks.delete(id)
            }
        }
    }

    fun markReminderDone(id: Long, expectedDueEpochDay: Long) {
        val repo = brainReminders ?: return
        viewModelScope.launch {
            withContext(NonCancellable) { commitReminderDone(repo, id, expectedDueEpochDay) }
        }
    }

    private suspend fun commitReminderDone(repo: BrainReminderRepository, id: Long, expectedDueEpochDay: Long) {
        reminderScheduler?.cancelBrainReminder(id)
        repo.markDone(id, expectedDueEpochDay)
        reminderScheduler?.rescheduleAll()
    }

    private suspend fun commitReminderDelete(repo: BrainReminderRepository, id: Long) {
        reminderScheduler?.cancelBrainReminder(id)
        repo.deleteReminder(id)
        reminderScheduler?.rescheduleAll()
    }

    // Gestos de deslizar: a linha some na hora e a gravação espera o prazo do Desfazer.
    fun completeTaskWithUndo(id: Long, windowMs: Long = UNDO_WINDOW_MS) {
        pendingActions.submit(taskKey(id), windowMs) { tasks.complete(id) }
    }

    fun deleteTaskWithUndo(id: Long, windowMs: Long = UNDO_WINDOW_MS) {
        pendingActions.submit(taskKey(id), windowMs) { tasks.delete(id) }
    }

    fun markReminderDoneWithUndo(id: Long, expectedDueEpochDay: Long, windowMs: Long = UNDO_WINDOW_MS) {
        val repo = brainReminders ?: return
        pendingActions.submit(reminderKey(id), windowMs) { commitReminderDone(repo, id, expectedDueEpochDay) }
    }

    fun deleteReminderWithUndo(id: Long, windowMs: Long = UNDO_WINDOW_MS) {
        val repo = brainReminders ?: return
        pendingActions.submit(reminderKey(id), windowMs) { commitReminderDelete(repo, id) }
    }

    fun markDebtPaidWithUndo(id: Long, windowMs: Long = UNDO_WINDOW_MS) {
        val repo = debts ?: return
        pendingActions.submit(debtKey(id), windowMs) { repo.markPaid(id) }
    }

    fun deleteDebtWithUndo(id: Long, windowMs: Long = UNDO_WINDOW_MS) {
        val repo = debts ?: return
        pendingActions.submit(debtKey(id), windowMs) { repo.delete(id) }
    }

    /** Desfaz a última ação deslizada, se ainda estiver pendente. */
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

    fun skipReminder(id: Long, expectedDueEpochDay: Long) {
        val repo = brainReminders ?: return
        viewModelScope.launch {
            withContext(NonCancellable) {
                reminderScheduler?.cancelBrainReminder(id)
                repo.skip(id, expectedDueEpochDay)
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

    fun setWatchStatus(id: Long, status: WatchStatus) {
        val repo = watchItems ?: return
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.setStatus(id, status)
            }
        }
    }

    fun setWatchRating(id: Long, rating: Int?) {
        val repo = watchItems ?: return
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.setRating(id, rating)
            }
        }
    }

    fun deleteWatchItem(id: Long) {
        val repo = watchItems ?: return
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.delete(id)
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

    fun markDebtPaid(id: Long) {
        val repo = debts ?: return
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.markPaid(id)
            }
        }
    }

    /** Quita tudo de uma pessoa e devolve os ids, para o Desfazer. */
    suspend fun settleDebts(personKey: String): List<Long> {
        val repo = debts ?: return emptyList()
        // Grava antes qualquer gesto pendente: senão ele rodaria depois e desfaria o Quitar/Desfazer.
        pendingActions.flush()
        return withContext(NonCancellable) { repo.settleAll(personKey) }
    }

    fun reopenDebts(ids: List<Long>) {
        val repo = debts ?: return
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.reopenAll(ids)
            }
        }
    }

    fun reopenDebt(id: Long) {
        val repo = debts ?: return
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.reopen(id)
            }
        }
    }

    fun deleteDebt(id: Long) {
        val repo = debts ?: return
        viewModelScope.launch {
            withContext(NonCancellable) {
                repo.delete(id)
            }
        }
    }
}
