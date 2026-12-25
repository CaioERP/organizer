package com.personalorganizer.feature.days

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.WorkoutSessionEntity
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.repo.DayMarkerSource
import com.personalorganizer.data.repo.DayOverviewRepository
import com.personalorganizer.data.repo.HistoryRepository
import com.personalorganizer.ui.icons.OrganizerIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DaysViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val sp = ZoneId.of("America/Sao_Paulo")
    private var currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
    private lateinit var db: AppDatabase
    private lateinit var logicalDay: LogicalDay
    private lateinit var overview: DayOverviewRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = object : Clock() {
            override fun getZone(): ZoneId = sp
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant() = currentLocal.atZone(sp).toInstant()
        }
        logicalDay = LogicalDay(clock) { sp }
        val categories = CategoryRepository(db, logicalDay)
        overview = DayOverviewRepository(db, logicalDay, categories) { emptyList() }
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun vm_navigatesMonths() = runTest {
        val vm = DaysViewModel(logicalDay, overview)
        val dec = vm.state.first { it.days.size == 31 }
        assertEquals(YearMonth.of(2026, 12), dec.month)

        vm.previousMonth()
        val nov = vm.state.first { it.month == YearMonth.of(2026, 11) && it.days.size == 30 }
        assertEquals(YearMonth.of(2026, 11), nov.month)

        vm.nextMonth()
        vm.nextMonth()
        val jan = vm.state.first { it.month == YearMonth.of(2027, 1) && it.days.size == 31 }
        assertEquals(YearMonth.of(2027, 1), jan.month)
    }

    @Test
    fun firstTapSelects_secondTapOpens() = runTest {
        val vm = DaysViewModel(logicalDay, overview)
        val day = LocalDate.of(2026, 12, 10)
        assertFalse(vm.onDayTap(day))
        assertEquals(day, vm.state.first { it.selected == day }.selected)
        assertTrue(vm.onDayTap(day))
    }

    @Test
    fun tapOnAnotherDay_movesSelection() = runTest {
        val vm = DaysViewModel(logicalDay, overview)
        val a = LocalDate.of(2026, 12, 10)
        val b = LocalDate.of(2026, 12, 11)
        vm.onDayTap(a)
        assertFalse(vm.onDayTap(b))
        assertEquals(b, vm.state.first { it.selected == b }.selected)
    }

    @Test
    fun futureDay_isNotSelectable() = runTest {
        val vm = DaysViewModel(logicalDay, overview)
        val future = LocalDate.of(2026, 12, 25)
        assertFalse(vm.onDayTap(future))
        assertFalse(vm.onDayTap(future))
        assertEquals(null, vm.state.first { it.days.size == 31 }.selected)
    }

    @Test
    fun changingMonth_clearsSelection() = runTest {
        val vm = DaysViewModel(logicalDay, overview)
        val day = LocalDate.of(2026, 12, 10)
        vm.onDayTap(day)
        vm.state.first { it.selected == day }
        vm.previousMonth()
        val nov = vm.state.first { it.month == YearMonth.of(2026, 11) && it.days.size == 30 }
        assertEquals(null, nov.selected)
    }

    @Test
    fun selectedDay_loadsSummaryFromSource() = runTest {
        val day = LocalDate.of(2026, 12, 10)
        val summary = DaySummary(
            day,
            moodLevel = 4,
            answered = 2,
            total = 5,
            items = listOf(DaySummaryItem("Nota", OrganizerIcons.Note)),
        )
        val vm = DaysViewModel(logicalDay, overview, summaryFor = { kotlinx.coroutines.flow.flowOf(summary) })
        vm.onDayTap(day)
        assertEquals(summary, vm.state.first { it.summary != null }.summary)
    }

    @Test
    fun refresh_afterRollover_updatesTodayAndFutureFlag() = runTest {
        val vm = DaysViewModel(logicalDay, overview)
        val dec19 = LocalDate.of(2026, 12, 19)
        val dec20 = LocalDate.of(2026, 12, 20)

        val before = vm.state.first { it.days.size == 31 }
        assertEquals(dec19, before.today)
        assertTrue(before.days.first { it.date == dec20 }.isFuture)

        currentLocal = LocalDateTime.of(2026, 12, 20, 4, 5)
        vm.refresh()

        val after = vm.state.first { it.today == dec20 && it.days.size == 31 }
        assertEquals(dec20, after.today)
        assertFalse(after.days.first { it.date == dec20 }.isFuture)
    }

    @Test
    fun futureDayWithMarker_opensWithoutChangingSelection() = runTest {
        val futureMarked = LocalDate.of(2026, 12, 25)
        val futureUnmarked = LocalDate.of(2026, 12, 26)
        val categories = CategoryRepository(db, logicalDay)
        val markedOverview = DayOverviewRepository(db, logicalDay, categories) {
            listOf(DayMarkerSource { _, _ -> flowOf(setOf(futureMarked)) })
        }
        val vm = DaysViewModel(logicalDay, markedOverview)
        val s = vm.state.first { it.days.any { d -> d.date == futureMarked && d.hasMarkers } }
        assertEquals(null, s.selected)

        assertTrue(vm.onDayTap(futureMarked))
        assertEquals(null, vm.state.value.selected)
        assertFalse(vm.onDayTap(futureUnmarked))
        assertEquals(null, vm.state.value.selected)
    }

    @Test
    fun pastDayWithWorkoutOnly_isSelectableAndOpens() = runTest {
        val dec10 = LocalDate.of(2026, 12, 10)
        val categories = CategoryRepository(db, logicalDay)
        val history = HistoryRepository(db, logicalDay)
        db.sessions().insertSession(
            WorkoutSessionEntity(
                workoutId = null,
                name = "Treino A",
                epochDay = dec10.toEpochDay(),
                startedAt = 1_000L,
                endedAt = 2_000L,
                lastActivityAt = 2_000L,
            ),
        )
        val workoutOverview = DayOverviewRepository(
            db = db,
            logicalDay = logicalDay,
            categories = categories,
            markerSources = { emptyList() },
            workoutSources = { listOf(DayMarkerSource(history::observeDaysWithWorkout)) },
        )
        val vm = DaysViewModel(logicalDay, workoutOverview)
        vm.state.first { it.days.any { d -> d.date == dec10 && d.hasWorkout } }

        assertFalse(vm.onDayTap(dec10))
        assertEquals(dec10, vm.state.first { it.selected == dec10 }.selected)
        assertTrue(vm.onDayTap(dec10))
    }
}
