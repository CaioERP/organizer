package com.personalorganizer.feature.brain.notes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.photos.PhotoStore
import com.personalorganizer.data.photos.StoredPhoto
import com.personalorganizer.data.repo.NoteRepository
import com.personalorganizer.data.repo.TagRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class NoteEditorViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private lateinit var db: AppDatabase
    private lateinit var photosDir: File
    private lateinit var photoStore: PhotoStore
    private lateinit var tags: TagRepository
    private lateinit var logicalDay: LogicalDay
    private lateinit var notes: NoteRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        photosDir = File(tempFolder.root, "photos").apply { mkdirs() }
        photoStore = PhotoStore(photosDir)
        tags = TagRepository(db)
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        logicalDay = LogicalDay(clock) { sp }
        notes = NoteRepository(db, photoStore, tags, logicalDay)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun emptyNote_doesNotSave() = runBlocking {
        val vm = NoteEditorViewModel(
            noteId = null,
            initialEpochDay = null,
            notes = notes,
            tags = tags,
            photoStore = photoStore,
            logicalDay = logicalDay,
        )
        var saved = false
        vm.save { saved = true }

        assertFalse(saved)
        assertTrue(notes.observeAll().first().isEmpty())
    }

    @Test
    fun photoOnlyNote_saves() = runBlocking {
        val vm = NoteEditorViewModel(
            noteId = null,
            initialEpochDay = null,
            notes = notes,
            tags = tags,
            photoStore = photoStore,
            logicalDay = logicalDay,
        )
        File(photosDir, "only.jpg").writeBytes(byteArrayOf(1, 2, 3))
        vm.addStoredPhoto(StoredPhoto("only.jpg", 800, 600))

        val savedId = CompletableDeferred<Long>()
        vm.save { savedId.complete(it) }
        val id = withTimeout(5_000) { savedId.await() }

        val note = assertNotNull(notes.get(id))
        assertEquals(1, note.photos.size)
        assertEquals("only.jpg", note.photos.first().fileName)
    }

    @Test
    fun changingDay_savesOnNewDay() = runBlocking {
        val vm = NoteEditorViewModel(
            noteId = null,
            initialEpochDay = null,
            notes = notes,
            tags = tags,
            photoStore = photoStore,
            logicalDay = logicalDay,
        )
        val newDay = LocalDate.of(2026, 12, 15)
        vm.setTitle("Retro")
        vm.setBody("O que funcionou")
        vm.setDay(newDay)

        val savedId = CompletableDeferred<Long>()
        vm.save { savedId.complete(it) }
        val id = withTimeout(5_000) { savedId.await() }

        val note = assertNotNull(notes.get(id))
        assertEquals(newDay, note.day)
        assertEquals(1, notes.observeByDay(newDay).first().size)
    }

    private val viewModelStore = ViewModelStore()

    private fun newVm(): NoteEditorViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = NoteEditorViewModel(
                noteId = null,
                initialEpochDay = null,
                notes = notes,
                tags = tags,
                photoStore = photoStore,
                logicalDay = logicalDay,
            ) as T
        }
        return ViewModelProvider(viewModelStore, factory)[NoteEditorViewModel::class.java]
    }

    private fun jpegBytes(): ByteArray {
        val bmp = Bitmap.createBitmap(64, 48, Bitmap.Config.RGB_565)
        bmp.eraseColor(Color.rgb(10, 100, 200))
        val out = ByteArrayOutputStream()
        check(bmp.compress(Bitmap.CompressFormat.JPEG, 90, out))
        bmp.recycle()
        return out.toByteArray()
    }

    /**
     * An import whose EXIF pass (the second openStream call, which happens inside PhotoStore.save)
     * parks on [gate] so the test can interleave other events with an in-flight import.
     */
    private class GatedSource(private val bytes: ByteArray) {
        val entered = CountDownLatch(1)
        val gate = CountDownLatch(1)
        private val calls = AtomicInteger()

        fun open(): InputStream {
            if (calls.incrementAndGet() >= 2) {
                entered.countDown()
                gate.await(10, TimeUnit.SECONDS)
            }
            return ByteArrayInputStream(bytes)
        }
    }

    private fun storedFiles(): List<File> = photosDir.listFiles().orEmpty().toList()

    private fun awaitUntil(timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (!condition()) {
            if (System.nanoTime() > deadline) throw AssertionError("condition not met in ${timeoutMs}ms")
            Thread.sleep(10)
        }
    }

    @Test
    fun clearedDuringSave_doesNotDeletePhotosBeingCommitted() = runBlocking {
        val vm = newVm()
        File(photosDir, "keep.jpg").writeBytes(byteArrayOf(1, 2, 3))
        vm.addStoredPhoto(StoredPhoto("keep.jpg", 800, 600))

        vm.save { }
        // The ViewModel goes away while the NonCancellable save is still running.
        viewModelStore.clear()

        awaitUntil { runBlocking { notes.getAll().singleOrNull()?.photos?.size == 1 } }
        assertTrue(File(photosDir, "keep.jpg").exists(), "photo committed by save() must survive onCleared()")
    }

    @Test
    fun inFlightImports_blockSaveUntilAllFinish() = runBlocking {
        val vm = newVm()
        vm.setTitle("Com fotos")
        assertTrue(vm.state.value.canSave)

        val first = GatedSource(jpegBytes())
        val second = GatedSource(jpegBytes())
        vm.importPhoto { first.open() }
        vm.importPhoto { second.open() }
        assertTrue(first.entered.await(5, TimeUnit.SECONDS))
        assertTrue(second.entered.await(5, TimeUnit.SECONDS))
        assertEquals(2, vm.state.value.importingCount)
        assertFalse(vm.state.value.canSave)

        first.gate.countDown()
        awaitUntil { vm.state.value.importingCount == 1 }
        assertFalse(vm.state.value.canSave, "one import still running: multi-select must not re-enable save")

        second.gate.countDown()
        awaitUntil { vm.state.value.importingCount == 0 }
        assertTrue(vm.state.value.canSave)
        assertEquals(2, vm.state.value.photos.size)
    }

    @Test
    fun importCancelledByClear_deletesStoredFile() = runBlocking {
        val vm = newVm()
        val source = GatedSource(jpegBytes())
        vm.importPhoto { source.open() }
        assertTrue(source.entered.await(5, TimeUnit.SECONDS))

        viewModelStore.clear()
        source.gate.countDown()

        awaitUntil { photosDir.exists() && storedFiles().isEmpty() }
        assertTrue(storedFiles().isEmpty(), "orphan photo left in photos dir: ${storedFiles()}")
    }

    @Test
    fun importFinishingAfterSave_deletesStoredFile() = runBlocking {
        val vm = newVm()
        vm.setTitle("Já salva")
        vm.save { }
        val source = GatedSource(jpegBytes())
        vm.importPhoto { source.open() }
        assertTrue(source.entered.await(5, TimeUnit.SECONDS))
        source.gate.countDown()

        awaitUntil { vm.state.value.importingCount == 0 }
        awaitUntil { storedFiles().isEmpty() }
        assertTrue(vm.state.value.photos.isEmpty())
    }

    @Test
    fun importCleanup_runsAfterSaveEvenWhenCancelled() = runBlocking {
        val vm = newVm()
        val source = GatedSource(jpegBytes())
        val cleaned = CountDownLatch(1)
        vm.importPhoto(onFinished = { cleaned.countDown() }) { source.open() }
        assertTrue(source.entered.await(5, TimeUnit.SECONDS))
        viewModelStore.clear()
        source.gate.countDown()
        assertTrue(cleaned.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun addPhotoThrowsMidLoop_onClearedDoesNotDeleteAlreadyPersistedPhotos() = runBlocking {
        var calls = 0
        val failingNotes = object : NoteRepository(db, photoStore, tags, logicalDay) {
            override suspend fun addPhoto(noteId: Long, photo: StoredPhoto) {
                calls++
                if (calls == 2) throw IllegalStateException("disk full")
                super.addPhoto(noteId, photo)
            }
        }
        val caught = mutableListOf<Throwable>()
        val localStore = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = NoteEditorViewModel(
                noteId = null,
                initialEpochDay = null,
                notes = failingNotes,
                tags = tags,
                photoStore = photoStore,
                logicalDay = logicalDay,
                extraSaveContext = kotlinx.coroutines.CoroutineExceptionHandler { _, e -> caught.add(e) },
            ) as T
        }
        val vm = ViewModelProvider(localStore, factory)[NoteEditorViewModel::class.java]
        val firstFile = File(photosDir, "first.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val secondFile = File(photosDir, "second.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        vm.addStoredPhoto(StoredPhoto("first.jpg", 100, 100))
        vm.addStoredPhoto(StoredPhoto("second.jpg", 100, 100))

        vm.save { }
        awaitUntil { !vm.state.value.saving }
        assertEquals(1, caught.size)

        localStore.clear()
        awaitUntil { !secondFile.exists() }
        assertTrue(firstFile.exists(), "already-persisted photo must not be deleted on clear")
        assertFalse(secondFile.exists(), "unpersisted photo should be deleted on clear")
    }
}
