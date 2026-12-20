package com.personalorganizer.feature.brain.notes

import android.content.Context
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
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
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
}
