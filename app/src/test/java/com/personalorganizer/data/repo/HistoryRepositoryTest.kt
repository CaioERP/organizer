package com.personalorganizer.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.domain.workout.ConfirmResult
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseHistoryRow
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.RecordKind
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.domain.workout.WorkoutSession
import com.personalorganizer.domain.workout.chartSeries
import com.personalorganizer.domain.workout.recordSet
import com.personalorganizer.domain.workout.recordsOf
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class HistoryRepositoryTest {
    private val sp = ZoneId.of("America/Sao_Paulo")

    private class MutableClock(@Volatile var now: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = now
    }

    private val clock = MutableClock(Instant.EPOCH)
    private lateinit var db: AppDatabase
    private lateinit var exercises: ExerciseRepository
    private lateinit var workouts: WorkoutRepository
    private lateinit var sessions: SessionRepository
    private lateinit var repo: HistoryRepository

    @Before
    fun setUp() {
        at(24, 12)
        val context: Context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val logicalDay = LogicalDay(clock) { sp }
        exercises = ExerciseRepository(db, clock)
        workouts = WorkoutRepository(db, clock, exercises)
        sessions = SessionRepository(db, logicalDay, exercises)
        repo = HistoryRepository(db, logicalDay)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun instant(day: Int, hour: Int, minute: Int = 0): Instant =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(sp).toInstant()

    private fun at(day: Int, hour: Int, minute: Int = 0) {
        clock.now = instant(day, hour, minute)
    }

    private fun date(day: Int) = LocalDate.of(2026, 12, day)

    private fun millis(day: Int, hour: Int, minute: Int = 0) = instant(day, hour, minute).toEpochMilli()

    private fun load(load: Int?, reps: Int = 8) = SetValues(loadGrams = load, reps = reps)

    private suspend fun own(
        name: String,
        type: ExerciseType = ExerciseType.LOAD_REPS,
        muscle: MuscleGroup = MuscleGroup.CHEST,
        rest: Int = 90,
    ): Long = exercises.create(
        ExerciseDraft(
            name = name,
            muscle = muscle,
            type = type,
            equipment = if (type == ExerciseType.LOAD_REPS) Equipment.BARBELL else null,
            loadStepGrams = 2_500,
            note = null,
            defaultRestSeconds = rest,
        ),
    )

    private suspend fun session(id: Long): WorkoutSession = assertNotNull(sessions.observeSession(id).first())

    private suspend fun startId(workoutId: Long? = null): Long =
        assertIs<StartResult.Started>(sessions.start(workoutId)).id

    /** Confirma exatamente as séries dadas em cada exercício do treino em andamento, na ordem deles. */
    private suspend fun fill(id: Long, vararg plan: List<SetValues>) {
        plan.forEachIndexed { exercise, sets ->
            while (session(id).exercises[exercise].sets.size < sets.size) {
                sessions.addSet(session(id).exercises[exercise].id, warmup = false)
            }
            sets.forEachIndexed { index, values ->
                val set = session(id).exercises[exercise].sets[index].id
                sessions.updateValues(set, values)
                assertIs<ConfirmResult.Confirmed>(sessions.confirm(set))
            }
        }
    }

    /** Um treino avulso de uma hora, começado no relógio de agora e encerrado. */
    private suspend fun done(vararg plan: Pair<Long, List<SetValues>>): Long {
        val id = startId()
        sessions.addExercises(id, plan.map { it.first })
        fill(id, *plan.map { it.second }.toTypedArray())
        clock.now = clock.now.plusSeconds(3_600)
        assertTrue(sessions.finish(id))
        return id
    }

    private suspend fun draft(id: Long): SessionDraft = assertNotNull(repo.draftOf(id))

    private fun SessionDraft.editSets(exercise: Int, edit: (List<DraftSet>) -> List<DraftSet>) = copy(
        exercises = exercises.mapIndexed { index, it -> if (index == exercise) it.copy(sets = edit(it.sets)) else it },
    )

    private suspend fun record(exerciseId: Long): SetValues? {
        val history = assertNotNull(repo.observeExercise(exerciseId).first())
        return recordSet(history.type, history.sets)?.values
    }

    private fun count(table: String): Int = db.query("SELECT COUNT(*) FROM $table", null).use {
        it.moveToFirst()
        it.getInt(0)
    }

    @Test
    fun runningWorkout_isNowhere() = runBlocking {
        val e = own("Supino")
        val id = startId()
        sessions.addExercises(id, listOf(e))
        fill(id, listOf(load(40_000)))
        val before = session(id)

        assertEquals(emptyList(), repo.observeEntries().first())
        assertNull(repo.observeExercise(e).first())
        assertEquals(emptyList(), repo.observeExercisesDone().first())
        assertEquals(emptyMap(), repo.observeWeekSets().first())
        assertNull(repo.draftOf(id))
        val draft = SessionDraft(id, date(24), LocalTime.of(12, 0), LocalTime.of(13, 0), emptyList())
        assertEquals(SaveDraftResult.Gone, repo.save(draft))
        repo.delete(id)
        assertEquals(before, session(id))
    }

    @Test
    fun entries_newestFirst() = runBlocking {
        val e = own("Supino")
        at(21, 10)
        val first = done(e to listOf(load(40_000)))
        at(23, 8)
        val second = done(e to listOf(load(40_000)))
        at(23, 19)
        val third = done(e to listOf(load(40_000)))

        val entries = repo.observeEntries().first()

        assertEquals(listOf(third, second, first), entries.map { it.id })
        assertEquals(
            HistoryEntry(first, "Treino avulso", date(21), millis(21, 10), millis(21, 11)),
            entries.last(),
        )
    }

    @Test
    fun exercisesDone_lastDayThenName() = runBlocking {
        val a = own("Voador")
        val b = own("Ábdomen", ExerciseType.BODYWEIGHT, MuscleGroup.ABS)
        val c = own("Supino")
        at(21, 10)
        done(a to listOf(load(10_000)), c to listOf(load(60_000)))
        at(23, 10)
        done(a to listOf(load(12_000)), b to listOf(SetValues(reps = 20)))

        val rows = repo.observeExercisesDone().first()

        assertEquals(listOf(b, a, c), rows.map { it.exerciseId })
        assertEquals(
            ExerciseHistoryRow(a, "Voador", ExerciseType.LOAD_REPS, date(23), load(12_000)),
            rows[1],
        )
    }

    @Test
    fun draft_ofWorkoutStartedAt2am_keepsLogicalDay() = runBlocking {
        val e = own("Supino")
        at(24, 2)
        val id = done(e to listOf(load(40_000)))

        val draft = draft(id)

        assertEquals(date(23), draft.day)
        assertEquals(LocalTime.of(2, 0), draft.start)
        assertEquals(LocalTime.of(3, 0), draft.end)
        val exercise = draft.exercises.single()
        val stored = session(id).exercises.single()
        assertEquals(DraftExercise(stored.id, e, "Supino", ExerciseType.LOAD_REPS, exercise.sets), exercise)
        assertEquals(listOf(DraftSet(stored.sets.single().id, warmup = false, load(40_000))), exercise.sets)
    }

    @Test
    fun save_unchanged_keepsEverything() = runBlocking {
        val w = workouts.create("Treino A")
        workouts.addExercises(w, listOf(own("Supino"), own("Remada")))
        workouts.joinWithNext(workouts.observeWorkout(w).first()!!.items[0].id)
        val id = startId(w)
        clock.now = clock.now.plusMillis(12_345)
        fill(id, listOf(load(40_000)), listOf(load(30_000)))
        clock.now = clock.now.plusMillis(3_000_777)
        assertTrue(sessions.finish(id))
        val before = session(id)
        clock.now = clock.now.plusSeconds(86_400)

        assertEquals(SaveDraftResult.Saved, repo.save(draft(id)))

        assertEquals(before, session(id))
    }

    @Test
    fun save_changesDayKeepingTimes() = runBlocking {
        val id = done(own("Supino") to listOf(load(40_000)))
        val confirmedAt = session(id).exercises[0].sets[0].confirmedAt

        assertEquals(SaveDraftResult.Saved, repo.save(draft(id).copy(day = date(21))))

        val saved = session(id)
        assertEquals(date(21), saved.day)
        assertEquals(millis(21, 12), saved.startedAt)
        assertEquals(millis(21, 13), saved.endedAt)
        assertEquals(confirmedAt, saved.exercises[0].sets[0].confirmedAt)
        assertEquals(date(21), repo.observeEntries().first().single().day)
    }

    @Test
    fun save_endBeforeStart_isNextDay() = runBlocking {
        val id = done(own("Supino") to listOf(load(40_000)))

        repo.save(draft(id).copy(day = date(23), start = LocalTime.of(23, 0), end = LocalTime.of(0, 30)))

        assertEquals(millis(23, 23), session(id).startedAt)
        assertEquals(millis(24, 0, 30), session(id).endedAt)
        assertEquals(date(23), session(id).day)
    }

    @Test
    fun save_endInTheStartingMinute_isNotNextDay() = runBlocking {
        at(24, 12)
        clock.now = clock.now.plusSeconds(30)
        val id = done(own("Supino") to listOf(load(40_000)))
        val startedAt = session(id).startedAt

        repo.save(draft(id).copy(end = LocalTime.of(12, 0)))

        assertEquals(startedAt, session(id).startedAt)
        assertEquals(startedAt, session(id).endedAt)
    }

    @Test
    fun save_2amStart_isStoredOnNextCalendarDay() = runBlocking {
        val id = done(own("Supino") to listOf(load(40_000)))

        repo.save(draft(id).copy(day = date(22), start = LocalTime.of(2, 0), end = LocalTime.of(3, 0)))

        val saved = session(id)
        assertEquals(date(22), saved.day)
        assertEquals(millis(23, 2), saved.startedAt)
        assertEquals(millis(23, 3), saved.endedAt)
        assertEquals(date(22), draft(id).day)
    }

    @Test
    fun save_addsSetsAndExercises_confirmedAtTheEnd() = runBlocking {
        val a = own("Supino")
        val b = own("Prancha", ExerciseType.TIME, MuscleGroup.ABS, rest = 45)
        val id = done(a to listOf(load(40_000)))
        val original = session(id).exercises[0].sets[0]
        val draft = draft(id)

        val result = repo.save(
            draft.editSets(0) {
                it + DraftSet(null, warmup = false, load(42_500)) + DraftSet(null, warmup = true, load(20_000))
            }.let {
                it.copy(
                    exercises = it.exercises + DraftExercise(
                        id = null,
                        exerciseId = b,
                        name = "Prancha",
                        type = ExerciseType.TIME,
                        sets = listOf(DraftSet(null, warmup = false, SetValues(seconds = 40))),
                    ),
                )
            },
        )

        assertEquals(SaveDraftResult.Saved, result)
        val saved = session(id)
        val (first, added) = saved.exercises
        // O aquecimento acrescentado passa para a frente, como num treino feito no app.
        assertEquals(listOf(true, false, false), first.sets.map { it.warmup })
        assertEquals(listOf(load(20_000), load(40_000), load(42_500)), first.sets.map { it.values })
        assertEquals(original.id, first.sets[1].id)
        assertEquals(original.confirmedAt, first.sets[1].confirmedAt)
        assertEquals(listOf(saved.endedAt, saved.endedAt), listOf(first.sets[0], first.sets[2]).map { it.confirmedAt })
        assertEquals(listOf("Prancha", MuscleGroup.ABS, ExerciseType.TIME, 45), listOf(added.name, added.muscle, added.type, added.restSeconds))
        assertEquals(30, added.targetSeconds)
        assertEquals(saved.endedAt, added.sets.single().confirmedAt)
    }

    @Test
    fun save_futureDay_isRefused() = runBlocking {
        val id = done(own("Supino") to listOf(load(40_000)))
        val before = session(id)

        val result = repo.save(draft(id).copy(day = date(25)))

        assertEquals(SaveDraftResult.Invalid(DraftProblem.FUTURE_DAY), result)
        assertEquals(before, session(id))
    }

    @Test
    fun save_withoutSets_isRefused() = runBlocking {
        val id = done(own("Supino") to listOf(load(40_000)))
        val before = session(id)
        val draft = draft(id)

        for (empty in listOf(draft.editSets(0) { emptyList() }, draft.copy(exercises = emptyList()))) {
            assertEquals(SaveDraftResult.Invalid(DraftProblem.NO_SETS), repo.save(empty))
        }

        assertEquals(before, session(id))
    }

    @Test
    fun save_missingLoad_isRefused() = runBlocking {
        val id = done(own("Supino") to listOf(load(40_000)))
        val before = session(id)

        val result = repo.save(draft(id).editSets(0) { it + DraftSet(null, warmup = false, load(null)) })

        assertEquals(SaveDraftResult.Invalid(DraftProblem.MISSING_VALUE), result)
        assertEquals(before, session(id))
    }

    @Test
    fun save_fixingLoad_fixesRecord() = runBlocking {
        val e = own("Supino")
        at(21, 10)
        done(e to listOf(load(37_500)))
        at(23, 10)
        val id = done(e to listOf(load(400_000)))
        assertEquals(load(400_000), record(e))

        repo.save(draft(id).editSets(0) { sets -> sets.map { it.copy(values = load(40_000)) } })

        assertEquals(load(40_000), record(e))
        val series = chartSeries(assertNotNull(repo.observeExercise(e).first())).single()
        assertEquals(listOf(37_500, 40_000), series.points.map { it.value })
        assertEquals(1, series.recordIndex)
    }

    @Test
    fun save_removingHalfOfPair_breaksPair() = runBlocking {
        val w = workouts.create("Treino A")
        workouts.addExercises(w, listOf(own("A"), own("B"), own("C")))
        workouts.joinWithNext(workouts.observeWorkout(w).first()!!.items[0].id)
        val id = startId(w)
        fill(id, listOf(load(10_000)), listOf(load(20_000)), listOf(load(30_000)))
        assertTrue(sessions.finish(id))

        repo.save(draft(id).editSets(0) { emptyList() })

        val saved = session(id)
        assertEquals(listOf("B", "C"), saved.exercises.map { it.name })
        assertEquals(listOf(false, false), saved.exercises.map { it.supersetWithNext })
        assertEquals(2, count("workout_session_exercises"))
        assertEquals(2, count("workout_sets"))
        db.query("SELECT position FROM workout_session_exercises ORDER BY id", null).use {
            val positions = buildList { while (it.moveToNext()) add(it.getInt(0)) }
            assertEquals(listOf(0, 1), positions)
        }
    }

    @Test
    fun save_deletedMeanwhile_isGone() = runBlocking {
        val id = done(own("Supino") to listOf(load(40_000)))
        val draft = draft(id)
        repo.delete(id)

        assertEquals(SaveDraftResult.Gone, repo.save(draft))

        assertEquals(0, count("workout_sessions"))
        assertEquals(0, count("workout_sets"))
    }

    @Test
    fun save_failure_changesNothing() = runBlocking {
        val id = done(own("Supino") to listOf(load(40_000), load(40_000)))
        val before = session(id)
        val draft = draft(id)
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_insert BEFORE INSERT ON workout_sets BEGIN SELECT RAISE(ABORT, 'falhou'); END",
        )

        // Muda o dia e uma carga e apaga uma série antes de chegar à inserção que falha.
        assertFails {
            repo.save(
                draft.copy(day = date(21)).editSets(0) {
                    listOf(it[0].copy(values = load(45_000)), DraftSet(null, warmup = false, load(50_000)))
                },
            )
        }

        assertEquals(before, session(id))
    }

    @Test
    fun delete_removesSetsAndUpdatesEvolution() = runBlocking {
        val e = own("Supino")
        at(21, 10)
        done(e to listOf(load(40_000)))
        at(23, 10)
        val id = done(e to listOf(load(50_000), load(50_000)))

        repo.delete(id)

        assertEquals(load(40_000), record(e))
        assertEquals(date(21), repo.observeExercisesDone().first().single().lastDay)
        assertEquals(mapOf(MuscleGroup.CHEST to 1), repo.observeWeekSets().first())
        assertEquals(1, count("workout_sessions"))
        assertEquals(1, count("workout_session_exercises"))
        assertEquals(1, count("workout_sets"))
    }

    @Test
    fun archivedExercise_keepsHistory() = runBlocking {
        val e = own("Supino")
        val id = done(e to listOf(load(40_000)))

        exercises.delete(e)

        val history = assertNotNull(repo.observeExercise(e).first())
        assertEquals("Supino", history.name)
        assertEquals(MuscleGroup.CHEST, history.muscle)
        assertEquals(listOf(load(40_000)), history.sets.map { it.values })
        assertEquals(listOf(e), repo.observeExercisesDone().first().map { it.exerciseId })
        assertEquals(SaveDraftResult.Saved, repo.save(draft(id)))
    }

    @Test
    fun sessionDetail_recordsUseOnlyEarlierWorkouts() = runBlocking {
        val e = own("Supino")
        at(20, 10)
        done(e to listOf(load(40_000)))
        at(21, 10)
        val middle = done(e to listOf(load(45_000)))
        at(23, 10)
        done(e to listOf(load(60_000)))

        val exercise = session(middle).exercises.single()

        assertEquals(40_000, exercise.best?.loadGrams)
        assertEquals(mapOf(exercise.sets.single().id to RecordKind.LOAD), recordsOf(exercise))
    }

    @Test
    fun week_rollsOver() = runBlocking {
        val e = own("Supino")
        val back = own("Remada", muscle = MuscleGroup.BACK)
        at(19, 10)
        done(back to listOf(load(30_000)))
        at(24, 10)
        done(e to listOf(load(40_000), load(40_000)))
        // Sábado 26 ainda, a 200 ms da virada para o domingo 27.
        clock.now = instant(27, 4).minusMillis(200)
        val emitted = Channel<Map<MuscleGroup, Int>>(Channel.UNLIMITED)
        val collecting = launch { repo.observeWeekSets().collect { emitted.send(it) } }

        withTimeout(10_000) {
            assertEquals(mapOf(MuscleGroup.CHEST to 2), emitted.receive())
            at(27, 4)
            assertEquals(emptyMap(), emitted.receive())
        }
        collecting.cancel()
    }

    @Test
    fun save_addedSet_doesNotStealExistingRecord() = runBlocking {
        val e = own("Supino")
        at(20, 10)
        done(e to listOf(load(40_000)))

        at(23, 19)
        val id = startId()
        sessions.addExercises(id, listOf(e))
        at(23, 19, 55)
        fill(id, listOf(load(42_500)))
        at(23, 20, 0)
        assertTrue(sessions.finish(id))

        val originalSet = session(id).exercises.single().sets.single()
        assertEquals(millis(23, 19, 55), originalSet.confirmedAt)

        val result = repo.save(
            draft(id).copy(end = LocalTime.of(19, 30)).editSets(0) {
                it + DraftSet(null, warmup = false, load(45_000))
            },
        )

        assertEquals(SaveDraftResult.Saved, result)
        val savedExercise = session(id).exercises.single()
        val (kept, added) = savedExercise.sets
        assertEquals(millis(23, 19, 55), kept.confirmedAt)
        assertEquals(millis(23, 19, 55), added.confirmedAt)
        assertEquals(
            mapOf(kept.id to RecordKind.LOAD, added.id to RecordKind.LOAD),
            recordsOf(savedExercise),
        )
    }

    @Test
    fun observeDaysWithWorkout_filtersByLogicalDayAndFinishedOnly() = runBlocking {
        val e = own("Supino")
        at(20, 10)
        val dec20 = done(e to listOf(load(40_000)))
        at(24, 2) // 02h -> dia lógico 23
        done(e to listOf(load(40_000)))
        at(24, 10)
        val running = startId()
        sessions.addExercises(running, listOf(e))

        val days = repo.observeDaysWithWorkout(date(21), date(31)).first()
        assertEquals(setOf(date(23)), days)

        val allDec = repo.observeDaysWithWorkout(date(1), date(31)).first()
        assertEquals(setOf(date(20), date(23)), allDec)

        repo.delete(dec20)
        assertEquals(setOf(date(23)), repo.observeDaysWithWorkout(date(1), date(31)).first())
    }

    @Test
    fun observeOn_returnsFinishedWorkoutsSortedByStart() = runBlocking {
        val e = own("Supino")
        at(23, 19, 30)
        val second = done(e to listOf(load(40_000)))
        at(23, 8, 15)
        val first = done(e to listOf(load(40_000)))
        at(23, 21, 0)
        startId() // em andamento não entra

        val entries = repo.observeOn(date(23)).first()
        assertEquals(listOf(first, second), entries.map { it.id })
    }
}
