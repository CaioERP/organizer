package com.personalorganizer.data.repo

import com.personalorganizer.core.text.normalizeKey
import com.personalorganizer.feature.brain.BrainItem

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
