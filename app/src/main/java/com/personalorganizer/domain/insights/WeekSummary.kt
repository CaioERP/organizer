package com.personalorganizer.domain.insights

import java.time.LocalDate

/** Dados de um dia da semana, já reduzidos ao que o resumo precisa. [moodLevel] vai de 1 a 5. */
data class WeekDayData(
    val date: LocalDate,
    val checkInDone: Boolean,
    val moodLevel: Int?,
    val habitsDone: Int,
    val habitsTotal: Int,
)

data class WeekSummary(
    val start: LocalDate,
    val end: LocalDate,
    val moodAverage: Double?,
    val habitsDone: Int,
    val habitsTotal: Int,
    val bestDay: LocalDate?,
)

/**
 * Resume uma semana. Devolve `null` se nenhum dia tem check-in.
 *
 * O humor médio e o melhor dia só olham dias com check-in; a média ignora dias sem humor.
 * O melhor dia é o de maior humor; no empate vence quem tem mais hábitos feitos, e depois o mais recente.
 * Os hábitos somam a semana toda, com ou sem check-in.
 */
fun summarizeWeek(days: List<WeekDayData>): WeekSummary? {
    val checkedIn = days.filter { it.checkInDone }
    if (checkedIn.isEmpty()) return null

    val moods = checkedIn.mapNotNull { it.moodLevel }
    val best = checkedIn.maxWith(
        compareBy<WeekDayData>({ it.moodLevel ?: Int.MIN_VALUE }, { it.habitsDone }, { it.date }),
    )

    return WeekSummary(
        start = days.minOf { it.date },
        end = days.maxOf { it.date },
        moodAverage = moods.takeIf { it.isNotEmpty() }?.average(),
        habitsDone = days.sumOf { it.habitsDone },
        habitsTotal = days.sumOf { it.habitsTotal },
        bestDay = best.date,
    )
}
