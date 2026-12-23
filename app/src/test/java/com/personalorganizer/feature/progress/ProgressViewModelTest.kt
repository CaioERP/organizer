package com.personalorganizer.feature.progress

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.CategoryDraft
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.repo.DayOverviewRepository
import com.personalorganizer.data.repo.StreakRepository
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.streak.DayMark
import com.personalorganizer.domain.streak.StreakUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import androidx.lifecycle.viewModelScope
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
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ProgressViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val createdVms = mutableListOf<ProgressViewModel>()
    private val sp = ZoneId.of("America/Sao_Paulo")
    private var currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
    private lateinit var db: AppDatabase
    private lateinit var logicalDay: LogicalDay
    private lateinit var categories: CategoryRepository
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
        categories = CategoryRepository(db, logicalDay)
        overview = DayOverviewRepository(db, logicalDay, categories) { emptyList() }
    }

    @After
    fun tearDown() {
        // Espera os coletores do viewModelScope (Main.immediate) terminarem antes de trocar o Main:
        // senão uma retomada vinda da thread do Room usa Dispatchers.Main durante o setMain/resetMain
        // ('Dispatchers.Main is used concurrently with setting it').
        runBlocking {
            createdVms.forEach { vm ->
                val job = vm.viewModelScope.coroutineContext[Job]
                job?.cancel()
                withTimeoutOrNull(5_000) { job?.join() }
            }
        }
        createdVms.clear()
        db.close()
        Dispatchers.resetMain()
    }

    private fun createVm(streaks: StreakRepository) =
        ProgressViewModel(logicalDay, streaks, overview).also { createdVms.add(it) }

    private suspend fun setupRepos(
        scope: kotlinx.coroutines.CoroutineScope,
        firstDay: LocalDate? = LocalDate.of(2026, 12, 1),
    ): Pair<CheckInRepository, StreakRepository> {
        val ds = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.newFolder(), "settings.preferences_pb") },
        )
        val settings = SettingsRepository(ds)
        if (firstDay != null) {
            settings.completeOnboarding(firstDay)
        }
        return CheckInRepository(db, logicalDay, categories, settings) to
            StreakRepository(db, logicalDay, categories, settings)
    }

    @Test
    fun moodStrip_has35Slots_alignedToSundayWeeks() = runTest {
        val (checkIns, streaks) = setupRepos(backgroundScope)
        categories.activateFromCatalog(listOf("humor"))
        val humor = categories.observeAll().first().single()
        checkIns.answer(LocalDate.of(2026, 12, 19), humor.id, AnswerValue.Scale(5))

        val vm = createVm(streaks)
        val state = vm.state.first { it.moodStrip.size == 35 }
        assertEquals(35, state.moodStrip.size)
        // 19/dez/2026 é sábado: é o último slot da grade (5 semanas de domingo a sábado).
        assertEquals(LocalDate.of(2026, 12, 19), state.today)
        assertEquals(LocalDate.of(2026, 11, 15), moodGridStart(state.today))
        assertEquals(5, state.moodStrip.last())
    }

    @Test
    fun moodStrip_emptyWhenHumorInactive() = runTest {
        val (_, streaks) = setupRepos(backgroundScope)
        categories.activateFromCatalog(listOf("agua"))

        val vm = createVm(streaks)
        val state = vm.state.first { it.habits.size == 1 }
        assertTrue(state.moodStrip.isEmpty())
    }

    @Test
    fun habitRow_has14Marks() = runTest {
        currentLocal = LocalDateTime.of(2026, 12, 18, 12, 0)
        val (checkIns, streaks) = setupRepos(backgroundScope)
        categories.activateFromCatalog(listOf("remedios"))
        val cat = categories.observeAll().first().single()
        checkIns.answer(LocalDate.of(2026, 12, 18), cat.id, AnswerValue.YesNo(true))

        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        val vm = createVm(streaks)
        val state = vm.state.first { it.habits.size == 1 }
        val row = state.habits.single()
        assertEquals(14, row.last14.size)
        assertEquals(DayMark.DONE, row.last14[12]) // Dec 18
        assertEquals(DayMark.SKIP, row.last14[13]) // Dec 19 pending
    }

    @Test
    fun weeklyHabit_showsWeekProgress() = runTest {
        currentLocal = LocalDateTime.of(2026, 12, 15, 12, 0)
        val (checkIns, streaks) = setupRepos(backgroundScope)
        val id = categories.create(
            CategoryDraft(
                name = "Corrida",
                emoji = "🏃",
                colorIndex = 2,
                prompt = "Correu?",
                config = CategoryConfig.YesNo,
                frequency = Frequency.TimesPerWeek(3),
            ),
        )
        checkIns.answer(LocalDate.of(2026, 12, 15), id, AnswerValue.YesNo(true))
        currentLocal = LocalDateTime.of(2026, 12, 17, 12, 0)
        checkIns.answer(LocalDate.of(2026, 12, 17), id, AnswerValue.YesNo(true))

        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        val vm = createVm(streaks)
        val state = vm.state.first { it.habits.size == 1 }
        val row = state.habits.single()
        assertEquals(StreakUnit.WEEKS, row.streak.unit)
        assertEquals(2, row.streak.weekDone)
        assertEquals(3, row.streak.weekTarget)
    }

    @Test
    fun firstUse_emptyButNoCrash() = runTest {
        val (_, streaks) = setupRepos(backgroundScope, firstDay = null)
        val vm = createVm(streaks)
        val state = vm.state.value
        assertEquals(0, state.checkIn.current)
        assertEquals(0, state.checkIn.best)
        assertTrue(state.moodStrip.isEmpty())
        assertTrue(state.habits.isEmpty())
    }

    @Test
    fun refresh_afterRollover_updatesWindowsAndWeeklyCount() = runTest {
        // Saturday Dec 19, 2026 -> Sunday Dec 20, 2026 starts a new week
        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        val (checkIns, streaks) = setupRepos(backgroundScope)
        categories.activateFromCatalog(listOf("humor"))
        val humor = categories.observeAll().first().first { it.catalogKey == "humor" }
        val runId = categories.create(
            CategoryDraft(
                name = "Corrida",
                emoji = "🏃",
                colorIndex = 2,
                prompt = "Correu?",
                config = CategoryConfig.YesNo,
                frequency = Frequency.TimesPerWeek(3),
            ),
        )
        val dec19 = LocalDate.of(2026, 12, 19)
        checkIns.answer(dec19, humor.id, AnswerValue.Scale(5))
        checkIns.answer(dec19, runId, AnswerValue.YesNo(true))

        val vm = createVm(streaks)
        val before = vm.state.first { it.moodStrip.size == 35 && it.habits.size == 1 }
        assertEquals(5, before.moodStrip.last())
        assertEquals(DayMark.DONE, before.habits.single().last14.last())
        assertEquals(1, before.habits.single().streak.weekDone)

        currentLocal = LocalDateTime.of(2026, 12, 20, 4, 5)
        vm.refresh()

        val after = vm.state.first {
            it.moodStrip.size == 35 &&
                it.today == LocalDate.of(2026, 12, 20) &&
                it.habits.singleOrNull()?.streak?.weekDone == 0
        }
        // Domingo 20/dez abre a grade em 22/nov: 19/dez é o slot 27 e 20/dez o 28.
        assertEquals(5, after.moodStrip[27])
        assertEquals(null, after.moodStrip[28])
        assertEquals(DayMark.DONE, after.habits.single().last14[12])
        assertEquals(DayMark.SKIP, after.habits.single().last14[13])
        assertEquals(0, after.habits.single().streak.weekDone)
    }
}
