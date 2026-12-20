package com.personalorganizer.data.repo

import com.personalorganizer.core.text.normalizeKey
import com.personalorganizer.domain.reminders.ImportantDates
import com.personalorganizer.feature.brain.BrainItem
import java.time.LocalDate

val LIST_SEARCH_DAY: LocalDate = LocalDate.MIN.plusDays(1)

fun interface BrainSearchSource {
    suspend fun search(normalizedQuery: String): List<BrainItem>
}

class BrainSearch(private val sources: () -> List<BrainSearchSource>) {
    suspend fun search(query: String): List<BrainItem> {
        val normalized = normalizeKey(query)
        if (normalized.isEmpty()) return emptyList()
        return sources()
            .flatMap { source -> source.search(normalized) }
            .sortedWith(
                compareByDescending<BrainItem> { it.day }
                    .thenByDescending { it.sortKey },
            )
    }
}

fun defaultBrainSearchSources(
    notes: NoteRepository,
    links: LinkRepository,
    tasks: TaskRepository,
): List<BrainSearchSource> = listOf(
    BrainSearchSource { q ->
        notes.getAll()
            .filter { note ->
                matches(q, note.title) ||
                    matches(q, note.body) ||
                    note.tags.any { matches(q, it) }
            }
            .map { BrainItem.NoteItem(it) }
    },
    BrainSearchSource { q ->
        links.getAll()
            .filter { link ->
                matches(q, link.title) ||
                    matches(q, link.description) ||
                    matches(q, link.url) ||
                    link.tags.any { matches(q, it) }
            }
            .map { BrainItem.LinkItem(it) }
    },
    BrainSearchSource { q ->
        tasks.getAll()
            .filter { task ->
                matches(q, task.title) ||
                    matches(q, task.note) ||
                    task.tags.any { matches(q, it) }
            }
            .map { BrainItem.TaskDone(it) }
    },
)

private fun matches(normalizedQuery: String, field: String?): Boolean {
    if (field.isNullOrBlank()) return false
    return normalizeKey(field).contains(normalizedQuery)
}

fun brainBSearchSources(
    brainReminders: BrainReminderRepository,
    lists: ListRepository,
    watchItems: WatchRepository,
    debts: DebtRepository,
    today: () -> LocalDate,
): List<BrainSearchSource> = listOf(
    BrainSearchSource { q ->
        brainReminders.getAllReminders()
            .filter { r -> matches(q, r.title) || matches(q, r.note) }
            .map { r ->
                val day = r.nextDueEpochDay?.let(LocalDate::ofEpochDay)
                    ?: LocalDate.ofEpochDay(r.anchorEpochDay)
                BrainItem.ReminderItem(r.id, r.title, r.note, day, r.createdAt)
            }
    },
    BrainSearchSource { q ->
        val t = today()
        brainReminders.getAllDates()
            .filter { d -> matches(q, d.title) || matches(q, d.note) }
            .map { d ->
                val occ = ImportantDates.nextOccurrence(d.month, d.day, t)
                BrainItem.DateItem(d.id, d.title, d.note, occ, occ.toEpochDay())
            }
    },
    BrainSearchSource { q ->
        val allLists = lists.getAllLists()
        val itemsByList = lists.getAllItems().groupBy { it.listId }
        allLists.mapNotNull { list ->
            val items = itemsByList[list.id].orEmpty()
            val matchingItem = items.firstOrNull { matches(q, it.text) }
            if (matches(q, list.name) || matchingItem != null) {
                BrainItem.ListItem(
                    id = list.id,
                    name = list.name,
                    subtitle = matchingItem?.text,
                    day = LIST_SEARCH_DAY,
                    sortKey = list.createdAt,
                )
            } else {
                null
            }
        }
    },
    BrainSearchSource { q ->
        val tagsByItem = watchItems.allItemTags()
        watchItems.getAll()
            .filter { w ->
                matches(q, w.title) ||
                    matches(q, w.note) ||
                    tagsByItem[w.id].orEmpty().any { matches(q, it) }
            }
            .map { w ->
                val day = LocalDate.ofEpochDay(w.finishedEpochDay ?: w.addedEpochDay)
                BrainItem.WatchItem(w, day, w.id)
            }
    },
    BrainSearchSource { q ->
        debts.getAll()
            .filter { d -> matches(q, d.person) || matches(q, d.description) }
            .map { d ->
                val day = LocalDate.ofEpochDay(d.paidEpochDay ?: d.epochDay)
                BrainItem.DebtItem(d, day, d.id)
            }
    },
)
