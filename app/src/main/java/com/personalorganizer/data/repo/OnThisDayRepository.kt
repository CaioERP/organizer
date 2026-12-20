package com.personalorganizer.data.repo

import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.appJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import java.time.LocalDate

enum class OnThisDayKind { ONE_MONTH, ONE_YEAR }

data class OnThisDayCount(
    val singular: String,
    val plural: String,
    val count: Int,
)

data class OnThisDay(
    val day: LocalDate,
    val kind: OnThisDayKind,
    val moodLevel: Int?,
    val moodLabel: String?,
    val summary: String?,
    val extraCounts: List<OnThisDayCount>,
)

fun interface OnThisDayCounter {
    fun observeCounts(day: LocalDate): Flow<List<OnThisDayCount>>
}

fun brainOnThisDayCounter(db: AppDatabase): OnThisDayCounter = OnThisDayCounter { day ->
    val epoch = day.toEpochDay()
    combine(
        db.notes().observeCountByDay(epoch),
        db.links().observeCountByDay(epoch),
    ) { noteCount, linkCount ->
        buildList {
            if (noteCount > 0) add(OnThisDayCount(singular = "nota", plural = "notas", count = noteCount))
            if (linkCount > 0) add(OnThisDayCount(singular = "link", plural = "links", count = linkCount))
        }
    }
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
    private val counters: () -> List<OnThisDayCounter>,
) {
    fun observe(today: LocalDate): Flow<OnThisDay?> {
        val targets = listOf(OnThisDayKind.ONE_YEAR, OnThisDayKind.ONE_MONTH)
            .mapNotNull { kind -> exactlyBefore(today, kind)?.let { day -> kind to day } }
        if (targets.isEmpty()) return flowOf(null)

        val candidateFlows = targets.map { (kind, day) -> observeForDay(day, kind) }
        return combine(candidateFlows) { results ->
            results.firstOrNull { it != null }
        }
    }

    suspend fun find(today: LocalDate): OnThisDay? = observe(today).first()

    private fun observeForDay(day: LocalDate, kind: OnThisDayKind): Flow<OnThisDay?> {
        val epoch = day.toEpochDay()
        val activeCounters = counters()
        val countsFlow: Flow<List<OnThisDayCount>> = if (activeCounters.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(activeCounters.map { it.observeCounts(day) }) { lists ->
                val merged = LinkedHashMap<Pair<String, String>, Int>()
                for (list in lists) {
                    for (item in list) {
                        if (item.count > 0) {
                            val key = item.singular to item.plural
                            merged[key] = (merged[key] ?: 0) + item.count
                        }
                    }
                }
                merged.map { (labels, count) ->
                    OnThisDayCount(singular = labels.first, plural = labels.second, count = count)
                }
            }
        }

        return combine(
            db.days().observe(epoch),
            db.entries().observeDay(epoch),
            countsFlow,
        ) { dayEntity, entries, mergedCounts ->
            val hasCheckIn = dayEntity?.checkInCompletedAt != null
            val hasAnswer = entries.any { !it.skipped && it.valueJson != null }
            val hasCounts = mergedCounts.isNotEmpty()
            if (!hasCheckIn && !hasAnswer && !hasCounts) {
                return@combine null
            }

            val humorCat = db.categories().getByKey("humor")
            val resumoCat = db.categories().getByKey("resumo")

            var moodLevel: Int? = null
            var moodLabel: String? = null
            if (humorCat != null) {
                val humorEntry = entries.firstOrNull { it.categoryId == humorCat.id }
                if (humorEntry != null && !humorEntry.skipped && humorEntry.valueJson != null) {
                    val scale = appJson.decodeFromString<AnswerValue>(humorEntry.valueJson) as? AnswerValue.Scale
                    if (scale != null) {
                        val level = scale.level.coerceIn(1, 5)
                        moodLevel = level
                        val config = appJson.decodeFromString<CategoryConfig>(humorCat.configJson) as? CategoryConfig.Scale
                        moodLabel = config?.labels?.getOrNull(level - 1)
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

            OnThisDay(
                day = day,
                kind = kind,
                moodLevel = moodLevel,
                moodLabel = moodLabel,
                summary = summary,
                extraCounts = mergedCounts,
            )
        }
    }
}
