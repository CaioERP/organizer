package com.personalorganizer.core.reminders

import android.app.AlarmManager
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderSchedulerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val now = LocalDateTime.of(2026, 12, 19, 20, 0).atZone(sp).toInstant()

    private lateinit var context: Context
    private lateinit var alarmManager: AlarmManager
    private lateinit var shadowAlarmManager: ShadowAlarmManager
    private lateinit var dsScope: CoroutineScope
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var scheduler: ReminderScheduling

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        shadowAlarmManager = Shadows.shadowOf(alarmManager)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)

        dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { File(tempFolder.newFolder(), "scheduler_test.preferences_pb") },
        )
        settingsRepo = SettingsRepository(dataStore)
        scheduler = ReminderScheduler(
            context = context,
            clock = Clock.fixed(now, sp),
            zone = { sp },
            settings = settingsRepo,
        )
    }

    @After
    fun tearDown() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        dsScope.cancel()
    }

    @Test
    fun rescheduleAll_beforeOnboarding_schedulesNothing() = runBlocking {
        scheduler.rescheduleAll()
        assertTrue(shadowAlarmManager.scheduledAlarms.isEmpty())
    }

    @Test
    fun rescheduleAll_schedulesDailyAndRescue() = runBlocking {
        settingsRepo.completeOnboarding(LocalDate.of(2026, 12, 19))
        val current = settingsRepo.settings.first()

        scheduler.rescheduleAll()

        val alarms = shadowAlarmManager.scheduledAlarms
        assertEquals(2, alarms.size)

        val expectedDaily = ReminderPlanner.nextDailyTrigger(now, sp, current.reminderTime, current.reminderDays)!!
        val expectedRescue = ReminderPlanner.nextRescueTrigger(now, sp, current)!!

        val byAction = alarms.associateBy { Shadows.shadowOf(it.operation).savedIntent.action }
        assertEquals(expectedDaily.toEpochMilli(), byAction[ReminderScheduler.ACTION_DAILY_REMINDER]?.triggerAtTime)
        assertEquals(expectedRescue.toEpochMilli(), byAction[ReminderScheduler.ACTION_RESCUE_REMINDER]?.triggerAtTime)
    }

    @Test
    fun rescheduleAll_inexactWhenExactNotAllowed() = runBlocking {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        assertFalse(scheduler.canScheduleExact())
        settingsRepo.completeOnboarding(LocalDate.of(2026, 12, 19))

        scheduler.rescheduleAll()

        val alarms = shadowAlarmManager.scheduledAlarms
        assertEquals(2, alarms.size)
        val byAction = alarms.associateBy { Shadows.shadowOf(it.operation).savedIntent.action }
        assertTrue(ReminderScheduler.ACTION_DAILY_REMINDER in byAction)
        assertTrue(ReminderScheduler.ACTION_RESCUE_REMINDER in byAction)
    }
}
