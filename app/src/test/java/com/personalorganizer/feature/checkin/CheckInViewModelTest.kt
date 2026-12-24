package com.personalorganizer.feature.checkin

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.model.AnswerValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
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
class CheckInViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private var currentLocal = LocalDateTime.of(2026, 12, 19, 23, 30)
    private lateinit var db: AppDatabase
    private lateinit var dsScope: CoroutineScope
    private lateinit var categories: CategoryRepository
    private lateinit var checkIns: CheckInRepository
    private val createdVms = mutableListOf<CheckInViewModel>()

    private fun createVm(day: LocalDate): CheckInViewModel =
        CheckInViewModel(day, checkIns).also { createdVms.add(it) }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = object : Clock() {
            override fun getZone(): ZoneId = sp
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant() = currentLocal.atZone(sp).toInstant()
        }
        val logicalDay = LogicalDay(clock) { sp }
        dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val ds = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { File(tempFolder.newFolder(), "checkin_vm.preferences_pb") },
        )
        val settings = SettingsRepository(ds)
        categories = CategoryRepository(db, logicalDay)
        checkIns = CheckInRepository(db, logicalDay, categories, settings)
    }

    @After
    fun tearDown() {
        createdVms.forEach { it.viewModelScope.cancel() }
        createdVms.clear()
        dsScope.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private fun CheckInViewModel.currentId(): Long = state.value.let { it.questions[it.index].id }

    private suspend fun waitUntilQuestionsLoaded(vm: CheckInViewModel, expectedSize: Int) {
        withTimeout(5_000) {
            vm.state.first { it.questions.size == expectedSize }
        }
    }

    @Test
    fun startsAtFirstUnanswered() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        categories.activateFromCatalog(listOf("agua", "alimentacao", "humor"))
        val cats = categories.observeForDay(day).first()
        checkIns.answer(day, cats[0].id, AnswerValue.Number(500.0))

        val vm = createVm(day)
        waitUntilQuestionsLoaded(vm, 3)
        assertEquals(1, vm.state.value.index)
    }

    @Test
    fun scaleAnswer_autoAdvances() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        categories.activateFromCatalog(listOf("humor", "resumo"))

        val vm = createVm(day)
        waitUntilQuestionsLoaded(vm, 2)
        assertEquals(0, vm.state.value.index)

        vm.answer(vm.currentId(), AnswerValue.Scale(4))
        withTimeout(5_000) {
            vm.state.first { it.index == 1 && it.answers.isNotEmpty() }
        }
        assertEquals(1, vm.state.value.index)
    }

    @Test
    fun clearAnswer_removesTheAnswerAndKeepsTheCategoryOpen() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        categories.activateFromCatalog(listOf("agua", "alimentacao"))
        val agua = categories.observeForDay(day).first()[0]

        val vm = createVm(day)
        waitUntilQuestionsLoaded(vm, 2)
        vm.answer(vm.currentId(), AnswerValue.Number(7.0))
        withTimeout(5_000) { vm.state.first { it.answers[agua.id] != null } }

        vm.clearAnswer(vm.currentId())
        withTimeout(5_000) { vm.state.first { it.answers[agua.id] == null } }

        assertEquals(0, vm.state.value.index)
        assertEquals(null, checkIns.observeDay(day).first().answers[agua.id])
    }

    @Test
    fun clearAnswer_thenNextRightAway_stillClearsTheSameQuestion() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        categories.activateFromCatalog(listOf("agua", "sono", "alimentacao"))
        val (agua, sono) = categories.observeForDay(day).first()
        checkIns.answer(day, agua.id, AnswerValue.Number(7.0))
        checkIns.answer(day, sono.id, AnswerValue.Number(8.0))

        val vm = createVm(day)
        waitUntilQuestionsLoaded(vm, 3)
        withTimeout(5_000) { vm.state.first { it.answers.size == 2 } }
        // O índice inicial é a primeira sem resposta; volta para a água.
        while (vm.state.value.index > 0) vm.back()

        vm.clearAnswer(agua.id)
        vm.next()
        withTimeout(5_000) { vm.state.first { it.answers[agua.id] == null } }

        assertEquals(AnswerValue.Number(8.0), checkIns.observeDay(day).first().answers[sono.id]?.value)
        assertEquals(null, checkIns.observeDay(day).first().answers[agua.id])
    }

    /** Durante a animação, a pergunta que está saindo ainda emite eventos: eles são dela, não da seguinte. */
    @Test
    fun eventsFromThePreviousQuestion_afterNext_changeOnlyThePreviousAnswer() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        categories.activateFromCatalog(listOf("agua", "sono", "alimentacao"))
        val (agua, sono) = categories.observeForDay(day).first()
        checkIns.answer(day, agua.id, AnswerValue.Number(7.0))
        checkIns.answer(day, sono.id, AnswerValue.Number(8.0))

        val vm = createVm(day)
        waitUntilQuestionsLoaded(vm, 3)
        withTimeout(5_000) { vm.state.first { it.answers.size == 2 } }
        while (vm.state.value.index > 0) vm.back()
        vm.next()

        vm.answer(agua.id, AnswerValue.Number(9.0))
        withTimeout(5_000) { vm.state.first { it.answers[agua.id]?.value == AnswerValue.Number(9.0) } }
        assertEquals(AnswerValue.Number(8.0), checkIns.observeDay(day).first().answers[sono.id]?.value)
        assertEquals(1, vm.state.value.index)

        vm.clearAnswer(agua.id)
        withTimeout(5_000) { vm.state.first { it.answers[agua.id] == null } }
        assertEquals(AnswerValue.Number(8.0), checkIns.observeDay(day).first().answers[sono.id]?.value)
        assertEquals(1, vm.state.value.index)
    }

    @Test
    fun scaleAnswerFromThePreviousQuestion_doesNotAdvance() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        categories.activateFromCatalog(listOf("humor", "resumo"))
        val (humor, resumo) = categories.observeForDay(day).first()
        assertEquals("humor", humor.catalogKey)

        val vm = createVm(day)
        waitUntilQuestionsLoaded(vm, 2)
        vm.next()

        vm.answer(humor.id, AnswerValue.Scale(2))
        withTimeout(5_000) { vm.state.first { it.answers[humor.id]?.value == AnswerValue.Scale(2) } }
        kotlinx.coroutines.delay(200)

        assertEquals(1, vm.state.value.index)
        assertEquals(null, checkIns.observeDay(day).first().answers[resumo.id])
    }

    @Test
    fun scaleAnsweredTwiceBeforeAdvancing_advancesOnlyOnce() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        // Três perguntas, com a escala primeiro: só "humor" é escala e precisa de outras duas depois.
        categories.activateFromCatalog(listOf("humor"))
        categories.activateFromCatalog(listOf("agua", "alimentacao"))
        val humor = categories.observeForDay(day).first()[0]
        assertEquals("humor", humor.catalogKey)

        val vm = createVm(day)
        waitUntilQuestionsLoaded(vm, 3)

        vm.answer(humor.id, AnswerValue.Scale(4))
        vm.answer(humor.id, AnswerValue.Scale(5))
        withTimeout(5_000) { vm.state.first { it.answers[humor.id]?.value == AnswerValue.Scale(5) } }
        kotlinx.coroutines.delay(200)

        assertEquals(1, vm.state.value.index)
    }

    @Test
    fun rapidTypeEraseType_endsInTheLastRequestedState() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        categories.activateFromCatalog(listOf("agua", "alimentacao"))
        val agua = categories.observeForDay(day).first()[0]

        val vm = createVm(day)
        waitUntilQuestionsLoaded(vm, 2)

        repeat(15) { round ->
            vm.answer(vm.currentId(), AnswerValue.Number(7.0))
            vm.clearAnswer(vm.currentId())
            vm.answer(vm.currentId(), AnswerValue.Number(round + 10.0))
            vm.clearAnswer(vm.currentId())
        }
        vm.answer(vm.currentId(), AnswerValue.Number(42.0))
        vm.clearAnswer(vm.currentId())
        vm.answer(vm.currentId(), AnswerValue.Number(9.0))

        withTimeout(5_000) { vm.state.first { it.answers[agua.id]?.value == AnswerValue.Number(9.0) } }
        assertEquals(AnswerValue.Number(9.0), checkIns.observeDay(day).first().answers[agua.id]?.value)

        vm.answer(vm.currentId(), AnswerValue.Number(1.0))
        vm.clearAnswer(vm.currentId())
        withTimeout(5_000) { vm.state.first { it.answers[agua.id] == null } }
        kotlinx.coroutines.delay(200)
        assertEquals(null, checkIns.observeDay(day).first().answers[agua.id])
    }

    @Test
    fun skipAfterClear_marksTheQuestionSkippedAndAdvances() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        categories.activateFromCatalog(listOf("agua", "alimentacao"))
        val agua = categories.observeForDay(day).first()[0]

        val vm = createVm(day)
        waitUntilQuestionsLoaded(vm, 2)
        vm.answer(vm.currentId(), AnswerValue.Number(7.0))
        vm.clearAnswer(vm.currentId())
        vm.skip()

        withTimeout(5_000) { vm.state.first { it.index == 1 && it.answers[agua.id]?.skipped == true } }
        assertEquals(null, vm.state.value.answers[agua.id]?.value)
    }

    @Test
    fun startsAtFirstQuestionWithoutAnswerOrSkip() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        categories.activateFromCatalog(listOf("agua", "alimentacao", "humor"))
        val cats = categories.observeForDay(day).first()
        checkIns.skip(day, cats[0].id)

        val vm = createVm(day)
        waitUntilQuestionsLoaded(vm, 3)
        assertEquals(1, vm.state.value.index)
    }

    @Test
    fun yesNoAnswer_doesNotAutoAdvance() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        categories.activateFromCatalog(listOf("alimentacao", "resumo"))

        val vm = createVm(day)
        waitUntilQuestionsLoaded(vm, 2)

        vm.answer(vm.currentId(), AnswerValue.YesNo(true))
        withTimeout(5_000) {
            vm.state.first { it.answers.isNotEmpty() }
        }
        assertEquals(0, vm.state.value.index)
    }

    @Test
    fun skip_recordsAndAdvances() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        categories.activateFromCatalog(listOf("agua", "resumo"))
        val firstCatId = categories.observeForDay(day).first()[0].id

        val vm = createVm(day)
        waitUntilQuestionsLoaded(vm, 2)

        vm.skip()
        withTimeout(5_000) {
            vm.state.first { it.index == 1 && it.answers[firstCatId]?.skipped == true }
        }
        assertEquals(1, vm.state.value.index)
        assertTrue(vm.state.value.answers[firstCatId]!!.skipped)
    }

    @Test
    fun completeOnLastQuestion_marksDayCompleted() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        categories.activateFromCatalog(listOf("alimentacao"))

        val vm = createVm(day)
        waitUntilQuestionsLoaded(vm, 1)

        vm.answer(vm.currentId(), AnswerValue.YesNo(true))
        vm.complete()
        withTimeout(5_000) {
            vm.state.first { it.finished }
        }
        assertTrue(checkIns.observeDay(day).first().completed)
    }

    @Test
    fun complete_fillsDoneSummary() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        categories.activateFromCatalog(listOf("alimentacao", "agua"))

        val vm = createVm(day)
        waitUntilQuestionsLoaded(vm, 2)
        vm.answer(vm.currentId(), AnswerValue.YesNo(true))
        withTimeout(5_000) { vm.state.first { it.answers.isNotEmpty() } }
        vm.complete()
        val done = withTimeout(5_000) { vm.state.first { it.doneSummary != null } }
        assertEquals(CheckInDoneSummary(answered = 1, total = 2, streakDays = 0), done.doneSummary)
    }

    @Test
    fun recentNumbers_loadedForNumberQuestions() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        categories.activateFromCatalog(listOf("sono"))
        val sono = categories.observeForDay(day).first().single()
        checkIns.answer(day.minusDays(1), sono.id, AnswerValue.Number(7.5))

        val vm = createVm(day)
        val loaded = withTimeout(5_000) { vm.state.first { it.recentNumbers.isNotEmpty() } }
        assertEquals(listOf(7.5), loaded.recentNumbers[sono.id])
    }

    @Test
    fun answersStayOnOpeningDay_afterRollover() = runBlocking {
        val openingDay = LocalDate.of(2026, 12, 19)
        categories.activateFromCatalog(listOf("alimentacao"))
        val catId = categories.observeForDay(openingDay).first().single().id

        val vm = createVm(openingDay)
        waitUntilQuestionsLoaded(vm, 1)

        // Clock advances past 04:00 rollover to the next day
        currentLocal = LocalDateTime.of(2026, 12, 20, 5, 0)
        vm.answer(vm.currentId(), AnswerValue.YesNo(true))
        withTimeout(5_000) {
            checkIns.observeDay(openingDay).first { it.answers[catId]?.value == AnswerValue.YesNo(true) }
        }
        assertEquals(AnswerValue.YesNo(true), checkIns.observeDay(openingDay).first().answers[catId]?.value)
        assertTrue(checkIns.observeDay(LocalDate.of(2026, 12, 20)).first().answers.isEmpty())
    }
}
