package com.personalorganizer.data.repo

import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.appJson
import kotlinx.coroutines.flow.first
import java.time.LocalDate

enum class OnThisDayKind { ONE_MONTH, ONE_YEAR }

data class OnThisDay(
    val day: LocalDate,
    val kind: OnThisDayKind,
    val moodLevel: Int?,
    val moodLabel: String?,
    val summary: String?,
    val extraCounts: Map<String, Int>,
)

fun interface OnThisDayCounter {
    suspend fun counts(day: LocalDate): Map<String, Int>
}

fun brainOnThisDayCounter(db: AppDatabase): OnThisDayCounter = OnThisDayCounter { day ->
    val epoch = day.toEpochDay()
    val result = LinkedHashMap<String, Int>()
    val noteCount = db.notes().countByDay(epoch)
    if (noteCount > 0) result["notas"] = noteCount
    val linkCount = db.links().countByDay(epoch)
    if (linkCount > 0) result["links"] = linkCount
    result
}

fun exactlyBefore(today: LocalDate, kind: OnThisDayKind): LocalDate? {
    val candidate = when (kind) {
        OnThisDayKind.ONE_MONTH -> today.minusMonths(1)
        OnThisDayKind.ONE_YEAR -> today.minusYears(1)
    }
    return candidate.takeIf { it.dayOfMonth == today.dayOfMonth }
}

class OnThisDayRepository(
    private val db: AppDatabase,
    private val categories: CategoryRepository,
    private val counters: () -> List<OnThisDayCounter>,
) {
    suspend fun find(today: LocalDate): OnThisDay? {
        val candidates = listOf(OnThisDayKind.ONE_YEAR, OnThisDayKind.ONE_MONTH)
        for (kind in candidates) {
            val targetDay = exactlyBefore(today, kind) ?: continue
            val found = loadForDay(targetDay, kind)
            if (found != null) return found
        }
        return null
    }

    private suspend fun loadForDay(day: LocalDate, kind: OnThisDayKind): OnThisDay? {
        val epoch = day.toEpochDay()
        val dayEntity = db.days().get(epoch)
        val entries = db.entries().getDay(epoch)

        val mergedCounts = LinkedHashMap<String, Int>()
        for (counter in counters()) {
            for ((key, value) in counter.counts(day)) {
                if (value > 0) {
                    mergedCounts[key] = (mergedCounts[key] ?: 0) + value
                }
            }
        }

        val hasCheckIn = dayEntity?.checkInCompletedAt != null
        val hasAnswer = entries.any { !it.skipped && it.valueJson != null }
        val hasCounts = mergedCounts.values.any { it > 0 }
        if (!hasCheckIn && !hasAnswer && !hasCounts) {
            return null
        }

        val allCategories = categories.observeAll().first()
        val humorCat = allCategories.firstOrNull { it.catalogKey == "humor" }
        val resumoCat = allCategories.firstOrNull { it.catalogKey == "resumo" }

        var moodLevel: Int? = null
        var moodLabel: String? = null
        if (humorCat != null) {
            val humorEntry = entries.firstOrNull { it.categoryId == humorCat.id }
            if (humorEntry != null && !humorEntry.skipped && humorEntry.valueJson != null) {
                val scale = appJson.decodeFromString<AnswerValue>(humorEntry.valueJson) as? AnswerValue.Scale
                if (scale != null) {
                    val level = scale.level.coerceIn(1, 5)
                    moodLevel = level
                    moodLabel = (humorCat.config as? CategoryConfig.Scale)?.labels?.getOrNull(level - 1)
                }
            }
        }

        var summary: String? = null
        if (resumoCat != null) {
            val resumoEntry = entries.firstOrNull { it.categoryId == resumoCat.id }
            if (resumoEntry != null && !resumoEntry.skipped && resumoEntry.valueJson != null) {
                val text = appJson.decodeFromString<AnswerValue>(resumoEntry.valueJson) as? AnswerValue.Text
                summary = text?.text?.trim()?.takeIf { it.isNotEmpty() }
            }
        }

        return OnThisDay(
            day = day,
            kind = kind,
            moodLevel = moodLevel,
            moodLabel = moodLabel,
            summary = summary,
            extraCounts = mergedCounts,
        )
    }
}
