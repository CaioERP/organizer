package com.personalorganizer.data.reset

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.CategoryEntity
import com.personalorganizer.data.db.DayEntity
import com.personalorganizer.data.db.DebtEntity
import com.personalorganizer.data.db.EntryEntity
import com.personalorganizer.data.db.ImportantDateEntity
import com.personalorganizer.data.db.ItemTagEntity
import com.personalorganizer.data.db.LinkEntity
import com.personalorganizer.data.db.LinkStatus
import com.personalorganizer.data.db.ListEntity
import com.personalorganizer.data.db.ListItemEntity
import com.personalorganizer.data.db.NoteEntity
import com.personalorganizer.data.db.NotePhotoEntity
import com.personalorganizer.data.db.ReminderAction
import com.personalorganizer.data.db.ReminderEntity
import com.personalorganizer.data.db.ReminderLogEntity
import com.personalorganizer.data.db.StreakRecordEntity
import com.personalorganizer.data.db.TagEntity
import com.personalorganizer.data.db.TaggedType
import com.personalorganizer.data.db.TaskEntity
import com.personalorganizer.data.db.WatchItemEntity
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.domain.model.AnswerType
import com.personalorganizer.domain.reminders.Repeat
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.domain.watch.WatchStatus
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
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class DataResetTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.of(2026, 12, 23)
    private val clock = Clock.fixed(today.atTime(12, 0).atZone(sp).toInstant(), sp)

    private lateinit var db: AppDatabase
    private lateinit var dsScope: CoroutineScope
    private lateinit var settings: SettingsRepository
    private lateinit var photosDir: File
    private lateinit var reminders: FakeReminders
    private var widgetRefreshes = 0
    private lateinit var reset: DataReset

    private class FakeReminders : ReminderScheduling {
        var rescheduleCalls = 0
        val cancelledBrainIds = mutableListOf<Long>()
        override suspend fun rescheduleAll() {
            rescheduleCalls++
        }
        override fun canScheduleExact(): Boolean = true
        override fun registerExtraScheduler(block: suspend () -> Unit) {}
        override fun cancelBrainReminder(id: Long) {
            cancelledBrainIds += id
        }
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        settings = SettingsRepository(
            PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(tempFolder.newFolder(), "reset_test.preferences_pb") },
            ),
        )
        photosDir = tempFolder.newFolder("photos")
        reminders = FakeReminders()
        widgetRefreshes = 0
        reset = DataReset(
            db = db,
            photoStoreDir = photosDir,
            settings = settings,
            logicalDay = LogicalDay(clock) { sp },
            reminders = reminders,
            refreshWidgets = { widgetRefreshes++ },
        )
    }

    @After
    fun tearDown() {
        db.close()
        dsScope.cancel()
    }

    /** Preenche todas as tabelas do app, as fotos e os ajustes. */
    private suspend fun populate() {
        settings.completeOnboarding(today.minusDays(40))
        settings.setUserName("Caio")
        settings.setTheme(com.personalorganizer.data.settings.ThemeMode.DARK)
        settings.setLastUpdateCheckAt(1_234L)

        val categoryId = db.categories().insert(
            CategoryEntity(
                catalogKey = "humor",
                name = "Humor",
                emoji = "🙂",
                colorIndex = 0,
                prompt = "Como foi?",
                type = AnswerType.YES_NO,
                configJson = "{}",
                frequencyJson = "{}",
                sortOrder = 0,
                createdEpochDay = today.minusDays(40).toEpochDay(),
                archivedRangesJson = "[]",
            ),
        )
        db.entries().upsert(
            EntryEntity(today.toEpochDay(), categoryId, "{}", false, "{}", 1L),
        )
        db.days().upsert(DayEntity(today.toEpochDay(), 1L, false))
        db.streakRecords().upsert(StreakRecordEntity("check_in", 9))

        val noteId = db.notes().insert(
            NoteEntity(epochDay = today.toEpochDay(), title = "Nota", body = "corpo", createdAt = 1L, updatedAt = 1L),
        )
        db.notes().insertPhoto(NotePhotoEntity(noteId = noteId, fileName = "p1.jpg", width = 10, height = 10, sortOrder = 0))
        db.links().insert(
            LinkEntity(epochDay = today.toEpochDay(), url = "https://example.com", title = null, description = "", status = LinkStatus.TO_READ, createdAt = 1L, updatedAt = 1L),
        )
        val taskId = db.tasks().insert(
            TaskEntity(title = "Tarefa", note = null, important = false, createdAt = 1L, completedEpochDay = null, completedAt = null),
        )
        val tagId = db.tags().insert(TagEntity(name = "casa", nameKey = "casa"))
        db.tags().insertItemTag(ItemTagEntity(tagId, TaggedType.TASK, taskId))
        val reminderId = db.brainReminders().insert(
            ReminderEntity(
                title = "Lembrete",
                note = null,
                repeat = Repeat.ONCE,
                anchorEpochDay = today.toEpochDay(),
                minuteOfDay = 9 * 60,
                nextDueEpochDay = today.plusDays(1).toEpochDay(),
                createdAt = 1L,
            ),
        )
        db.brainReminders().insertLog(
            ReminderLogEntity(reminderId = reminderId, dueEpochDay = today.toEpochDay(), action = ReminderAction.DONE, actionEpochDay = today.toEpochDay(), at = 1L),
        )
        db.importantDates().insert(
            ImportantDateEntity(title = "Aniversário", month = 1, day = 2, year = null, note = null, alertDaysBeforeJson = "[]"),
        )
        val listId = db.lists().insertList(
            ListEntity(name = "Mercado", emoji = null, colorIndex = null, pinned = false, sortOrder = 0, createdAt = 1L),
        )
        db.lists().insertItem(ListItemEntity(listId = listId, text = "Leite", checked = false, sortOrder = 0))
        db.watchItems().insert(
            WatchItemEntity(title = "Filme", kind = WatchKind.MOVIE, status = WatchStatus.WANT, note = null, rating = null, addedEpochDay = today.toEpochDay(), finishedEpochDay = null),
        )
        db.debts().insert(
            DebtEntity(direction = DebtDirection.I_OWE, person = "Ana", personKey = "ana", amountCents = 1000, description = null, epochDay = today.toEpochDay(), paidEpochDay = null),
        )

        File(photosDir, "p1.jpg").writeBytes(byteArrayOf(1, 2, 3))
        File(photosDir, "p2.jpg").writeBytes(byteArrayOf(4))
    }

    private fun tableNames(): List<String> {
        val names = mutableListOf<String>()
        db.openHelper.readableDatabase.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
                "AND name NOT IN ('android_metadata', 'room_master_table')",
        ).use { c -> while (c.moveToNext()) names += c.getString(0) }
        return names
    }

    private fun rowCount(table: String): Long =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM `$table`").use { c ->
            c.moveToFirst()
            c.getLong(0)
        }

    @Test
    fun records_keepsCategoriesAndSettings_clearsEverythingElse() = runBlocking<Unit> {
        populate()
        assertTrue(tableNames().size >= 16, "o esquema deveria ter as tabelas do app: ${tableNames()}")

        reset.reset(ResetMode.RECORDS)

        for (table in tableNames()) {
            if (table == "categories") {
                assertEquals(1L, rowCount(table), "categories deve ser mantida")
            } else {
                assertEquals(0L, rowCount(table), "$table deveria estar vazia")
            }
        }
        assertEquals(emptyList(), photosDir.listFiles()?.toList().orEmpty())
        assertTrue(photosDir.isDirectory)

        val s = settings.settings.first()
        assertEquals(today, s.firstDay)
        assertTrue(s.onboardingDone)
        assertEquals("Caio", s.userName)
        assertEquals(com.personalorganizer.data.settings.ThemeMode.DARK, s.theme)
        assertEquals(1_234L, s.lastUpdateCheckAt)
    }

    @Test
    fun everything_clearsAllTablesPhotosAndSettings_butKeepsLastUpdateCheck() = runBlocking<Unit> {
        populate()

        reset.reset(ResetMode.EVERYTHING)

        for (table in tableNames()) {
            assertEquals(0L, rowCount(table), "$table deveria estar vazia")
        }
        assertEquals(emptyList(), photosDir.listFiles()?.toList().orEmpty())

        val s = settings.settings.first()
        assertFalse(s.onboardingDone)
        assertEquals(null, s.firstDay)
        assertEquals(null, s.userName)
        assertEquals(com.personalorganizer.data.settings.ThemeMode.SYSTEM, s.theme)
        assertEquals(1_234L, s.lastUpdateCheckAt)
    }

    @Test
    fun bothModes_rescheduleAndRefreshWidgetsExactlyOnce() = runBlocking<Unit> {
        for (mode in ResetMode.entries) {
            reminders.rescheduleCalls = 0
            widgetRefreshes = 0
            db.clearAllTables()
            populate()

            reset.reset(mode)

            assertEquals(1, reminders.rescheduleCalls, "rescheduleAll em $mode")
            assertEquals(1, widgetRefreshes, "refreshWidgets em $mode")
        }
    }

    @Test
    fun cancelsTheAlarmsOfDeletedReminders_beforeWipingThem() = runBlocking<Unit> {
        populate()
        val ids = db.brainReminders().getAll().map { it.id }
        assertEquals(1, ids.size)

        reset.reset(ResetMode.RECORDS)

        assertEquals(ids, reminders.cancelledBrainIds)
        assertNotNull(settings.settings.first().firstDay)
    }

    @Test
    fun aFailureInTheDatabase_leavesPhotosAndSettingsUntouched() = runBlocking<Unit> {
        populate()
        db.close()

        val failure = runCatching { reset.reset(ResetMode.EVERYTHING) }.exceptionOrNull()

        assertNotNull(failure)
        assertEquals(2, photosDir.listFiles()?.size)
        assertTrue(settings.settings.first().onboardingDone)
    }
}
