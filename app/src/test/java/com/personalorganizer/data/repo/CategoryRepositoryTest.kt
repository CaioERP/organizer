package com.personalorganizer.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.GoalDirection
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
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class CategoryRepositoryTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private var currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
    private lateinit var db: AppDatabase
    private lateinit var repo: CategoryRepository

    private fun makeLogicalDay(): LogicalDay {
        val clock = object : Clock() {
            override fun getZone(): ZoneId = sp
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant() = currentLocal.atZone(sp).toInstant()
        }
        return LogicalDay(clock) { sp }
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = CategoryRepository(db, makeLogicalDay())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun activateFromCatalog_insertsInCatalogOrder() = runTest {
        repo.activateFromCatalog(listOf("humor", "agua"))
        val all = repo.observeAll().first()
        assertEquals(listOf("agua", "humor"), all.map { it.catalogKey })
    }

    @Test
    fun activateFromCatalog_isIdempotent() = runTest {
        repo.activateFromCatalog(listOf("humor", "agua"))
        repo.activateFromCatalog(listOf("humor", "agua"))
        val all = repo.observeAll().first()
        assertEquals(2, all.size)
    }

    @Test
    fun activateFromCatalog_unarchivesArchived() = runTest {
        currentLocal = LocalDateTime.of(2026, 12, 18, 12, 0)
        repo.activateFromCatalog(listOf("agua"))
        val id = repo.observeAll().first().single().id
        repo.archive(id)
        assertTrue(repo.get(id)!!.isArchived)

        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        repo.activateFromCatalog(listOf("agua"))
        val restored = assertNotNull(repo.get(id))
        assertEquals(false, restored.isArchived)
    }

    @Test
    fun update_rejectsTypeChange() = runTest {
        repo.activateFromCatalog(listOf("agua"))
        val cat = repo.observeAll().first().single()
        assertFailsWith<TypeChangeNotAllowed> {
            repo.update(
                cat.id,
                CategoryDraft(
                    name = cat.name,
                    emoji = cat.emoji,
                    colorIndex = cat.colorIndex,
                    prompt = cat.prompt,
                    config = CategoryConfig.YesNo,
                    frequency = cat.frequency,
                ),
            )
        }
    }

    @Test
    fun update_keepsTypeAndChangesGoal() = runTest {
        repo.activateFromCatalog(listOf("agua"))
        val cat = repo.observeAll().first().single()
        repo.update(
            cat.id,
            CategoryDraft(
                name = "Água",
                emoji = "💧",
                colorIndex = 1,
                prompt = cat.prompt,
                config = CategoryConfig.Number("ml", 2500.0, GoalDirection.AT_LEAST, listOf(250.0, 500.0)),
                frequency = Frequency.Daily,
            ),
        )
        val updated = assertNotNull(repo.get(cat.id))
        assertEquals(2500.0, (updated.config as CategoryConfig.Number).goal)
    }

    @Test
    fun archive_hidesFromTodayButNotFromPastDays() = runTest {
        currentLocal = LocalDateTime.of(2026, 12, 18, 12, 0)
        repo.activateFromCatalog(listOf("agua"))
        val id = repo.observeAll().first().single().id

        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        repo.archive(id)

        assertTrue(repo.observeForDay(LocalDate.of(2026, 12, 19)).first().isEmpty())
        assertEquals(listOf(id), repo.observeForDay(LocalDate.of(2026, 12, 18)).first().map { it.id })
    }

    @Test
    fun archiveThenUnarchiveSameDay_leavesNoRange() = runTest {
        repo.activateFromCatalog(listOf("agua"))
        val id = repo.observeAll().first().single().id
        repo.archive(id)
        repo.unarchive(id)
        assertTrue(repo.get(id)!!.archivedRanges.isEmpty())
    }

    @Test
    fun reorder_changesForDayOrder() = runTest {
        repo.activateFromCatalog(listOf("agua", "exercicio", "humor"))
        val initial = repo.observeForDay(LocalDate.of(2026, 12, 19)).first()
        val reversedIds = initial.map { it.id }.reversed()
        repo.reorder(reversedIds)
        val reordered = repo.observeForDay(LocalDate.of(2026, 12, 19)).first()
        assertEquals(reversedIds, reordered.map { it.id })
    }
}
