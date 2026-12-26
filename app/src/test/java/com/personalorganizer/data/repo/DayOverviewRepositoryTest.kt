package com.personalorganizer.data.repo

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.DayEntity
import com.personalorganizer.data.db.WorkoutSessionEntity
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.streak.DayMark
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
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
import java.time.YearMonth
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class DayOverviewRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private var currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
    private lateinit var db: AppDatabase
    private lateinit var logicalDay: LogicalDay
    private lateinit var categories: CategoryRepository
    private val markerSources = mutableListOf<DayMarkerSource>()
    private lateinit var history: HistoryRepository
    private lateinit var overview: DayOverviewRepository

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
        history = HistoryRepository(db, logicalDay)
        markerSources.clear()
        overview = DayOverviewRepository(
            db = db,
            logicalDay = logicalDay,
            categories = categories,
            markerSources = { markerSources },
            workoutSources = { listOf(DayMarkerSource(history::observeDaysWithWorkout)) },
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun setupCheckIns(
        scope: kotlinx.coroutines.CoroutineScope,
        firstDay: LocalDate = LocalDate.of(2026, 12, 1),
    ): CheckInRepository {
        val ds = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.newFolder(), "settings.preferences_pb") },
        )
        val settings = SettingsRepository(ds).also { it.completeOnboarding(firstDay) }
        return CheckInRepository(db, logicalDay, categories, settings)
    }

    @Test
    fun month_hasOneItemPerDay() = runTest {
        val days = overview.observeMonth(YearMonth.of(2026, 12)).first()
        assertEquals(31, days.size)
        assertEquals(LocalDate.of(2026, 12, 1), days.first().date)
        assertEquals(LocalDate.of(2026, 12, 31), days.last().date)
    }

    @Test
    fun moodColorsOnlyFromCatalogHumor() = runTest {
        val checkIns = setupCheckIns(backgroundScope)
        val customScaleId = categories.create(
            CategoryDraft(
                name = "Foco",
                emoji = "🎯",
                colorIndex = 1,
                prompt = "Foco?",
                config = CategoryConfig.Scale(listOf("1", "2", "3", "4", "5")),
                frequency = Frequency.Daily,
            ),
        )
        val day = LocalDate.of(2026, 12, 19)
        checkIns.answer(day, customScaleId, AnswerValue.Scale(5))
        checkIns.complete(day)

        val calDay = overview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == day }
        assertNull(calDay.moodLevel)
        assertTrue(calDay.checkInDone)

        categories.activateFromCatalog(listOf("humor"))
        val humor = categories.observeAll().first().first { it.catalogKey == "humor" }
        checkIns.answer(day, humor.id, AnswerValue.Scale(4))

        val calDayWithHumor = overview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == day }
        assertEquals(4, calDayWithHumor.moodLevel)
    }

    @Test
    fun noMood_butCompleted_isNeutral() = runTest {
        val checkIns = setupCheckIns(backgroundScope)
        val day = LocalDate.of(2026, 12, 18)
        checkIns.complete(day)

        val calDay = overview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == day }
        assertNull(calDay.moodLevel)
        assertTrue(calDay.checkInDone)
    }

    @Test
    fun allHabitsDone_requiresAtLeastOneHabit() = runTest {
        val checkIns = setupCheckIns(backgroundScope)
        categories.activateFromCatalog(listOf("humor"))
        val humor = categories.observeAll().first().single()
        val day = LocalDate.of(2026, 12, 19)
        checkIns.answer(day, humor.id, AnswerValue.Scale(5))
        checkIns.complete(day)

        val calDay = overview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == day }
        assertFalse(calDay.allHabitsDone)
    }

    @Test
    fun allHabitsDone_falseWhenOneMissed() = runTest {
        currentLocal = LocalDateTime.of(2026, 12, 18, 12, 0)
        val checkIns = setupCheckIns(backgroundScope)
        categories.activateFromCatalog(listOf("agua", "remedios"))
        val all = categories.observeAll().first()
        val agua = all.first { it.catalogKey == "agua" }
        val remedios = all.first { it.catalogKey == "remedios" }

        val day = LocalDate.of(2026, 12, 18)
        checkIns.answer(day, agua.id, AnswerValue.Number(2000.0))
        checkIns.answer(day, remedios.id, AnswerValue.YesNo(false))
        checkIns.complete(day)

        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        val partial = overview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == day }
        assertFalse(partial.allHabitsDone)

        checkIns.answer(day, remedios.id, AnswerValue.YesNo(true))
        val complete = overview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == day }
        assertTrue(complete.allHabitsDone)
    }

    @Test
    fun pausedDayFlagged() = runTest {
        val day = LocalDate.of(2026, 12, 17)
        db.days().upsert(DayEntity(day.toEpochDay(), checkInCompletedAt = null, paused = true))

        val calDay = overview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == day }
        assertTrue(calDay.paused)
    }

    @Test
    fun futureDaysFlagged() = runTest {
        val days = overview.observeMonth(YearMonth.of(2026, 12)).first()
        val dec19 = days.first { it.date == LocalDate.of(2026, 12, 19) }
        val dec20 = days.first { it.date == LocalDate.of(2026, 12, 20) }
        assertFalse(dec19.isFuture)
        assertTrue(dec20.isFuture)
    }

    @Test
    fun markersFromSources() = runTest {
        val dec20 = LocalDate.of(2026, 12, 20)
        markerSources.add(DayMarkerSource { from, to ->
            flowOf(if (dec20 in from..to) setOf(dec20) else emptySet())
        })

        val days = overview.observeMonth(YearMonth.of(2026, 12)).first()
        for (d in days) {
            assertEquals(d.date == dec20, d.hasMarkers, "Unexpected hasMarkers for ${d.date}")
        }
    }

    @Test
    fun markersFromSources_reEmitLiveWhenSourceUpdates() = runTest {
        val dec20 = LocalDate.of(2026, 12, 20)
        val liveMarkers = MutableStateFlow<Set<LocalDate>>(emptySet())
        markerSources.add(DayMarkerSource { _, _ -> liveMarkers })

        val emissions = MutableStateFlow<List<CalendarDay>>(emptyList())
        val job = backgroundScope.launch {
            overview.observeMonth(YearMonth.of(2026, 12)).collect { emissions.value = it }
        }

        val initial = emissions.first { it.size == 31 }
        assertFalse(initial.first { it.date == dec20 }.hasMarkers)

        liveMarkers.value = setOf(dec20)

        val updated = emissions.first { days -> days.firstOrNull { it.date == dec20 }?.hasMarkers == true }
        assertTrue(updated.first { it.date == dec20 }.hasMarkers)
        job.cancel()
    }

    @Test
    fun habitMarks_andMoodLevels_returnExpectedMaps() = runTest {
        currentLocal = LocalDateTime.of(2026, 12, 16, 12, 0)
        val checkIns = setupCheckIns(backgroundScope, LocalDate.of(2026, 12, 16))
        categories.activateFromCatalog(listOf("humor", "remedios", "agua"))
        val all = categories.observeAll().first()
        val humor = all.first { it.catalogKey == "humor" }
        val remedios = all.first { it.catalogKey == "remedios" }
        val agua = all.first { it.catalogKey == "agua" }

        val d16 = LocalDate.of(2026, 12, 16)
        val d17 = LocalDate.of(2026, 12, 17)
        val d18 = LocalDate.of(2026, 12, 18)
        val d19 = LocalDate.of(2026, 12, 19)

        checkIns.answer(d16, humor.id, AnswerValue.Scale(5))
        checkIns.answer(d16, remedios.id, AnswerValue.YesNo(true))
        checkIns.answer(d16, agua.id, AnswerValue.Number(2000.0))
        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        db.days().upsert(DayEntity(d17.toEpochDay(), null, paused = true))
        checkIns.answer(d18, humor.id, AnswerValue.Scale(2))
        checkIns.answer(d18, remedios.id, AnswerValue.YesNo(false))

        val marks = overview.habitMarks(remedios, d16, d19)
        assertEquals(DayMark.DONE, marks[d16])
        assertEquals(DayMark.SKIP, marks[d17])
        assertEquals(DayMark.MISSED, marks[d18])
        assertEquals(DayMark.SKIP, marks[d19])

        val batchMarks = overview.habitMarksForAll(listOf(remedios, agua), d16, d19)
        assertEquals(marks, batchMarks[remedios.id])
        assertEquals(DayMark.DONE, batchMarks[agua.id]?.get(d16))
        assertEquals(DayMark.SKIP, batchMarks[agua.id]?.get(d17))
        assertEquals(DayMark.MISSED, batchMarks[agua.id]?.get(d18))

        val moods = overview.moodLevels(d16, d19)
        assertEquals(mapOf(d16 to 5, d18 to 2), moods)
    }

    @Test
    fun allHabitsDone_preservesPastDayAfterFrequencyChange() = runTest {
        val tuesday = LocalDate.of(2026, 12, 15)
        currentLocal = LocalDateTime.of(2026, 12, 15, 12, 0)
        val checkIns = setupCheckIns(backgroundScope, tuesday)
        categories.activateFromCatalog(listOf("remedios"))
        val cat = categories.observeAll().first().single()

        checkIns.answer(tuesday, cat.id, AnswerValue.YesNo(true))
        checkIns.complete(tuesday)

        // On Thursday Dec 17, change frequency to Mon/Wed/Fri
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

        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        val tuesdayCal = overview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == tuesday }
        assertTrue(tuesdayCal.allHabitsDone)
    }

    @Test
    fun futureDay_suppressesMoodCheckInAndPaused_keepsMarkers() = runTest {
        // Simulate recording data on Dec 20 then moving west across timezones back to Dec 19
        currentLocal = LocalDateTime.of(2026, 12, 20, 12, 0)
        val checkIns = setupCheckIns(backgroundScope, LocalDate.of(2026, 12, 1))
        categories.activateFromCatalog(listOf("humor"))
        val humor = categories.observeAll().first().single()
        val dec20 = LocalDate.of(2026, 12, 20)
        checkIns.answer(dec20, humor.id, AnswerValue.Scale(5))
        db.days().upsert(DayEntity(dec20.toEpochDay(), checkInCompletedAt = 100L, paused = true))
        markerSources.add(DayMarkerSource { from, to ->
            flowOf(if (dec20 in from..to) setOf(dec20) else emptySet())
        })

        currentLocal = LocalDateTime.of(2026, 12, 19, 12, 0)
        val calDay = overview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == dec20 }
        assertTrue(calDay.isFuture)
        assertNull(calDay.moodLevel)
        assertFalse(calDay.checkInDone)
        assertFalse(calDay.paused)
        assertFalse(calDay.allHabitsDone)
        assertTrue(calDay.hasMarkers)
    }

    private suspend fun insertSession(
        day: LocalDate,
        startedAt: LocalDateTime = day.atTime(18, 0),
        endedAt: LocalDateTime? = startedAt.plusMinutes(50),
    ): Long = db.sessions().insertSession(
        WorkoutSessionEntity(
            workoutId = null,
            name = "Treino A",
            epochDay = day.toEpochDay(),
            startedAt = startedAt.atZone(sp).toInstant().toEpochMilli(),
            endedAt = endedAt?.atZone(sp)?.toInstant()?.toEpochMilli(),
            lastActivityAt = startedAt.atZone(sp).toInstant().toEpochMilli(),
        ),
    )

    @Test
    fun month_marksWorkoutDays() = runTest {
        val dec10 = LocalDate.of(2026, 12, 10)
        val dec15 = LocalDate.of(2026, 12, 15)
        insertSession(dec10)
        insertSession(dec15)

        val days = overview.observeMonth(YearMonth.of(2026, 12)).first()
        for (d in days) {
            assertEquals(d.date == dec10 || d.date == dec15, d.hasWorkout, "Unexpected hasWorkout for ${d.date}")
        }
    }

    @Test
    fun month_runningWorkout_isNotMarked() = runTest {
        val dec19 = LocalDate.of(2026, 12, 19)
        insertSession(dec19, endedAt = null)

        val calDay = overview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == dec19 }
        assertFalse(calDay.hasWorkout)
    }

    @Test
    fun workoutDoesNotSetHasMarkers() = runTest {
        val dec12 = LocalDate.of(2026, 12, 12)
        insertSession(dec12)

        val calDay = overview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == dec12 }
        assertTrue(calDay.hasWorkout)
        assertFalse(calDay.hasMarkers)
    }

    @Test
    fun workoutAt2am_marksLogicalDay() = runTest {
        // 02:00 de 15/12 pertence ao dia lógico 14/12.
        val logical = logicalDay.dayOf(LocalDateTime.of(2026, 12, 15, 2, 0).atZone(sp).toInstant())
        insertSession(logical, startedAt = LocalDateTime.of(2026, 12, 15, 2, 0))

        val days = overview.observeMonth(YearMonth.of(2026, 12)).first()
        assertTrue(days.first { it.date == LocalDate.of(2026, 12, 14) }.hasWorkout)
        assertFalse(days.first { it.date == LocalDate.of(2026, 12, 15) }.hasWorkout)
    }

    @Test
    fun deletedWorkout_unmarks() = runTest {
        val dec14 = LocalDate.of(2026, 12, 14)
        val id = insertSession(dec14)
        assertTrue(overview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == dec14 }.hasWorkout)

        history.delete(id)
        assertFalse(overview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == dec14 }.hasWorkout)
    }

    @Test
    fun futureDay_suppressesWorkout() = runTest {
        val dec25 = LocalDate.of(2026, 12, 25)
        insertSession(dec25)

        val calDay = overview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == dec25 }
        assertTrue(calDay.isFuture)
        assertFalse(calDay.hasWorkout)
    }
}
