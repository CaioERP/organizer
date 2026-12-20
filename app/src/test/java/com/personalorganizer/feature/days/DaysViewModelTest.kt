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
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DaysViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val sp = ZoneId.of("America/Sao_Paulo")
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
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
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
}
