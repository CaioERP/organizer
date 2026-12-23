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
}
