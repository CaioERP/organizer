package com.personalorganizer.widget

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.personalorganizer.App
import com.personalorganizer.AppContainer
import com.personalorganizer.core.reminders.ReminderScheduler
import com.personalorganizer.core.reminders.RescheduleReceiver
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.CategoryDraft
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.GoalDirection
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class WidgetUpdaterTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private var currentLocal = LocalDateTime.of(2026, 12, 20, 14, 0)
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var container: AppContainer

    @Before
    fun setUp() {
        WidgetUpdater.clearSuppressedTrigger()
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        val ds = PreferenceDataStoreFactory.create(
            produceFile = { File(tempFolder.newFolder(), "settings.preferences_pb") },
        )
        val clock = object : Clock() {
            override fun getZone(): ZoneId = sp
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant() = currentLocal.atZone(sp).toInstant()
        }
        container = AppContainer(
            context = context,
            clock = clock,
            zone = { sp },
            db = db,
            dataStore = ds,
        )
    }

    @After
    fun tearDown() {
        WidgetUpdater.onUpdateAllForTest = null
        WidgetUpdater.clearSuppressedTrigger()
        db.close()
    }

    @Test
    fun triggers_ignoreInitial() = runTest {
        var count = 0
        val job = backgroundScope.launch {
            widgetRefreshTriggers(container).collect { count++ }
        }
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(0, count)
        job.cancel()
    }

    @Test
    fun triggers_debounceBursts() = runTest {
        container.categories.activateFromCatalog(listOf("agua"))
        val agua = container.categories.observeAll().first().single()

        var count = 0
        val job = backgroundScope.launch {
            widgetRefreshTriggers(container).collect { count++ }
        }
        advanceTimeBy(600)
        runCurrent()
        assertEquals(0, count)

        repeat(5) {
            container.checkIns.addToNumber(agua.id, 100.0)
            advanceTimeBy(20)
        }
        runCurrent()
        assertEquals(0, count)

        advanceTimeBy(550)
        runCurrent()
        assertEquals(1, count)
        job.cancel()
    }

    @Test
    fun goalChange_triggersUpdate() = runTest {
        container.categories.activateFromCatalog(listOf("agua"))
        val agua = container.categories.observeAll().first().single()

        var count = 0
        val job = backgroundScope.launch {
            widgetRefreshTriggers(container).collect { count++ }
        }
        advanceTimeBy(600)
        runCurrent()
        assertEquals(0, count)

        container.categories.update(
            agua.id,
            CategoryDraft(
                name = agua.name,
                emoji = agua.emoji,
                colorIndex = agua.colorIndex,
                prompt = agua.prompt,
                config = CategoryConfig.Number("ml", 3000.0, GoalDirection.AT_LEAST, listOf(250.0)),
                frequency = Frequency.Daily,
            ),
        )
        advanceTimeBy(600)
        runCurrent()
        assertEquals(1, count)
        job.cancel()
    }

    @Test
    fun rollover_scheduledAtNextFourAm() = runTest {
        currentLocal = LocalDateTime.of(2026, 12, 20, 14, 0)
        container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
        container.reminders.rescheduleAll()

        val shadowAlarms = shadowOf(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
        val rolloverAlarm = shadowAlarms.scheduledAlarms.firstOrNull { scheduled ->
            val intent = shadowOf(scheduled.operation).savedIntent
            intent.action == ReminderScheduler.ACTION_ROLLOVER
        }
        assertNotNull(rolloverAlarm)
        val expectedMillis = LocalDateTime.of(2026, 12, 21, 4, 0).atZone(sp).toInstant().toEpochMilli()
        assertEquals(expectedMillis, rolloverAlarm.triggerAtTime)
    }

    @Test
    fun rollover_reschedulesItself() = runTest {
        val app = ApplicationProvider.getApplicationContext<App>()
        val shadowAlarms = shadowOf(app.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
        shadowAlarms.scheduledAlarms.clear()

        val receiver = RolloverReceiver()
        receiver.onReceive(app, Intent(ReminderScheduler.ACTION_ROLLOVER))

        // Wait briefly for goAsync coroutine to reschedule
        val deadline = System.currentTimeMillis() + 3_000
        while (System.currentTimeMillis() < deadline) {
            val found = shadowAlarms.scheduledAlarms.any {
                shadowOf(it.operation).savedIntent.action == ReminderScheduler.ACTION_ROLLOVER
            }
            if (found) break
            Thread.sleep(25)
        }

        val rolloverAlarm = shadowAlarms.scheduledAlarms.firstOrNull {
            shadowOf(it.operation).savedIntent.action == ReminderScheduler.ACTION_ROLLOVER
        }
        assertNotNull(rolloverAlarm)
    }

    @Test
    fun settingsChange_onboardingAndTheme_triggerUpdate_unrelatedIgnored() = runTest {
        var count = 0
        val job = backgroundScope.launch {
            widgetRefreshTriggers(container).collect { count++ }
        }
        advanceTimeBy(600)
        runCurrent()
        assertEquals(0, count)

        container.settings.completeOnboarding(LocalDate.of(2026, 12, 20))
        advanceTimeBy(600)
        runCurrent()
        assertEquals(1, count)

        container.settings.setTheme(ThemeMode.DARK)
        advanceTimeBy(600)
        runCurrent()
        assertEquals(2, count)

        container.settings.setLastUpdateCheckAt(12345L)
        advanceTimeBy(600)
        runCurrent()
        assertEquals(2, count)
        job.cancel()
    }

    @Test
    fun writeWithin500msOfStart_isNotDropped() = runTest {
        container.categories.activateFromCatalog(listOf("agua"))
        val agua = container.categories.observeAll().first().single()

        var count = 0
        val job = backgroundScope.launch {
            widgetRefreshTriggers(container).collect { count++ }
        }
        runCurrent()
        advanceTimeBy(100)
        container.checkIns.addToNumber(agua.id, 250.0)
        advanceTimeBy(600)
        runCurrent()

        assertEquals(1, count)
        job.cancel()
    }

    @Test
    fun actionWrite_suppressesRedundantTrigger() = runTest {
        container.categories.activateFromCatalog(listOf("agua"))
        val agua = container.categories.observeAll().first().single()

        var count = 0
        val job = backgroundScope.launch {
            widgetRefreshTriggers(container).collect { count++ }
        }
        advanceTimeBy(600)
        runCurrent()
        assertEquals(0, count)

        container.checkIns.addToNumber(agua.id, 250.0)
        WidgetUpdater.markActionWrite()
        advanceTimeBy(600)
        runCurrent()
        assertEquals(0, count)

        container.checkIns.addToNumber(agua.id, 250.0)
        advanceTimeBy(600)
        runCurrent()
        assertEquals(1, count)
        job.cancel()
    }

    private suspend fun setupMountedWorkout(): Pair<Long, Long> {
        val exId = container.exercises.create(
            ExerciseDraft(
                name = "Supino",
                muscle = MuscleGroup.CHEST,
                type = ExerciseType.LOAD_REPS,
                equipment = Equipment.BARBELL,
                loadStepGrams = 2_500,
                note = null,
                defaultRestSeconds = 90,
            ),
        )
        val workoutId = container.workouts.create("Treino A")
        container.workouts.addExercises(workoutId, listOf(exId))
        return workoutId to exId
    }

    @Test
    fun startWorkout_refreshes() = runTest {
        val (workoutId, _) = setupMountedWorkout()
        var count = 0
        val job = backgroundScope.launch {
            widgetRefreshTriggers(container).collect { count++ }
        }
        advanceTimeBy(600)
        runCurrent()
        assertEquals(0, count)

        container.sessions.start(workoutId)
        advanceTimeBy(600)
        runCurrent()
        assertEquals(1, count)
        job.cancel()
    }

    @Test
    fun finishWorkout_refreshes() = runTest {
        val (workoutId, _) = setupMountedWorkout()
        val sessionId = (container.sessions.start(workoutId) as StartResult.Started).id
        val setId = container.sessions.observeSession(sessionId).first()!!.exercises.first().sets.first().id
        container.sessions.updateValues(setId, SetValues(loadGrams = 40_000, reps = 10))
        container.sessions.confirm(setId)

        var count = 0
        val job = backgroundScope.launch {
            widgetRefreshTriggers(container).collect { count++ }
        }
        advanceTimeBy(600)
        runCurrent()
        assertEquals(0, count)

        container.sessions.finish(sessionId)
        advanceTimeBy(600)
        runCurrent()
        assertEquals(1, count)
        job.cancel()
    }

    @Test
    fun discardWorkout_refreshes() = runTest {
        val (workoutId, _) = setupMountedWorkout()
        val sessionId = (container.sessions.start(workoutId) as StartResult.Started).id

        var count = 0
        val job = backgroundScope.launch {
            widgetRefreshTriggers(container).collect { count++ }
        }
        advanceTimeBy(600)
        runCurrent()
        assertEquals(0, count)

        container.sessions.discard(sessionId)
        advanceTimeBy(600)
        runCurrent()
        assertEquals(1, count)
        job.cancel()
    }

    @Test
    fun renameSuggested_refreshes() = runTest {
        val (workoutId, _) = setupMountedWorkout()

        var count = 0
        val job = backgroundScope.launch {
            widgetRefreshTriggers(container).collect { count++ }
        }
        advanceTimeBy(600)
        runCurrent()
        assertEquals(0, count)

        container.workouts.rename(workoutId, "Push")
        advanceTimeBy(600)
        runCurrent()
        assertEquals(1, count)
        job.cancel()
    }

    @Test
    fun confirmSet_doesNotRefresh() = runTest {
        val (workoutId, _) = setupMountedWorkout()
        val sessionId = (container.sessions.start(workoutId) as StartResult.Started).id
        val setId = container.sessions.observeSession(sessionId).first()!!.exercises.first().sets.first().id

        var count = 0
        val job = backgroundScope.launch {
            widgetRefreshTriggers(container).collect { count++ }
        }
        advanceTimeBy(600)
        runCurrent()
        assertEquals(0, count)

        container.sessions.updateValues(setId, SetValues(loadGrams = 40_000, reps = 10))
        container.sessions.confirm(setId)
        advanceTimeBy(600)
        runCurrent()
        assertEquals(0, count)
        job.cancel()
    }

    @Test
    fun workoutChangeRightAfterWidgetAction_stillRefreshes() = runTest {
        container.categories.activateFromCatalog(listOf("agua"))
        val agua = container.categories.observeAll().first().single()
        val (workoutId, _) = setupMountedWorkout()

        var count = 0
        val job = backgroundScope.launch {
            widgetRefreshTriggers(container).collect { count++ }
        }
        advanceTimeBy(600)
        runCurrent()
        assertEquals(0, count)

        container.checkIns.addToNumber(agua.id, 250.0)
        WidgetUpdater.markActionWrite()
        container.sessions.start(workoutId)
        advanceTimeBy(600)
        runCurrent()

        assertEquals(1, count)
        job.cancel()
    }

    @Test
    fun appConfigurationChanged_updatesWidgetsOnlyWhenFontScaleChanges() {
        val app = ApplicationProvider.getApplicationContext<App>()
        val calls = AtomicInteger(0)
        var latch = CountDownLatch(1)
        WidgetUpdater.onUpdateAllForTest = {
            calls.incrementAndGet()
            latch.countDown()
        }

        val sameScaleConfig = Configuration(app.resources.configuration).apply {
            orientation = if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
                Configuration.ORIENTATION_PORTRAIT
            } else {
                Configuration.ORIENTATION_LANDSCAPE
            }
        }
        app.onConfigurationChanged(sameScaleConfig)
        Thread.sleep(150)
        assertEquals(0, calls.get())

        val newScale = if (app.resources.configuration.fontScale == 1.3f) 1.5f else 1.3f
        val newScaleConfig = Configuration(app.resources.configuration).apply {
            fontScale = newScale
        }
        app.onConfigurationChanged(newScaleConfig)
        assertTrue(latch.await(3, TimeUnit.SECONDS), "Expected WidgetUpdater.updateAll on fontScale change")
        assertEquals(1, calls.get())

        latch = CountDownLatch(1)
        app.onConfigurationChanged(Configuration(newScaleConfig))
        Thread.sleep(150)
        assertEquals(1, calls.get())
    }

    @Test
    fun rescheduleReceiver_timeAndTimezoneChanged_updateWidgets_bootDoesNot() {
        val app = ApplicationProvider.getApplicationContext<App>()
        val calls = AtomicInteger(0)
        var latch = CountDownLatch(1)
        WidgetUpdater.onUpdateAllForTest = {
            calls.incrementAndGet()
            latch.countDown()
        }

        val receiver = RescheduleReceiver()
        receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        Thread.sleep(150)
        assertEquals(0, calls.get())

        receiver.onReceive(app, Intent(Intent.ACTION_TIME_CHANGED))
        assertTrue(latch.await(3, TimeUnit.SECONDS), "Expected WidgetUpdater.updateAll on ACTION_TIME_CHANGED")
        assertEquals(1, calls.get())

        latch = CountDownLatch(1)
        receiver.onReceive(app, Intent(Intent.ACTION_TIMEZONE_CHANGED))
        assertTrue(latch.await(3, TimeUnit.SECONDS), "Expected WidgetUpdater.updateAll on ACTION_TIMEZONE_CHANGED")
        assertEquals(2, calls.get())
    }
}
