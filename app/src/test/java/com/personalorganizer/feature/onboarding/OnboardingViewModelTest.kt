package com.personalorganizer.feature.onboarding

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.catalog.Catalog
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.settings.SettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class OnboardingViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val testDispatcher = UnconfinedTestDispatcher()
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
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        logicalDay = LogicalDay(clock) { sp }
        categories = CategoryRepository(db, logicalDay)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun makeSettings(scope: kotlinx.coroutines.CoroutineScope): SettingsRepository {
        val ds = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.newFolder(), "onboarding.preferences_pb") },
        )
        return SettingsRepository(ds)
    }

    @Test
    fun startsWithDefaultSelection() = runTest(testDispatcher) {
        val vm = OnboardingViewModel(categories, makeSettings(backgroundScope), logicalDay)
        assertEquals(Catalog.defaultSelection, vm.state.value.selected)
    }

    @Test
    fun toggleRemovesAndAdds() = runTest(testDispatcher) {
        val vm = OnboardingViewModel(categories, makeSettings(backgroundScope), logicalDay)
        vm.toggle("agua")
        assertFalse("agua" in vm.state.value.selected)
        vm.toggle("agua")
        assertTrue("agua" in vm.state.value.selected)
        vm.toggle("sono")
        assertTrue("sono" in vm.state.value.selected)
    }

    @Test
    fun finish_activatesSelectedAndCompletesOnboarding() = runBlocking {
        val ds = PreferenceDataStoreFactory.create(
            scope = this,
            produceFile = { File(tempFolder.newFolder(), "onboarding_finish.preferences_pb") },
        )
        val settings = SettingsRepository(ds)
        val vm = OnboardingViewModel(categories, settings, logicalDay)
        vm.setReminder(LocalTime.of(20, 45), setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY))

        val done = CompletableDeferred<Unit>()
        vm.finish { done.complete(Unit) }
        withTimeout(5_000) { done.await() }

        val inserted = categories.observeAll().first().mapNotNull { it.catalogKey }.toSet()
        assertEquals(Catalog.defaultSelection, inserted)

        val savedSettings = settings.settings.first()
        assertTrue(savedSettings.onboardingDone)
        assertEquals(LocalDate.of(2026, 12, 19), savedSettings.firstDay)
        assertEquals(LocalTime.of(20, 45), savedSettings.reminderTime)
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), savedSettings.reminderDays)
    }
}
