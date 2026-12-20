package com.personalorganizer.data.repo

import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.core.time.weekStart
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.DayEntity
import com.personalorganizer.data.db.EntryEntity
import com.personalorganizer.data.db.StreakRecordEntity
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.habit.checkInMark
import com.personalorganizer.domain.habit.habitAppliesOn
import com.personalorganizer.domain.habit.habitMark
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
    val humorActive: Boolean = false,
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
        ) { allEntries, allDays, allCategories, currentSettings ->
            computeSummary(
                today = logicalDay.today(),
                firstDay = currentSettings.firstDay,
                allDays = allDays,
                allEntries = allEntries,
                allCategories = allCategories,
            )
        }
    }

    suspend fun summary(): StreakSummary {
        val today = logicalDay.today()
        val currentSettings = settings.settings.first()
        val allDays = db.days().getAll()
        val allEntries = db.entries().getAll()
        val allCategories = categories.observeAll().first()
        return computeSummary(
            today = today,
            firstDay = currentSettings.firstDay,
            allDays = allDays,
            allEntries = allEntries,
            allCategories = allCategories,
        )
    }

    private suspend fun computeSummary(
        today: LocalDate,
        firstDay: LocalDate?,
        allDays: List<DayEntity>,
        allEntries: List<EntryEntity>,
        allCategories: List<Category>,
    ): StreakSummary {
        val daysByEpoch = allDays.associateBy { it.epochDay }
        val checkInStreak = computeCheckInStreak(firstDay, today, daysByEpoch)
        val entriesByCategory = allEntries.groupBy { it.categoryId }

        val humorActive = allCategories.any { it.catalogKey == "humor" && !it.isArchived }
        val activeHabits = allCategories.filter { it.isHabit && !it.isArchived }
        val habitStreaks = activeHabits.map { category ->
            val entries = entriesByCategory[category.id].orEmpty()
            val streak = computeHabitStreak(category, today, entries, daysByEpoch)
            HabitStreak(category = category, streak = streak)
        }

        return StreakSummary(
            checkIn = checkInStreak,
            habits = habitStreaks,
            humorActive = humorActive,
        )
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
                checkInMark(day, today, daysByEpoch[day.toEpochDay()])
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
                    val entry = entriesByDay[d]
                    if (!habitAppliesOn(category, d, entry) || paused) {
                        skipDays.add(d)
                    } else if (habitMark(category, d, today, entry, paused = false) == DayMark.DONE) {
                        doneDays.add(d)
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
                    habitMark(category, day, today, entriesByDay[day], paused)
                }
            }
        }
        return withPersistedBest("cat:${category.id}", calculated)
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
