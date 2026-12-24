package com.personalorganizer.feature.days

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.repo.CalendarDay
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerColors
import com.personalorganizer.ui.theme.OrganizerTheme
import com.personalorganizer.ui.theme.contentColorOn
import com.personalorganizer.ui.theme.organizerColors
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertTrue

/** O tracejado de pausa precisa continuar visível quando o dia tem o preenchimento do humor. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h740dp-xhdpi")
class DayPauseDashTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val date = LocalDate.of(2026, 12, 10)
    private lateinit var colors: OrganizerColors

    private fun show(mode: ThemeMode, moodLevel: Int, selected: Boolean) {
        val day = CalendarDay(
            date = date,
            moodLevel = moodLevel,
            checkInDone = true,
            allHabitsDone = false,
            paused = true,
            hasMarkers = false,
            isFuture = false,
        )
        composeRule.setContent {
            OrganizerTheme(mode) {
                colors = MaterialTheme.organizerColors
                Box(Modifier.width(360.dp).background(MaterialTheme.colorScheme.background)) {
                    MonthGrid(
                        month = YearMonth.from(date),
                        days = listOf(day),
                        today = date.plusDays(5),
                        onDayClick = {},
                        selected = date.takeIf { selected },
                    )
                }
            }
        }
    }

    /** Cores ao longo do meio da borda superior, onde há traços e vãos. */
    private fun topEdge(): Set<String> {
        val bitmap = composeRule.onNodeWithContentDescription("10 de dezembro", substring = true)
            .captureToImage()
            .asAndroidBitmap()
        return (bitmap.width / 4 until bitmap.width * 3 / 4)
            .map { Integer.toHexString(bitmap.getPixel(it, 1)) }
            .toSet()
    }

    private fun assertDashContrastsWithMood(mode: ThemeMode, moodLevel: Int, selected: Boolean) {
        show(mode, moodLevel, selected)
        val edge = topEdge()
        val fill = colors.mood[moodLevel - 1]
        val dash = Integer.toHexString(contentColorOn(fill).toArgb())
        assertTrue(dash in edge, "traço $dash ausente em $edge")
        assertTrue(Integer.toHexString(fill.toArgb()) in edge, "vão do tracejado ausente em $edge")
    }

    @Test
    fun pausedDayWithMood_lightTheme() = assertDashContrastsWithMood(ThemeMode.LIGHT, 1, selected = false)

    @Test
    fun pausedDayWithMood_darkTheme() = assertDashContrastsWithMood(ThemeMode.DARK, 5, selected = false)

    @Test
    fun selectedPausedDayWithMood_lightTheme() = assertDashContrastsWithMood(ThemeMode.LIGHT, 1, selected = true)

    @Test
    fun selectedPausedDayWithMood_darkTheme() = assertDashContrastsWithMood(ThemeMode.DARK, 2, selected = true)
}
