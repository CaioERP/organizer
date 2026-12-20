package com.personalorganizer.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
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
class TaskRepositoryTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private var currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
    private lateinit var db: AppDatabase
    private lateinit var tags: TagRepository
    private lateinit var repo: TaskRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = object : Clock() {
            override fun getZone(): ZoneId = sp
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant() = currentLocal.atZone(sp).toInstant()
        }
        tags = TagRepository(db)
        repo = TaskRepository(db, tags, LogicalDay(clock) { sp })
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun complete_recordsLogicalDay() = runTest {
        val id = repo.save(null, "Trocar a lâmpada", "Sala", important = false, tags = listOf("casa"))
        currentLocal = LocalDateTime.of(2026, 12, 20, 1, 30)

        repo.complete(id)

        val completed = repo.observeCompleted().first()
        assertEquals(1, completed.size)
        assertEquals(LocalDate.of(2026, 12, 19), completed.single().completedDay)
        assertTrue(repo.observePending().first().isEmpty())
    }

    @Test
    fun reopen_clearsCompletion() = runTest {
        val id = repo.save(null, "Comprar pilha", null, important = false, tags = emptyList())
        repo.complete(id)
        assertEquals(1, repo.observeCompleted().first().size)

        repo.reopen(id)

        assertTrue(repo.observeCompleted().first().isEmpty())
        val pending = repo.observePending().first()
        assertEquals(1, pending.size)
        assertNull(pending.single().completedDay)
    }

    @Test
    fun pending_importantFirst() = runTest {
        currentLocal = LocalDateTime.of(2026, 12, 19, 9, 0)
        repo.save(null, "Normal antiga", null, important = false, tags = emptyList())
        currentLocal = LocalDateTime.of(2026, 12, 19, 10, 0)
        repo.save(null, "Importante 1", null, important = true, tags = emptyList())
        currentLocal = LocalDateTime.of(2026, 12, 19, 11, 0)
        repo.save(null, "Normal nova", null, important = false, tags = emptyList())
        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        repo.save(null, "Importante 2", null, important = true, tags = emptyList())

        val pending = repo.observePending().first()
        assertEquals(
            listOf("Importante 1", "Importante 2", "Normal antiga", "Normal nova"),
            pending.map { it.title },
        )
    }

    @Test
    fun completedOn_filtersByDay() = runTest {
        val t1 = repo.save(null, "Dia 18", null, important = false, tags = emptyList())
        val t2 = repo.save(null, "Dia 19", null, important = false, tags = emptyList())

        currentLocal = LocalDateTime.of(2026, 12, 18, 15, 0)
        repo.complete(t1)
        currentLocal = LocalDateTime.of(2026, 12, 19, 15, 0)
        repo.complete(t2)

        assertEquals(
            listOf("Dia 19"),
            repo.observeCompletedOn(LocalDate.of(2026, 12, 19)).first().map { it.title },
        )
        assertEquals(
            listOf("Dia 18"),
            repo.observeCompletedOn(LocalDate.of(2026, 12, 18)).first().map { it.title },
        )
    }

    @Test
    fun blankTitle_rejected() = runTest {
        assertFailsWith<IllegalArgumentException> {
            repo.save(null, "   ", null, important = false, tags = emptyList())
        }
    }
}
