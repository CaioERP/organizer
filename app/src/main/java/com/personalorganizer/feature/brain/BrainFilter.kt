package com.personalorganizer.feature.brain

import com.personalorganizer.data.db.DebtEntity
import com.personalorganizer.data.db.WatchItemEntity
import com.personalorganizer.data.repo.Link
import com.personalorganizer.data.repo.Note
import com.personalorganizer.data.repo.TaskItem
import java.time.LocalDate

enum class BrainFilter(val label: String) {
    ALL("Tudo"),
    REMINDERS("Lembretes"),
    TASKS("Tarefas"),
    NOTES("Notas"),
    LINKS("Links"),
    LISTS("Listas"),
    WATCH("Ver e ler"),
    DEBTS("Acertos"),
    ;

    companion object {
        /** Filtros sempre visíveis na linha de chips. */
        val fixed: List<BrainFilter> = listOf(ALL, REMINDERS, TASKS, NOTES)

        /** Filtros que ficam atrás do chip "Mais". */
        val overflow: List<BrainFilter> = listOf(LINKS, LISTS, WATCH, DEBTS)
    }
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

    data class ReminderItem(
        val id: Long,
        val title: String,
        val subtitle: String?,
        override val day: LocalDate,
        override val sortKey: Long,
    ) : BrainItem

    data class DateItem(
        val id: Long,
        val title: String,
        val subtitle: String?,
        override val day: LocalDate,
        override val sortKey: Long,
    ) : BrainItem

    data class ListItem(
        val id: Long,
        val name: String,
        val subtitle: String?,
        override val day: LocalDate,
        override val sortKey: Long,
    ) : BrainItem

    data class WatchItem(
        val item: WatchItemEntity,
        override val day: LocalDate,
        override val sortKey: Long,
    ) : BrainItem

    data class DebtItem(
        val debt: DebtEntity,
        override val day: LocalDate,
        override val sortKey: Long,
    ) : BrainItem
}
