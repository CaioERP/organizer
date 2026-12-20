package com.personalorganizer.feature.brain.notes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.photos.PhotoStore
import com.personalorganizer.data.repo.NoteRepository
import com.personalorganizer.data.repo.TagRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileOutputStream
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CameraCaptureTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private lateinit var db: AppDatabase
    private lateinit var photosDir: File
    private lateinit var vm: NoteEditorViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        photosDir = File(tempFolder.root, "photos").apply { mkdirs() }
        val photoStore = PhotoStore(photosDir)
        val tags = TagRepository(db)
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        val logicalDay = LogicalDay(clock) { sp }
        vm = NoteEditorViewModel(
            noteId = null,
            initialEpochDay = null,
            notes = NoteRepository(db, photoStore, tags, logicalDay),
            tags = tags,
            photoStore = photoStore,
            logicalDay = logicalDay,
        )
    }

    @After
    fun tearDown() {
        if (::vm.isInitialized) {
            runBlocking { vm.viewModelScope.coroutineContext[Job]?.cancelAndJoin() }
        }
        if (::db.isInitialized) db.close()
        Dispatchers.resetMain()
    }

    private fun jpegFile(): File {
        val file = File(tempFolder.newFolder("camera"), "shot.jpg")
        val bmp = Bitmap.createBitmap(64, 48, Bitmap.Config.RGB_565)
        bmp.eraseColor(Color.rgb(200, 100, 10))
        FileOutputStream(file).use { check(bmp.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
        bmp.recycle()
        return file
    }

    private fun awaitUntil(timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (!condition()) {
            if (System.nanoTime() > deadline) throw AssertionError("condition not met in ${timeoutMs}ms")
            Thread.sleep(10)
        }
    }

    @Test
    fun cancelled_deletesTempFileImmediately() {
        val shot = jpegFile()

        handleCameraResult(shot.absolutePath, success = false, vm = vm)

        assertFalse(shot.exists())
        assertTrue(vm.state.value.photos.isEmpty())
    }

    @Test
    fun success_importsThenDeletesTempFile() {
        val shot = jpegFile()

        handleCameraResult(shot.absolutePath, success = true, vm = vm)

        awaitUntil { vm.state.value.photos.size == 1 && vm.state.value.importingCount == 0 }
        awaitUntil { !shot.exists() }
        assertEquals(1, photosDir.listFiles().orEmpty().size)
    }

    @Test
    fun missingPathOrFile_isIgnored() {
        handleCameraResult(null, success = true, vm = vm)
        handleCameraResult(File(tempFolder.root, "gone.jpg").absolutePath, success = true, vm = vm)

        assertTrue(vm.state.value.photos.isEmpty())
        assertEquals(0, vm.state.value.importingCount)
    }

    @Test
    fun newCameraFile_isUniqueAndInsideCacheCameraDir() {
        val cache = tempFolder.newFolder("cache")
        val a = newCameraFile(cache)
        val b = newCameraFile(cache)

        assertNotEquals(a, b)
        assertEquals(File(cache, "camera"), a.parentFile)
    }

    @Test
    fun newCameraFile_sweepsStaleLeftovers() {
        val cache = tempFolder.newFolder("cache2")
        val dir = File(cache, "camera").apply { mkdirs() }
        val stale = File(dir, "old.jpg").apply {
            writeBytes(byteArrayOf(1))
            setLastModified(System.currentTimeMillis() - 3L * 24 * 60 * 60 * 1000)
        }
        val fresh = File(dir, "fresh.jpg").apply { writeBytes(byteArrayOf(1)) }

        newCameraFile(cache)

        assertFalse(stale.exists())
        assertTrue(fresh.exists())
    }
}
