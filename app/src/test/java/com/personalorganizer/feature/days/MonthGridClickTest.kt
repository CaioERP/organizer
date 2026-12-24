package com.personalorganizer.feature.days

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.personalorganizer.data.repo.CalendarDay
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class MonthGridClickTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 19)
    private val month = YearMonth.of(2026, 12)

    private fun show(
        markers: Set<LocalDate> = emptySet(),
        onDayClick: (LocalDate) -> Unit,
    ) {
        val days = (1..month.lengthOfMonth()).map { d ->
            val date = month.atDay(d)
            CalendarDay(
                date = date, moodLevel = null, checkInDone = false, allHabitsDone = false,
                paused = false, hasMarkers = date in markers, isFuture = date.isAfter(today),
            )
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                MonthGrid(month = month, days = days, today = today, onDayClick = onDayClick)
            }
        }
    }

    @Test
    fun futureDays_areDisabledAndPastDaysStayClickable() {
        val clicked = mutableListOf<LocalDate>()
        show { clicked += it }

        composeRule.onNodeWithContentDescription("25 de dezembro").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("10 de dezembro, sem registro").assertIsEnabled()

        composeRule.onNodeWithContentDescription("25 de dezembro").performClick()
        composeRule.onNodeWithContentDescription("10 de dezembro, sem registro").performClick()
        assertEquals(listOf(LocalDate.of(2026, 12, 10)), clicked)
    }

    @Test
    fun futureDayWithMarkerIsClickable() {
        val clicked = mutableListOf<LocalDate>()
        val markedFuture = LocalDate.of(2026, 12, 24)
        show(markers = setOf(markedFuture)) { clicked += it }

        composeRule.onNodeWithContentDescription("24 de dezembro, tem lembrete ou data")
            .assertIsEnabled()
            .performClick()
        assertEquals(listOf(markedFuture), clicked)
    }

    @Test
    fun futureDayWithoutMarkerIsNotClickable() {
        val clicked = mutableListOf<LocalDate>()
        val markedFuture = LocalDate.of(2026, 12, 24)
        show(markers = setOf(markedFuture)) { clicked += it }

        composeRule.onNodeWithContentDescription("25 de dezembro")
            .assertIsNotEnabled()
            .performClick()
        assertEquals(emptyList(), clicked)
    }
}
