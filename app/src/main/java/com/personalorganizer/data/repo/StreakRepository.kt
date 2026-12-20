package com.personalorganizer.data.repo

import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.core.time.weekStart
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.DayEntity
import com.personalorganizer.data.db.EntryEntity
import com.personalorganizer.data.db.StreakRecordEntity
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.habit.isFulfilled
import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.HabitRule
import com.personalorganizer.domain.model.appJson
import com.personalorganizer.domain.streak.DayMark
import com.personalorganizer.domain.streak.Streak
import com.personalorganizer.domain.streak.StreakCalculator
import com.personalorganizer.domain.streak.StreakUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import kotlin.math.max

data class HabitStreak(val category: Category, val streak: Streak)

data class StreakSummary(
    val checkIn: Streak,
    val habits: List<HabitStreak>,
)

class StreakRepository(
    private val db: AppDatabase,
    private val logicalDay: LogicalDay,
    private val categories: CategoryRepository,
    private val settings: SettingsRepository,
) {
    fun observeSummary(): Flow<StreakSummary> {
        return combine(
            db.entries().observeAll(),
            db.days().observeAll(),
            categories.observeAll(),
            settings.settings,
        ) { _, _, _, _ ->
            summary()
        }
    }

    suspend fun summary(): StreakSummary {
        val today = logicalDay.today()
        val currentSettings = settings.settings.first()
        val daysByEpoch = db.days().getAll().associateBy { it.epochDay }

        val checkInStreak = computeCheckInStreak(currentSettings.firstDay, today, daysByEpoch)

        val activeHabits = categories.observeAll().first().filter { it.isHabit && !it.isArchived }
        val habitStreaks = activeHabits.map { category ->
            val entries = db.entries().getForCategory(category.id)
            val streak = computeHabitStreak(category, today, entries, daysByEpoch)
            HabitStreak(category = category, streak = streak)
        }

        return StreakSummary(checkIn = checkInStreak, habits = habitStreaks)
    }

    private suspend fun computeCheckInStreak(
        firstDay: LocalDate?,
        today: LocalDate,
        daysByEpoch: Map<Long, DayEntity>,
    ): Streak {
        val calculated = if (firstDay == null) {
            Streak(current = 0, best = 0, unit = StreakUnit.DAYS)
        } else {
            StreakCalculator.days(firstDay, today) { day ->
                val entity = daysByEpoch[day.toEpochDay()]
                when {
                    entity?.paused == true -> DayMark.SKIP
                    entity?.checkInCompletedAt != null -> DayMark.DONE
                    day == today -> DayMark.SKIP
                    else -> DayMark.MISSED
                }
            }
        }
        return withPersistedBest("checkin", calculated)
    }

    private suspend fun computeHabitStreak(
        category: Category,
        today: LocalDate,
        entries: List<EntryEntity>,
        daysByEpoch: Map<Long, DayEntity>,
    ): Streak {
        val entriesByDay = entries.associateBy { LocalDate.ofEpochDay(it.epochDay) }
        val calculated = when (val freq = category.frequency) {
            is Frequency.TimesPerWeek -> {
                val doneDays = mutableSetOf<LocalDate>()
                val skipDays = mutableSetOf<LocalDate>()
                val startRange = category.createdDay.weekStart()
                val endRange = today.weekStart().plusDays(6)
                var d = startRange
                while (!d.isAfter(endRange)) {
                    val paused = daysByEpoch[d.toEpochDay()]?.paused == true
                    if (!category.appliesOn(d) || paused) {
                        skipDays.add(d)
                    } else if (!d.isAfter(today)) {
                        val entry = entriesByDay[d]
                        if (entry != null && isEntryFulfilled(category, entry)) {
                            doneDays.add(d)
                        }
                    }
                    d = d.plusDays(1)
                }
                StreakCalculator.weeks(
                    from = category.createdDay,
                    today = today,
                    doneDays = doneDays,
                    skipDays = skipDays,
                ) { ws ->
                    val weekEnd = ws.plusDays(6)
                    val latestWeeklyEntry = entries
                        .filter { e ->
                            val ed = LocalDate.ofEpochDay(e.epochDay)
                            !ed.isBefore(ws) && !ed.isAfter(weekEnd)
                        }
                        .maxByOrNull { it.epochDay }
                    val ruleFreq = latestWeeklyEntry?.let {
                        appJson.decodeFromString<HabitRule>(it.ruleJson).frequency
                    }
                    (ruleFreq as? Frequency.TimesPerWeek)?.times ?: freq.times
                }
            }
            Frequency.Daily, is Frequency.SpecificDays -> {
                StreakCalculator.days(category.createdDay, today) { day ->
                    val paused = daysByEpoch[day.toEpochDay()]?.paused == true
                    if (!category.appliesOn(day) || paused) {
                        DayMark.SKIP
                    } else {
                        val entry = entriesByDay[day]
                        val fulfilled = entry != null && isEntryFulfilled(category, entry)
                        when {
                            fulfilled -> DayMark.DONE
                            day == today -> DayMark.SKIP
                            else -> DayMark.MISSED
                        }
                    }
                }
            }
        }
        return withPersistedBest("cat:${category.id}", calculated)
    }

    private fun isEntryFulfilled(category: Category, entry: EntryEntity): Boolean {
        val value = entry.valueJson?.let { appJson.decodeFromString<AnswerValue>(it) }
        val answer = Answer(value = value, skipped = entry.skipped)
        val rule = appJson.decodeFromString<HabitRule>(entry.ruleJson)
        return isFulfilled(category.type, answer, rule) == true
    }

    private suspend fun withPersistedBest(key: String, calculated: Streak): Streak {
        val stored = db.streakRecords().get(key)?.best ?: 0
        val best = max(calculated.best, stored)
        if (best > stored) {
            db.streakRecords().upsert(StreakRecordEntity(key = key, best = best))
        }
        return calculated.copy(best = best)
    }
}
