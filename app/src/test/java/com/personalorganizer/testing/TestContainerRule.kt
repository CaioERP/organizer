package com.personalorganizer.testing

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.net.LinkTitleFetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.rules.ExternalResource
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** A clock the test moves by assigning [now]. */
class MutableClock(var now: Instant, private val zoneId: ZoneId) : Clock() {
    override fun getZone(): ZoneId = zoneId
    override fun withZone(zone: ZoneId): Clock = MutableClock(now, zone)
    override fun instant(): Instant = now
}

/** Records what the app asks of the reminder scheduler, without touching alarms. */
class RecordingReminders : ReminderScheduling {
    val cancelled: MutableList<Long> = mutableListOf()
    var reschedules: Int = 0

    /** When set, [rescheduleAll] counts the call and then throws it. */
    var rescheduleFailure: Throwable? = null

    override suspend fun rescheduleAll() {
        reschedules++
        rescheduleFailure?.let { throw it }
    }

    override fun canScheduleExact(): Boolean = true
    override fun registerExtraScheduler(block: suspend () -> Unit) {}
    override fun cancelBrainReminder(id: Long) {
        cancelled += id
    }
}

/** Finds no title, so saving a link never reaches the network. */
private object OfflineLinkTitleFetcher : LinkTitleFetcher {
    override suspend fun fetch(url: String): String? = null
}

/**
 * A real [AppContainer] over an in-memory database and a throwaway DataStore, with a movable
 * [clock] and [RecordingReminders]. Requires Robolectric.
 *
 * In screen tests, declare it with `@get:Rule(order = 0)` so it wraps the Compose rule: the
 * database then outlives the screen.
 */
class TestContainerRule(
    start: LocalDateTime = LocalDateTime.of(2026, 12, 19, 12, 0),
    val zone: ZoneId = ZoneId.of("America/Sao_Paulo"),
) : ExternalResource() {
    val clock: MutableClock = MutableClock(start.atZone(zone).toInstant(), zone)
    val reminders: RecordingReminders = RecordingReminders()

    lateinit var db: AppDatabase
        private set
    lateinit var container: AppContainer
        private set

    private val tempFolder = TemporaryFolder()
    private lateinit var dataStoreScope: CoroutineScope

    override fun before() {
        tempFolder.create()
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { File(tempFolder.root, "test.preferences_pb") },
        )
        container = object : AppContainer(
            context = context,
            clock = this@TestContainerRule.clock,
            zone = { this@TestContainerRule.zone },
            db = this@TestContainerRule.db,
            dataStore = dataStore,
            linkTitleFetcher = OfflineLinkTitleFetcher,
        ) {
            override val reminders: ReminderScheduling = this@TestContainerRule.reminders
        }
    }

    override fun after() {
        container.appScope.cancel()
        db.close()
        dataStoreScope.cancel()
        tempFolder.delete()
    }
}
