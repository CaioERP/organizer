package com.personalorganizer.domain.habit

import com.personalorganizer.data.db.DayEntity
import com.personalorganizer.data.db.EntryEntity
import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.HabitRule
import com.personalorganizer.domain.model.appJson
import com.personalorganizer.domain.streak.DayMark
import java.time.LocalDate

fun habitMark(
    category: Category,
    day: LocalDate,
    today: LocalDate,
    entry: EntryEntity?,
    paused: Boolean,
): DayMark {
    if (!category.appliesOn(day) || paused || day.isAfter(today)) {
        return DayMark.SKIP
    }
    val fulfilled = entry != null && isEntryFulfilled(category, entry)
    return when {
        fulfilled -> DayMark.DONE
        day == today -> DayMark.SKIP
        else -> DayMark.MISSED
    }
}

fun checkInMark(
    day: LocalDate,
    today: LocalDate,
    dayEntity: DayEntity?,
): DayMark = when {
    dayEntity?.paused == true -> DayMark.SKIP
    day.isAfter(today) -> DayMark.SKIP
    dayEntity?.checkInCompletedAt != null -> DayMark.DONE
    day == today -> DayMark.SKIP
    else -> DayMark.MISSED
}

internal fun isEntryFulfilled(category: Category, entry: EntryEntity): Boolean {
    val value = entry.valueJson?.let { appJson.decodeFromString<AnswerValue>(it) }
    val answer = Answer(value = value, skipped = entry.skipped)
    val rule = appJson.decodeFromString<HabitRule>(entry.ruleJson)
    return isFulfilled(category.type, answer, rule) == true
}
