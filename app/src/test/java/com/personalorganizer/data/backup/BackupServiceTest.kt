package com.personalorganizer.data.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.data.db.NoteEntity
import com.personalorganizer.data.db.NotePhotoEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.zip.ZipInputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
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
}
