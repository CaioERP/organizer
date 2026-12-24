package com.personalorganizer.core.reminders

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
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
import org.robolectric.shadows.ShadowNotificationManager
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderReceiverTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.of(2026, 12, 19)
    private val now = LocalDateTime.of(2026, 12, 19, 21, 30).atZone(sp).toInstant()

    private lateinit var context: Context
    private lateinit var shadowNotificationManager: ShadowNotificationManager
    private lateinit var db: AppDatabase
    private lateinit var dsScope: CoroutineScope
    private lateinit var fakeScheduler: FakeReminderScheduler
    private lateinit var container: AppContainer

    private class FakeReminderScheduler : ReminderScheduling {
        var rescheduleCalls: Int = 0
        override suspend fun rescheduleAll() {
            rescheduleCalls++
        }
        override fun canScheduleExact(): Boolean = true
        override fun registerExtraScheduler(block: suspend () -> Unit) {}
    }

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        context = app
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        shadowNotificationManager = Shadows.shadowOf(nm)

        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { File(tempFolder.newFolder(), "receiver_test.preferences_pb") },
        )
        fakeScheduler = FakeReminderScheduler()
        container = object : AppContainer(
            context = context,
            clock = Clock.fixed(now, sp),
            zone = { sp },
            db = db,
            dataStore = dataStore,
        ) {
            override val reminders: ReminderScheduling = fakeScheduler
        }
    }

    @After
    fun tearDown() {
        db.close()
        dsScope.cancel()
    }

    @Test
    fun dailyReceiver_notifiesWhenPending() = runBlocking {
        container.settings.completeOnboarding(today.minusDays(2))
        container.categories.activateFromCatalog(setOf("humor"))
        container.checkIns.complete(today.minusDays(2))
        container.checkIns.complete(today.minusDays(1))

        ReminderReceiver.handleAction(context, container, ReminderScheduler.ACTION_DAILY_REMINDER)

        val notifications = shadowNotificationManager.allNotifications
        assertEquals(1, notifications.size)
        val notif = notifications.first()
        assertEquals("Hora do check-in", notif.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(
            "Leva 1 minuto. Sua sequência está em 2 dias.",
            notif.extras.getString(Notification.EXTRA_TEXT),
        )
    }

    @Test
    fun dailyReceiver_silentWhenCompleted() = runBlocking {
        container.settings.completeOnboarding(today)
        container.categories.activateFromCatalog(setOf("humor"))
        container.checkIns.complete(today)

        ReminderReceiver.handleAction(context, container, ReminderScheduler.ACTION_DAILY_REMINDER)

        assertTrue(shadowNotificationManager.allNotifications.isEmpty())
    }

    @Test
    fun dailyReceiver_silentWhenNoCategories() = runBlocking {
        container.settings.completeOnboarding(today)

        ReminderReceiver.handleAction(context, container, ReminderScheduler.ACTION_DAILY_REMINDER)

        assertTrue(shadowNotificationManager.allNotifications.isEmpty())
    }

    @Test
    fun rescueReceiver_silentWhenStreakZero() = runBlocking {
        container.settings.completeOnboarding(today)
        container.categories.activateFromCatalog(setOf("humor"))

        ReminderReceiver.handleAction(context, container, ReminderScheduler.ACTION_RESCUE_REMINDER)

        assertTrue(shadowNotificationManager.allNotifications.isEmpty())
    }

    @Test
    fun rescueReceiver_notifiesWhenPendingAndStreakPositive() = runBlocking {
        container.settings.completeOnboarding(today.minusDays(2))
        container.categories.activateFromCatalog(setOf("humor"))
        container.checkIns.complete(today.minusDays(2))
        container.checkIns.complete(today.minusDays(1))

        ReminderReceiver.handleAction(context, container, ReminderScheduler.ACTION_RESCUE_REMINDER)

        val notifications = shadowNotificationManager.allNotifications
        assertEquals(1, notifications.size)
        val notif = notifications.first()
        assertEquals(
            "Sua sequência de 2 dias está em risco",
            notif.extras.getString(Notification.EXTRA_TITLE),
        )
        assertEquals(
            "Ainda dá tempo de preencher o dia.",
            notif.extras.getString(Notification.EXTRA_TEXT),
        )
    }

    @Test
    fun receiver_alwaysReschedulesNext() = runBlocking {
        container.settings.completeOnboarding(today)
        container.categories.activateFromCatalog(setOf("humor"))
        container.checkIns.complete(today)

        ReminderReceiver.handleAction(context, container, ReminderScheduler.ACTION_DAILY_REMINDER)
        ReminderReceiver.handleAction(context, container, ReminderScheduler.ACTION_RESCUE_REMINDER)

        assertEquals(2, fakeScheduler.rescheduleCalls)
    }

    @Test
    fun dailyText_withoutStreak_isShort() = runBlocking {
        container.settings.completeOnboarding(today)
        container.categories.activateFromCatalog(setOf("humor"))

        ReminderReceiver.handleAction(context, container, ReminderScheduler.ACTION_DAILY_REMINDER)

        val notifications = shadowNotificationManager.allNotifications
        assertEquals(1, notifications.size)
        assertEquals("Leva 1 minuto.", notifications.first().extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun rescueReceiver_silentWhenRescueDisabled() = runBlocking {
        container.settings.completeOnboarding(today.minusDays(2))
        container.categories.activateFromCatalog(setOf("humor"))
        container.checkIns.complete(today.minusDays(2))
        container.checkIns.complete(today.minusDays(1))
        container.settings.setRescue(false, java.time.LocalTime.of(22, 30))

        ReminderReceiver.handleAction(context, container, ReminderScheduler.ACTION_RESCUE_REMINDER)

        assertTrue(shadowNotificationManager.allNotifications.isEmpty())
    }

    /** Publica a notificação do lembrete e devolve o intent do botão pedido, como o sistema o enviaria. */
    private suspend fun notificationActionIntent(reminderId: Long, action: String): Intent {
        NotificationHelper.showBrainTimedReminder(context, container.brainReminders.getReminder(reminderId)!!)
        return shadowNotificationManager.allNotifications.single().actions
            .map { Shadows.shadowOf(it.actionIntent).savedIntent }
            .single { it.action == action }
    }

    private suspend fun dailyReminder(): Long {
        container.settings.completeOnboarding(today)
        return container.brainReminders.saveReminder(null, "Remédio", null, Repeat.DAILY, today, LocalTime.of(21, 0))
    }

    @Test
    fun notificationAction_ofAnAlreadyCompletedOccurrence_doesNothing() = runBlocking {
        val id = dailyReminder()
        val done = notificationActionIntent(id, BrainReminderScheduler.ACTION_BRAIN_DONE)
        val skip = shadowNotificationManager.allNotifications.single().actions
            .map { Shadows.shadowOf(it.actionIntent).savedIntent }
            .single { it.action == BrainReminderScheduler.ACTION_BRAIN_SKIP }
        container.brainReminders.markDone(id, today.toEpochDay())

        ReminderReceiver.handleIntent(context, container, done)
        ReminderReceiver.handleIntent(context, container, skip)

        assertEquals(1, container.brainReminders.observeLogsOn(today).first().size)
        assertEquals(today.plusDays(1).toEpochDay(), container.brainReminders.getReminder(id)!!.nextDueEpochDay)
        assertTrue(shadowNotificationManager.allNotifications.isEmpty())
        assertEquals(2, fakeScheduler.rescheduleCalls)
    }

    @Test
    fun notificationAction_completesTheOccurrenceItWasPostedFor() = runBlocking {
        val id = dailyReminder()
        val done = notificationActionIntent(id, BrainReminderScheduler.ACTION_BRAIN_DONE)

        ReminderReceiver.handleIntent(context, container, done)

        assertEquals(1, container.brainReminders.observeLogsOn(today).first().size)
        assertEquals(today.plusDays(1).toEpochDay(), container.brainReminders.getReminder(id)!!.nextDueEpochDay)
    }

    @Test
    fun notificationFromOlderVersion_withoutDueDay_stillCompletes() = runBlocking {
        val id = dailyReminder()
        val legacy = Intent(context, ReminderReceiver::class.java)
            .setAction(BrainReminderScheduler.ACTION_BRAIN_DONE)
            .putExtra(BrainReminderScheduler.EXTRA_REMINDER_ID, id)

        ReminderReceiver.handleIntent(context, container, legacy)

        assertEquals(today.plusDays(1).toEpochDay(), container.brainReminders.getReminder(id)!!.nextDueEpochDay)
    }

    @Test
    fun dailyReceiver_silentWhenTodayNotAReminderDay() = runBlocking {
        container.settings.completeOnboarding(today)
        container.categories.activateFromCatalog(setOf("humor"))
        // today (2026-12-19) is a Saturday
        container.settings.setReminder(java.time.LocalTime.of(21, 0), setOf(java.time.DayOfWeek.MONDAY))

        ReminderReceiver.handleAction(context, container, ReminderScheduler.ACTION_DAILY_REMINDER)

        assertTrue(shadowNotificationManager.allNotifications.isEmpty())
    }

    @Test
    fun receiver_silentForStaleTargetDay_butStillReschedules() = runBlocking {
        container.settings.completeOnboarding(today)
        container.categories.activateFromCatalog(setOf("humor"))

        ReminderReceiver.handleAction(
            context,
            container,
            ReminderScheduler.ACTION_DAILY_REMINDER,
            targetEpochDay = today.minusDays(1).toEpochDay(),
        )

        assertTrue(shadowNotificationManager.allNotifications.isEmpty())
        assertEquals(1, fakeScheduler.rescheduleCalls)
    }

    @Test
    fun receiver_notifiesWhenTargetDayMatches() = runBlocking {
        container.settings.completeOnboarding(today)
        container.categories.activateFromCatalog(setOf("humor"))

        ReminderReceiver.handleAction(
            context,
            container,
            ReminderScheduler.ACTION_DAILY_REMINDER,
            targetEpochDay = today.toEpochDay(),
        )

        assertEquals(1, shadowNotificationManager.allNotifications.size)
    }

    @Test
    fun dailyText_oneDayStreak_isSingular() = runBlocking {
        container.settings.completeOnboarding(today.minusDays(1))
        container.categories.activateFromCatalog(setOf("humor"))
        container.checkIns.complete(today.minusDays(1))

        ReminderReceiver.handleAction(context, container, ReminderScheduler.ACTION_DAILY_REMINDER)

        assertEquals(
            "Leva 1 minuto. Sua sequência está em 1 dia.",
            shadowNotificationManager.allNotifications.first().extras.getString(Notification.EXTRA_TEXT),
        )
    }

    @Test
    fun timedBrainReminder_at0200_notifiesOnSameLogicalDay() = runBlocking {
        val earlyMorning = LocalDateTime.of(2026, 12, 21, 2, 0).atZone(sp).toInstant()
        val earlyContainer = object : AppContainer(
            context = context,
            clock = Clock.fixed(earlyMorning, sp),
            zone = { sp },
            db = db,
            dataStore = container.settings.let {
                PreferenceDataStoreFactory.create(
                    scope = dsScope,
                    produceFile = { File(tempFolder.newFolder(), "early_test.preferences_pb") },
                )
            },
        ) {
            override val reminders: ReminderScheduling = fakeScheduler
        }
        val logicalDec20 = LocalDate.of(2026, 12, 20)
        earlyContainer.settings.completeOnboarding(logicalDec20)
        val id = earlyContainer.brainReminders.saveReminder(
            id = null,
            title = "Remédio da madrugada",
            note = null,
            repeat = com.personalorganizer.domain.reminders.Repeat.ONCE,
            anchor = LocalDate.of(2026, 12, 21),
            time = java.time.LocalTime.of(2, 0),
        )

        ReminderReceiver.handleAction(
            context = context,
            container = earlyContainer,
            action = BrainReminderScheduler.ACTION_BRAIN_TIMED,
            targetEpochDay = logicalDec20.toEpochDay(),
            reminderId = id,
        )

        val notifications = shadowNotificationManager.allNotifications
        assertEquals(1, notifications.size)
        assertEquals("Remédio da madrugada", notifications.single().extras.getString(Notification.EXTRA_TITLE))
    }

    @Test
    fun timedBrainReminder_at1000_notifiesOnCivilDay() = runBlocking {
        val morning = LocalDateTime.of(2026, 12, 21, 10, 0).atZone(sp).toInstant()
        val morningContainer = object : AppContainer(
            context = context,
            clock = Clock.fixed(morning, sp),
            zone = { sp },
            db = db,
            dataStore = PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(tempFolder.newFolder(), "morning_test.preferences_pb") },
            ),
        ) {
            override val reminders: ReminderScheduling = fakeScheduler
        }
        val dec21 = LocalDate.of(2026, 12, 21)
        morningContainer.settings.completeOnboarding(dec21)
        val id = morningContainer.brainReminders.saveReminder(
            id = null,
            title = "Reunião das 10h",
            note = null,
            repeat = com.personalorganizer.domain.reminders.Repeat.ONCE,
            anchor = dec21,
            time = java.time.LocalTime.of(10, 0),
        )

        ReminderReceiver.handleAction(
            context = context,
            container = morningContainer,
            action = BrainReminderScheduler.ACTION_BRAIN_TIMED,
            targetEpochDay = dec21.toEpochDay(),
            reminderId = id,
        )

        val notifications = shadowNotificationManager.allNotifications
        assertEquals(1, notifications.size)
        assertEquals("Reunião das 10h", notifications.single().extras.getString(Notification.EXTRA_TITLE))
    }

    @Test
    fun brainNotifications_checkBrainChannelImportance_notCheckInChannel() = runBlocking {
        NotificationHelper.ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.getNotificationChannel(NotificationHelper.CHANNEL_CHECKIN).importance = NotificationManager.IMPORTANCE_NONE
        nm.getNotificationChannel(NotificationHelper.CHANNEL_BRAIN).importance = NotificationManager.IMPORTANCE_DEFAULT

        assertTrue(!NotificationHelper.hasNotificationPermission(context, NotificationHelper.CHANNEL_CHECKIN))
        assertTrue(NotificationHelper.hasNotificationPermission(context, NotificationHelper.CHANNEL_BRAIN))

        val id = container.brainReminders.saveReminder(
            id = null,
            title = "Brain ativo",
            note = null,
            repeat = com.personalorganizer.domain.reminders.Repeat.ONCE,
            anchor = today,
            time = java.time.LocalTime.of(21, 30),
        )
        val entity = container.brainReminders.getReminder(id)!!
        NotificationHelper.showBrainTimedReminder(context, entity)
        assertEquals(1, shadowNotificationManager.allNotifications.size)

        nm.cancelAll()
        nm.getNotificationChannel(NotificationHelper.CHANNEL_CHECKIN).importance = NotificationManager.IMPORTANCE_DEFAULT
        nm.getNotificationChannel(NotificationHelper.CHANNEL_BRAIN).importance = NotificationManager.IMPORTANCE_NONE

        NotificationHelper.showBrainTimedReminder(context, entity)
        NotificationHelper.showBrainDailySummary(context, today.toEpochDay(), listOf("Item"))
        assertTrue(shadowNotificationManager.allNotifications.isEmpty())
    }
}
