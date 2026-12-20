package com.personalorganizer.data.repo

import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.EntryEntity
import com.personalorganizer.domain.habit.habitMark
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.appJson
import com.personalorganizer.domain.streak.DayMark
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate
import java.time.YearMonth

data class CalendarDay(
    val date: LocalDate,
    val moodLevel: Int?,
    val checkInDone: Boolean,
    val allHabitsDone: Boolean,
    val paused: Boolean,
    val hasMarkers: Boolean,
    val isFuture: Boolean,
)

fun interface DayMarkerSource {
    suspend fun daysWithMarkers(from: LocalDate, to: LocalDate): Set<LocalDate>
}

class DayOverviewRepository(
    private val db: AppDatabase,
    private val logicalDay: LogicalDay,
    private val categories: CategoryRepository,
    private val markerSources: () -> List<DayMarkerSource>,
) {
    fun observeMonth(month: YearMonth): Flow<List<CalendarDay>> {
        val firstDay = month.atDay(1)
        val lastDay = month.atEndOfMonth()
        val firstEpoch = firstDay.toEpochDay()
        val lastEpoch = lastDay.toEpochDay()

        return combine(
            db.days().observeAll(),
            db.entries().observeAll(),
            categories.observeAll(),
        ) { allDays, allEntries, allCategories ->
            val today = logicalDay.today()
            val daysByEpoch = allDays.associateBy { it.epochDay }
            val entriesByEpochAndCat = HashMap<Pair<Long, Long>, EntryEntity>()
            for (entry in allEntries) {
                if (entry.epochDay in firstEpoch..lastEpoch) {
                    entriesByEpochAndCat[entry.epochDay to entry.categoryId] = entry
                }
            }
            val humorCategory = allCategories.firstOrNull { it.catalogKey == "humor" }
            val habitCategories = allCategories.filter { it.isHabit }
            val markerDays = markerSources()
                .flatMap { source -> source.daysWithMarkers(firstDay, lastDay) }
                .toSet()

            (1..month.lengthOfMonth()).map { dayOfMonth ->
                val date = month.atDay(dayOfMonth)
                val epoch = date.toEpochDay()
                val dayEntity = daysByEpoch[epoch]
                val paused = dayEntity?.paused == true
                val checkInDone = dayEntity?.checkInCompletedAt != null
                val isFuture = date.isAfter(today)

                val moodLevel = humorCategory?.let { humor ->
                    entriesByEpochAndCat[epoch to humor.id]?.let(::decodeMoodLevel)
                }

                val applicableHabits = habitCategories.filter { it.appliesOn(date) }
                val allHabitsDone = !isFuture &&
                    !paused &&
                    applicableHabits.isNotEmpty() &&
                    applicableHabits.all { habit ->
                        habitMark(
                            category = habit,
                            day = date,
                            today = today,
                            entry = entriesByEpochAndCat[epoch to habit.id],
                            paused = false,
                        ) == DayMark.DONE
                    }

                CalendarDay(
                    date = date,
                    moodLevel = moodLevel,
                    checkInDone = checkInDone,
                    allHabitsDone = allHabitsDone,
                    paused = paused,
                    hasMarkers = date in markerDays,
                    isFuture = isFuture,
                )
            }
        }
    }

    suspend fun habitMarks(
        category: Category,
        from: LocalDate,
        to: LocalDate,
    ): Map<LocalDate, DayMark> {
        if (from.isAfter(to)) return emptyMap()
        val today = logicalDay.today()
        val entriesByDay = db.entries().getForCategory(category.id)
            .associateBy { LocalDate.ofEpochDay(it.epochDay) }
        val daysByEpoch = db.days().getAll().associateBy { it.epochDay }

        val marks = LinkedHashMap<LocalDate, DayMark>()
        var d = from
        while (!d.isAfter(to)) {
            val paused = daysByEpoch[d.toEpochDay()]?.paused == true
            marks[d] = habitMark(category, d, today, entriesByDay[d], paused)
            d = d.plusDays(1)
        }
        return marks
    }

    suspend fun moodLevels(from: LocalDate, to: LocalDate): Map<LocalDate, Int> {
        if (from.isAfter(to)) return emptyMap()
        val humor = db.categories().getByKey("humor") ?: return emptyMap()
        val fromEpoch = from.toEpochDay()
        val toEpoch = to.toEpochDay()
        val result = LinkedHashMap<LocalDate, Int>()
        for (entry in db.entries().getForCategory(humor.id)) {
            if (entry.epochDay in fromEpoch..toEpoch) {
                val level = decodeMoodLevel(entry)
                if (level != null) {
                    result[LocalDate.ofEpochDay(entry.epochDay)] = level
                }
            }
        }
        return result
    }

    private fun decodeMoodLevel(entry: EntryEntity): Int? {
        if (entry.skipped || entry.valueJson == null) return null
        return (appJson.decodeFromString<AnswerValue>(entry.valueJson) as? AnswerValue.Scale)
            ?.level
            ?.coerceIn(1, 5)
    }
}
