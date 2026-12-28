package com.personalorganizer.feature.brain.capture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.data.db.DebtEntity
import com.personalorganizer.data.db.WatchItemEntity
import com.personalorganizer.data.repo.DebtRepository
import com.personalorganizer.data.repo.ListRepository
import com.personalorganizer.data.repo.TagRepository
import com.personalorganizer.data.repo.TaskItem
import com.personalorganizer.data.repo.TaskRepository
import com.personalorganizer.data.repo.WatchRepository
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.domain.watch.WatchKind
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class CaptureData(
    /** `false` until every list arrives from the database, so a restored sheet isn't closed too early. */
    val loaded: Boolean = false,
    /** Pending tasks, then completed ones. */
    val tasks: List<TaskItem> = emptyList(),
    val watchItems: List<WatchItemEntity> = emptyList(),
    /** Open debts, then paid ones. */
    val debts: List<DebtEntity> = emptyList(),
    /** People from [debts], without repeats. */
    val knownPeople: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
)

/** Data and writes of the quick capture sheets. Writes finish even if the screen goes away. */
class CaptureViewModel(
    private val tasks: TaskRepository,
    private val lists: ListRepository,
    private val watchItems: WatchRepository,
    private val debts: DebtRepository,
    tags: TagRepository,
) : ViewModel() {
    val data: StateFlow<CaptureData> = combine(
        combine(tasks.observePending(), tasks.observeCompleted()) { pending, completed -> pending + completed },
        watchItems.observe(null, null),
        combine(debts.observeOpen(), debts.observePaid()) { open, paid -> open + paid },
        tags.observeAll(),
    ) { allTasks, allWatchItems, allDebts, allTags ->
        CaptureData(
            loaded = true,
            tasks = allTasks,
            watchItems = allWatchItems,
            debts = allDebts,
            knownPeople = allDebts.map { it.person }.distinct(),
            tags = allTags.map { it.name },
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CaptureData(),
    )

    suspend fun watchTags(id: Long): List<String> = watchItems.tagsFor(id)

    fun saveTask(id: Long?, title: String, note: String?, important: Boolean, tags: List<String>) {
        write { tasks.save(id, title, note, important, tags) }
    }

    fun deleteTask(id: Long) {
        write { tasks.delete(id) }
    }

    fun createList(name: String, emoji: String?, pinned: Boolean, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val id = withContext(NonCancellable) {
                lists.saveList(null, name, emoji, null, pinned)
            }
            onCreated(id)
        }
    }

    fun saveWatchItem(id: Long?, title: String, kind: WatchKind, note: String?, tags: List<String>) {
        write { watchItems.save(id, title, kind, note, tags) }
    }

    fun deleteWatchItem(id: Long) {
        write { watchItems.delete(id) }
    }

    fun saveDebt(
        id: Long?,
        direction: DebtDirection,
        person: String,
        amountCents: Long,
        description: String?,
        day: LocalDate,
    ) {
        write { debts.save(id, direction, person, amountCents, description, day) }
    }

    fun deleteDebt(id: Long) {
        write { debts.delete(id) }
    }

    private fun write(block: suspend () -> Unit) {
        viewModelScope.launch {
            withContext(NonCancellable) { block() }
        }
    }
}
