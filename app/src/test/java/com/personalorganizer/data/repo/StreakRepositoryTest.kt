package com.personalorganizer.data.repo

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.DayEntity
import com.personalorganizer.data.db.StreakRecordEntity
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.GoalDirection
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
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class StreakRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private var currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
    private lateinit var db: AppDatabase
    private lateinit var logicalDay: LogicalDay
    private lateinit var categories: CategoryRepository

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

    private suspend fun setupSettings(
        scope: kotlinx.coroutines.CoroutineScope,
        firstDay: LocalDate = LocalDate.of(2026, 12, 10),
    ): SettingsRepository {
        val ds = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.newFolder(), "settings.preferences_pb") },
        )
        return SettingsRepository(ds).also { it.completeOnboarding(firstDay) }
    }

    @Test
    fun checkIn_countsCompletedDays() = runTest {
        val settings = setupSettings(backgroundScope, LocalDate.of(2026, 12, 16))
        val streaks = StreakRepository(db, logicalDay, categories, settings)
        for (d in 16..19) {
            db.days().upsert(DayEntity(LocalDate.of(2026, 12, d).toEpochDay(), 100L, paused = false))
        }
        val summary = streaks.summary()
        assertEquals(4, summary.checkIn.current)
        assertEquals(4, summary.checkIn.best)
    }

    @Test
    fun checkIn_todayPending_doesNotBreak() = runTest {
        val settings = setupSettings(backgroundScope, LocalDate.of(2026, 12, 16))
        val streaks = StreakRepository(db, logicalDay, categories, settings)
        for (d in 16..18) {
            db.days().upsert(DayEntity(LocalDate.of(2026, 12, d).toEpochDay(), 100L, paused = false))
        }
        val summary = streaks.summary()
        assertEquals(3, summary.checkIn.current)
    }

    @Test
    fun checkIn_pausedDay_doesNotBreak() = runTest {
        val settings = setupSettings(backgroundScope, LocalDate.of(2026, 12, 16))
        val streaks = StreakRepository(db, logicalDay, categories, settings)
        db.days().upsert(DayEntity(LocalDate.of(2026, 12, 16).toEpochDay(), 100L, paused = false))
        db.days().upsert(DayEntity(LocalDate.of(2026, 12, 17).toEpochDay(), null, paused = true))
        db.days().upsert(DayEntity(LocalDate.of(2026, 12, 18).toEpochDay(), 100L, paused = false))
        val summary = streaks.summary()
        assertEquals(2, summary.checkIn.current)
    }

    @Test
    fun fillingMissedDay_restoresStreak() = runTest {
        val settings = setupSettings(backgroundScope, LocalDate.of(2026, 12, 16))
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        val streaks = StreakRepository(db, logicalDay, categories, settings)

        db.days().upsert(DayEntity(LocalDate.of(2026, 12, 16).toEpochDay(), 100L, paused = false))
        db.days().upsert(DayEntity(LocalDate.of(2026, 12, 17).toEpochDay(), 100L, paused = false))
        // Dec 18 missed
        assertEquals(0, streaks.summary().checkIn.current)

        checkIns.complete(LocalDate.of(2026, 12, 18))
        assertEquals(3, streaks.summary().checkIn.current)
    }

    @Test
    fun habit_goalChange_doesNotRewritePast() = runTest {
        val settings = setupSettings(backgroundScope, LocalDate.of(2026, 12, 16))
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        val streaks = StreakRepository(db, logicalDay, categories, settings)

        currentLocal = LocalDateTime.of(2026, 12, 16, 12, 0)
        categories.activateFromCatalog(listOf("agua"))
        val agua = categories.observeAll().first().single()

        for (d in 16..18) {
            currentLocal = LocalDateTime.of(2026, 12, d, 12, 0)
            checkIns.answer(LocalDate.of(2026, 12, d), agua.id, AnswerValue.Number(2000.0))
        }

        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        categories.update(
            agua.id,
            CategoryDraft(
                name = agua.name,
                emoji = agua.emoji,
                colorIndex = agua.colorIndex,
                prompt = agua.prompt,
                config = CategoryConfig.Number("ml", 2500.0, GoalDirection.AT_LEAST, listOf(250.0, 500.0)),
                frequency = Frequency.Daily,
            ),
        )

        val summary = streaks.summary()
        assertEquals(3, summary.habits.single().streak.current)
    }

    @Test
    fun habit_frequencyChange_doesNotRewritePast() = runTest {
        val settings = setupSettings(backgroundScope, LocalDate.of(2026, 12, 14))
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        val streaks = StreakRepository(db, logicalDay, categories, settings)

        // Mon Dec 14, Tue Dec 15, Wed Dec 16 as Daily
        currentLocal = LocalDateTime.of(2026, 12, 14, 12, 0)
        categories.activateFromCatalog(listOf("remedios"))
        val cat = categories.observeAll().first().single()
        for (d in 14..16) {
            currentLocal = LocalDateTime.of(2026, 12, d, 12, 0)
            checkIns.answer(LocalDate.of(2026, 12, d), cat.id, AnswerValue.YesNo(true))
        }

        // Thu Dec 17: change to Mon/Wed/Fri
        currentLocal = LocalDateTime.of(2026, 12, 17, 12, 0)
        categories.update(
            cat.id,
            CategoryDraft(
                name = cat.name,
                emoji = cat.emoji,
                colorIndex = cat.colorIndex,
                prompt = cat.prompt,
                config = cat.config,
                frequency = Frequency.SpecificDays(setOf(1, 3, 5)),
            ),
        )

        // Fri Dec 18 fulfilled
        currentLocal = LocalDateTime.of(2026, 12, 18, 12, 0)
        checkIns.answer(LocalDate.of(2026, 12, 18), cat.id, AnswerValue.YesNo(true))

        // Sat Dec 19: Mon + Tue(snapshot) + Wed + Fri = 4
        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        val summary = streaks.summary()
        assertEquals(4, summary.habits.single().streak.current)
    }

    @Test
    fun habit_archivedDays_areSkipped() = runTest {
        val settings = setupSettings(backgroundScope, LocalDate.of(2026, 12, 15))
        val checkIns = CheckInRepository(db, logicalDay, categories, settings)
        val streaks = StreakRepository(db, logicalDay, categories, settings)

        currentLocal = LocalDateTime.of(2026, 12, 15, 12, 0)
        categories.activateFromCatalog(listOf("remedios"))
        val cat = categories.observeAll().first().single()
        checkIns.answer(LocalDate.of(2026, 12, 15), cat.id, AnswerValue.YesNo(true))

        currentLocal = LocalDateTime.of(2026, 12, 16, 12, 0)
        categories.archive(cat.id)

        currentLocal = LocalDateTime.of(2026, 12, 18, 12, 0)
        categories.unarchive(cat.id)
        checkIns.answer(LocalDate.of(2026, 12, 18), cat.id, AnswerValue.YesNo(true))

        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        val summary = streaks.summary()
        assertEquals(2, summary.habits.single().streak.current)
    }

    @Test
    fun best_neverDecreases() = runTest {
        val settings = setupSettings(backgroundScope, LocalDate.of(2026, 12, 16))
        val streaks = StreakRepository(db, logicalDay, categories, settings)
        db.streakRecords().upsert(StreakRecordEntity(key = "checkin", best = 31))
        for (d in 16..18) {
            db.days().upsert(DayEntity(LocalDate.of(2026, 12, d).toEpochDay(), 100L, paused = false))
        }
        val summary = streaks.summary()
        assertEquals(3, summary.checkIn.current)
        assertEquals(31, summary.checkIn.best)
    }

    @Test
    fun scaleCategory_notInHabits() = runTest {
        val settings = setupSettings(backgroundScope, LocalDate.of(2026, 12, 19))
        val streaks = StreakRepository(db, logicalDay, categories, settings)
        categories.activateFromCatalog(listOf("humor", "resumo"))
        val summary = streaks.summary()
        assertTrue(summary.habits.isEmpty())
    }
}
