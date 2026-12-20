package com.personalorganizer.core.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.reminders.Repeat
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
import org.robolectric.shadows.ShadowNotificationManager
import java.io.File
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrainReminderSchedulerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.of(2026, 12, 20) // Sunday
    private var currentNow = LocalDateTime.of(2026, 12, 20, 9, 0).atZone(sp).toInstant()

    private lateinit var context: Context
    private lateinit var shadowAlarmManager: ShadowAlarmManager
    private lateinit var shadowNotificationManager: ShadowNotificationManager
    private lateinit var db: AppDatabase
    private lateinit var dsScope: CoroutineScope
    private lateinit var container: AppContainer

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        context = app
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        shadowAlarmManager = Shadows.shadowOf(am)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        shadowNotificationManager = Shadows.shadowOf(nm)

        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { File(tempFolder.newFolder(), "brain_sched_test.preferences_pb") },
        )
        val clock = object : Clock() {
            override fun getZone(): ZoneId = sp
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant() = currentNow
        }
        container = AppContainer(
            context = context,
            clock = clock,
            zone = { sp },
            db = db,
            dataStore = dataStore,
        )
    }

    @After
    fun tearDown() {
        db.close()
        dsScope.cancel()
    }

    @Test
    fun schedulesOnlyTimedReminders() = runBlocking {
        container.settings.completeOnboarding(today)
        container.settings.setReminder(LocalTime.of(21, 30), emptySet())
        container.brainReminders.saveReminder(null, "Com hora", null, Repeat.DAILY, today, LocalTime.of(14, 0))
        container.brainReminders.saveReminder(null, "Sem hora", null, Repeat.DAILY, today, null)

        container.brainReminderScheduler.schedule()

        val scheduled = shadowAlarmManager.scheduledAlarms
        val timedAlarms = scheduled.filter {
            Shadows.shadowOf(it.operation).savedIntent.action == BrainReminderScheduler.ACTION_BRAIN_TIMED
        }
        assertEquals(1, timedAlarms.size)
        val expectedMs = LocalDateTime.of(today, LocalTime.of(14, 0)).atZone(sp).toInstant().toEpochMilli()
        assertEquals(expectedMs, timedAlarms.single().triggerAtTime)
    }

    @Test
    fun doneActionReschedules() = runBlocking {
        container.settings.completeOnboarding(today)
        val id = container.brainReminders.saveReminder(null, "Pílula", null, Repeat.DAILY, today, LocalTime.of(14, 0))
        container.brainReminderScheduler.schedule()

        ReminderReceiver.handleAction(
            context = context,
            container = container,
            action = BrainReminderScheduler.ACTION_BRAIN_DONE,
            reminderId = id,
        )

        val updated = container.brainReminders.observeReminders().first().single { it.id == id }
        assertEquals(today.plusDays(1).toEpochDay(), updated.nextDueEpochDay)
        val timedAlarms = shadowAlarmManager.scheduledAlarms.filter {
            Shadows.shadowOf(it.operation).savedIntent.action == BrainReminderScheduler.ACTION_BRAIN_TIMED
        }
        val tomorrowMs = LocalDateTime.of(today.plusDays(1), LocalTime.of(14, 0)).atZone(sp).toInstant().toEpochMilli()
        assertEquals(tomorrowMs, timedAlarms.single().triggerAtTime)
    }

    @Test
    fun dailySummary_oneNotificationForManyUntimed() = runBlocking {
        container.settings.completeOnboarding(today)
        container.settings.setReminder(LocalTime.of(21, 30), emptySet())
        repeat(4) { idx ->
            container.brainReminders.saveReminder(null, "Item ${idx + 1}", null, Repeat.DAILY, today, null)
        }

        ReminderReceiver.handleAction(
            context = context,
            container = container,
            action = ReminderScheduler.ACTION_DAILY_REMINDER,
            targetEpochDay = today.toEpochDay(),
        )

        val notifications = shadowNotificationManager.allNotifications
        assertEquals(1, notifications.size)
        val title = notifications.single().extras.getString(Notification.EXTRA_TITLE)
        assertEquals("Para hoje", title)
    }

    @Test
    fun dailyCheckInText_appendsReminderCount() = runBlocking {
        container.settings.completeOnboarding(today)
        container.settings.setReminder(LocalTime.of(21, 30), setOf(DayOfWeek.SUNDAY))
        container.categories.activateFromCatalog(listOf("humor"))
        container.brainReminders.saveReminder(null, "R1", null, Repeat.DAILY, today, null)
        container.brainReminders.saveReminder(null, "R2", null, Repeat.DAILY, today, null)

        ReminderReceiver.handleAction(
            context = context,
            container = container,
            action = ReminderScheduler.ACTION_DAILY_REMINDER,
            targetEpochDay = today.toEpochDay(),
        )

        val notifications = shadowNotificationManager.allNotifications
        assertEquals(1, notifications.size)
        val text = notifications.single().extras.getString(Notification.EXTRA_TEXT).orEmpty()
        assertTrue(text.contains("+ 2 lembretes"), "Expected '+ 2 lembretes' in '$text'")
    }

    @Test
    fun dailyAlarm_scheduledEveryDayWhenUntimedExist() = runBlocking {
        container.settings.completeOnboarding(today)
        container.settings.setReminder(LocalTime.of(21, 0), setOf(DayOfWeek.MONDAY))
        container.brainReminders.saveReminder(null, "Sem hora", null, Repeat.DAILY, today, null)

        container.reminders.rescheduleAll()

        val dailyAlarm = shadowAlarmManager.scheduledAlarms.single {
            Shadows.shadowOf(it.operation).savedIntent.action == ReminderScheduler.ACTION_DAILY_REMINDER
        }
        val expectedSundayMs = LocalDateTime.of(today, LocalTime.of(21, 0)).atZone(sp).toInstant().toEpochMilli()
        assertEquals(expectedSundayMs, dailyAlarm.triggerAtTime)
    }

    @Test
    fun deleteAfterProcessDeath_cancelsAlarmEvenWithFreshScheduler() = runBlocking {
        container.settings.completeOnboarding(today)
        val id = container.brainReminders.saveReminder(null, "Apagar depois", null, Repeat.ONCE, today, LocalTime.of(14, 0))
        container.brainReminderScheduler.schedule()
        assertEquals(
            1,
            shadowAlarmManager.scheduledAlarms.count {
                Shadows.shadowOf(it.operation).savedIntent.action == BrainReminderScheduler.ACTION_BRAIN_TIMED
            },
        )

        // Fresh scheduler with empty in-memory scheduledIds (simulating process death)
        val freshScheduler = BrainReminderScheduler(
            context = context,
            clock = container.clock,
            zone = container.zone,
            repo = container.brainReminders,
            settings = container.settings,
        )
        freshScheduler.cancel(id)
        container.brainReminders.deleteReminder(id)
        freshScheduler.schedule()

        val remaining = shadowAlarmManager.scheduledAlarms.count {
            Shadows.shadowOf(it.operation).savedIntent.action == BrainReminderScheduler.ACTION_BRAIN_TIMED
        }
        assertEquals(0, remaining)
    }
}
