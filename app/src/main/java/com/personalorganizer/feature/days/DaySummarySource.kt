package com.personalorganizer.feature.days

import com.personalorganizer.AppContainer
import com.personalorganizer.core.text.formatMoney
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate

private const val MAX_SUMMARY_ITEMS = 3

/**
 * Resumo do dia para o cartão da tela de Dias: respondidas/total do check-in e até três
 * títulos de itens do dia (notas, links, tarefas concluídas, acertos). O humor vem do calendário.
 */
fun daySummaryFlow(container: AppContainer, date: LocalDate): Flow<DaySummary?> =
    combine(
        container.checkIns.observeDay(date),
        container.notes.observeByDay(date),
        container.links.observeByDay(date),
        container.tasks.observeCompletedOn(date),
        container.debts.observeOn(date),
    ) { checkIn, notes, links, tasks, debts ->
        val titles = buildList {
            notes.forEach { note ->
                add(
                    note.title?.takeIf { it.isNotBlank() }
                        ?: note.body.lineSequence().firstOrNull { it.isNotBlank() }
                        ?: return@forEach,
                )
            }
            links.forEach { link ->
                add(link.title?.takeIf { it.isNotBlank() } ?: link.url)
            }
            tasks.forEach { add(it.title) }
            debts.forEach { add("${it.person}: ${formatMoney(it.amountCents)}") }
        }
        DaySummary(
            date = date,
            moodLevel = null,
            answered = checkIn.answeredCount,
            total = checkIn.categories.size,
            items = titles.take(MAX_SUMMARY_ITEMS),
        )
    }
