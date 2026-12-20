package com.personalorganizer.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class BrainDaoTest {
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun notePhotosCascadeOnNoteDelete() = runTest {
        val noteId = db.notes().insert(
            NoteEntity(
                epochDay = 20441L,
                title = "Reunião",
                body = "Foto do quadro",
                createdAt = 100L,
                updatedAt = 100L,
            ),
        )
        db.notes().insertPhoto(
            NotePhotoEntity(
                noteId = noteId,
                fileName = "p1.jpg",
                width = 1600,
                height = 1200,
                sortOrder = 0,
            ),
        )
        db.notes().insertPhoto(
            NotePhotoEntity(
                noteId = noteId,
                fileName = "p2.jpg",
                width = 800,
                height = 600,
                sortOrder = 1,
            ),
        )
        assertEquals(2, db.notes().photosFor(noteId).size)

        val note = assertNotNull(db.notes().get(noteId))
        db.notes().delete(note)

        assertNull(db.notes().get(noteId))
        assertTrue(db.notes().photosFor(noteId).isEmpty())
    }

    @Test
    fun linkDefaultsAndUpdate() = runTest {
        val id = db.links().insert(
            LinkEntity(
                epochDay = 20441L,
                url = "https://example.com/guia",
                title = null,
                description = "Ler depois",
                status = LinkStatus.TO_READ,
                createdAt = 100L,
                updatedAt = 100L,
            ),
        )
        val stored = assertNotNull(db.links().get(id))
        assertEquals(LinkStatus.TO_READ, stored.status)
        assertNull(stored.title)

        db.links().update(
            stored.copy(
                title = "Guia completo",
                status = LinkStatus.READ,
                updatedAt = 200L,
            ),
        )
        val updated = assertNotNull(db.links().get(id))
        assertEquals("Guia completo", updated.title)
        assertEquals(LinkStatus.READ, updated.status)
        assertEquals(listOf(updated), db.links().observeByDay(20441L).first())
    }

    @Test
    fun taskCompletedOnDay() = runTest {
        db.tasks().insert(
            TaskEntity(
                title = "Pendente",
                note = null,
                important = false,
                createdAt = 100L,
                completedEpochDay = null,
                completedAt = null,
            ),
        )
        db.tasks().insert(
            TaskEntity(
                title = "Trocar a lâmpada",
                note = "Sala",
                important = true,
                createdAt = 110L,
                completedEpochDay = 20441L,
                completedAt = 500L,
            ),
        )
        db.tasks().insert(
            TaskEntity(
                title = "Outra concluída",
                note = null,
                important = false,
                createdAt = 120L,
                completedEpochDay = 20440L,
                completedAt = 400L,
            ),
        )

        val dayTasks = db.tasks().observeCompletedOn(20441L).first()
        assertEquals(listOf("Trocar a lâmpada"), dayTasks.map { it.title })
        assertEquals(3, db.tasks().observeAll().first().size)
    }
}
