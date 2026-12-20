package com.personalorganizer.data.db

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.domain.model.AnswerType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class DaoTest {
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

    private fun categoryEntity(
        catalogKey: String? = null,
        name: String = "Água",
        sortOrder: Int = 0,
    ) = CategoryEntity(
        catalogKey = catalogKey,
        name = name,
        emoji = "💧",
        colorIndex = 1,
        prompt = "Quanto?",
        type = AnswerType.NUMBER,
        configJson = "{}",
        frequencyJson = """{"t":"daily"}""",
        sortOrder = sortOrder,
        createdEpochDay = 20000L,
        archivedRangesJson = "[]",
    )

    @Test
    fun insertAndObserveCategoriesOrderedBySortOrder() = runTest {
        db.categories().insert(categoryEntity(catalogKey = "b", name = "B", sortOrder = 2))
        db.categories().insert(categoryEntity(catalogKey = "a", name = "A", sortOrder = 1))
        val observed = db.categories().observeAll().first()
        assertEquals(listOf("A", "B"), observed.map { it.name })
    }

    @Test
    fun catalogKeyIsUnique() = runTest {
        db.categories().insert(categoryEntity(catalogKey = "agua", name = "Água"))
        assertFailsWith<SQLiteConstraintException> {
            db.categories().insert(categoryEntity(catalogKey = "agua", name = "Água 2"))
        }
    }

    @Test
    fun entryUpsertReplacesSameDayAndCategory() = runTest {
        val catId = db.categories().insert(categoryEntity(catalogKey = "agua"))
        db.entries().upsert(
            EntryEntity(
                epochDay = 20000L,
                categoryId = catId,
                valueJson = """{"t":"number","value":250.0}""",
                skipped = false,
                ruleJson = "{}",
                updatedAt = 100L,
            ),
        )
        db.entries().upsert(
            EntryEntity(
                epochDay = 20000L,
                categoryId = catId,
                valueJson = """{"t":"number","value":750.0}""",
                skipped = false,
                ruleJson = "{}",
                updatedAt = 200L,
            ),
        )
        val dayEntries = db.entries().getDay(20000L)
        assertEquals(1, dayEntries.size)
        assertEquals("""{"t":"number","value":750.0}""", dayEntries.first().valueJson)
        assertEquals(200L, dayEntries.first().updatedAt)
    }

    @Test
    fun deletingCategoryCascadesEntries() = runTest {
        val catId = db.categories().insert(categoryEntity(catalogKey = "agua"))
        db.entries().upsert(
            EntryEntity(
                epochDay = 20000L,
                categoryId = catId,
                valueJson = """{"t":"number","value":500.0}""",
                skipped = false,
                ruleJson = "{}",
                updatedAt = 100L,
            ),
        )
        val cat = assertNotNull(db.categories().getById(catId))
        db.categories().delete(cat)
        assertTrue(db.entries().getForCategory(catId).isEmpty())
    }

    @Test
    fun dayUpsertAndGet() = runTest {
        db.days().upsert(DayEntity(epochDay = 20000L, checkInCompletedAt = null, paused = true))
        assertEquals(DayEntity(20000L, null, true), db.days().get(20000L))
        db.days().upsert(DayEntity(epochDay = 20000L, checkInCompletedAt = 999L, paused = false))
        assertEquals(DayEntity(20000L, 999L, false), db.days().get(20000L))
    }

    @Test
    fun streakRecordUpsert() = runTest {
        db.streakRecords().upsert(StreakRecordEntity(key = "checkin", best = 5))
        assertEquals(5, db.streakRecords().get("checkin")?.best)
        db.streakRecords().upsert(StreakRecordEntity(key = "checkin", best = 12))
        assertEquals(12, db.streakRecords().get("checkin")?.best)
    }
}
