package com.personalorganizer.data.reset

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.reminders.NotificationHelper
import com.personalorganizer.core.reminders.ReminderChanges
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.backup.BackupArchive
import com.personalorganizer.data.backup.PendingRestore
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
import com.personalorganizer.data.media.MediaDirs
import com.personalorganizer.data.repo.BrainReminderRepository
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.domain.model.AnswerType
import com.personalorganizer.domain.reminders.Repeat
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.domain.watch.WatchStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
    private lateinit var filesDir: File
    private lateinit var databaseFile: File
    private lateinit var photosDir: File
    private lateinit var exerciseMediaDir: File
    private lateinit var progressPhotosDir: File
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
        filesDir = tempFolder.newFolder("files")
        databaseFile = File(tempFolder.newFolder("databases"), "organizer.db")
        photosDir = File(filesDir, MediaDirs.PHOTOS).apply { mkdirs() }
        exerciseMediaDir = File(filesDir, MediaDirs.EXERCISE_MEDIA).apply { mkdirs() }
        progressPhotosDir = File(filesDir, MediaDirs.PROGRESS_PHOTOS).apply { mkdirs() }
        reminders = FakeReminders()
        widgetRefreshes = 0
        reset = newReset()
    }

    private fun newReset(endWorkout: suspend () -> Unit = {}) = DataReset(
        db = db,
        filesDir = filesDir,
        databaseFile = databaseFile,
        settings = settings,
        logicalDay = LogicalDay(clock) { sp },
        reminders = reminders,
        reminderChanges = ReminderChanges(BrainReminderRepository(db, LogicalDay(clock) { sp }), reminders) {
            NotificationHelper.cancelBrainTimedNotification(ApplicationProvider.getApplicationContext(), it)
        },
        refreshWidgets = { widgetRefreshes++ },
        endWorkout = endWorkout,
    )

    @After
    fun tearDown() {
        db.close()
        dsScope.cancel()
    }

    private fun assertResetClearsPostedReminderNotifications(mode: ResetMode) = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        populate()
        NotificationHelper.showBrainTimedReminder(context, db.brainReminders().getAll().single())
        assertEquals(1, manager.allNotifications.size)

        reset.reset(mode)

        assertEquals(0, manager.allNotifications.size)
    }

    @Test
    fun reset_records_clearsPostedReminderNotifications() {
        assertResetClearsPostedReminderNotifications(ResetMode.RECORDS)
    }

    @Test
    fun reset_everything_clearsPostedReminderNotifications() {
        assertResetClearsPostedReminderNotifications(ResetMode.EVERYTHING)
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

        populateWorkouts()
    }

    private fun sql(statement: String) = db.openHelper.writableDatabase.execSQL(statement)

    /**
     * Exercício próprio com foto, exercício pronto escondido usado num treino montado, um treino feito e um em
     * andamento, medida e foto de progresso.
     */
    private fun populateWorkouts() {
        insertExercise(id = 1, catalogKey = null, mediaKind = "PHOTO", mediaValue = "own.jpg", archivedAt = null)
        insertExercise(id = 2, catalogKey = "supino", mediaKind = null, mediaValue = null, archivedAt = 5L)
        sql("INSERT INTO workouts (id, name, sortOrder, createdAt) VALUES (1, 'A', 0, 1)")
        insertItem(exerciseId = 1, position = 0)
        insertItem(exerciseId = 2, position = 1)
        insertSession(id = 1, endedAt = "2", exerciseId = 2)
        insertSession(id = 2, endedAt = "NULL", exerciseId = 1)
        sql("INSERT INTO body_measurements (epochDay, metric, value) VALUES (1, 'WEIGHT', 80000)")
        sql("INSERT INTO progress_photos (epochDay, fileName, createdAt) VALUES (1, 'body.jpg', 1)")

        File(exerciseMediaDir, "own.jpg").writeBytes(byteArrayOf(1))
        File(exerciseMediaDir, "import_orphan.tmp").writeBytes(byteArrayOf(2))
        File(progressPhotosDir, "body.jpg").writeBytes(byteArrayOf(3))
    }

    private fun insertExercise(
        id: Long,
        catalogKey: String?,
        mediaKind: String?,
        mediaValue: String?,
        archivedAt: Long?,
    ) {
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO exercises (id, catalogKey, name, muscle, type, equipment, loadStepGrams, note, " +
                "defaultRestSeconds, mediaKind, mediaValue, archivedAt, createdAt) " +
                "VALUES (?, ?, 'Ex', 'CHEST', 'LOAD_REPS', NULL, 2500, NULL, 90, ?, ?, ?, 1)",
            arrayOf<Any?>(id, catalogKey, mediaKind, mediaValue, archivedAt),
        )
    }

    private fun insertItem(exerciseId: Long, position: Int) = sql(
        "INSERT INTO workout_items (workoutId, exerciseId, position, sets, warmupSets, restSeconds, supersetWithNext) " +
            "VALUES (1, $exerciseId, $position, 3, 0, 90, 0)",
    )

    private fun insertSession(id: Long, endedAt: String, exerciseId: Long) {
        sql(
            "INSERT INTO workout_sessions (id, workoutId, name, epochDay, startedAt, endedAt, lastActivityAt) " +
                "VALUES ($id, 1, 'A', 1, 1, $endedAt, 1)",
        )
        sql(
            "INSERT INTO workout_session_exercises (id, sessionId, exerciseId, position, name, muscle, type, " +
                "restSeconds, supersetWithNext) VALUES ($id, $id, $exerciseId, 0, 'Ex', 'CHEST', 'LOAD_REPS', 90, 0)",
        )
        sql("INSERT INTO workout_sets (sessionExerciseId, position, warmup) VALUES ($id, 0, 0)")
    }

    private fun names(dir: File): List<String> = dir.listFiles().orEmpty().map { it.name }.sorted()

    private fun ids(table: String): List<Long> =
        db.openHelper.readableDatabase.query("SELECT id FROM `$table` ORDER BY id").use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }

    private fun assertNoForeignKeyViolations() {
        db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
    }

    /** Uma restauração confirmada, esperando o próximo início do processo. */
    private fun stageConfirmedRestore(): File {
        val staging = File(filesDir, PendingRestore.STAGING_DIR)
        for (dir in MediaDirs.ALL) File(staging, dir).mkdirs()
        File(staging, "${MediaDirs.PHOTOS}/old.jpg").writeBytes(byteArrayOf(9))
        File(staging, BackupArchive.DB_ENTRY).writeBytes(byteArrayOf(9))
        File(staging, PendingRestore.READY).writeBytes(ByteArray(0))
        return staging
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

        val kept = mapOf("categories" to 1L, "exercises" to 2L, "workouts" to 1L, "workout_items" to 2L)
        for (table in tableNames()) {
            assertEquals(kept[table] ?: 0L, rowCount(table), table)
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
    fun recordsKeepsExercisesAndWorkouts() = runBlocking<Unit> {
        populate()

        reset.reset(ResetMode.RECORDS)

        assertEquals(listOf(1L, 2L), ids("exercises"))
        assertEquals(listOf(1L), ids("workouts"))
        assertEquals(2L, rowCount("workout_items"))
        for (table in listOf(
            "workout_sessions", "workout_session_exercises", "workout_sets", "body_measurements", "progress_photos",
        )) {
            assertEquals(0L, rowCount(table), "$table deveria estar vazia")
        }
        assertEquals(listOf("own.jpg"), names(exerciseMediaDir))
        assertEquals(emptyList(), names(photosDir))
        assertEquals(emptyList(), names(progressPhotosDir))
        assertNoForeignKeyViolations()
    }

    @Test
    fun recordsRemovesOwnArchivedExercises() = runBlocking<Unit> {
        populate()
        insertExercise(id = 3, catalogKey = null, mediaKind = "VIDEO", mediaValue = "gone.mp4", archivedAt = 7L)
        insertItem(exerciseId = 3, position = 2)
        insertSession(id = 3, endedAt = "3", exerciseId = 3)
        File(exerciseMediaDir, "gone.mp4").writeBytes(byteArrayOf(1))

        reset.reset(ResetMode.RECORDS)

        assertEquals(listOf(1L, 2L), ids("exercises"))
        assertEquals(2L, rowCount("workout_items"))
        assertEquals(listOf("own.jpg"), names(exerciseMediaDir))
        assertNoForeignKeyViolations()
    }

    @Test
    fun everythingClearsWorkoutsAndAllMedia() = runBlocking<Unit> {
        populate()

        reset.reset(ResetMode.EVERYTHING)

        for (table in listOf(
            "exercises", "workouts", "workout_items", "workout_sessions", "workout_session_exercises",
            "workout_sets", "body_measurements", "progress_photos",
        )) {
            assertEquals(0L, rowCount(table), "$table deveria estar vazia")
        }
        for (dir in listOf(photosDir, exerciseMediaDir, progressPhotosDir)) {
            assertEquals(emptyList(), names(dir), dir.name)
        }
    }

    @Test
    fun endsTheWorkoutBeforeDeleting() = runBlocking<Unit> {
        for (mode in ResetMode.entries) {
            db.clearAllTables()
            populate()
            val sessionsAtCall = mutableListOf<Long>()

            newReset(endWorkout = { sessionsAtCall += rowCount("workout_sessions") }).reset(mode)

            assertEquals(listOf(2L), sessionsAtCall, "endWorkout em $mode")
        }
    }

    @Test
    fun aFailureEndingTheWorkout_doesNotStopTheReset() = runBlocking<Unit> {
        populate()

        newReset(endWorkout = { throw IllegalStateException("boom") }).reset(ResetMode.RECORDS)

        assertEquals(0L, rowCount("workout_sessions"))
        assertEquals(emptyList(), names(photosDir))
    }

    @Test
    fun aTimeoutEndingTheWorkout_doesNotStopTheReset() = runBlocking<Unit> {
        populate()

        newReset(endWorkout = { withTimeout(1) { awaitCancellation() } }).reset(ResetMode.RECORDS)

        assertEquals(0L, rowCount("workout_sessions"))
        assertEquals(emptyList(), names(photosDir))
    }

    @Test
    fun aStagedRestore_isDiscarded_soItDoesNotBringTheDataBack() = runBlocking<Unit> {
        for (mode in ResetMode.entries) {
            db.clearAllTables()
            populate()
            val staging = stageConfirmedRestore()

            reset.reset(mode)
            PendingRestore.applyIfPresent(filesDir, databaseFile)

            assertFalse(staging.exists(), "staging em $mode")
            assertFalse(databaseFile.exists(), "banco restaurado em $mode")
            assertEquals(emptyList(), names(photosDir))
            assertEquals(0L, rowCount("notes"))
        }
    }

    /** O aviso diz que os dados atuais foram mantidos: depois de apagar tudo, não vale mais. */
    @Test
    fun aNoticeOfAFailedRestoreGoesAwayOnlyWhenEverythingIsErased() = runBlocking<Unit> {
        for (mode in listOf(ResetMode.RECORDS, ResetMode.EVERYTHING)) {
            val staging = stageConfirmedRestore()
            // A que falhou e ainda não terminou de ser desfeita.
            File(staging, PendingRestore.READY).renameTo(File(staging, "FAILED"))

            reset.reset(mode)

            assertEquals(mode == ResetMode.RECORDS, PendingRestore.hasFailureToReport(filesDir), "aviso em $mode")
        }
    }

    @Test
    fun whenTheStagedRestoreCannotBeDiscarded_nothingIsDeleted() = runBlocking<Unit> {
        populate()
        // Um READY que não dá para apagar faz o descarte lançar.
        val ready = File(filesDir, "${PendingRestore.STAGING_DIR}/${PendingRestore.READY}")
        File(ready, "x").apply { parentFile!!.mkdirs() }.writeBytes(byteArrayOf(1))
        var ended = 0

        val failure = runCatching { newReset(endWorkout = { ended++ }).reset(ResetMode.EVERYTHING) }.exceptionOrNull()

        assertNotNull(failure)
        assertEquals(1L, rowCount("notes"))
        assertEquals(2L, rowCount("workout_sessions"))
        assertEquals(listOf("p1.jpg", "p2.jpg"), names(photosDir))
        assertEquals(emptyList(), reminders.cancelledBrainIds)
        assertEquals(0, ended)
        assertTrue(settings.settings.first().onboardingDone)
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
