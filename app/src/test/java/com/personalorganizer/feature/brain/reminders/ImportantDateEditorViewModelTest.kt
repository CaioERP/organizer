package com.personalorganizer.feature.brain.reminders

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.R
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.BrainReminderRepository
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** O Android pode encerrar o processo com a tela aberta: um segundo ViewModel nasce só do estado salvo. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ImportantDateEditorViewModelTest {
    private val zone = ZoneId.of("America/Sao_Paulo")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 12, 0).atZone(zone).toInstant(), zone)
    private val logicalDay = LogicalDay(clock) { zone }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var db: AppDatabase
    private lateinit var repo: BrainReminderRepository
    private var rescheduleError: Throwable? = null

    private val scheduler = object : ReminderScheduling {
        override suspend fun rescheduleAll() {
            rescheduleError?.let { throw it }
        }

        override fun canScheduleExact() = true
        override fun registerExtraScheduler(block: suspend () -> Unit) = Unit
        override fun cancelBrainReminder(id: Long) = Unit
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = BrainReminderRepository(db, logicalDay)
    }

    @After
    fun tearDown() {
        appScope.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private fun viewModel(id: Long?, handle: SavedStateHandle) =
        ImportantDateEditorViewModel(id, repo, scheduler, logicalDay, appScope, handle)

    @Test
    fun new_processDeath_restoresTypedFields() {
        val handle = SavedStateHandle()
        viewModel(null, handle).apply {
            setTitle("Aniversário da Ana")
            setDayText("7")
            setMonthText("3")
            setYearText("1990")
            setNote("Comprar flores")
            toggleAlert(7)
        }

        val state = viewModel(null, handle).state.value

        assertEquals("Aniversário da Ana", state.title)
        assertEquals("7", state.dayText)
        assertEquals("3", state.monthText)
        assertEquals("1990", state.yearText)
        assertEquals("Comprar flores", state.note)
        assertEquals(setOf(0, 3, 7), state.alerts)
    }

    @Test
    fun edit_processDeath_keepsTypedFieldsInsteadOfReloading() = runBlocking {
        val id = repo.saveDate(null, "Ana", 3, 7, null, null, setOf(0))
        val handle = SavedStateHandle()
        val vm = viewModel(id, handle)
        withTimeout(5_000) { vm.state.first { it.title == "Ana" } }
        vm.setTitle("Ana Maria")

        val restored = viewModel(id, handle)
        assertEquals("Ana Maria", restored.state.value.title)
        restored.save()
        withTimeout(5_000) { restored.state.first { it.shouldClose } }

        assertEquals(listOf("Ana Maria"), db.importantDates().getAll().map { it.title })
    }

    @Test
    fun savedButNotRescheduled_processDeath_retryDoesNotDuplicate() = runBlocking {
        rescheduleError = IllegalStateException("sem alarme")
        val handle = SavedStateHandle()
        val vm = viewModel(null, handle)
        vm.setTitle("Ana")
        vm.save()
        withTimeout(5_000) { vm.state.first { it.errorRes == R.string.date_reschedule_failed } }

        rescheduleError = null
        val restored = viewModel(null, handle)
        assertFalse(restored.state.value.saving)
        restored.save()
        withTimeout(5_000) { restored.state.first { it.shouldClose } }

        assertEquals(1, db.importantDates().getAll().size)
    }
}
