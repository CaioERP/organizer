package com.personalorganizer.data.repo

import androidx.room.withTransaction
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.core.time.isInCheckInWindow
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.DayEntity
import com.personalorganizer.data.db.EntryEntity
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.AnswerType
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.data.catalog.DAY_SUMMARY_KEY
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.appJson
import com.personalorganizer.domain.model.isAnswered
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.encodeToString
import java.time.LocalDate

data class DayState(
    val day: LocalDate,
    val categories: List<Category>,
    val answers: Map<Long, Answer>,
    val completed: Boolean,
    val paused: Boolean,
) {
    val answeredCount: Int
        get() = categories.count { cat -> answers[cat.id].isAnswered() }
}

class OutsideCheckInWindow : IllegalStateException("Day is outside the allowed check-in window")

fun List<Category>.withDaySummaryLast(): List<Category> =
    filter { it.catalogKey != DAY_SUMMARY_KEY } + filter { it.catalogKey == DAY_SUMMARY_KEY }

class CheckInRepository(
    private val db: AppDatabase,
    private val logicalDay: LogicalDay,
    private val categories: CategoryRepository,
    private val settings: SettingsRepository,
) {
    fun observeDay(day: LocalDate): Flow<DayState> {
        val epochDay = day.toEpochDay()
        return combine(
            categories.observeForDay(day),
            db.entries().observeDay(epochDay),
            db.days().observe(epochDay),
        ) { dayCategories, entries, dayEntity ->
            val answersMap = entries.associate { entry ->
                val value = entry.valueJson?.let { appJson.decodeFromString<AnswerValue>(it) }
                entry.categoryId to Answer(value = value, skipped = entry.skipped)
            }
            DayState(
                day = day,
                categories = dayCategories.withDaySummaryLast(),
                answers = answersMap,
                completed = dayEntity?.checkInCompletedAt != null,
                paused = dayEntity?.paused == true,
            )
        }
    }

    suspend fun answer(day: LocalDate, categoryId: Long, value: AnswerValue) {
        if (!canEditAnswers(day)) throw OutsideCheckInWindow()
        val category = categories.get(categoryId) ?: return
        db.entries().upsert(
            EntryEntity(
                epochDay = day.toEpochDay(),
                categoryId = categoryId,
                valueJson = appJson.encodeToString<AnswerValue>(value),
                skipped = false,
                ruleJson = appJson.encodeToString(category.rule()),
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    /** Remove a resposta (ou o "pulado") da categoria no dia, com a mesma regra de edição de [answer]. */
    suspend fun clearAnswer(day: LocalDate, categoryId: Long) {
        if (!canEditAnswers(day)) throw OutsideCheckInWindow()
        db.entries().delete(day.toEpochDay(), categoryId)
    }

    suspend fun skip(day: LocalDate, categoryId: Long) {
        if (!canEditAnswers(day)) throw OutsideCheckInWindow()
        val category = categories.get(categoryId) ?: return
        db.entries().upsert(
            EntryEntity(
                epochDay = day.toEpochDay(),
                categoryId = categoryId,
                valueJson = null,
                skipped = true,
                ruleJson = appJson.encodeToString(category.rule()),
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun addToNumber(categoryId: Long, delta: Double): Boolean {
        return db.withTransaction {
            val category = categories.get(categoryId) ?: return@withTransaction false
            if (category.isArchived || category.type != AnswerType.NUMBER) return@withTransaction false
            val today = logicalDay.today()
            val existing = db.entries().get(today.toEpochDay(), categoryId)
            val current = if (existing == null || existing.skipped || existing.valueJson == null) {
                0.0
            } else {
                (appJson.decodeFromString<AnswerValue>(existing.valueJson) as? AnswerValue.Number)?.value ?: 0.0
            }
            answer(today, categoryId, AnswerValue.Number(current + delta))
            true
        }
    }

    suspend fun toggleYesNo(categoryId: Long): Boolean {
        return db.withTransaction {
            val category = categories.get(categoryId) ?: return@withTransaction false
            if (category.isArchived || category.type != AnswerType.YES_NO) return@withTransaction false
            val today = logicalDay.today()
            val existing = db.entries().get(today.toEpochDay(), categoryId)
            val current = if (existing == null || existing.skipped || existing.valueJson == null) {
                null
            } else {
                appJson.decodeFromString<AnswerValue>(existing.valueJson) as? AnswerValue.YesNo
            }
            val next = current?.copy(yes = !current.yes) ?: AnswerValue.YesNo(true)
            answer(today, categoryId, next)
            true
        }
    }

    /** Valores numéricos de dias anteriores a [before], do mais recente ao mais antigo, sem pulados nem repetidos. */
    suspend fun recentNumbers(categoryId: Long, before: LocalDate, limit: Int = 3): List<Double> {
        val beforeEpoch = before.toEpochDay()
        return db.entries().getForCategory(categoryId)
            .filter { it.epochDay < beforeEpoch && !it.skipped && it.valueJson != null }
            .sortedByDescending { it.epochDay }
            .mapNotNull { entry ->
                (appJson.decodeFromString<AnswerValue>(entry.valueJson!!) as? AnswerValue.Number)?.value
            }
            .distinct()
            .take(limit)
    }

    suspend fun complete(day: LocalDate) {
        if (!day.isInCheckInWindow(logicalDay.today())) throw OutsideCheckInWindow()
        db.days().upsert(
            DayEntity(
                epochDay = day.toEpochDay(),
                checkInCompletedAt = System.currentTimeMillis(),
                paused = false,
            ),
        )
    }

    suspend fun setPaused(day: LocalDate, paused: Boolean) {
        if (!day.isInCheckInWindow(logicalDay.today())) throw OutsideCheckInWindow()
        val existing = db.days().get(day.toEpochDay())
        db.days().upsert(
            DayEntity(
                epochDay = day.toEpochDay(),
                checkInCompletedAt = existing?.checkInCompletedAt,
                paused = paused,
            ),
        )
    }

    suspend fun canEditAnswers(day: LocalDate): Boolean {
        if (day.isInCheckInWindow(logicalDay.today())) return true
        return db.days().get(day.toEpochDay())?.checkInCompletedAt != null
    }

    fun observeMissedDays(): Flow<List<LocalDate>> {
        return combine(
            db.days().observeAll(),
            settings.settings,
        ) { allDays, currentSettings ->
            val firstDay = currentSettings.firstDay ?: return@combine emptyList()
            val today = logicalDay.today()
            val byEpoch = allDays.associateBy { it.epochDay }
            listOf(today.minusDays(1), today.minusDays(2), today.minusDays(3)).filter { day ->
                if (day.isBefore(firstDay)) return@filter false
                val entity = byEpoch[day.toEpochDay()]
                entity == null || (entity.checkInCompletedAt == null && !entity.paused)
            }
        }
    }
}
