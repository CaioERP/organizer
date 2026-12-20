package com.personalorganizer.feature.days

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.repo.DayOverviewRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
}
