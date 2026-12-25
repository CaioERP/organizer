package com.personalorganizer.data.repo

import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.DayEntity
import com.personalorganizer.data.db.EntryEntity
import com.personalorganizer.domain.habit.habitAppliesOn
import com.personalorganizer.domain.habit.habitMark
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.appJson
import com.personalorganizer.domain.streak.DayMark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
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
    val hasWorkout: Boolean = false,
)

fun interface DayMarkerSource {
    fun observeDaysWithMarkers(from: LocalDate, to: LocalDate): Flow<Set<LocalDate>>
}

class DayOverviewRepository(
    private val db: AppDatabase,
    private val logicalDay: LogicalDay,
    private val categories: CategoryRepository,
    private val workoutSources: () -> List<DayMarkerSource> = { emptyList() },
    private val markerSources: () -> List<DayMarkerSource>,
) {
    fun observeMonth(month: YearMonth): Flow<List<CalendarDay>> {
        val firstDay = month.atDay(1)
        val lastDay = month.atEndOfMonth()
        val firstEpoch = firstDay.toEpochDay()
        val lastEpoch = lastDay.toEpochDay()

        val markersFlow = observeSources(markerSources(), firstDay, lastDay)
        val workoutsFlow = observeSources(workoutSources(), firstDay, lastDay)

        return combine(
            db.days().observeAll(),
            db.entries().observeAll(),
            categories.observeAll(),
            markersFlow,
            workoutsFlow,
        ) { allDays, allEntries, allCategories, markerDays, workoutDays ->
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

            (1..month.lengthOfMonth()).map { dayOfMonth ->
                val date = month.atDay(dayOfMonth)
                val epoch = date.toEpochDay()
                val dayEntity = daysByEpoch[epoch]
                val isFuture = date.isAfter(today)
                val paused = !isFuture && dayEntity?.paused == true
                val checkInDone = !isFuture && dayEntity?.checkInCompletedAt != null

                val moodLevel = if (isFuture) {
                    null
                } else {
                    humorCategory?.let { humor ->
                        entriesByEpochAndCat[epoch to humor.id]?.let(::decodeMoodLevel)
                    }
                }

                val applicableHabits = if (isFuture || paused) {
                    emptyList()
                } else {
                    habitCategories.filter { habit ->
                        habitAppliesOn(habit, date, entriesByEpochAndCat[epoch to habit.id])
                    }
                }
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
                    hasWorkout = !isFuture && date in workoutDays,
                )
            }
        }.flowOn(Dispatchers.Default)
    }

    private fun observeSources(
        sources: List<DayMarkerSource>,
        from: LocalDate,
        to: LocalDate,
    ): Flow<Set<LocalDate>> = if (sources.isEmpty()) {
        flowOf(emptySet())
    } else {
        combine(sources.map { it.observeDaysWithMarkers(from, to) }) { sets ->
            buildSet {
                for (set in sets) addAll(set)
            }
        }
    }

    suspend fun habitMarks(
        category: Category,
        from: LocalDate,
        to: LocalDate,
        daysByEpoch: Map<Long, DayEntity>? = null,
    ): Map<LocalDate, DayMark> {
        if (from.isAfter(to)) return emptyMap()
        val today = logicalDay.today()
        val entriesByDay = db.entries().getForCategory(category.id)
            .associateBy { LocalDate.ofEpochDay(it.epochDay) }
        val resolvedDays = daysByEpoch ?: db.days().getAll().associateBy { it.epochDay }

        val marks = LinkedHashMap<LocalDate, DayMark>()
        var d = from
        while (!d.isAfter(to)) {
            val paused = resolvedDays[d.toEpochDay()]?.paused == true
            marks[d] = habitMark(category, d, today, entriesByDay[d], paused)
            d = d.plusDays(1)
        }
        return marks
    }

    suspend fun habitMarksForAll(
        categories: List<Category>,
        from: LocalDate,
        to: LocalDate,
    ): Map<Long, Map<LocalDate, DayMark>> {
        if (categories.isEmpty() || from.isAfter(to)) return emptyMap()
        val daysByEpoch = db.days().getAll().associateBy { it.epochDay }
        return categories.associate { category ->
            category.id to habitMarks(category, from, to, daysByEpoch)
        }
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
