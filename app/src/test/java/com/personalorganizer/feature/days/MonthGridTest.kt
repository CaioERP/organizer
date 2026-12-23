package com.personalorganizer.feature.days

import androidx.compose.ui.graphics.Color
import com.personalorganizer.ui.theme.Palette
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MonthGridTest {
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
}
