package com.personalorganizer.domain.habit

import com.personalorganizer.data.db.DayEntity
import com.personalorganizer.data.db.EntryEntity
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.DayRange
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.GoalDirection
import com.personalorganizer.domain.model.HabitRule
import com.personalorganizer.domain.model.appJson
import com.personalorganizer.domain.streak.DayMark
import kotlinx.serialization.encodeToString
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals

class DayMarksTest {
    private val today = LocalDate.of(2026, 12, 19)

    private fun waterCategory(
        createdDay: LocalDate = LocalDate.of(2026, 12, 1),
        archivedRanges: List<DayRange> = emptyList(),
        frequency: Frequency = Frequency.Daily,
    ) = Category(
        id = 1L,
        catalogKey = "agua",
        name = "Água",
        emoji = "💧",
        colorIndex = 1,
        prompt = "Água?",
        config = CategoryConfig.Number("ml", 2000.0, GoalDirection.AT_LEAST, listOf(250.0)),
        frequency = frequency,
        sortOrder = 0,
        createdDay = createdDay,
        archivedRanges = archivedRanges,
    )

    private fun entry(day: LocalDate, value: AnswerValue?, skipped: Boolean = false, goal: Double? = 2000.0) =
        EntryEntity(
            epochDay = day.toEpochDay(),
            categoryId = 1L,
            valueJson = value?.let { appJson.encodeToString<AnswerValue>(it) },
            skipped = skipped,
            ruleJson = appJson.encodeToString(HabitRule(goal, GoalDirection.AT_LEAST, Frequency.Daily)),
            updatedAt = 1L,
        )

    @Test
    fun habitMark_fulfilledPastDay_isDone() {
        val day = LocalDate.of(2026, 12, 18)
        val mark = habitMark(waterCategory(), day, today, entry(day, AnswerValue.Number(2000.0)), paused = false)
        assertEquals(DayMark.DONE, mark)
    }

    @Test
    fun habitMark_unfulfilledPastDay_isMissed() {
        val day = LocalDate.of(2026, 12, 18)
        val mark = habitMark(waterCategory(), day, today, entry(day, AnswerValue.Number(1500.0)), paused = false)
        assertEquals(DayMark.MISSED, mark)
    }

    @Test
    fun habitMark_todayPending_isSkip() {
        val mark = habitMark(waterCategory(), today, today, entry = null, paused = false)
        assertEquals(DayMark.SKIP, mark)
    }

    @Test
    fun habitMark_todayFulfilled_isDone() {
        val mark = habitMark(waterCategory(), today, today, entry(today, AnswerValue.Number(2500.0)), paused = false)
        assertEquals(DayMark.DONE, mark)
    }

    @Test
    fun habitMark_pausedOrNotApplicableOrFuture_isSkip() {
        val past = LocalDate.of(2026, 12, 18)
        assertEquals(DayMark.SKIP, habitMark(waterCategory(), past, today, entry(past, AnswerValue.Number(2000.0)), paused = true))
        assertEquals(
            DayMark.SKIP,
            habitMark(
                waterCategory(archivedRanges = listOf(DayRange(past, past))),
                past,
                today,
                entry = null,
                paused = false,
            ),
        )
        assertEquals(DayMark.SKIP, habitMark(waterCategory(), today.plusDays(1), today, entry = null, paused = false))
    }

    @Test
    fun checkInMark_handlesDonePausedPendingMissedFuture() {
        val past = LocalDate.of(2026, 12, 18)
        assertEquals(DayMark.DONE, checkInMark(past, today, DayEntity(past.toEpochDay(), 100L, paused = false)))
        assertEquals(DayMark.SKIP, checkInMark(past, today, DayEntity(past.toEpochDay(), null, paused = true)))
        assertEquals(DayMark.MISSED, checkInMark(past, today, dayEntity = null))
        assertEquals(DayMark.SKIP, checkInMark(today, today, dayEntity = null))
        assertEquals(DayMark.DONE, checkInMark(today, today, DayEntity(today.toEpochDay(), 100L, paused = false)))
        assertEquals(DayMark.SKIP, checkInMark(today.plusDays(1), today, dayEntity = null))
    }
}
