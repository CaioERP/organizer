package com.personalorganizer.feature.today

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.reminders.ReminderChanges
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.DayEntity
import com.personalorganizer.data.db.EntryEntity
import com.personalorganizer.data.db.NoteEntity
import com.personalorganizer.data.repo.BrainReminderRepository
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.repo.DayOverviewRepository
import com.personalorganizer.data.repo.OnThisDayCount
import com.personalorganizer.data.repo.OnThisDayCounter
import com.personalorganizer.data.repo.OnThisDayRepository
import com.personalorganizer.data.repo.StreakRepository
import com.personalorganizer.data.repo.TaskRepository
import com.personalorganizer.data.repo.TagRepository
import com.personalorganizer.data.repo.brainOnThisDayCounter
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.appJson
import com.personalorganizer.domain.reminders.Repeat
import com.personalorganizer.testing.RecordingReminders
import com.personalorganizer.ui.common.UNDO_WINDOW_MS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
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
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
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
    private lateinit var mainDispatcher: TestDispatcher

    private fun createVm(): TodayViewModel =
        TodayViewModel(logicalDay, checkIns, streaks).also { createdVms.add(it) }

    @Before
    fun setUp() {
        mainDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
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

    private fun logicalDayAt(day: LocalDate): LogicalDay {
        val clock = Clock.fixed(day.atTime(12, 0).atZone(sp).toInstant(), sp)
        return LogicalDay(clock) { sp }
    }

    private suspend fun seedEntry(day: LocalDate, categoryId: Long, value: AnswerValue) {
        val category = categories.get(categoryId)!!
        db.entries().upsert(
            EntryEntity(
                epochDay = day.toEpochDay(),
                categoryId = categoryId,
                valueJson = appJson.encodeToString<AnswerValue>(value),
                skipped = false,
                ruleJson = appJson.encodeToString(category.rule()),
                updatedAt = 1L,
            ),
        )
    }

    private suspend fun seedCheckIn(day: LocalDate) {
        db.days().upsert(DayEntity(epochDay = day.toEpochDay(), checkInCompletedAt = 1L, paused = false))
    }

    private fun weekVm(today: LocalDate): TodayViewModel {
        val ld = logicalDayAt(today)
        val cats = CategoryRepository(db, ld)
        val checkInsAt = CheckInRepository(db, ld, cats, settings)
        val streaksAt = StreakRepository(db, ld, cats, settings)
        val overview = DayOverviewRepository(db, ld, cats) { emptyList() }
        return TodayViewModel(ld, checkInsAt, streaksAt, dayOverview = overview).also { createdVms.add(it) }
    }

    @Test
    fun week_isNullOutsideSunday() = runBlocking {
        settings.completeOnboarding(LocalDate.of(2026, 12, 14))
        val vm = weekVm(LocalDate.of(2026, 12, 19))
        val state = withTimeout(5_000) { vm.state.first { it.today == LocalDate.of(2026, 12, 19) } }
        kotlinx.coroutines.delay(200)
        assertNull(vm.state.value.week)
        assertNull(state.week)
    }

    @Test
    fun week_onSundayCoversMondayToSunday() = runBlocking {
        val monday = LocalDate.of(2026, 12, 14)
        settings.completeOnboarding(monday)
        CategoryRepository(db, logicalDayAt(monday)).activateFromCatalog(listOf("humor", "agua"))
        val humor = db.categories().getByKey("humor")!!
        val agua = db.categories().getByKey("agua")!!
        seedEntry(monday, humor.id, AnswerValue.Scale(4))
        seedEntry(monday, agua.id, AnswerValue.Number(2500.0))
        seedCheckIn(monday)
        val wednesday = monday.plusDays(2)
        seedEntry(wednesday, humor.id, AnswerValue.Scale(5))
        seedEntry(wednesday, agua.id, AnswerValue.Number(500.0))
        seedCheckIn(wednesday)

        val vm = weekVm(LocalDate.of(2026, 12, 20))
        val week = withTimeout(5_000) { vm.state.first { it.week != null } }.week
        assertNotNull(week)
        assertEquals(monday, week.start)
        assertEquals(LocalDate.of(2026, 12, 20), week.end)
        assertEquals(4.5, week.moodAverage)
        assertEquals(wednesday, week.bestDay)
        assertEquals(1, week.habitsDone)
        assertEquals(6, week.habitsTotal)
    }

    @Test
    fun week_spanningTwoMonthsReadsBoth() = runBlocking {
        val monday = LocalDate.of(2026, 11, 30)
        settings.completeOnboarding(monday)
        CategoryRepository(db, logicalDayAt(monday)).activateFromCatalog(listOf("humor"))
        val humor = db.categories().getByKey("humor")!!
        seedEntry(monday, humor.id, AnswerValue.Scale(2))
        seedCheckIn(monday)
        seedEntry(LocalDate.of(2026, 12, 2), humor.id, AnswerValue.Scale(4))
        seedCheckIn(LocalDate.of(2026, 12, 2))

        val vm = weekVm(LocalDate.of(2026, 12, 6))
        val week = withTimeout(5_000) { vm.state.first { it.week != null } }.week
        assertNotNull(week)
        assertEquals(monday, week.start)
        assertEquals(3.0, week.moodAverage)
    }

    // --- Concluir lembrete com Desfazer ---

    private val today = LocalDate.of(2026, 12, 19)

    private suspend fun addReminder(repo: BrainReminderRepository, title: String): Long =
        repo.saveReminder(null, title, null, Repeat.ONCE, today, null)

    private fun reminderVm(repo: BrainReminderRepository, store: ViewModelStore? = null): TodayViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                TodayViewModel(
                    logicalDay, checkIns, streaks,
                    brainReminders = repo,
                    reminderChanges = ReminderChanges(repo, RecordingReminders(), clearNotification = {}),
                ) as T
        }
        val vm = ViewModelProvider(store ?: ViewModelStore(), factory)[TodayViewModel::class.java]
        createdVms.add(vm)
        return vm
    }

    private suspend fun waitUntil(block: suspend () -> Boolean) = withTimeout(5_000) {
        while (!block()) kotlinx.coroutines.delay(10)
    }

    private fun CoroutineScope.keepSubscribed(vm: TodayViewModel) = launch { vm.state.collect { } }

    @Test
    fun markReminderDoneWithUndo_hidesNowAndWritesOnlyAfterTheDeadline() = runBlocking {
        val repo = BrainReminderRepository(db, logicalDay)
        val id = addReminder(repo, "Pagar aluguel")
        val vm = reminderVm(repo)
        val collector = keepSubscribed(vm)
        withTimeout(5_000) { vm.state.first { s -> s.dueReminders.any { it.id == id } } }

        vm.markReminderDoneWithUndo(id, today.toEpochDay())

        withTimeout(5_000) { vm.state.first { s -> s.dueReminders.none { it.id == id } } }
        assertEquals(emptyList(), repo.observeLogsOn(today).first())

        mainDispatcher.scheduler.advanceTimeBy(UNDO_WINDOW_MS + 100)
        mainDispatcher.scheduler.runCurrent()
        assertEquals(emptyList(), repo.observeLogsOn(today).first())

        mainDispatcher.scheduler.advanceTimeBy(1_000)
        mainDispatcher.scheduler.runCurrent()
        waitUntil { repo.observeLogsOn(today).first().isNotEmpty() }
        assertEquals(id, repo.observeLogsOn(today).first().single().first.reminderId)
        collector.cancel()
    }

    @Test
    fun undoPending_restoresTheReminderAndNeverWrites() = runBlocking {
        val repo = BrainReminderRepository(db, logicalDay)
        val id = addReminder(repo, "Pagar aluguel")
        val vm = reminderVm(repo)
        val collector = keepSubscribed(vm)
        withTimeout(5_000) { vm.state.first { s -> s.dueReminders.any { it.id == id } } }

        vm.markReminderDoneWithUndo(id, today.toEpochDay())
        withTimeout(5_000) { vm.state.first { s -> s.dueReminders.none { it.id == id } } }

        assertTrue(vm.undoPending())
        assertFalse(vm.undoPending())
        withTimeout(5_000) { vm.state.first { s -> s.dueReminders.any { it.id == id } } }

        mainDispatcher.scheduler.advanceTimeBy(UNDO_WINDOW_MS * 2)
        mainDispatcher.scheduler.runCurrent()
        assertEquals(emptyList(), repo.observeLogsOn(today).first())
        assertEquals(listOf(id), repo.observeDueOrOverdue(today).first().map { it.id })
        collector.cancel()
    }

    @Test
    fun secondCompletion_commitsTheFirstRightAway() = runBlocking {
        val repo = BrainReminderRepository(db, logicalDay)
        val a = addReminder(repo, "Primeiro")
        val b = addReminder(repo, "Segundo")
        val vm = reminderVm(repo)
        val collector = keepSubscribed(vm)
        withTimeout(5_000) { vm.state.first { s -> s.dueReminders.size == 2 } }

        vm.markReminderDoneWithUndo(a, today.toEpochDay())
        vm.markReminderDoneWithUndo(b, today.toEpochDay())

        waitUntil { repo.observeLogsOn(today).first().any { it.first.reminderId == a } }
        assertEquals(listOf(a), repo.observeLogsOn(today).first().map { it.first.reminderId })
        // O Desfazer vale só para a última: a primeira já foi gravada.
        assertTrue(vm.undoPending())
        withTimeout(5_000) { vm.state.first { s -> s.dueReminders.map { it.id } == listOf(b) } }

        // Depois do Desfazer e de todo o prazo, b nunca é gravado.
        mainDispatcher.scheduler.advanceTimeBy(UNDO_WINDOW_MS * 3)
        mainDispatcher.scheduler.runCurrent()
        delay(300)
        assertEquals(listOf(a), repo.observeLogsOn(today).first().map { it.first.reminderId })
        assertEquals(listOf(b), repo.observeDueOrOverdue(today).first().map { it.id })
        collector.cancel()
    }

    @Test
    fun doubleTapOnRecurringReminder_advancesOnlyOnePeriodAndLogsOnce() = runBlocking {
        val repo = BrainReminderRepository(db, logicalDay)
        val id = repo.saveReminder(null, "Tomar remédio", null, Repeat.DAILY, today, null)
        val vm = reminderVm(repo)
        val collector = keepSubscribed(vm)
        withTimeout(5_000) { vm.state.first { s -> s.dueReminders.any { it.id == id } } }

        vm.markReminderDoneWithUndo(id, today.toEpochDay())
        vm.markReminderDoneWithUndo(id, today.toEpochDay())
        delay(300)
        // Nada é gravado antes do prazo: a segunda chamada foi ignorada, não gravada na hora.
        assertEquals(emptyList(), repo.observeLogsOn(today).first())

        mainDispatcher.scheduler.advanceTimeBy(UNDO_WINDOW_MS * 2)
        mainDispatcher.scheduler.runCurrent()
        waitUntil { repo.observeLogsOn(today).first().isNotEmpty() }
        delay(300)

        assertEquals(1, repo.observeLogsOn(today).first().size)
        assertEquals(today.plusDays(1).toEpochDay(), repo.getReminder(id)!!.nextDueEpochDay)
        collector.cancel()
    }

    @Test
    fun doubleTapThenUndo_leavesTheRecurringReminderUntouched() = runBlocking {
        val repo = BrainReminderRepository(db, logicalDay)
        val id = repo.saveReminder(null, "Tomar remédio", null, Repeat.DAILY, today, null)
        val vm = reminderVm(repo)
        val collector = keepSubscribed(vm)
        withTimeout(5_000) { vm.state.first { s -> s.dueReminders.any { it.id == id } } }

        vm.markReminderDoneWithUndo(id, today.toEpochDay())
        vm.markReminderDoneWithUndo(id, today.toEpochDay())
        assertTrue(vm.undoPending())
        mainDispatcher.scheduler.advanceTimeBy(UNDO_WINDOW_MS * 3)
        mainDispatcher.scheduler.runCurrent()
        delay(300)

        assertEquals(emptyList(), repo.observeLogsOn(today).first())
        assertEquals(listOf(id), repo.observeDueOrOverdue(today).first().map { it.id })
        collector.cancel()
    }

    @Test
    fun notificationActionWhilePending_logsAndAdvancesOnlyOnce() = runBlocking {
        val repo = BrainReminderRepository(db, logicalDay)
        val id = repo.saveReminder(null, "Tomar remédio", null, Repeat.DAILY, today, null)
        val vm = reminderVm(repo)
        val collector = keepSubscribed(vm)
        withTimeout(5_000) { vm.state.first { s -> s.dueReminders.any { it.id == id } } }

        vm.markReminderDoneWithUndo(id, today.toEpochDay())
        // O botão "Feito" da notificação grava na hora, com a ação de Hoje ainda pendente.
        repo.markDone(id, today.toEpochDay())
        mainDispatcher.scheduler.advanceTimeBy(UNDO_WINDOW_MS * 2)
        mainDispatcher.scheduler.runCurrent()
        delay(300)

        assertEquals(1, repo.observeLogsOn(today).first().size)
        assertEquals(today.plusDays(1).toEpochDay(), repo.getReminder(id)!!.nextDueEpochDay)
        collector.cancel()
    }

    @Test
    fun leavingTheScreenBeforeTheDeadline_stillCommitsOnClear() = runBlocking {
        val repo = BrainReminderRepository(db, logicalDay)
        val id = addReminder(repo, "Pagar aluguel")
        val store = ViewModelStore()
        val vm = reminderVm(repo, store)
        val collector = keepSubscribed(vm)
        withTimeout(5_000) { vm.state.first { s -> s.dueReminders.any { it.id == id } } }

        vm.markReminderDoneWithUndo(id, today.toEpochDay())
        assertEquals(emptyList(), repo.observeLogsOn(today).first())

        collector.cancel()
        store.clear()
        waitUntil { repo.observeLogsOn(today).first().isNotEmpty() }
        assertEquals(id, repo.observeLogsOn(today).first().single().first.reminderId)
    }
}
