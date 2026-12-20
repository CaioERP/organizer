package com.personalorganizer.feature.today

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.NoteEntity
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.repo.OnThisDayCount
import com.personalorganizer.data.repo.OnThisDayCounter
import com.personalorganizer.data.repo.OnThisDayRepository
import com.personalorganizer.data.repo.StreakRepository
import com.personalorganizer.data.repo.TaskRepository
import com.personalorganizer.data.repo.TagRepository
import com.personalorganizer.data.repo.brainOnThisDayCounter
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.model.AnswerValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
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
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TodayViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private lateinit var db: AppDatabase
    private lateinit var dsScope: CoroutineScope
    private lateinit var logicalDay: LogicalDay
    private lateinit var settings: SettingsRepository
    private lateinit var categories: CategoryRepository
    private lateinit var checkIns: CheckInRepository
    private lateinit var streaks: StreakRepository
    private val createdVms = mutableListOf<TodayViewModel>()

    private fun createVm(): TodayViewModel =
        TodayViewModel(logicalDay, checkIns, streaks).also { createdVms.add(it) }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        logicalDay = LogicalDay(clock) { sp }
        dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val ds = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { File(tempFolder.newFolder(), "today_vm.preferences_pb") },
        )
        settings = SettingsRepository(ds)
        categories = CategoryRepository(db, logicalDay)
        checkIns = CheckInRepository(db, logicalDay, categories, settings)
        streaks = StreakRepository(db, logicalDay, categories, settings)
    }

    @After
    fun tearDown() {
        createdVms.forEach { it.viewModelScope.cancel() }
        createdVms.clear()
        dsScope.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun progressReflectsAnswers() = runBlocking {
        settings.completeOnboarding(LocalDate.of(2026, 12, 19))
        categories.activateFromCatalog(listOf("agua", "alimentacao"))
        val cats = categories.observeForDay(LocalDate.of(2026, 12, 19)).first()

        val vm = createVm()
        withTimeout(5_000) {
            vm.state.first { it.day.categories.size == 2 }
        }
        assertEquals(0, vm.state.value.day.answeredCount)

        checkIns.answer(LocalDate.of(2026, 12, 19), cats[0].id, AnswerValue.Number(1000.0))
        withTimeout(5_000) {
            vm.state.first { it.day.answeredCount == 1 }
        }
        assertEquals(1, vm.state.value.day.answeredCount)
    }

    @Test
    fun missedDaysExposed() = runBlocking {
        settings.completeOnboarding(LocalDate.of(2026, 12, 17))
        val vm = createVm()
        val state = withTimeout(5_000) {
            vm.state.first { it.missedDays.isNotEmpty() }
        }
        assertEquals(listOf(LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 17)), state.missedDays)
    }

    @Test
    fun pause_updatesState() = runBlocking {
        settings.completeOnboarding(LocalDate.of(2026, 12, 19))
        categories.activateFromCatalog(listOf("agua"))
        val vm = createVm()
        withTimeout(5_000) {
            vm.state.first { it.day.categories.size == 1 }
        }

        vm.setPaused(true)
        withTimeout(5_000) {
            vm.state.first { it.day.paused }
        }
        assertTrue(vm.state.value.day.paused)
    }

    @Test
    fun onThisDay_reEmitsLiveAndOnSameDayRefresh() = runBlocking {
        settings.completeOnboarding(LocalDate.of(2026, 11, 1))
        var dynamicCount = 0
        val oneMonthAgo = LocalDate.of(2026, 11, 19)
        val counters = listOf(
            brainOnThisDayCounter(db),
            OnThisDayCounter { day ->
                flow {
                    if (day == oneMonthAgo && dynamicCount > 0) {
                        emit(listOf(OnThisDayCount("item", "itens", dynamicCount)))
                    } else {
                        emit(emptyList())
                    }
                }
            },
        )
        val onThisDayRepo = OnThisDayRepository(db) { counters }
        val vm = TodayViewModel(logicalDay, checkIns, streaks, onThisDay = onThisDayRepo).also { createdVms.add(it) }

        withTimeout(5_000) {
            vm.state.first { it.today == LocalDate.of(2026, 12, 19) && it.onThisDay == null }
        }

        // Live Room update propagates without manual refresh
        db.notes().insert(
            NoteEntity(epochDay = oneMonthAgo.toEpochDay(), title = "Nota", body = "Corpo", createdAt = 1L, updatedAt = 1L),
        )
        val liveState = withTimeout(5_000) {
            vm.state.first { it.onThisDay?.extraCounts?.any { c -> c.singular == "nota" && c.count == 1 } == true }
        }
        assertEquals(1, liveState.onThisDay?.extraCounts?.first { it.singular == "nota" }?.count)

        // Same-day refreshToday() bumps tick and re-evaluates non-Room sources too
        dynamicCount = 2
        vm.refreshToday()
        val refreshed = withTimeout(5_000) {
            vm.state.first { it.onThisDay?.extraCounts?.any { c -> c.singular == "item" && c.count == 2 } == true }
        }
        assertEquals("1 nota · 2 itens", formatExtraCounts(refreshed.onThisDay!!.extraCounts))
    }

    @Test
    fun saveTask_persistsTaskViaViewModel() = runBlocking {
        val tagsRepo = TagRepository(db)
        val tasksRepo = TaskRepository(db, tagsRepo, logicalDay)
        val vm = TodayViewModel(logicalDay, checkIns, streaks, tasks = tasksRepo).also { createdVms.add(it) }

        vm.saveTask(null, "Comprar café", "Moído", important = true, tags = listOf("casa"))

        withTimeout(5_000) {
            while (tasksRepo.getAll().isEmpty()) {
                kotlinx.coroutines.delay(10)
            }
        }
        val saved = tasksRepo.getAll().single()
        assertEquals("Comprar café", saved.title)
        assertEquals("Moído", saved.note)
        assertTrue(saved.important)
        assertEquals(listOf("casa"), saved.tags)
    }
}
