package com.personalorganizer.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.TaggedType
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.domain.watch.WatchStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class WatchRepositoryTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.of(2026, 12, 20)
    private lateinit var db: AppDatabase
    private lateinit var tags: TagRepository
    private lateinit var repo: WatchRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 20, 12, 0).atZone(sp).toInstant(), sp)
        tags = TagRepository(db)
        repo = WatchRepository(db, tags, LogicalDay(clock) { sp })
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun newItem_isWant() = runBlocking {
        val id = repo.save(null, "Duna", WatchKind.BOOK, "Ficção", emptyList())
        val item = repo.observe(null, null).first().single { it.id == id }
        assertEquals(WatchStatus.WANT, item.status)
        assertEquals(today.toEpochDay(), item.addedEpochDay)
        assertNull(item.finishedEpochDay)
    }

    @Test
    fun done_recordsFinishDay() = runBlocking {
        val id = repo.save(null, "Oppenheimer", WatchKind.MOVIE, null, emptyList())
        repo.setStatus(id, WatchStatus.DONE)
        val item = repo.observe(WatchStatus.DONE, null).first().single()
        assertEquals(today.toEpochDay(), item.finishedEpochDay)
        assertEquals(1, repo.observeFinishedOn(today).first().size)
    }

    @Test
    fun leavingDone_clearsFinishAndRating() = runBlocking {
        val id = repo.save(null, "Severance", WatchKind.SERIES, null, emptyList())
        repo.setStatus(id, WatchStatus.DONE)
        repo.setRating(id, 5)
        repo.setStatus(id, WatchStatus.IN_PROGRESS)

        val item = repo.observe(null, null).first().single { it.id == id }
        assertNull(item.finishedEpochDay)
        assertNull(item.rating)
    }

    @Test
    fun rating_onlyWhenDone(): Unit = runBlocking {
        val id = repo.save(null, "Livro", WatchKind.BOOK, null, emptyList())
        assertFailsWith<IllegalStateException> {
            repo.setRating(id, 4)
        }
    }

    @Test
    fun filterByStatusAndKind() = runBlocking {
        val a = repo.save(null, "Filme A", WatchKind.MOVIE, null, emptyList())
        val b = repo.save(null, "Livro B", WatchKind.BOOK, null, emptyList())
        repo.setStatus(b, WatchStatus.DONE)

        assertEquals(listOf(a), repo.observe(WatchStatus.WANT, WatchKind.MOVIE).first().map { it.id })
        assertTrue(repo.observe(WatchStatus.DONE, WatchKind.MOVIE).first().isEmpty())
        assertEquals(listOf(b), repo.observe(WatchStatus.DONE, WatchKind.BOOK).first().map { it.id })
    }

    @Test
    fun tagsUseWatchType() = runBlocking {
        val id = repo.save(null, "Café Central", WatchKind.PLACE, null, listOf("SP", "Café"))
        val itemTags = db.tags().tagsForItem(TaggedType.WATCH, id)
        assertEquals(listOf("Café", "SP"), itemTags)
    }
}
