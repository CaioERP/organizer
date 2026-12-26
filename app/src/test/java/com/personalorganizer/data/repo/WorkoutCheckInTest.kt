package com.personalorganizer.data.repo

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.DayEntity
import com.personalorganizer.data.db.EntryEntity
import com.personalorganizer.data.db.WorkoutSessionEntity
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.appJson
import com.personalorganizer.domain.workout.workoutMinutes
import kotlinx.coroutines.CoroutineScope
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
class WorkoutCheckInTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private var now = LocalDateTime.of(2026, 12, 1, 12, 0)
    private val today = LocalDate.of(2026, 12, 24)
    private lateinit var db: AppDatabase
    private lateinit var categories: CategoryRepository
    private lateinit var checkIns: CheckInRepository
    private lateinit var workoutCheckIn: WorkoutCheckIn

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val clock = object : Clock() {
            override fun getZone(): ZoneId = sp
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant() = now.atZone(sp).toInstant()
        }
        val logicalDay = LogicalDay(clock) { sp }
        categories = CategoryRepository(db, logicalDay)
        val store = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO),
            produceFile = { File(tempFolder.newFolder(), "settings.preferences_pb") },
        )
        checkIns = CheckInRepository(db, logicalDay, categories, SettingsRepository(store))
        workoutCheckIn = WorkoutCheckIn(db, checkIns, categories)
    }

    @After
    fun tearDown() {
        db.close()
    }

    /** Ativa o hábito do catálogo num dia antigo, para valer nos dias de teste, e volta o relógio para hoje. */
    private suspend fun exercise(): Long {
        categories.activateFromCatalog(listOf("exercicio"))
        now = LocalDateTime.of(2026, 12, 24, 12, 0)
        return db.categories().getByKey("exercicio")!!.id
    }

    private suspend fun session(
        day: LocalDate = today,
        start: LocalDateTime = LocalDateTime.of(2026, 12, 24, 10, 0),
        end: LocalDateTime? = start.plusMinutes(45),
    ): Long = db.sessions().insertSession(
        WorkoutSessionEntity(
            workoutId = null,
            name = "Treino A",
            epochDay = day.toEpochDay(),
            startedAt = start.atZone(sp).toInstant().toEpochMilli(),
            endedAt = end?.atZone(sp)?.toInstant()?.toEpochMilli(),
            lastActivityAt = start.atZone(sp).toInstant().toEpochMilli(),
        ),
    )

    private suspend fun entry(day: LocalDate, categoryId: Long): EntryEntity? =
        db.entries().get(day.toEpochDay(), categoryId)

    private suspend fun value(day: LocalDate, categoryId: Long): AnswerValue? =
        entry(day, categoryId)?.valueJson?.let { appJson.decodeFromString<AnswerValue>(it) }

    private val gym45 = AnswerValue.YesDetail(yes = true, option = "Academia", number = 45)

    @Test
    fun noAnswer_becomesYesWithGymAndMinutes() = runTest {
        val id = exercise()

        assertTrue(workoutCheckIn.markFinished(session()))

        assertEquals(gym45, value(today, id))
    }

    @Test
    fun no_becomesYes() = runTest {
        val id = exercise()
        checkIns.answer(today, id, AnswerValue.YesDetail(false, null, null))

        assertTrue(workoutCheckIn.markFinished(session()))

        assertEquals(gym45, value(today, id))
    }

    @Test
    fun skipped_becomesYes() = runTest {
        val id = exercise()
        checkIns.skip(today, id)

        assertTrue(workoutCheckIn.markFinished(session()))

        assertEquals(gym45, value(today, id))
        assertFalse(assertNotNull(entry(today, id)).skipped)
    }

    @Test
    fun yes_isKeptEvenWithoutOption() = runTest {
        val id = exercise()
        val own = AnswerValue.YesDetail(yes = true, option = null, number = null)
        checkIns.answer(today, id, own)

        assertFalse(workoutCheckIn.markFinished(session()))

        assertEquals(own, value(today, id))
    }

    @Test
    fun secondWorkoutSameDay_keepsFirst() = runTest {
        val id = exercise()
        assertTrue(workoutCheckIn.markFinished(session()))
        val second = session(
            start = LocalDateTime.of(2026, 12, 24, 11, 0),
            end = LocalDateTime.of(2026, 12, 24, 12, 0),
        )

        assertFalse(workoutCheckIn.markFinished(second))

        assertEquals(gym45, value(today, id))
    }

    @Test
    fun optionRemoved_marksWithoutOption() = runTest {
        val id = exercise()
        val habit = categories.get(id)!!
        val config = habit.config as CategoryConfig.YesDetail
        categories.update(
            id,
            CategoryDraft(
                habit.name, habit.emoji, habit.colorIndex, habit.prompt,
                config.copy(options = listOf("Caminhada", "Bike")), habit.frequency,
            ),
        )

        assertTrue(workoutCheckIn.markFinished(session()))

        assertEquals(AnswerValue.YesDetail(yes = true, option = null, number = 45), value(today, id))
    }

    @Test
    fun noDurationQuestion_marksWithoutNumber() = runTest {
        val id = exercise()
        val habit = categories.get(id)!!
        val config = habit.config as CategoryConfig.YesDetail
        categories.update(
            id,
            CategoryDraft(
                habit.name, habit.emoji, habit.colorIndex, habit.prompt,
                config.copy(numberChoices = emptyList()), habit.frequency,
            ),
        )

        assertTrue(workoutCheckIn.markFinished(session()))

        assertEquals(AnswerValue.YesDetail(yes = true, option = "Academia", number = null), value(today, id))
    }

    @Test
    fun habitArchived_doesNothing() = runTest {
        val id = exercise()
        categories.archive(id)

        assertFalse(workoutCheckIn.markFinished(session()))

        assertNull(entry(today, id))
    }

    @Test
    fun habitMissing_doesNothing() = runTest {
        val finished = session()

        assertFalse(workoutCheckIn.markFinished(finished))

        assertEquals(emptyList(), db.entries().getForCategory(1))
    }

    @Test
    fun habitNotOnThatWeekday_doesNothing() = runTest {
        val id = exercise()
        val habit = categories.get(id)!!
        // 24/12/2026 é quinta (4): o hábito vale só às segundas.
        categories.update(
            id,
            CategoryDraft(
                habit.name, habit.emoji, habit.colorIndex, habit.prompt,
                habit.config, Frequency.SpecificDays(setOf(1)),
            ),
        )

        assertFalse(workoutCheckIn.markFinished(session()))

        assertNull(entry(today, id))
    }

    @Test
    fun renamedHabit_isStillFound() = runTest {
        val id = exercise()
        val habit = categories.get(id)!!
        categories.update(
            id,
            CategoryDraft(habit.name + " extra", habit.emoji, habit.colorIndex, habit.prompt, habit.config, habit.frequency),
        )

        assertTrue(workoutCheckIn.markFinished(session()))

        assertEquals(gym45, value(today, id))
    }

    @Test
    fun ownHabitCalledExercicio_isIgnored() = runTest {
        now = LocalDateTime.of(2026, 12, 1, 12, 0)
        val id = categories.create(
            CategoryDraft(
                name = "Exercício",
                emoji = "🏃",
                colorIndex = 2,
                prompt = "Fez exercício hoje?",
                config = CategoryConfig.YesDetail(null, listOf("Academia"), null, "min", listOf(30)),
                frequency = Frequency.Daily,
            ),
        )
        now = LocalDateTime.of(2026, 12, 24, 12, 0)

        assertFalse(workoutCheckIn.markFinished(session()))

        assertNull(entry(today, id))
    }

    @Test
    fun oldDay_doesNothing() = runTest {
        val id = exercise()
        val old = today.minusDays(10)

        val finished = session(day = old, start = LocalDateTime.of(2026, 12, 14, 10, 0))

        assertFalse(workoutCheckIn.markFinished(finished))
        assertNull(entry(old, id))
    }

    @Test
    fun oldDayWithCompletedCheckIn_isMarked() = runTest {
        val id = exercise()
        val old = today.minusDays(10)
        db.days().upsert(DayEntity(epochDay = old.toEpochDay(), checkInCompletedAt = 1L, paused = false))

        val finished = session(day = old, start = LocalDateTime.of(2026, 12, 14, 10, 0))

        assertTrue(workoutCheckIn.markFinished(finished))
        assertEquals(gym45, value(old, id))
    }

    @Test
    fun startedBeforeRollover_marksWorkoutDay() = runTest {
        val id = exercise()
        val workoutDay = LocalDate.of(2026, 12, 23)
        val finished = session(
            day = workoutDay,
            start = LocalDateTime.of(2026, 12, 23, 23, 50),
            end = LocalDateTime.of(2026, 12, 24, 0, 30),
        )

        assertTrue(workoutCheckIn.markFinished(finished))

        assertEquals(AnswerValue.YesDetail(yes = true, option = "Academia", number = 40), value(workoutDay, id))
        assertNull(entry(today, id))
    }

    @Test
    fun pausedDay_staysPaused() = runTest {
        val id = exercise()
        db.days().upsert(DayEntity(epochDay = today.toEpochDay(), checkInCompletedAt = null, paused = true))

        assertTrue(workoutCheckIn.markFinished(session()))

        assertEquals(gym45, value(today, id))
        assertTrue(assertNotNull(db.days().get(today.toEpochDay())).paused)
    }

    @Test
    fun doesNotCompleteCheckIn() = runTest {
        exercise()

        assertTrue(workoutCheckIn.markFinished(session()))

        assertNull(db.days().get(today.toEpochDay())?.checkInCompletedAt)
    }

    @Test
    fun runningSession_doesNothing() = runTest {
        val id = exercise()

        assertFalse(workoutCheckIn.markFinished(session(end = null)))
        assertFalse(workoutCheckIn.markFinished(9_999))

        assertNull(entry(today, id))
    }

    @Test
    fun minutes_roundAndNeverZero() {
        assertEquals(1, workoutMinutes(0, 20_000))
        assertEquals(53, workoutMinutes(0, (52 * 60 + 40) * 1_000L))
        assertEquals(1, workoutMinutes(5_000_000, 1_000_000))
        assertEquals(45, workoutMinutes(0, 45 * 60_000L))
    }

    @Test
    fun numberChoicesWith_insertsInOrderOnlyWhenMissing() {
        assertEquals(listOf(15, 30, 45, 52, 60), numberChoicesWith(listOf(15, 30, 45, 60), 52))
        assertEquals(listOf(60, 15), numberChoicesWith(listOf(60, 15), 15))
        assertEquals(listOf(60, 15), numberChoicesWith(listOf(60, 15), null))
        assertEquals(listOf(15, 45, 60), numberChoicesWith(listOf(60, 15), 45))
    }
}
