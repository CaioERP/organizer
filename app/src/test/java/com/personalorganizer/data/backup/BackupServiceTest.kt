package com.personalorganizer.data.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.R
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.NoteEntity
import com.personalorganizer.data.db.NotePhotoEntity
import com.personalorganizer.data.db.createDatabaseAtVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class BackupServiceTest {
    private lateinit var env: BackupEnv

    @Before
    fun setUp() {
        env = BackupEnv(ApplicationProvider.getApplicationContext<Context>())
    }

    @After
    fun tearDown() = kotlinx.coroutines.runBlocking { env.shutdown() }

    @Test
    fun exportThenRestoreBringsEverythingBack() = runTest {
        val settings = env.openSettings()
        settings.setUserName("Caio")
        val seeded = env.seedData()
        val service = env.service()

        val out = ByteArrayOutputStream()
        service.exportTo(out)

        // apaga tudo
        env.closeDb()
        env.closeSettings()
        listOf("", "-journal", "-wal", "-shm").forEach { File(env.dbFile.path + it).delete() }
        env.photosDir.deleteRecursively()
        env.settingsFile.delete()

        val check = service.stageRestore(ByteArrayInputStream(out.toByteArray()))
        val ok = assertIs<RestoreCheck.Ok>(check)
        assertEquals(Instant.parse("2026-12-23T21:30:00Z"), ok.createdAt)
        assertEquals("0.9.1", ok.appVersion)
        assertFalse(File(env.stagingDir, "READY").exists())
        assertTrue(service.confirmStagedRestore())
        assertTrue(File(env.stagingDir, "READY").exists())

        PendingRestore.applyIfPresent(env.context.filesDir, env.dbFile)
        assertFalse(env.stagingDir.exists())

        env.openDb()
        assertEquals(listOf("Água"), env.db.categories().getAll().map { it.name })
        assertEquals(1, env.db.entries().getAll().size)
        assertEquals("Corpo da nota", env.db.notes().get(seeded.noteId)?.body)
        assertEquals(listOf("foto-1.jpg"), env.db.notes().photosFor(seeded.noteId).map { it.fileName })
        assertContentEquals(seeded.photoBytes, File(env.photosDir, "foto-1.jpg").readBytes())
        assertEquals("Caio", env.openSettings().settings.first().userName)
    }

    @Test
    fun exportNeverContainsTokenOrBackupPreferences() = runTest {
        env.openSettings().setUserName("Caio")
        File(env.settingsFile.parentFile, "secure.preferences_pb").writeBytes(byteArrayOf(7))
        File(env.settingsFile.parentFile, "backup.preferences_pb").writeBytes(byteArrayOf(8))
        File(env.photosDir.apply { mkdirs() }, "import_123.tmp").writeBytes(byteArrayOf(1))
        File(env.photosDir, "ok.jpg").writeBytes(byteArrayOf(2))
        File(env.photosDir, "sub").mkdirs()
        val noteId = env.db.notes().insert(NoteEntity(epochDay = 1L, title = "n", body = "", createdAt = 1L, updatedAt = 1L))
        env.db.notes().insertPhoto(NotePhotoEntity(noteId = noteId, fileName = "ok.jpg", width = 1, height = 1, sortOrder = 0))

        val out = ByteArrayOutputStream()
        env.service().exportTo(out)

        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            generateSequence { zip.nextEntry }.forEach { names += it.name }
        }
        assertEquals(
            setOf("manifest.json", "organizer.db", "datastore/settings.preferences_pb", "photos/ok.jpg"),
            names.toSet(),
        )
    }

    @Test
    fun stageRestoreRefusesTraversalAndLeavesCurrentDataAlone() = runTest {
        val seeded = env.seedData()
        val before = env.photosDir.listFiles().orEmpty().map { it.name }
        val zip = env.zipOf(
            "manifest.json" to env.manifestJson(),
            "organizer.db" to byteArrayOf(1),
            "photos/../../databases/organizer.db" to byteArrayOf(1),
        )

        val check = env.service().stageRestore(ByteArrayInputStream(zip))

        assertEquals(RestoreCheck.NotABackup, check)
        assertFalse(env.stagingDir.exists())
        assertEquals(before, env.photosDir.listFiles().orEmpty().map { it.name })
        assertEquals(1, env.db.categories().getAll().size)
        assertNotNull(env.db.notes().get(seeded.noteId))
    }

    @Test
    fun stageRestoreRecognisesAnotherVersionByManifest() = runTest {
        val dbFile = env.buildValidDatabaseFile()
        val zip = env.zipOf(
            "manifest.json" to env.manifestJson(dbVersion = BACKUP_DB_VERSION + 1),
            "organizer.db" to dbFile.readBytes(),
        )
        assertEquals(RestoreCheck.NewerVersion, env.service().stageRestore(ByteArrayInputStream(zip)))
        assertFalse(File(env.stagingDir, "READY").exists())
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun stageRestoreRecognisesNewerVersionByUserVersion() = runTest {
        val dbFile = env.buildValidDatabaseFile(userVersion = BACKUP_DB_VERSION + 1)
        val zip = env.zipOf(
            "manifest.json" to env.manifestJson(),
            "organizer.db" to dbFile.readBytes(),
        )
        assertEquals(RestoreCheck.NewerVersion, env.service().stageRestore(ByteArrayInputStream(zip)))
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun stageRestoreRefusesRandomBytesAsDatabase() = runTest {
        val zip = env.zipOf(
            "manifest.json" to env.manifestJson(),
            "organizer.db" to kotlin.random.Random(7).nextBytes(4096),
        )
        assertEquals(RestoreCheck.Corrupted, env.service().stageRestore(ByteArrayInputStream(zip)))
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun stageRestoreRefusesTruncatedDatabase() = runTest {
        env.seedData()
        val out = ByteArrayOutputStream()
        env.service().exportTo(out)
        val db = ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            generateSequence { zip.nextEntry }.first { it.name == "organizer.db" }
                .let { zip.readBytes() }
        }
        val truncated = db.copyOf(db.size - 700)
        val zip = env.zipOf(
            "manifest.json" to env.manifestJson(),
            "organizer.db" to truncated,
        )
        assertEquals(RestoreCheck.Corrupted, env.service().stageRestore(ByteArrayInputStream(zip)))
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun stageRestoreRefusesDatabaseWithoutRoomTable() = runTest {
        val dbFile = env.buildValidDatabaseFile(withRoomTable = false)
        val zip = env.zipOf(
            "manifest.json" to env.manifestJson(),
            "organizer.db" to dbFile.readBytes(),
        )
        assertEquals(RestoreCheck.Corrupted, env.service().stageRestore(ByteArrayInputStream(zip)))
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun stageRestoreRefusesFileThatIsNotAZip() = runTest {
        assertEquals(
            RestoreCheck.NotABackup,
            env.service().stageRestore(ByteArrayInputStream("olá".toByteArray())),
        )
    }

    @Test
    fun createFallsBackToInternalFolderWhenNoPermissionAndKeepsThree() = runTest {
        val service = env.service()
        env.prefs.setFolder("content://tree/backups")
        env.folder.access = false

        repeat(5) {
            assertTrue(service.create())
            env.clock.now = env.clock.now.plusSeconds(120)
        }

        val kept = env.internalBackups.listFiles().orEmpty().map { it.name }.sorted()
        assertEquals(3, kept.size)
        assertTrue(kept.all { it.startsWith("organizer-backup-") && it.endsWith(".zip") })
        assertTrue(env.folder.files.isEmpty())
        assertEquals(kept.last(), service.latestInternalBackup()?.name)
    }

    @Test
    fun createWritesToTheChosenFolderWhenItHasPermission() = runTest {
        env.prefs.setFolder("content://tree/backups")
        val service = env.service()

        assertTrue(service.create())

        assertEquals(listOf("organizer-backup-2026-12-23-2130.zip"), env.folder.files.keys.toList())
        assertNull(service.latestInternalBackup())
    }

    @Test
    fun createFallsBackToInternalWhenTheFolderFails() = runTest {
        env.prefs.setFolder("content://tree/backups")
        env.folder.failOnCreate = true
        val service = env.service()

        assertTrue(service.create())
        assertNotNull(service.latestInternalBackup())
    }

    @Test
    fun createReturnsFalseAndDoesNotThrowWhenNothingCanBeWritten() = runTest {
        // filesDir/backups é um arquivo comum: não dá para criar a pasta
        env.internalBackups.parentFile?.mkdirs()
        env.internalBackups.writeText("bloqueado")
        val service = env.service()

        assertFalse(service.create())
    }

    @Test
    fun latestInternalBackupCanBeStagedAgain() = runTest {
        env.seedData()
        val service = env.service()
        assertTrue(service.create())
        val latest = assertNotNull(service.latestInternalBackup())

        assertIs<RestoreCheck.Ok>(service.stageRestore(latest))
        assertTrue(service.confirmStagedRestore())
        assertTrue(File(env.stagingDir, "READY").exists())
    }

    @Test
    fun unconfirmedStagingIsDiscardedOnNextStart() = runTest {
        env.seedData()
        val service = env.service()
        val out = ByteArrayOutputStream()
        service.exportTo(out)
        assertIs<RestoreCheck.Ok>(service.stageRestore(ByteArrayInputStream(out.toByteArray())))
        env.closeDb()
        val before = env.dbFile.readBytes()

        PendingRestore.applyIfPresent(env.context.filesDir, env.dbFile)

        assertFalse(env.stagingDir.exists())
        assertTrue(before.contentEquals(env.dbFile.readBytes()))
    }

    @Test
    fun confirmWithoutStagingReturnsFalse() = runTest {
        assertFalse(env.service().confirmStagedRestore())
    }

    @Test
    fun discardStagedRestoreRemovesTheStaging() = runTest {
        env.seedData()
        val service = env.service()
        val out = ByteArrayOutputStream()
        service.exportTo(out)
        assertIs<RestoreCheck.Ok>(service.stageRestore(ByteArrayInputStream(out.toByteArray())))

        service.discardStagedRestore()

        assertFalse(env.stagingDir.exists())
    }

    /**
     * Confirma uma restauração e a aplica com o banco e todas as renomeações seguintes falhando: as pastas ficam
     * trocadas e os arquivos do usuário só existem nos `.bak`.
     */
    private suspend fun halfApplyARestore(service: BackupService) {
        env.seedData()
        val out = ByteArrayOutputStream()
        service.exportTo(out)
        env.photosDir.deleteRecursively()
        currentMedia.forEach { File(env.context.filesDir, it).apply { parentFile?.mkdirs() }.writeBytes(byteArrayOf(2)) }
        assertIs<RestoreCheck.Ok>(service.stageRestore(ByteArrayInputStream(out.toByteArray())))
        assertTrue(service.confirmStagedRestore())
        env.closeDb()

        var broken = false
        PendingRestore.applyIfPresent(env.context.filesDir, env.dbFile, rename = { source, target ->
            if (target == env.dbFile) broken = true
            if (broken && target.name != "FAILED") throw java.io.IOException("rename")
            replaceFile(source, target)
        })
        assertTrue(File(env.context.filesDir, "photos.bak/atual.jpg").exists())
    }

    private val currentMedia = listOf("photos/atual.jpg", "exercise_media/atual.mp4", "progress_photos/atual.jpg")

    private fun assertCurrentMediaSurvivesARestart() {
        PendingRestore.applyIfPresent(env.context.filesDir, env.dbFile)

        assertFalse(env.stagingDir.exists())
        currentMedia.forEach { assertTrue(File(env.context.filesDir, it).isFile, it) }
        assertEquals(listOf("atual.jpg"), env.photosDir.list().orEmpty().toList())
    }

    @Test
    fun aRefusedFileAfterAHalfAppliedRestoreKeepsTheCurrentMedia() = runTest {
        val service = env.service()
        halfApplyARestore(service)

        assertEquals(RestoreCheck.NotABackup, service.stageRestore(ByteArrayInputStream("olá".toByteArray())))

        assertCurrentMediaSurvivesARestart()
    }

    @Test
    fun cancellingAfterAHalfAppliedRestoreKeepsTheCurrentMedia() = runTest {
        val service = env.service()
        halfApplyARestore(service)

        service.discardStagedRestore()

        assertCurrentMediaSurvivesARestart()
    }

    @Test
    fun theSafetyCopyAfterAHalfAppliedRestoreHasTheCurrentMedia() = runTest {
        halfApplyARestore(env.service())
        env.openDb() // o app abriu com o banco antigo, e os arquivos dele ainda estão nos .bak
        env.db.openHelper.writableDatabase.execSQL("UPDATE note_photos SET fileName = 'atual.jpg'")
        env.addExercise("VIDEO", "atual.mp4")
        env.addProgressPhoto("atual.jpg")

        assertTrue(env.service().create())

        val zip = File(env.internalBackups, internalNames().single())
        ZipInputStream(zip.inputStream()).use { input ->
            val media = generateSequence { input.nextEntry }
                .filter { it.name in currentMedia }
                .associate { it.name to input.readBytes().toList() }
            assertEquals(currentMedia.associateWith { listOf<Byte>(2) }, media)
        }
    }

    @Test
    fun theSafetyCopyIsRefusedWhenThePendingRestoreCannotBeDiscarded() = runTest {
        env.seedData()
        // Um READY que não dá para apagar: uma pasta com um arquivo dentro.
        env.writeFile(File(env.stagingDir, "READY"), "preso", 1)

        assertFalse(env.service().create())

        assertTrue(internalNames().isEmpty(), internalNames().toString())
        assertTrue(env.folder.files.isEmpty())
    }

    /** Uma volta que continua sem poder terminar: a marca da pasta trocada não sai. */
    private fun blockTheRollback() {
        val mark = File(env.stagingDir, "PHOTOS_DONE")
        mark.delete()
        env.writeFile(mark, "preso", 1)
    }

    /** O app abriu com o banco antigo, e os arquivos que ele cita ainda estão nos `.bak`. */
    private suspend fun openAfterAHalfAppliedRestore() {
        halfApplyARestore(env.service())
        env.openDb()
        env.db.openHelper.writableDatabase.execSQL("UPDATE note_photos SET fileName = 'atual.jpg'")
    }

    @Test
    fun exportFinishesAFailedRollbackBeforeCopying() = runTest {
        openAfterAHalfAppliedRestore()

        val out = ByteArrayOutputStream()
        env.service().exportTo(out)

        assertTrue("photos/atual.jpg" in zipNames(out.toByteArray()), zipNames(out.toByteArray()).toString())
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun exportAndTheWeeklyBackupRefuseAnIncompleteCopy() = runTest {
        openAfterAHalfAppliedRestore()
        blockTheRollback()
        enableAuto()

        val out = ByteArrayOutputStream()
        assertFailsWith<java.io.IOException> { env.service().exportTo(out) }
        assertEquals(0, out.size())
        assertIs<AutoBackupResult.Failed>(env.service().runAutoBackupIfDue())
        assertTrue(env.folder.files.isEmpty())
        assertTrue(File(env.context.filesDir, "photos.bak/atual.jpg").exists())
    }

    /** Uma restauração só confirmada, ainda não aplicada, continua esperando o próximo início. */
    @Test
    fun exportKeepsARestoreThatIsStillPending() = runTest {
        env.seedData()
        val service = env.service()
        val out = ByteArrayOutputStream()
        service.exportTo(out)
        assertIs<RestoreCheck.Ok>(service.stageRestore(ByteArrayInputStream(out.toByteArray())))
        assertTrue(service.confirmStagedRestore())

        service.exportTo(ByteArrayOutputStream())

        assertTrue(File(env.stagingDir, "READY").exists())
    }

    @Test
    fun stagingAndDiscardingDoNotOverlap() = kotlinx.coroutines.runBlocking {
        env.seedData()
        val service = env.service()
        val out = ByteArrayOutputStream()
        service.exportTo(out)
        val reading = CountDownLatch(1)
        val release = CountDownLatch(1)
        val slow = object : FilterInputStream(ByteArrayInputStream(out.toByteArray())) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                reading.countDown()
                release.await(10, TimeUnit.SECONDS)
                return super.read(b, off, len)
            }
        }
        val staging = async(Dispatchers.IO) { service.stageRestore(slow) }
        assertTrue(reading.await(10, TimeUnit.SECONDS))

        val discarding = async(Dispatchers.IO) { service.discardStagedRestore() }
        val discardedMidway = withTimeoutOrNull(500) { discarding.await() } != null
        release.countDown()

        assertFalse(discardedMidway, "o descarte não esperou a preparação")
        assertIs<RestoreCheck.Ok>(staging.await())
        discarding.await()
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun manifestDbVersionMatchesTheOpenDatabase() {
        assertEquals(BACKUP_DB_VERSION, env.db.openHelper.readableDatabase.version)
    }

    @Test
    fun exportOnlyIncludesPhotosReferencedByTheSnapshot() = runTest {
        val seeded = env.seedData()
        File(env.photosDir, "orfa.jpg").writeBytes(byteArrayOf(9))
        val referencedButGone = seeded.noteId
        env.db.notes().insertPhoto(
            NotePhotoEntity(noteId = referencedButGone, fileName = "sumiu.jpg", width = 1, height = 1, sortOrder = 1),
        )

        val out = ByteArrayOutputStream()
        env.service().exportTo(out)

        val names = zipNames(out.toByteArray())
        assertEquals(setOf("manifest.json", "organizer.db", "photos/foto-1.jpg"), names.toSet())
        // o backup gerado pelo próprio app continua passando na validação (inclusive photoCount)
        assertIs<RestoreCheck.Ok>(env.service().stageRestore(ByteArrayInputStream(out.toByteArray())))
    }

    private fun zipNames(bytes: ByteArray): List<String> {
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip -> generateSequence { zip.nextEntry }.forEach { names += it.name } }
        return names
    }

    private fun backupZip(
        db: File = env.buildValidDatabaseFile(),
        manifest: ByteArray = env.manifestJson(),
        vararg extra: Pair<String, ByteArray>,
    ) = env.zipOf("manifest.json" to manifest, "organizer.db" to db.readBytes(), *extra)

    @Test
    fun stageRestoreRefusesManifestDbVersionZero() = runTest {
        val zip = backupZip(manifest = env.manifestJson(dbVersion = 0))
        assertEquals(RestoreCheck.NotABackup, env.service().stageRestore(ByteArrayInputStream(zip)))
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun stageRestoreRefusesUserVersionZero() = runTest {
        val zip = backupZip(db = env.buildValidDatabaseFile(userVersion = 0))
        assertEquals(RestoreCheck.Corrupted, env.service().stageRestore(ByteArrayInputStream(zip)))
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun stageRestoreRefusesAnotherIdentityHash() = runTest {
        val zip = backupZip(db = env.buildValidDatabaseFile(identityHash = "0123456789abcdef0123456789abcdef"))
        assertEquals(RestoreCheck.Corrupted, env.service().stageRestore(ByteArrayInputStream(zip)))
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun stageRestoreRefusesRoomTableWithoutIdentityRow() = runTest {
        val zip = backupZip(db = env.buildValidDatabaseFile(identityHash = null))
        assertEquals(RestoreCheck.Corrupted, env.service().stageRestore(ByteArrayInputStream(zip)))
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun stageRestoreAcceptsAHandmadeDatabaseWithTheRightHash() = runTest {
        val zip = backupZip()
        assertIs<RestoreCheck.Ok>(env.service().stageRestore(ByteArrayInputStream(zip)))
    }

    @Test
    fun stageRestoreRefusesUnparsableSettings() = runTest {
        val zip = backupZip(extra = arrayOf("datastore/settings.preferences_pb" to byteArrayOf(0x0A, 0x7F, 1)))
        assertEquals(RestoreCheck.Corrupted, env.service().stageRestore(ByteArrayInputStream(zip)))
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun stageRestoreRefusesSettingsOverOneMegabyte() = runTest {
        val zip = backupZip(extra = arrayOf("datastore/settings.preferences_pb" to ByteArray(1024 * 1024 + 1)))
        assertEquals(RestoreCheck.NotABackup, env.service().stageRestore(ByteArrayInputStream(zip)))
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun stageRestoreRefusesPhotoCountThatDoesNotMatchTheManifest() = runTest {
        val zip = backupZip(manifest = env.manifestJson(photoCount = 2), extra = arrayOf("photos/a.jpg" to byteArrayOf(1)))
        assertEquals(RestoreCheck.Corrupted, env.service().stageRestore(ByteArrayInputStream(zip)))
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun stageRestoreAcceptsMatchingPhotoCount() = runTest {
        val zip = backupZip(manifest = env.manifestJson(photoCount = 1), extra = arrayOf("photos/a.jpg" to byteArrayOf(1)))
        assertIs<RestoreCheck.Ok>(env.service().stageRestore(ByteArrayInputStream(zip)))
    }

    @Test
    fun roomIdentityHashConstantMatchesTheOpenDatabase() {
        val hash = env.db.openHelper.readableDatabase
            .query("SELECT identity_hash FROM room_master_table WHERE id = 42")
            .use { it.moveToFirst(); it.getString(0) }
        assertEquals(ROOM_IDENTITY_HASHES.getValue(BACKUP_DB_VERSION), hash)
    }

    @Test
    fun aFailingPruneDoesNotLoseTheBackupJustWritten() = runTest {
        env.prefs.setFolder("content://tree/backups")
        env.folder.failOnList = true
        val service = env.service()

        assertTrue(service.create())

        assertEquals(setOf("organizer-backup-2026-12-23-2130.zip"), env.folder.files.keys)
        assertNull(service.latestInternalBackup())
    }

    @Test
    fun internalBackupInTheSameMinuteReplacesTheOldOneAndKeepsIt() = runTest {
        val service = env.service()
        assertTrue(service.create())
        assertTrue(service.create())

        assertEquals(1, env.internalBackups.listFiles().orEmpty().count { it.name.endsWith(".zip") })
        assertEquals(emptyList(), env.internalBackups.listFiles().orEmpty().filter { it.name.endsWith(".tmp") })
    }

    @Test
    fun forcedAutoBackupIgnoresTheSevenDayInterval() = runTest {
        enableAuto(lastAt = env.clock.millis() - 60_000L)
        assertEquals(AutoBackupResult.Skipped, env.service().runAutoBackupIfDue())
        assertTrue(env.folder.files.isEmpty())

        assertIs<AutoBackupResult.Done>(env.service().runAutoBackupIfDue(force = true))
        assertEquals(1, env.folder.files.size)
    }

    private suspend fun enableAuto(lastAt: Long? = null) {
        env.prefs.setFolder("content://tree/backups")
        env.prefs.setAutoEnabled(true)
        if (lastAt != null) env.prefs.recordAutoSuccess(lastAt)
    }

    @Test
    fun autoBackupIsSkippedWhenDisabled() = runTest {
        env.prefs.setFolder("content://tree/backups")
        assertEquals(AutoBackupResult.Skipped, env.service().runAutoBackupIfDue())
        assertTrue(env.folder.files.isEmpty())
    }

    @Test
    fun autoBackupIsSkippedWhenNotDue() = runTest {
        enableAuto(lastAt = env.clock.millis() - 6L * 24 * 60 * 60 * 1000)
        assertEquals(AutoBackupResult.Skipped, env.service().runAutoBackupIfDue())
        assertTrue(env.folder.files.isEmpty())
    }

    @Test
    fun autoBackupWritesToTheFolderAndRecordsTheTime() = runTest {
        enableAuto()
        val result = env.service().runAutoBackupIfDue()

        assertEquals(AutoBackupResult.Done("organizer-backup-2026-12-23-2130.zip"), result)
        assertEquals(setOf("organizer-backup-2026-12-23-2130.zip"), env.folder.files.keys)
        val state = env.prefs.snapshot()
        assertEquals(env.clock.millis(), state.lastAutoBackupAt)
        assertNull(state.lastAutoBackupError)
        // o arquivo gravado é um backup válido
        assertIs<RestoreCheck.Ok>(
            env.service().stageRestore(ByteArrayInputStream(env.folder.files.getValue("organizer-backup-2026-12-23-2130.zip"))),
        )
    }

    @Test
    fun autoBackupKeepsOnlyTheFiveNewestInTheFolder() = runTest {
        enableAuto()
        (1..6).forEach { env.folder.files["organizer-backup-2026-11-0$it-0900.zip"] = byteArrayOf(1) }
        env.folder.files["foto.zip"] = byteArrayOf(2)

        assertIs<AutoBackupResult.Done>(env.service().runAutoBackupIfDue())

        // 6 antigos + 1 novo = 7 válidos; sobram os 5 mais novos. O arquivo estranho não é tocado.
        assertEquals(
            setOf(
                "organizer-backup-2026-11-03-0900.zip",
                "organizer-backup-2026-11-04-0900.zip",
                "organizer-backup-2026-11-05-0900.zip",
                "organizer-backup-2026-11-06-0900.zip",
                "organizer-backup-2026-12-23-2130.zip",
                "foto.zip",
            ),
            env.folder.files.keys,
        )
    }

    @Test
    fun autoBackupWithRevokedPermissionFailsWithoutThrowingAndRecordsTheError() = runTest {
        enableAuto()
        env.folder.access = false

        val result = env.service().runAutoBackupIfDue()

        val failed = assertIs<AutoBackupResult.Failed>(result)
        assertEquals("Sem acesso à pasta. Escolha de novo.", failed.reason)
        val state = env.prefs.snapshot()
        assertEquals(failed.reason, state.lastAutoBackupError)
        assertNull(state.lastAutoBackupAt)
    }

    @Test
    fun autoBackupFailureWhileWritingRecordsTheErrorAndKeepsLastSuccess() = runTest {
        val last = env.clock.millis() - 8L * 24 * 60 * 60 * 1000
        enableAuto(lastAt = last)
        env.folder.failOnCreate = true

        assertIs<AutoBackupResult.Failed>(env.service().runAutoBackupIfDue())

        val state = env.prefs.snapshot()
        assertEquals(last, state.lastAutoBackupAt)
        assertNotNull(state.lastAutoBackupError)
    }

    /** Banco da versão 1 como o app publicado o criaria, com um hábito, um registro e uma nota com foto. */
    private fun version1Database(): File {
        val file = File(env.context.cacheDir, "v1-${System.nanoTime()}.db")
        createDatabaseAtVersion(file, 1) { db ->
            db.execSQL(
                "INSERT INTO categories VALUES (7, 'agua', 'Água antiga', '💧', 1, 'Quanto?', 'NUMBER', '{}', " +
                    "'{\"t\":\"daily\"}', 0, 20000, '[]')",
            )
            db.execSQL("INSERT INTO entries VALUES (20001, 7, '3', 0, '{}', 1)")
            db.execSQL("INSERT INTO notes VALUES (3, 20001, 'Ideia', 'Nota antiga', 1, 2)")
            db.execSQL("INSERT INTO note_photos VALUES (4, 3, 'foto-v1.jpg', 10, 20, 0)")
        }
        return file
    }

    @Test
    fun restoresAVersion1BackupEndToEnd() = runTest {
        env.seedData() // dados atuais, na versão 2, que a restauração substitui
        val photo = byteArrayOf(9, 9, 9)
        // Manifest como a versão 0.10 gravava: sem as contagens de treino.
        val manifest = """{"format":1,"appVersion":"0.10.0","dbVersion":1,"createdAt":"2026-12-01T10:00:00Z","photoCount":1}"""
        val zip = env.zipOf(
            "organizer.db" to version1Database().readBytes(),
            "photos/foto-v1.jpg" to photo,
            "manifest.json" to manifest.toByteArray(),
        )
        val service = env.service()

        assertIs<RestoreCheck.Ok>(service.stageRestore(ByteArrayInputStream(zip)))
        assertTrue(service.confirmStagedRestore())
        env.closeDb()
        PendingRestore.applyIfPresent(env.context.filesDir, env.dbFile)

        val db = AppDatabase.build(env.context) // o mesmo construtor do app: migra de 1 para 2
        try {
            assertEquals(listOf("Água antiga"), db.categories().getAll().map { it.name })
            assertEquals(listOf("3"), db.entries().getAll().map { it.valueJson })
            assertEquals("Nota antiga", db.notes().get(3)?.body)
            assertEquals(listOf("foto-v1.jpg"), db.notes().photosFor(3).map { it.fileName })
            assertEquals(2, db.openHelper.readableDatabase.version)
            db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM exercises").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        } finally {
            db.close()
        }
        assertContentEquals(photo, File(env.photosDir, "foto-v1.jpg").readBytes())
    }

    private suspend fun stage(manifestVersion: Int, userVersion: Int, hashVersion: Int): RestoreCheck {
        val db = env.buildValidDatabaseFile(
            userVersion = userVersion,
            identityHash = ROOM_IDENTITY_HASHES.getValue(hashVersion),
        )
        val zip = env.zipOf(
            "manifest.json" to env.manifestJson(dbVersion = manifestVersion),
            "organizer.db" to db.readBytes(),
        )
        return env.service().stageRestore(ByteArrayInputStream(zip))
    }

    @Test
    fun acceptsAVersion1BackupAndCreatesTheThreeMediaFolders() = runTest {
        assertIs<RestoreCheck.Ok>(stage(manifestVersion = 1, userVersion = 1, hashVersion = 1))
        listOf("photos", "exercise_media", "progress_photos").forEach {
            assertTrue(File(env.stagingDir, it).isDirectory, it)
        }
    }

    @Test
    fun rejectsAVersion1BackupWithTheVersion2Hash() = runTest {
        assertEquals(RestoreCheck.Corrupted, stage(manifestVersion = 1, userVersion = 1, hashVersion = 2))
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun rejectsAVersion2BackupWithTheVersion1Hash() = runTest {
        assertEquals(RestoreCheck.Corrupted, stage(manifestVersion = 2, userVersion = 2, hashVersion = 1))
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun rejectsAManifestThatDisagreesWithTheDatabaseVersion() = runTest {
        assertEquals(RestoreCheck.Corrupted, stage(manifestVersion = 1, userVersion = 2, hashVersion = 2))
        assertEquals(RestoreCheck.Corrupted, stage(manifestVersion = 1, userVersion = 2, hashVersion = 1))
        assertEquals(RestoreCheck.Corrupted, stage(manifestVersion = 2, userVersion = 1, hashVersion = 1))
        assertEquals(RestoreCheck.Corrupted, stage(manifestVersion = 2, userVersion = 1, hashVersion = 2))
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun recognisesVersion3AsNewerAndVersion0AsNotABackup() = runTest {
        assertEquals(RestoreCheck.NewerVersion, stage(manifestVersion = 3, userVersion = 2, hashVersion = 2))
        assertEquals(RestoreCheck.NotABackup, stage(manifestVersion = 0, userVersion = 1, hashVersion = 1))
    }

    private fun entryNames(zip: ByteArray): List<String> = buildList {
        ZipInputStream(ByteArrayInputStream(zip)).use { input ->
            generateSequence { input.nextEntry }.forEach { add(it.name) }
        }
    }

    @Test
    fun exportsOnlyMediaTheDatabaseMentions() = runTest {
        env.writeFile(env.exerciseMediaDir, "foto.jpg", 1)
        env.writeFile(env.exerciseMediaDir, "video.mp4", 2, 3)
        env.writeFile(env.exerciseMediaDir, "link.jpg", 4)
        env.writeFile(env.exerciseMediaDir, "orfao.mp4", 5)
        env.writeFile(env.progressPhotosDir, "corpo.jpg", 6)
        env.writeFile(env.progressPhotosDir, "orfa.jpg", 7)
        env.writeFile(env.photosDir, "orfa.jpg", 8)
        env.addExercise("PHOTO", "foto.jpg")
        env.addExercise("VIDEO", "video.mp4")
        env.addExercise("VIDEO", "video.mp4") // o mesmo arquivo em dois exercícios entra uma vez só
        env.addExercise("LINK", "link.jpg")
        env.addExercise("LINK", "https://exemplo.com.br/supino")
        env.addExercise(null, null)
        env.addExercise("PHOTO", "../datastore/secure.preferences_pb")
        env.addProgressPhoto("corpo.jpg")

        val out = ByteArrayOutputStream()
        env.service().exportTo(out)

        assertEquals(
            listOf(
                "organizer.db",
                "exercise_media/foto.jpg",
                "exercise_media/video.mp4",
                "progress_photos/corpo.jpg",
                "manifest.json",
            ),
            entryNames(out.toByteArray()),
        )
        assertIs<RestoreCheck.Ok>(env.service().stageRestore(ByteArrayInputStream(out.toByteArray())))
        assertContentEquals(byteArrayOf(2, 3), File(env.stagingDir, "exercise_media/video.mp4").readBytes())
        assertContentEquals(byteArrayOf(6), File(env.stagingDir, "progress_photos/corpo.jpg").readBytes())
    }

    private fun addVideo() {
        env.writeFile(env.exerciseMediaDir, "video.mp4", 1)
        env.addExercise("VIDEO", "video.mp4")
    }

    private fun backupNames(vararg days: Int): List<String> =
        days.map { "organizer-backup-2026-12-0$it-0900.zip" }

    private val justWritten = "organizer-backup-2026-12-23-2130.zip"

    private fun internalNames(): Set<String> = env.internalBackups.list().orEmpty().toSet()

    private suspend fun backupToFolderWith(old: List<String>): Set<String> {
        env.prefs.setFolder("content://tree/backups")
        env.folder.files.clear()
        old.forEach { env.folder.files[it] = byteArrayOf(1) }
        assertTrue(env.service().create())
        return env.folder.files.keys.toSet()
    }

    private suspend fun backupInternallyWith(old: List<String>): Set<String> {
        env.internalBackups.deleteRecursively()
        old.forEach { env.writeFile(env.internalBackups, it, 1) }
        assertTrue(env.service().create())
        return internalNames()
    }

    @Test
    fun keepsFiveCopiesAndThreeInternalWithoutVideos() = runTest {
        val old = backupNames(1, 2, 3, 4, 5, 6)
        env.writeFile(env.exerciseMediaDir, "foto.jpg", 1)
        env.addExercise("PHOTO", "foto.jpg")
        env.addExercise("VIDEO", "sumiu.mp4") // sem o arquivo, não há vídeo no backup

        assertEquals(backupNames(1, 2).toSet() + justWritten, backupInternallyWith(backupNames(1, 2)))
        assertEquals(backupNames(5, 6).toSet() + justWritten, backupInternallyWith(old))
        assertEquals(backupNames(3, 4, 5, 6).toSet() + justWritten, backupToFolderWith(old))
    }

    @Test
    fun keepsFewerCopiesWhenThereAreVideos() = runTest {
        val old = backupNames(1, 2, 3, 4, 5, 6)
        addVideo()

        assertEquals(setOf(justWritten), backupInternallyWith(old))
        assertEquals(setOf("organizer-backup-2026-12-06-0900.zip", justWritten), backupToFolderWith(old))
    }

    @Test
    fun theWeeklyBackupAlsoKeepsTwoCopiesWhenThereAreVideos() = runTest {
        addVideo()
        enableAuto()
        backupNames(1, 2, 3).forEach { env.folder.files[it] = byteArrayOf(1) }

        assertIs<AutoBackupResult.Done>(env.service().runAutoBackupIfDue())

        assertEquals(setOf("organizer-backup-2026-12-03-0900.zip", justWritten), env.folder.files.keys)
    }

    /** O relógio ou o fuso voltou: há cópias com nome "mais novo". A que acabou de ser gravada não pode sair. */
    @Test
    fun pruningNeverDeletesTheBackupJustWritten() = runTest {
        val future = listOf("organizer-backup-2027-01-01-0900.zip", "organizer-backup-2027-01-02-0900.zip")
        addVideo()

        assertEquals(setOf(justWritten), backupInternallyWith(future))
        assertEquals(setOf(future[1], justWritten), backupToFolderWith(future))
    }

    /** Um processo morto no meio da escrita deixa o `.tmp`, que pode ter quase 2 GB. */
    @Test
    fun theInternalCopyRemovesLeftoverTemporaryFilesBeforeWriting() = runTest {
        env.internalBackups.mkdirs()
        val leftover = File(env.internalBackups, "organizer-backup-2026-12-01-0900.zip.tmp").apply { writeBytes(byteArrayOf(1)) }
        val older = File(env.internalBackups, "organizer-backup-2026-12-01-0900.zip").apply { writeBytes(byteArrayOf(2)) }

        // A escrita nova falha: a sobra tem de sair antes dela, e as cópias prontas ficam.
        assertFailsWith<BackupTooLargeException> { env.service(maxTotalBytes = 10).create() }

        assertFalse(leftover.exists())
        assertTrue(older.exists())
    }

    @Test
    fun reportsATooLargeBackupInsteadOfWritingIt() = runTest {
        env.seedData()
        enableAuto()
        val service = env.service(maxTotalBytes = 10)
        val tooLarge = env.context.getString(R.string.backup_error_too_large)

        assertEquals(AutoBackupResult.Failed(tooLarge), service.runAutoBackupIfDue())
        assertTrue(env.folder.files.isEmpty())
        assertEquals(tooLarge, env.prefs.snapshot().lastAutoBackupError)

        val out = ByteArrayOutputStream()
        assertFailsWith<BackupTooLargeException> { service.exportTo(out) }
        assertEquals(0, out.size())

        // A cópia de segurança também diz o motivo.
        assertFailsWith<BackupTooLargeException> { service.create() }
        assertTrue(env.folder.files.isEmpty())
        assertTrue(internalNames().isEmpty(), internalNames().toString())
    }

    @Test
    fun stageRestoreReportsNoSpaceAndRemovesStaging() = runTest {
        env.seedData()
        val out = ByteArrayOutputStream()
        env.service().exportTo(out)
        val bytes = out.toByteArray()
        var readBytes = 0
        val failing = object : FilterInputStream(ByteArrayInputStream(bytes)) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (readBytes > 64) {
                    throw java.io.IOException(
                        "falha ao extrair",
                        android.system.ErrnoException("write", android.system.OsConstants.ENOSPC),
                    )
                }
                val count = super.read(b, off, minOf(len, 128))
                if (count > 0) readBytes += count
                return count
            }
        }

        val check = env.service().stageRestore(failing)

        assertEquals(RestoreCheck.NoSpace, check)
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun stageRestoreReportsReadFailedForOtherIoErrorsAndRemovesStaging() = runTest {
        env.seedData()
        val out = ByteArrayOutputStream()
        env.service().exportTo(out)
        val bytes = out.toByteArray()
        var readBytes = 0
        val failing = object : FilterInputStream(ByteArrayInputStream(bytes)) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (readBytes > 64) throw java.io.IOException("erro genérico de leitura")
                val count = super.read(b, off, minOf(len, 128))
                if (count > 0) readBytes += count
                return count
            }
        }

        val check = env.service().stageRestore(failing)

        assertEquals(RestoreCheck.ReadFailed, check)
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun stageRestoreKeepsCorruptedForTruncatedZipAndRemovesStaging() = runTest {
        val db = env.buildValidDatabaseFile()
        val zip = env.zipOf("manifest.json" to env.manifestJson(), "organizer.db" to db.readBytes())
        val truncated = zip.copyOf(zip.size / 2)

        assertEquals(RestoreCheck.Corrupted, env.service().stageRestore(ByteArrayInputStream(truncated)))
        assertFalse(env.stagingDir.exists())
    }

    @Test
    fun folderWriteMarksUriBeforeFirstByteAndClearsWhenDone() = runTest {
        env.prefs.setFolder("content://tree/backups")
        var urisAtFirstWrite: Set<String> = emptySet()
        env.folder.onFirstWrite = { file ->
            urisAtFirstWrite = kotlinx.coroutines.runBlocking { env.prefs.snapshot().inProgressDocUris }
        }

        assertTrue(env.service().create())

        assertEquals(setOf(justWritten), urisAtFirstWrite)
        assertTrue(env.prefs.snapshot().inProgressDocUris.isEmpty())
    }

    @Test
    fun interruptedFolderWriteIsCleanedBeforeNextBackupAndDoesNotDisplaceGoodCopy() = runTest {
        addVideo()
        env.prefs.setFolder("content://tree/backups")
        val older = "organizer-backup-2026-12-01-0900.zip"
        val newer = "organizer-backup-2026-12-02-0900.zip"
        val leftover = "organizer-backup-2026-12-20-0900.zip"
        env.folder.files[older] = byteArrayOf(1)
        env.folder.files[newer] = byteArrayOf(1)
        env.folder.files[leftover] = byteArrayOf(0x50, 0x4B)
        env.prefs.addInProgressDoc(leftover)

        assertTrue(env.service().create())

        assertEquals(setOf(newer, justWritten), env.folder.files.keys)
        assertTrue(env.prefs.snapshot().inProgressDocUris.isEmpty())
    }

    @Test
    fun undeletableLeftoverDoesNotCountAgainstKeptCopies() = runTest {
        addVideo()
        enableAuto()
        val older = "organizer-backup-2026-12-01-0900.zip"
        val newer = "organizer-backup-2026-12-02-0900.zip"
        val leftover = "organizer-backup-2026-12-20-0900.zip"
        env.folder.files[older] = byteArrayOf(1)
        env.folder.files[newer] = byteArrayOf(1)
        env.folder.files[leftover] = byteArrayOf(0x50, 0x4B)
        env.folder.undeletableIds += leftover
        env.prefs.addInProgressDoc(leftover)

        assertIs<AutoBackupResult.Done>(env.service().runAutoBackupIfDue())

        assertEquals(setOf(newer, leftover, justWritten), env.folder.files.keys)
        assertEquals(setOf(leftover), env.prefs.snapshot().inProgressDocUris)
    }

    private fun completeBackup(): ByteArray = env.zipOf(
        BackupArchive.DB_ENTRY to env.buildValidDatabaseFile().readBytes(),
        BackupArchive.MANIFEST_ENTRY to env.manifestJson(),
    )

    private val marked = "organizer-backup-2026-12-20-0900.zip"

    @Test
    fun completeMarkedBackupIsKeptAndOnlyUnmarked() = runTest {
        env.prefs.setFolder("content://tree/backups")
        val content = completeBackup()
        env.folder.files[marked] = content
        env.prefs.addInProgressDoc(marked)

        assertTrue(env.service().create())

        assertContentEquals(content, env.folder.files[marked])
        assertTrue(env.prefs.snapshot().inProgressDocUris.isEmpty())
    }

    @Test
    fun truncatedMarkedBackupIsDeleted() = runTest {
        env.prefs.setFolder("content://tree/backups")
        val content = completeBackup()
        env.folder.files[marked] = content.copyOf(content.size / 2)
        env.prefs.addInProgressDoc(marked)

        assertTrue(env.service().create())

        assertEquals(setOf(justWritten), env.folder.files.keys)
        assertTrue(env.prefs.snapshot().inProgressDocUris.isEmpty())
    }

    @Test
    fun unreadableMarkedBackupIsKeptWithItsMark() = runTest {
        env.prefs.setFolder("content://tree/backups")
        env.folder.files[marked] = byteArrayOf(0x50, 0x4B)
        env.folder.unreadableIds += marked
        env.prefs.addInProgressDoc(marked)

        assertTrue(env.service().create())

        assertTrue(marked in env.folder.files)
        assertEquals(setOf(marked), env.prefs.snapshot().inProgressDocUris)
    }

    @Test
    fun failedWriteThatCannotBeDeletedKeepsItsMark() = runTest {
        env.prefs.setFolder("content://tree/backups")
        val id = "content://tree/backups/doc/42"
        env.folder.customIds[justWritten] = id
        env.folder.undeletableIds += id
        env.folder.failOnWrite = true

        assertTrue(env.service().create()) // caiu para a cópia interna

        assertTrue(justWritten in env.folder.files)
        assertEquals(setOf(id), env.prefs.snapshot().inProgressDocUris)
    }

    @Test
    fun safListThrowsWhenTheFolderDoesNotAnswer() {
        val saf = SafBackupFolder(env.context)

        assertFailsWith<java.io.IOException> { saf.list("content://sem.provedor/tree/backups") }
    }

    @Test
    fun foreignOrMissingInProgressUriIsClearedWithoutDeletingAndBackupSucceeds() = runTest {
        env.prefs.setFolder("content://tree/backups")
        env.folder.files["foto.zip"] = byteArrayOf(9)
        env.prefs.addInProgressDoc("foto.zip")
        env.prefs.addInProgressDoc("content://other-tree/organizer-backup-2026-12-01-0900.zip")

        assertTrue(env.service().create())

        assertTrue("foto.zip" in env.folder.files)
        assertTrue(justWritten in env.folder.files)
        assertTrue(env.prefs.snapshot().inProgressDocUris.isEmpty())
    }

    @Test
    fun failingListWithInProgressMarkDoesNotBlockBackup() = runTest {
        env.prefs.setFolder("content://tree/backups")
        env.folder.failOnList = true
        env.prefs.addInProgressDoc("organizer-backup-2026-12-20-0900.zip")

        assertTrue(env.service().create())

        assertTrue(justWritten in env.folder.files)
        assertEquals(setOf("organizer-backup-2026-12-20-0900.zip"), env.prefs.snapshot().inProgressDocUris)
    }

    @Test
    fun confirmStagedRestoreWaitsForStagingMutex() = kotlinx.coroutines.runBlocking {
        env.seedData()
        val service = env.service()
        val out = ByteArrayOutputStream()
        service.exportTo(out)
        val reading = CountDownLatch(1)
        val release = CountDownLatch(1)
        val slow = object : FilterInputStream(ByteArrayInputStream(out.toByteArray())) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                reading.countDown()
                release.await(10, TimeUnit.SECONDS)
                return super.read(b, off, len)
            }
        }
        val staging = async(Dispatchers.IO) { service.stageRestore(slow) }
        assertTrue(reading.await(10, TimeUnit.SECONDS))

        val confirming = async(Dispatchers.IO) { service.confirmStagedRestore() }
        val confirmedMidway = withTimeoutOrNull(500) { confirming.await() } != null
        release.countDown()

        assertFalse(confirmedMidway, "a confirmação não esperou a preparação")
        assertIs<RestoreCheck.Ok>(staging.await())
        assertTrue(confirming.await())
        assertTrue(File(env.stagingDir, "READY").exists())
    }
}
