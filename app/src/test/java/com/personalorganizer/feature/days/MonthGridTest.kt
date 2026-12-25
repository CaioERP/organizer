package com.personalorganizer.feature.days

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.repo.CalendarDay
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import com.personalorganizer.ui.theme.Palette
import com.personalorganizer.ui.theme.Space
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class MonthGridTest {
    @get:Rule
    val composeRule = createComposeRule()
    @Test
    fun monthCells_december2026_startsOnTuesday() {
        val cells = monthCells(YearMonth.of(2026, 12))
        assertEquals(0, cells.size % 7)
        assertNull(cells[0])
        assertNull(cells[1])
        assertEquals(LocalDate.of(2026, 12, 1), cells[2])
        assertEquals(LocalDate.of(2026, 12, 31), cells[32])
        assertEquals(35, cells.size)
        assertNull(cells[33])
        assertNull(cells[34])
    }

    @Test
    fun monthCells_august2026_hasSixWeeks() {
        val cells = monthCells(YearMonth.of(2026, 8))
        assertEquals(42, cells.size)
        for (i in 0..5) {
            assertNull(cells[i])
        }
        assertEquals(LocalDate.of(2026, 8, 1), cells[6])
        assertEquals(LocalDate.of(2026, 8, 31), cells[36])
        for (i in 37..41) {
            assertNull(cells[i])
        }
    }

    @Test
    fun dayIndicatorColor_usesInkOnPastelMoodsEvenInDarkMode() {
        val darkOnBackground = Color(0xFFF2F0F8)
        assertEquals(Color.White, dayIndicatorColor(moodLevel = 1, onBackground = darkOnBackground))
        for (level in 2..5) {
            assertEquals(Palette.ink, dayIndicatorColor(moodLevel = level, onBackground = darkOnBackground))
        }
        assertEquals(darkOnBackground, dayIndicatorColor(moodLevel = null, onBackground = darkOnBackground))
        assertEquals(Palette.ink, dayIndicatorColor(moodLevel = null, onBackground = Palette.ink))
    }

    @Test
    fun dayBorderKind_selectedPausedIsDashed() {
        assertEquals(DayBorderKind.SELECTED_PAUSED_DASHED, dayBorderKind(selected = true, paused = true, hasFill = false))
        assertEquals(DayBorderKind.SELECTED_PAUSED_DASHED, dayBorderKind(selected = true, paused = true, hasFill = true))
        assertEquals(DayBorderKind.SELECTED_SOLID, dayBorderKind(selected = true, paused = false, hasFill = false))
        assertEquals(DayBorderKind.PAUSED_DASHED, dayBorderKind(selected = false, paused = true, hasFill = false))
        assertEquals(DayBorderKind.EMPTY_OUTLINE, dayBorderKind(selected = false, paused = false, hasFill = false))
        assertEquals(DayBorderKind.NONE, dayBorderKind(selected = false, paused = false, hasFill = true))
    }

    @Test
    fun dayBorderKind_checkInWithoutMoodUsesTheStrongerOutline() {
        assertEquals(
            DayBorderKind.CHECKIN_OUTLINE,
            dayBorderKind(selected = false, paused = false, hasFill = false, checkInDone = true),
        )
        // Sem check-in o dia vazio mantém o contorno suave.
        assertEquals(
            DayBorderKind.EMPTY_OUTLINE,
            dayBorderKind(selected = false, paused = false, hasFill = false, checkInDone = false),
        )
        // Com humor o preenchimento já basta.
        assertEquals(
            DayBorderKind.NONE,
            dayBorderKind(selected = false, paused = false, hasFill = true, checkInDone = true),
        )
    }

    @Test
    fun dayBorderKind_selectionAndPauseKeepPriorityOverTheCheckInOutline() {
        assertEquals(
            DayBorderKind.SELECTED_SOLID,
            dayBorderKind(selected = true, paused = false, hasFill = false, checkInDone = true),
        )
        assertEquals(
            DayBorderKind.PAUSED_DASHED,
            dayBorderKind(selected = false, paused = true, hasFill = false, checkInDone = true),
        )
        assertEquals(
            DayBorderKind.SELECTED_PAUSED_DASHED,
            dayBorderKind(selected = true, paused = true, hasFill = false, checkInDone = true),
        )
    }

    @Test
    fun calendarDayDescription_formatsAllStates() {
        var fullDesc = ""
        var emptyDesc = ""
        var checkInOnlyDesc = ""
        var futureEmptyDesc = ""
        var futureMarkerDesc = ""

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                fullDesc = calendarDayDescription(
                    date = LocalDate.of(2026, 12, 20),
                    day = CalendarDay(
                        date = LocalDate.of(2026, 12, 20),
                        moodLevel = 4,
                        checkInDone = true,
                        allHabitsDone = true,
                        paused = true,
                        hasMarkers = true,
                        isFuture = false,
                    ),
                    isToday = true,
                )
                emptyDesc = calendarDayDescription(
                    date = LocalDate.of(2026, 12, 3),
                    day = null,
                    isToday = false,
                )
                checkInOnlyDesc = calendarDayDescription(
                    date = LocalDate.of(2026, 12, 3),
                    day = CalendarDay(
                        date = LocalDate.of(2026, 12, 3),
                        moodLevel = null,
                        checkInDone = true,
                        allHabitsDone = false,
                        paused = false,
                        hasMarkers = false,
                        isFuture = false,
                    ),
                    isToday = false,
                )
                futureEmptyDesc = calendarDayDescription(
                    date = LocalDate.of(2026, 12, 25),
                    day = CalendarDay(
                        date = LocalDate.of(2026, 12, 25),
                        moodLevel = null,
                        checkInDone = false,
                        allHabitsDone = false,
                        paused = false,
                        hasMarkers = false,
                        isFuture = true,
                    ),
                    isToday = false,
                )
                futureMarkerDesc = calendarDayDescription(
                    date = LocalDate.of(2026, 12, 25),
                    day = CalendarDay(
                        date = LocalDate.of(2026, 12, 25),
                        moodLevel = null,
                        checkInDone = false,
                        allHabitsDone = false,
                        paused = false,
                        hasMarkers = true,
                        isFuture = true,
                    ),
                    isToday = false,
                )
            }
        }
        composeRule.waitForIdle()

        assertEquals(
            "20 de dezembro, hoje, humor Bem, todos os hábitos, pausa, tem lembrete ou data",
            fullDesc,
        )
        assertEquals("3 de dezembro, sem registro", emptyDesc)
        assertEquals("3 de dezembro, check-in feito", checkInOnlyDesc)
        assertEquals("25 de dezembro", futureEmptyDesc)
        assertEquals("25 de dezembro, tem lembrete ou data", futureMarkerDesc)
    }

    @Test
    fun calendarDayCell_exposesRoleButtonSelectedAndNoDuplicateNumber() {
        val month = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 20)
        val selected = LocalDate.of(2026, 12, 10)
        val days = (1..month.lengthOfMonth()).map { d ->
            val date = month.atDay(d)
            CalendarDay(
                date = date,
                moodLevel = if (date == today) 4 else null,
                checkInDone = date == today,
                allHabitsDone = false,
                paused = false,
                hasMarkers = false,
                isFuture = date.isAfter(today),
            )
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                MonthGrid(
                    month = month,
                    days = days,
                    today = today,
                    selected = selected,
                    onDayClick = {},
                )
            }
        }

        val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        composeRule.onNodeWithContentDescription("10 de dezembro, sem registro")
            .assert(isButton)
            .assertIsSelected()
        composeRule.onNodeWithContentDescription("11 de dezembro, sem registro")
            .assert(isButton)
            .assertIsNotSelected()
        composeRule.onNodeWithContentDescription("20 de dezembro, hoje, humor Bem")
            .assert(isButton)

        composeRule.onNodeWithText("10").assertDoesNotExist()
        composeRule.onNodeWithText("20").assertDoesNotExist()

        listOf("domingo", "segunda", "terça", "quarta", "quinta", "sexta", "sábado").forEach { name ->
            composeRule.onNodeWithContentDescription(name).assertExists()
        }
    }

    @Test
    fun description_withWorkoutOnly_isNotNoRecord() {
        var desc = ""
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                desc = calendarDayDescription(
                    date = LocalDate.of(2026, 12, 10),
                    day = CalendarDay(
                        date = LocalDate.of(2026, 12, 10),
                        moodLevel = null,
                        checkInDone = false,
                        allHabitsDone = false,
                        paused = false,
                        hasMarkers = false,
                        isFuture = false,
                        hasWorkout = true,
                    ),
                    isToday = false,
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals("10 de dezembro, treino feito", desc)
    }

    @Test
    fun description_withEverything_keepsOrder() {
        var desc = ""
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                desc = calendarDayDescription(
                    date = LocalDate.of(2026, 12, 20),
                    day = CalendarDay(
                        date = LocalDate.of(2026, 12, 20),
                        moodLevel = 4,
                        checkInDone = true,
                        allHabitsDone = true,
                        paused = true,
                        hasMarkers = true,
                        isFuture = false,
                        hasWorkout = true,
                    ),
                    isToday = true,
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals(
            "20 de dezembro, hoje, humor Bem, todos os hábitos, pausa, tem lembrete ou data, treino feito",
            desc,
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun cell_threeIndicatorsAt360dp_doNotOverlapNumber() {
        val month = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 28)
        val days = (1..month.lengthOfMonth()).map { d ->
            val date = month.atDay(d)
            CalendarDay(
                date = date,
                moodLevel = if (date == today) 4 else null,
                checkInDone = date == today,
                allHabitsDone = date == today,
                paused = false,
                hasMarkers = date == today,
                isFuture = date.isAfter(today),
                hasWorkout = date == today,
            )
        }
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    MonthGrid(
                        month = month,
                        days = days,
                        today = today,
                        onDayClick = {},
                        modifier = Modifier.padding(horizontal = Space.screen),
                    )
                }
            }
        }

        val cellBounds = composeRule.onNodeWithTag("day_cell_28", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val numberBounds = composeRule.onNodeWithTag("day_number_28", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val indicatorsBounds = composeRule.onNodeWithTag("day_indicators_28", useUnmergedTree = true).getUnclippedBoundsInRoot()

        assertTrue(
            numberBounds.left >= cellBounds.left &&
                numberBounds.right <= cellBounds.right &&
                numberBounds.top >= cellBounds.top &&
                numberBounds.bottom <= cellBounds.bottom,
            "Number exceeds cell bounds at 360dp/2x: number=$numberBounds, cell=$cellBounds",
        )
        assertTrue(
            indicatorsBounds.left >= cellBounds.left && indicatorsBounds.right <= cellBounds.right,
            "Indicators exceed cell horizontally: indicators=$indicatorsBounds, cell=$cellBounds",
        )
        assertTrue(
            indicatorsBounds.bottom <= cellBounds.bottom,
            "Indicators clipped below cell: indicators=$indicatorsBounds, cell=$cellBounds",
        )
        val separatedVertically = numberBounds.bottom <= indicatorsBounds.top
        val separatedHorizontally = numberBounds.right <= indicatorsBounds.left
        assertTrue(
            separatedVertically || separatedHorizontally,
            "Number and indicators overlap at 360dp/2x: number=$numberBounds, indicators=$indicatorsBounds",
        )
    }
}
