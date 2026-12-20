package com.personalorganizer.feature.days

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.DayEntity
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.model.AnswerValue
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DayPageViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val sp = ZoneId.of("America/Sao_Paulo")
    private var currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
    private lateinit var db: AppDatabase
    private lateinit var logicalDay: LogicalDay
    private lateinit var categories: CategoryRepository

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
        categories = CategoryRepository(db, logicalDay)
    }

    private val vms = mutableListOf<DayPageViewModel>()

    private fun track(vm: DayPageViewModel): DayPageViewModel = vm.also { vms += it }

    @After
    fun tearDown() {
        // Cancel ViewModel coroutines before resetting Main so Room flow emissions
        // cannot resume on Dispatchers.Main while it is being reset.
        runBlocking { vms.forEach { it.viewModelScope.coroutineContext[Job]?.cancelAndJoin() } }
        if (::db.isInitialized) db.close()
        Dispatchers.resetMain()
    }

    private suspend fun setupCheckIns(scope: kotlinx.coroutines.CoroutineScope): CheckInRepository {
        val ds = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.newFolder(), "settings.preferences_pb") },
        )
        val settings = SettingsRepository(ds).also { it.completeOnboarding(LocalDate.of(2026, 12, 1)) }
        return CheckInRepository(db, logicalDay, categories, settings)
    }

    @Test
    fun rows_includeArchivedWithAnswer() = runTest {
        currentLocal = LocalDateTime.of(2026, 12, 15, 12, 0)
        val checkIns = setupCheckIns(backgroundScope)
        categories.activateFromCatalog(listOf("humor", "remedios"))
        val all = categories.observeAll().first()
        val remedios = all.first { it.catalogKey == "remedios" }

        val dec15 = LocalDate.of(2026, 12, 15)
        checkIns.answer(dec15, remedios.id, AnswerValue.YesNo(true))
        checkIns.complete(dec15)
        categories.archive(remedios.id)

        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        val vm = track(DayPageViewModel(dec15, logicalDay, checkIns, categories))
        val state = vm.state.first { it.rows.any { (c, _) -> c.id == remedios.id } }

        val row = state.rows.first { (c, _) -> c.id == remedios.id }
        assertEquals(AnswerValue.YesNo(true), row.second?.value)
    }

    @Test
    fun canPause_onlyInsideWindow() = runTest {
        val checkIns = setupCheckIns(backgroundScope)

        val insideVm = track(DayPageViewModel(LocalDate.of(2026, 12, 16), logicalDay, checkIns, categories))
        val insideState = insideVm.state.first { it.canPause }
        assertTrue(insideState.canPause)

        val outsideVm = track(DayPageViewModel(LocalDate.of(2026, 12, 15), logicalDay, checkIns, categories))
        assertFalse(outsideVm.state.value.canPause)
    }

    @Test
    fun canEdit_oldCompletedDay() = runTest {
        val checkIns = setupCheckIns(backgroundScope)
        val oldDay = LocalDate.of(2026, 12, 10)
        db.days().upsert(DayEntity(oldDay.toEpochDay(), checkInCompletedAt = 100L, paused = false))

        val vm = track(DayPageViewModel(oldDay, logicalDay, checkIns, categories))
        val state = vm.state.first { it.completed }
        assertTrue(state.canEdit)
        assertFalse(state.canPause)
    }

    @Test
    fun futureDay_flags() = runTest {
        val checkIns = setupCheckIns(backgroundScope)
        val future = LocalDate.of(2026, 12, 22)

        val vm = track(DayPageViewModel(future, logicalDay, checkIns, categories))
        val state = vm.state.value
        assertTrue(state.isFuture)
        assertFalse(state.canEdit)
        assertFalse(state.canPause)
    }

    @Test
    fun setPaused_afterRolloverOutsideWindow_doesNotCrashAndRefreshes() = runTest {
        val checkIns = setupCheckIns(backgroundScope)
        val dec16 = LocalDate.of(2026, 12, 16)
        val vm = track(DayPageViewModel(dec16, logicalDay, checkIns, categories))
        val initial = vm.state.first { it.canPause }
        assertTrue(initial.canPause)

        // Roll over past 04:00 into Dec 20 -> Dec 16 is now 4 days back (outside window)
        currentLocal = LocalDateTime.of(2026, 12, 20, 4, 5)

        // User taps "Marcar como pausa" while page is still stale
        vm.setPaused(true)

        val refreshed = vm.state.first { !it.canPause }
        assertFalse(refreshed.canPause)
        assertFalse(refreshed.canEdit)
        assertFalse(refreshed.paused)
        assertFalse(db.days().get(dec16.toEpochDay())?.paused == true)
    }

    @Test
    fun refresh_afterRollover_updatesWindowAndFutureFlags() = runTest {
        val checkIns = setupCheckIns(backgroundScope)
        val dec20 = LocalDate.of(2026, 12, 20)
        val vm = track(DayPageViewModel(dec20, logicalDay, checkIns, categories))
        val before = vm.state.first { it.isFuture }
        assertTrue(before.isFuture)
        assertFalse(before.canPause)
        assertFalse(before.canEdit)

        currentLocal = LocalDateTime.of(2026, 12, 20, 4, 5)
        vm.refresh()

        val after = vm.state.first { !it.isFuture }
        assertFalse(after.isFuture)
        assertTrue(after.canPause)
        assertTrue(after.canEdit)
    }
}
