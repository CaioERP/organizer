package com.personalorganizer.feature.brain

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.LinkStatus
import com.personalorganizer.data.repo.BrainSearch
import com.personalorganizer.data.repo.Link
import com.personalorganizer.data.repo.LinkRepository
import com.personalorganizer.data.repo.NoteRepository
import com.personalorganizer.data.repo.TagRepository
import com.personalorganizer.data.repo.TaskItem
import com.personalorganizer.data.repo.TaskRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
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
    val query: String = "",
    val feed: List<Pair<LocalDate, List<BrainItem>>> = emptyList(),
    val pendingTasks: List<TaskItem> = emptyList(),
    val completedTasks: List<TaskItem> = emptyList(),
    val availableTags: List<String> = emptyList(),
)

private data class BrainControls(
    val filter: BrainFilter,
    val linkFilter: LinkFilter,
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

class BrainViewModel(
    private val notes: NoteRepository,
    private val links: LinkRepository,
    private val tasks: TaskRepository,
    private val tags: TagRepository,
    private val search: BrainSearch,
    private val logicalDay: LogicalDay,
) : ViewModel() {
    private val filterFlow = MutableStateFlow(BrainFilter.ALL)
    private val linkFilterFlow = MutableStateFlow(LinkFilter.TO_READ)
    private val queryFlow = MutableStateFlow("")
    private val todayFlow = MutableStateFlow(logicalDay.today())

    private val controlsFlow = combine(
        filterFlow,
        linkFilterFlow,
        queryFlow,
        todayFlow,
    ) { filter, linkFilter, query, today ->
        BrainControls(filter, linkFilter, query, today)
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

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    private val searchResultsFlow: Flow<List<BrainItem>> = queryFlow
        .debounce { query -> if (query.isBlank()) 0L else 250L }
        .flatMapLatest { query ->
            if (query.isBlank()) {
                flowOf(emptyList())
            } else {
                dataFlow.map { search.search(query) }
            }
        }
        .flowOn(Dispatchers.IO)

    val state: StateFlow<BrainUiState> = combine(controlsFlow, dataFlow, searchResultsFlow) { controls, data, searchResults ->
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
                BrainFilter.TASKS -> emptyList()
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
            query = controls.query,
            feed = grouped,
            pendingTasks = data.pendingTasks,
            completedTasks = data.completedTasks,
            availableTags = data.availableTags,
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

    fun saveTask(
        id: Long?,
        title: String,
        note: String?,
        important: Boolean,
        tags: List<String>,
    ) {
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
}
