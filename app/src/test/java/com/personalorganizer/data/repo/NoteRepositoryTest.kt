package com.personalorganizer.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.photos.PhotoStore
import com.personalorganizer.data.photos.StoredPhoto
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class NoteRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private lateinit var db: AppDatabase
    private lateinit var photosDir: File
    private lateinit var photoStore: PhotoStore
    private lateinit var tags: TagRepository
    private lateinit var repo: NoteRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        photosDir = File(tempFolder.root, "photos").apply { mkdirs() }
        photoStore = PhotoStore(photosDir)
        tags = TagRepository(db)
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        repo = NoteRepository(db, photoStore, tags, LogicalDay(clock) { sp })
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun fakePhoto(name: String): StoredPhoto {
        File(photosDir, name).writeBytes(byteArrayOf(1, 2, 3))
        return StoredPhoto(fileName = name, width = 800, height = 600)
    }

    @Test
    fun delete_removesAllPhotoFiles() = runTest {
        val day = LocalDate.of(2026, 12, 19)
        val noteId = repo.save(null, day, "Recibo", "Compra", listOf("finanças"))
        repo.addPhoto(noteId, fakePhoto("p1.jpg"))
        repo.addPhoto(noteId, fakePhoto("p2.jpg"))
        repo.addPhoto(noteId, fakePhoto("p3.jpg"))

        assertEquals(3, photosDir.listFiles()?.size)

        repo.delete(noteId)

        assertNull(repo.get(noteId))
        assertTrue(photosDir.listFiles().orEmpty().isEmpty())
        assertTrue(tags.observeAll().first().isEmpty())
    }

    @Test
    fun removePhoto_deletesFile() = runTest {
        val day = LocalDate.of(2026, 12, 19)
        val noteId = repo.save(null, day, "Quadro", "Anotações", emptyList())
        val p1 = fakePhoto("keep.jpg")
        val p2 = fakePhoto("drop.jpg")
        repo.addPhoto(noteId, p1)
        repo.addPhoto(noteId, p2)

        repo.removePhoto(noteId, p2.fileName)

        assertTrue(photoStore.file(p1.fileName).exists())
        assertFalse(photoStore.file(p2.fileName).exists())
        val note = assertNotNull(repo.get(noteId))
        assertEquals(listOf(p1), note.photos)
    }

    @Test
    fun save_setsTags() = runTest {
        val day = LocalDate.of(2026, 12, 19)
        val noteId = repo.save(null, day, "Ideia", "Curso de cerâmica", listOf("Família", "Presente"))

        val stored = assertNotNull(repo.get(noteId))
        assertEquals(listOf("Família", "Presente"), stored.tags)

        repo.save(noteId, day, "Ideia", "Curso de cerâmica", listOf("família"))
        val updated = assertNotNull(repo.get(noteId))
        assertEquals(listOf("Família"), updated.tags)
    }

    @Test
    fun observeByDay() = runTest {
        val d1 = LocalDate.of(2026, 12, 19)
        val d2 = LocalDate.of(2026, 12, 18)
        repo.save(null, d1, "Hoje", "Corpo 1", emptyList())
        repo.save(null, d2, "Ontem", "Corpo 2", emptyList())

        val d1Notes = repo.observeByDay(d1).first()
        assertEquals(listOf("Hoje"), d1Notes.map { it.title })
    }
}
