package com.personalorganizer.data.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class PendingRestoreTest {
    private lateinit var filesDir: File
    private lateinit var dbFile: File
    private lateinit var staging: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        filesDir = context.filesDir
        dbFile = context.getDatabasePath("organizer.db").also { it.parentFile?.mkdirs() }
        staging = File(filesDir, "restore_pending")
        // dados atuais
        dbFile.writeBytes(byteArrayOf(1, 1, 1))
        File(filesDir, "photos").mkdirs()
        File(filesDir, "photos/atual.jpg").writeBytes(byteArrayOf(2))
        File(filesDir, "datastore").mkdirs()
        File(filesDir, "datastore/settings.preferences_pb").writeBytes(byteArrayOf(3))
        File(filesDir, "datastore/secure.preferences_pb").writeBytes(byteArrayOf(4))
    }

    private fun stageFiles(ready: Boolean, photos: Boolean = true, settings: Boolean = true) {
        staging.mkdirs()
        File(staging, "organizer.db").writeBytes(byteArrayOf(9, 9))
        if (photos) {
            File(staging, "photos").mkdirs()
            File(staging, "photos/nova.jpg").writeBytes(byteArrayOf(8))
        }
        if (settings) {
            File(staging, "datastore").mkdirs()
            File(staging, "datastore/settings.preferences_pb").writeBytes(byteArrayOf(7))
        }
        if (ready) File(staging, "READY").writeBytes(ByteArray(0))
    }

    @Test
    fun stagingWithoutReadyIsDiscardedAndCurrentDataStays() {
        stageFiles(ready = false)

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertFalse(staging.exists())
        assertContentEquals(byteArrayOf(1, 1, 1), dbFile.readBytes())
        assertTrue(File(filesDir, "photos/atual.jpg").exists())
        assertContentEquals(byteArrayOf(3), File(filesDir, "datastore/settings.preferences_pb").readBytes())
    }

    @Test
    fun noStagingDoesNothing() {
        PendingRestore.applyIfPresent(filesDir, dbFile)
        assertContentEquals(byteArrayOf(1, 1, 1), dbFile.readBytes())
    }

    @Test
    fun readyStagingReplacesDatabasePhotosAndSettings() {
        File(dbFile.path + "-journal").writeBytes(byteArrayOf(5))
        stageFiles(ready = true)

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertFalse(staging.exists())
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
        assertFalse(File(dbFile.path + "-journal").exists())
        assertEquals(listOf("nova.jpg"), File(filesDir, "photos").list().orEmpty().toList())
        assertContentEquals(byteArrayOf(7), File(filesDir, "datastore/settings.preferences_pb").readBytes())
        // o token nunca é tocado
        assertContentEquals(byteArrayOf(4), File(filesDir, "datastore/secure.preferences_pb").readBytes())
    }

    @Test
    fun settingsAreKeptWhenTheBackupHasNone() {
        stageFiles(ready = true, settings = false)

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertContentEquals(byteArrayOf(3), File(filesDir, "datastore/settings.preferences_pb").readBytes())
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
    }

    @Test
    fun backupWithoutPhotosEmptiesThePhotoFolder() {
        stageFiles(ready = true, photos = false)
        File(staging, "photos").mkdirs() // o BackupService sempre deixa a pasta, mesmo vazia

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertTrue(File(filesDir, "photos").list().orEmpty().isEmpty())
    }

    @Test
    fun readyWithoutDatabaseIsDiscardedAndCurrentDataStays() {
        staging.mkdirs()
        File(staging, "READY").writeBytes(ByteArray(0))

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertFalse(staging.exists())
        assertContentEquals(byteArrayOf(1, 1, 1), dbFile.readBytes())
        assertTrue(File(filesDir, "photos/atual.jpg").exists())
    }

    private val failingCopy = { _: File, _: File -> throw java.io.IOException("sem espaço") }

    private fun failCopyOf(name: String): (File, File) -> Unit = { source, target ->
        if (source.name == name) throw java.io.IOException("sem espaço")
        source.copyTo(target, overwrite = true)
    }

    private fun assertCurrentDataIsIntact() {
        assertContentEquals(byteArrayOf(1, 1, 1), dbFile.readBytes())
        assertTrue(File(filesDir, "photos/atual.jpg").exists())
        assertContentEquals(byteArrayOf(3), File(filesDir, "datastore/settings.preferences_pb").readBytes())
        assertFalse(File(dbFile.path + ".restore_tmp").exists())
        assertFalse(File(filesDir, "datastore/settings.preferences_pb.restore_tmp").exists())
    }

    @Test
    fun failingDatabaseCopyKeepsEverythingAndTheStagingForNextStart() {
        stageFiles(ready = true)

        PendingRestore.applyIfPresent(filesDir, dbFile, failCopyOf("organizer.db"))

        assertCurrentDataIsIntact()
        assertTrue(File(staging, "READY").exists())

        // no próximo início a cópia funciona e a restauração termina
        PendingRestore.applyIfPresent(filesDir, dbFile)
        assertFalse(staging.exists())
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
        assertEquals(listOf("nova.jpg"), File(filesDir, "photos").list().orEmpty().toList())
    }

    @Test
    fun failingSettingsCopyKeepsEverything() {
        stageFiles(ready = true)

        PendingRestore.applyIfPresent(filesDir, dbFile, failCopyOf("settings.preferences_pb"))

        assertCurrentDataIsIntact()
        assertTrue(File(staging, "READY").exists())
    }

    @Test
    fun everyCopyFailingKeepsEverything() {
        stageFiles(ready = true)

        PendingRestore.applyIfPresent(filesDir, dbFile, failingCopy)

        assertCurrentDataIsIntact()
    }

    @Test
    fun successLeavesNoTemporaryFilesAndNoPhotoBackup() {
        stageFiles(ready = true)

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertFalse(File(filesDir, "photos.bak").exists())
        assertFalse(File(dbFile.path + ".restore_tmp").exists())
        assertFalse(File(filesDir, "datastore/settings.preferences_pb.restore_tmp").exists())
    }

    @Test
    fun processDiedRightAfterThePhotoRenameKeepsTheNewPhotos() {
        // Estado em disco: fotos novas no lugar, fotos antigas em photos.bak, sem stagedPhotos e sem PHOTOS_DONE.
        stageFiles(ready = true, photos = false)
        File(filesDir, "photos").deleteRecursively()
        File(filesDir, "photos").mkdirs()
        File(filesDir, "photos/nova.jpg").writeBytes(byteArrayOf(8))
        File(filesDir, "photos.bak").mkdirs()
        File(filesDir, "photos.bak/atual.jpg").writeBytes(byteArrayOf(2))

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertEquals(listOf("nova.jpg"), File(filesDir, "photos").list().orEmpty().toList())
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
        assertFalse(File(filesDir, "photos.bak").exists())
        assertFalse(staging.exists())
    }

    @Test
    fun processDiedBetweenTheTwoPhotoRenamesFinishesTheSwap() {
        // photos já virou photos.bak, mas as fotos novas ainda estão em staging.
        stageFiles(ready = true)
        File(filesDir, "photos").renameTo(File(filesDir, "photos.bak"))

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertEquals(listOf("nova.jpg"), File(filesDir, "photos").list().orEmpty().toList())
        assertFalse(File(filesDir, "photos.bak").exists())
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
    }

    @Test
    fun processDiedAfterPhotosDoneNeverTouchesThePhotosAgain() {
        stageFiles(ready = true, photos = false)
        File(staging, "PHOTOS_DONE").writeBytes(ByteArray(0))
        File(filesDir, "photos").deleteRecursively()
        File(filesDir, "photos").mkdirs()
        File(filesDir, "photos/nova.jpg").writeBytes(byteArrayOf(8))

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertEquals(listOf("nova.jpg"), File(filesDir, "photos").list().orEmpty().toList())
        assertContentEquals(byteArrayOf(9, 9), dbFile.readBytes())
    }

    @Test
    fun leftoverPhotoBackupWithoutStagingIsCleanedUp() {
        File(filesDir, "photos.bak").mkdirs()
        File(filesDir, "photos.bak/velha.jpg").writeBytes(byteArrayOf(1))

        PendingRestore.applyIfPresent(filesDir, dbFile)

        assertFalse(File(filesDir, "photos.bak").exists())
        assertTrue(File(filesDir, "photos/atual.jpg").exists())
    }

    @Test
    fun oldDatabaseSidecarsAreRemovedOnlyAfterTheNewDatabaseIsInPlace() {
        File(dbFile.path + "-wal").writeBytes(byteArrayOf(5))
        File(dbFile.path + "-shm").writeBytes(byteArrayOf(6))
        stageFiles(ready = true)
        // cópia do banco falha: os sidecars do banco antigo continuam
        PendingRestore.applyIfPresent(filesDir, dbFile, failCopyOf("organizer.db"))
        assertTrue(File(dbFile.path + "-wal").exists())
        assertTrue(File(dbFile.path + "-shm").exists())

        PendingRestore.applyIfPresent(filesDir, dbFile)
        assertFalse(File(dbFile.path + "-wal").exists())
        assertFalse(File(dbFile.path + "-shm").exists())
    }
}
