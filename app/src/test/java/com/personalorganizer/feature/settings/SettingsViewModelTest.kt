package com.personalorganizer.feature.settings

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.data.settings.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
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
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SettingsViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val createdVms = mutableListOf<SettingsViewModel>()

    private lateinit var db: AppDatabase
    private lateinit var dsScope: CoroutineScope
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var categories: CategoryRepository
    private lateinit var fakeScheduler: FakeScheduler

    private class FakeScheduler : ReminderScheduling {
        val rescheduleCalls = MutableStateFlow(0)
        var exactAllowed: Boolean = true
        override suspend fun rescheduleAll() {
            rescheduleCalls.value += 1
        }
        override fun canScheduleExact(): Boolean = exactAllowed
        override fun registerExtraScheduler(block: suspend () -> Unit) {}
    }

    private fun createVm(notificationsAllowed: () -> Boolean = { true }): SettingsViewModel =
        SettingsViewModel(settingsRepo, categories, fakeScheduler, notificationsAllowed)
            .also { createdVms.add(it) }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { File(tempFolder.newFolder(), "settings_vm_test.preferences_pb") },
        )
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        val logicalDay = LogicalDay(clock) { sp }
        settingsRepo = SettingsRepository(dataStore)
        categories = CategoryRepository(db, logicalDay)
        fakeScheduler = FakeScheduler()
    }

    @After
    fun tearDown() {
        // Cancela e espera: só cancelar deixa uma retomada em voo usando Dispatchers.Main durante o resetMain.
        runBlocking {
            createdVms.forEach { vm ->
                val job = vm.viewModelScope.coroutineContext[Job]
                job?.cancel()
                withTimeoutOrNull(5_000) { job?.join() }
            }
        }
        createdVms.clear()
        dsScope.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun setReminder_savesAndReschedules() = runBlocking {
        val vm = createVm()
        val newTime = LocalTime.of(20, 15)
        val newDays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)

        vm.setReminder(newTime, newDays)
        withTimeout(5_000) { fakeScheduler.rescheduleCalls.first { it == 1 } }

        val saved = settingsRepo.settings.first()
        assertEquals(newTime, saved.reminderTime)
        assertEquals(newDays, saved.reminderDays)
        assertEquals(1, fakeScheduler.rescheduleCalls.value)
    }

    @Test
    fun setRescue_savesAndReschedules() = runBlocking {
        val vm = createVm()
        val newTime = LocalTime.of(23, 0)

        vm.setRescue(enabled = false, time = newTime)
        withTimeout(5_000) { fakeScheduler.rescheduleCalls.first { it == 1 } }

        val saved = settingsRepo.settings.first()
        assertFalse(saved.rescueEnabled)
        assertEquals(newTime, saved.rescueTime)
        assertEquals(1, fakeScheduler.rescheduleCalls.value)
    }

    @Test
    fun rescueSuppressed_whenDailyAfterRescue() = runBlocking {
        settingsRepo.setReminder(LocalTime.of(23, 0), DayOfWeek.entries.toSet())
        settingsRepo.setRescue(true, LocalTime.of(22, 30))

        val vm = createVm()
        val state = withTimeout(5_000) {
            vm.state.first { it.settings.reminderTime == LocalTime.of(23, 0) }
        }
        assertTrue(state.rescueSuppressed)
    }

    @Test
    fun activeCategoryCount_ignoresArchived() = runBlocking {
        categories.activateFromCatalog(setOf("agua", "humor", "sono"))
        val all = categories.observeAll().first()
        val sono = all.first { it.catalogKey == "sono" }
        categories.archive(sono.id)

        val vm = createVm()
        val state = withTimeout(5_000) {
            vm.state.first { it.activeCategoryCount == 2 }
        }
        assertEquals(2, state.activeCategoryCount)
    }

    @Test
    fun setTheme_savesAndReschedules() = runBlocking {
        val vm = createVm()

        vm.setTheme(ThemeMode.DARK)
        withTimeout(5_000) { fakeScheduler.rescheduleCalls.first { it == 1 } }

        assertEquals(ThemeMode.DARK, settingsRepo.settings.first().theme)
        assertEquals(1, fakeScheduler.rescheduleCalls.value)
    }

    @Test
    fun refreshPermissions_reschedulesOnlyWhenExactAlarmStateChanges() = runBlocking {
        val vm = createVm()

        vm.refreshPermissions()
        assertEquals(0, fakeScheduler.rescheduleCalls.value)

        fakeScheduler.exactAllowed = false
        vm.refreshPermissions()
        withTimeout(5_000) { fakeScheduler.rescheduleCalls.first { it == 1 } }

        vm.refreshPermissions()
        assertEquals(1, fakeScheduler.rescheduleCalls.value)
    }
}
