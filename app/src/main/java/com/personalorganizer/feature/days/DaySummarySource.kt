package com.personalorganizer.feature.days

import com.personalorganizer.AppContainer
import com.personalorganizer.core.text.formatMoney
import com.personalorganizer.ui.icons.OrganizerIcons
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate

private const val MAX_SUMMARY_ITEMS = 3

/**
 * Resumo do dia para o cartão da tela de Dias: respondidas/total do check-in e até três
 * itens do dia (treinos primeiro, depois notas, links, tarefas concluídas e acertos).
 */
fun daySummaryFlow(container: AppContainer, date: LocalDate): Flow<DaySummary?> {
    val workoutsAndBrain = combine(
        container.history.observeOn(date),
        container.notes.observeByDay(date),
        container.links.observeByDay(date),
        container.tasks.observeCompletedOn(date),
        container.debts.observeOn(date),
    ) { workouts, notes, links, tasks, debts ->
        val visibleWorkouts = if (date.isAfter(container.logicalDay.today())) emptyList() else workouts
        buildList {
            visibleWorkouts.forEach { workout ->
                add(DaySummaryItem(workout.name, OrganizerIcons.Dumbbell))
            }
            notes.forEach { note ->
                val title = note.title?.takeIf { it.isNotBlank() }
                    ?: note.body.lineSequence().firstOrNull { it.isNotBlank() }
                    ?: return@forEach
                add(DaySummaryItem(title, OrganizerIcons.Note))
            }
            links.forEach { link ->
                add(DaySummaryItem(link.title?.takeIf { it.isNotBlank() } ?: link.url, OrganizerIcons.Link))
            }
            tasks.forEach { add(DaySummaryItem(it.title, OrganizerIcons.Task)) }
            debts.forEach { add(DaySummaryItem("${it.person}: ${formatMoney(it.amountCents)}", OrganizerIcons.Debt)) }
        }
    }
    return combine(container.checkIns.observeDay(date), workoutsAndBrain) { checkIn, items ->
        DaySummary(
            date = date,
            moodLevel = null,
            answered = checkIn.answeredCount,
            total = checkIn.categories.size,
            items = items.take(MAX_SUMMARY_ITEMS),
        )
    }
}
