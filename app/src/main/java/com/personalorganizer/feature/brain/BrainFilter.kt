package com.personalorganizer.feature.brain

import com.personalorganizer.data.repo.Link
import com.personalorganizer.data.repo.Note
import com.personalorganizer.data.repo.TaskItem
import java.time.LocalDate

enum class BrainFilter(val label: String) {
    ALL("Tudo"),
    TASKS("Tarefas"),
    NOTES("Notas"),
    LINKS("Links"),
}

enum class LinkFilter(val label: String) {
    TO_READ("Para ler"),
    READ("Lidos"),
    ALL("Todos"),
}

sealed interface BrainItem {
    val day: LocalDate
    val sortKey: Long

    data class NoteItem(val note: Note) : BrainItem {
        override val day: LocalDate get() = note.day
        override val sortKey: Long get() = note.createdAt
    }

    data class LinkItem(val link: Link) : BrainItem {
        override val day: LocalDate get() = link.day
        override val sortKey: Long get() = link.createdAt
    }

    data class TaskDone(val task: TaskItem) : BrainItem {
        override val day: LocalDate get() = task.completedDay ?: LocalDate.MIN
        override val sortKey: Long get() = task.completedAt ?: task.createdAt
    }
}
