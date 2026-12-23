package com.personalorganizer.data.repo

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.EntryEntity
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.appJson
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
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

@RunWith(RobolectricTestRunner::class)
class CheckInRepositoryRecentNumbersTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
    private val today = LocalDate.of(2026, 12, 19)
    private lateinit var db: AppDatabase
    private lateinit var categories: CategoryRepository
    private lateinit var logicalDay: LogicalDay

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
        logicalDay = LogicalDay(clock) { sp }
        categories = CategoryRepository(db, logicalDay)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun repo(scope: kotlinx.coroutines.CoroutineScope): CheckInRepository {
        val ds = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.newFolder(), "settings.preferences_pb") },
        )
        return CheckInRepository(db, logicalDay, categories, SettingsRepository(ds))
    }

    private suspend fun put(categoryId: Long, day: LocalDate, value: Double?, skipped: Boolean = false) {
        db.entries().upsert(
            EntryEntity(
                epochDay = day.toEpochDay(),
                categoryId = categoryId,
                valueJson = value?.let { appJson.encodeToString<AnswerValue>(AnswerValue.Number(it)) },
                skipped = skipped,
                ruleJson = "{}",
                updatedAt = 0L,
            ),
        )
    }

    @Test
    fun recentNumbers_onlyPreviousDays_noSkipped_noRepeats_mostRecentFirst() = runTest {
        val checkIns = repo(backgroundScope)
        categories.activateFromCatalog(listOf("sono"))
        val sono = categories.observeAll().first().single()
        put(sono.id, today.minusDays(5), 6.0)
        put(sono.id, today.minusDays(4), 7.0)
        put(sono.id, today.minusDays(3), 7.0)
        put(sono.id, today.minusDays(2), null, skipped = true)
        put(sono.id, today.minusDays(1), 8.0)
        put(sono.id, today, 9.0)

        assertEquals(listOf(8.0, 7.0, 6.0), checkIns.recentNumbers(sono.id, before = today))
    }

    @Test
    fun recentNumbers_respectsLimit() = runTest {
        val checkIns = repo(backgroundScope)
        categories.activateFromCatalog(listOf("sono"))
        val sono = categories.observeAll().first().single()
        (1..6).forEach { put(sono.id, today.minusDays(it.toLong()), it.toDouble()) }

        assertEquals(listOf(1.0, 2.0), checkIns.recentNumbers(sono.id, before = today, limit = 2))
    }

    @Test
    fun recentNumbers_emptyWithoutHistory() = runTest {
        val checkIns = repo(backgroundScope)
        categories.activateFromCatalog(listOf("sono"))
        val sono = categories.observeAll().first().single()

        assertEquals(emptyList(), checkIns.recentNumbers(sono.id, before = today))
    }
}
