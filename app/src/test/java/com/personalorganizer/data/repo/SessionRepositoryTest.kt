package com.personalorganizer.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.domain.workout.ConfirmResult
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MissingValue
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SessionExercise
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.domain.workout.WorkoutSession
import com.personalorganizer.domain.workout.WorkoutTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class SessionRepositoryTest {
    private val sp = ZoneId.of("America/Sao_Paulo")

    private class MutableClock(var now: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = now
    }

    private val clock = MutableClock(Instant.EPOCH)
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var exercises: ExerciseRepository
    private lateinit var workouts: WorkoutRepository
    private lateinit var repo: SessionRepository

    @Before
    fun setUp() {
        at(24, 12)
        context.deleteDatabase(DB_NAME)
        open(Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java))
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(DB_NAME)
    }

    private fun open(builder: androidx.room.RoomDatabase.Builder<AppDatabase>) {
        db = builder.allowMainThreadQueries().build()
        exercises = ExerciseRepository(db, clock)
        workouts = WorkoutRepository(db, clock, exercises)
        repo = SessionRepository(db, LogicalDay(clock) { sp }, exercises)
    }

    private fun openFile() {
        db.close()
        open(Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME))
    }

    private fun at(day: Int, hour: Int) {
        clock.now = LocalDateTime.of(2026, 12, day, hour, 0).atZone(sp).toInstant()
    }

    private fun advance(seconds: Long) {
        clock.now = clock.now.plusSeconds(seconds)
    }

    private suspend fun own(name: String, type: ExerciseType = ExerciseType.LOAD_REPS, rest: Int = 90): Long =
        exercises.create(
            ExerciseDraft(
                name = name,
                muscle = MuscleGroup.CHEST,
                type = type,
                equipment = if (type == ExerciseType.LOAD_REPS) Equipment.BARBELL else null,
                loadStepGrams = 2_500,
                note = null,
                defaultRestSeconds = rest,
            ),
        )

    private suspend fun workout(vararg exerciseIds: Long): Long {
        val id = workouts.create("Treino A")
        workouts.addExercises(id, exerciseIds.toList())
        return id
    }

    private suspend fun startId(workoutId: Long?): Long = assertIs<StartResult.Started>(repo.start(workoutId)).id

    private suspend fun session(id: Long): WorkoutSession = assertNotNull(repo.observeSession(id).first())

    private suspend fun exercise(sessionId: Long, index: Int = 0): SessionExercise = session(sessionId).exercises[index]

    private suspend fun setId(sessionId: Long, exercise: Int, set: Int): Long = exercise(sessionId, exercise).sets[set].id

    private fun reps(load: Int?, reps: Int) = SetValues(loadGrams = load, reps = reps)

    /** Faz um treino completo com as séries dadas e encerra. */
    private suspend fun done(workoutId: Long, vararg sets: SetValues): Long {
        val id = startId(workoutId)
        sets.forEachIndexed { index, values ->
            if (index >= exercise(id).sets.size) repo.addSet(exercise(id).id, warmup = false)
            val set = setId(id, 0, index)
            repo.updateValues(set, values)
            assertIs<ConfirmResult.Confirmed>(repo.confirm(set))
        }
        assertTrue(repo.finish(id))
        advance(86_400)
        return id
    }

    @Test
    fun start_copiesTargetsAndEditingWorkoutLaterChangesNothing() = runBlocking {
        val a = own("Supino")
        val b = own("Prancha", ExerciseType.TIME, rest = 45)
        val w = workout(a, b)
        val items = workouts.observeWorkout(w).first()!!.items
        workouts.updateTarget(items[0].id, WorkoutTarget(2, 1, 6, 8, null, 120))
        workouts.joinWithNext(items[0].id)

        val id = startId(w)
        workouts.rename(w, "Outro")
        workouts.updateTarget(items[0].id, WorkoutTarget(5, 0, 1, 2, null, 10))
        workouts.removeItem(items[1].id)

        val s = session(id)
        assertEquals("Treino A", s.name)
        assertEquals(w, s.workoutId)
        assertNull(s.endedAt)
        assertEquals(listOf("Supino", "Prancha"), s.exercises.map { it.name })
        val first = s.exercises[0]
        assertEquals(listOf(true, false, false), first.sets.map { it.warmup })
        assertEquals(6, first.repsMin)
        assertEquals(8, first.repsMax)
        assertEquals(120, first.restSeconds)
        assertTrue(first.supersetWithNext)
        assertEquals(30, s.exercises[1].targetSeconds)
        assertEquals(listOf(30, 30, 30), s.exercises[1].sets.map { it.values.seconds })
        assertEquals(id, repo.observeActiveId().first())
    }

    @Test
    fun start_twiceConcurrently_createsOne() = runBlocking {
        val w = workout(own("Supino"))

        val results = List(2) { async(Dispatchers.IO) { repo.start(w) } }.awaitAll()

        val started = results.filterIsInstance<StartResult.Started>().single()
        assertEquals(started.id, results.filterIsInstance<StartResult.AlreadyRunning>().single().id)
        db.query("SELECT COUNT(*) FROM workout_sessions", null).use {
            it.moveToFirst()
            assertEquals(1, it.getInt(0))
        }
    }

    @Test
    fun start_whileRunning_returnsRunningId() = runBlocking {
        val id = startId(null)

        assertEquals(StartResult.AlreadyRunning(id), repo.start(workout(own("Supino"))))
    }

    @Test
    fun start_adHoc_isEmpty() = runBlocking {
        val s = session(startId(null))

        assertEquals("Treino avulso", s.name)
        assertNull(s.workoutId)
        assertTrue(s.exercises.isEmpty())
    }

    @Test
    fun start_prefillsFromLastTimeInAnotherWorkout() = runBlocking {
        val e = own("Supino")
        done(workout(e), reps(40_000, 10), reps(40_000, 9), reps(37_500, 8))

        val id = startId(workout(e))

        val x = exercise(id)
        assertEquals(listOf(reps(40_000, 10), reps(40_000, 9), reps(37_500, 8)), x.sets.map { it.values })
        assertEquals(LocalDate.of(2026, 12, 24), x.lastTime?.day)
        assertEquals(3, x.lastTime?.sets?.size)
        assertEquals(40_000, x.best?.loadGrams)
        assertEquals(10, x.best?.reps)
    }

    @Test
    fun start_fewerSetsLastTime_repeatsLast() = runBlocking {
        val e = own("Supino")
        val w = workout(e)
        val first = startId(w)
        val set = setId(first, 0, 0)
        repo.updateValues(set, reps(50_000, 7))
        repo.confirm(set)
        repo.finish(first)
        advance(60)

        val id = startId(w)

        assertEquals(List(3) { reps(50_000, 7) }, exercise(id).sets.map { it.values })
    }

    @Test
    fun start_firstTime_loadEmptyRepsMin() = runBlocking {
        val id = startId(workout(own("Supino")))

        val x = exercise(id)
        assertEquals(List(3) { reps(null, 8) }, x.sets.map { it.values })
        assertNull(x.lastTime)
        assertNull(x.best)
    }

    @Test
    fun start_warmupDoesNotPrefillWorkSets() = runBlocking {
        val e = own("Supino")
        val w = workout(e)
        val item = workouts.observeWorkout(w).first()!!.items.single()
        workouts.updateTarget(item.id, WorkoutTarget(1, 1, 8, 12, null, 90))
        val first = startId(w)
        val (warmup, work) = exercise(first).sets.map { it.id }
        repo.updateValues(warmup, reps(20_000, 15))
        repo.confirm(warmup)
        repo.updateValues(work, reps(60_000, 9))
        repo.confirm(work)
        repo.finish(first)
        advance(60)

        val id = startId(w)

        val x = exercise(id)
        assertEquals(listOf(reps(20_000, 15), reps(60_000, 9)), x.sets.map { it.values })
        assertEquals(listOf(reps(60_000, 9)), x.lastTime?.sets)
    }

    @Test
    fun day_isLogicalDayOfStart() = runBlocking {
        at(24, 2)

        assertEquals(LocalDate.of(2026, 12, 23), session(startId(null)).day)
    }

    @Test
    fun values_survivesReopeningDatabase() = runBlocking {
        openFile()
        val id = startId(workout(own("Supino")))
        repo.updateValues(setId(id, 0, 0), reps(42_500, 11))

        openFile()

        assertEquals(id, repo.observeActiveId().first())
        assertEquals(reps(42_500, 11), exercise(id).sets[0].values)
    }

    @Test
    fun confirm_missingLoad_changesNothing() = runBlocking {
        val id = startId(workout(own("Supino")))
        val before = session(id)
        advance(60)

        assertEquals(ConfirmResult.Missing(MissingValue.LOAD), repo.confirm(before.exercises[0].sets[0].id))

        assertEquals(before, session(id))
    }

    @Test
    fun confirm_zeroLoad_isAccepted() = runBlocking {
        val id = startId(workout(own("Supino")))
        val (first, second) = exercise(id).sets.map { it.id }
        repo.updateValues(first, reps(0, 8))
        advance(60)

        assertEquals(ConfirmResult.Confirmed(90, second), repo.confirm(first))

        val s = session(id)
        assertEquals(clock.millis(), s.exercises[0].sets[0].confirmedAt)
        assertEquals(clock.millis(), s.lastActivityAt)
    }

    @Test
    fun confirm_twice_secondIsUnchanged() = runBlocking {
        val id = startId(workout(own("Supino")))
        val first = setId(id, 0, 0)
        repo.updateValues(first, reps(40_000, 8))
        repo.confirm(first)
        val confirmedAt = exercise(id).sets[0].confirmedAt
        advance(60)

        assertEquals(ConfirmResult.Unchanged, repo.confirm(first))
        assertEquals(confirmedAt, exercise(id).sets[0].confirmedAt)

        repo.unconfirm(first)
        assertNull(exercise(id).sets[0].confirmedAt)
    }

    @Test
    fun confirm_fillsEmptyLoadOfFollowingSets() = runBlocking {
        val id = startId(workout(own("Supino")))
        val (first, second, third) = exercise(id).sets.map { it.id }
        repo.updateValues(third, reps(30_000, 8))
        repo.updateValues(first, reps(40_000, 8))

        repo.confirm(first)

        assertEquals(listOf(40_000, 40_000, 30_000), exercise(id).sets.map { it.values.loadGrams })
        assertNull(exercise(id).sets.first { it.id == second }.confirmedAt)
    }

    @Test
    fun addSet_warmupGoesBeforeWorkSets_andRemoveSet() = runBlocking {
        val id = startId(workout(own("Supino")))
        val x = exercise(id).id

        repo.addSet(x, warmup = true)
        repo.addSet(x, warmup = false)
        assertEquals(listOf(true, false, false, false, false), exercise(id).sets.map { it.warmup })

        repo.removeSet(setId(id, 0, 0))
        assertEquals(List(4) { false }, exercise(id).sets.map { it.warmup })
    }

    @Test
    fun applySuggestedLoad_raisesOnlyPendingWorkSets() = runBlocking {
        val e = own("Supino")
        val w = workout(e)
        done(w, reps(40_000, 12), reps(40_000, 12), reps(40_000, 12))
        val id = startId(w)
        repo.confirm(setId(id, 0, 0))

        repo.applySuggestedLoad(exercise(id).id)
        repo.applySuggestedLoad(exercise(id).id)

        assertEquals(listOf(40_000, 42_500, 42_500), exercise(id).sets.map { it.values.loadGrams })
    }

    @Test
    fun addExercises_appendsWithDefaults() = runBlocking {
        val id = startId(null)

        repo.addExercises(id, listOf(own("Prancha", ExerciseType.TIME), own("Corrida", ExerciseType.CARDIO, rest = 0)))

        val s = session(id)
        assertEquals(listOf("Prancha", "Corrida"), s.exercises.map { it.name })
        assertEquals(listOf(3, 1), s.exercises.map { it.sets.size })
        assertEquals(1_200, s.exercises[1].sets.single().values.seconds)
    }

    @Test
    fun swap_withoutConfirmed_replacesInPlace() = runBlocking {
        val a = own("A")
        val b = own("B")
        val c = own("C")
        val w = workout(a, b)
        workouts.joinWithNext(workouts.observeWorkout(w).first()!!.items[0].id)
        val id = startId(w)

        repo.swap(exercise(id).id, c)

        val s = session(id)
        assertEquals(listOf(c, b), s.exercises.map { it.exerciseId })
        assertEquals(listOf("C", "B"), s.exercises.map { it.name })
        assertEquals(listOf(true, false), s.exercises.map { it.supersetWithNext })
        assertEquals(3, s.exercises[0].sets.size)
    }

    @Test
    fun swap_withConfirmed_keepsOldBeforeBlockAndPairsNew() = runBlocking {
        val a = own("A")
        val b = own("B")
        val c = own("C")
        val w = workout(a, b)
        workouts.joinWithNext(workouts.observeWorkout(w).first()!!.items[0].id)
        val id = startId(w)
        val set = setId(id, 1, 0)
        repo.updateValues(set, reps(40_000, 8))
        repo.confirm(set)

        repo.swap(exercise(id, 1).id, c)

        val s = session(id)
        assertEquals(listOf(b, a, c), s.exercises.map { it.exerciseId })
        assertEquals(listOf(false, true, false), s.exercises.map { it.supersetWithNext })
        assertEquals(listOf(set), s.exercises[0].sets.map { it.id })
        assertEquals(2, s.exercises[2].sets.size)
        assertTrue(s.exercises[2].sets.all { it.confirmedAt == null })
    }

    @Test
    fun removeExercise_halfOfPair_breaksPair() = runBlocking {
        val w = workout(own("A"), own("B"), own("C"))
        workouts.joinWithNext(workouts.observeWorkout(w).first()!!.items[0].id)
        val id = startId(w)

        repo.removeExercise(exercise(id).id)

        val s = session(id)
        assertEquals(listOf("B", "C"), s.exercises.map { it.name })
        assertEquals(listOf(false, false), s.exercises.map { it.supersetWithNext })
    }

    @Test
    fun confirmAll_skipsSetsWithoutLoad() = runBlocking {
        val id = startId(workout(own("Supino"), own("Flexão", ExerciseType.BODYWEIGHT)))

        assertEquals(3, repo.confirmAll(id))

        val s = session(id)
        assertTrue(s.exercises[0].sets.all { it.confirmedAt == null })
        assertTrue(s.exercises[1].sets.all { it.confirmedAt != null })
    }

    @Test
    fun finish_keepsOnlyConfirmed() = runBlocking {
        val w = workout(own("A"), own("B"), own("C"))
        workouts.joinWithNext(workouts.observeWorkout(w).first()!!.items[0].id)
        val id = startId(w)
        val set = setId(id, 1, 1)
        repo.updateValues(set, reps(40_000, 8))
        repo.confirm(set)
        repo.startStopwatch(setId(id, 2, 0))
        advance(60)

        assertTrue(repo.finish(id))

        val s = session(id)
        assertEquals(clock.millis(), s.endedAt)
        assertEquals(listOf("B"), s.exercises.map { it.name })
        assertFalse(s.exercises[0].supersetWithNext)
        assertEquals(listOf(set), s.exercises[0].sets.map { it.id })
        assertNull(repo.observeActiveId().first())
    }

    @Test
    fun finish_nothingConfirmed_returnsFalseAndKeepsSession() = runBlocking {
        val id = startId(workout(own("Supino")))
        val before = session(id)

        assertFalse(repo.finish(id))

        assertEquals(before, session(id))
        assertEquals(id, repo.observeActiveId().first())
    }

    @Test
    fun finish_withGivenTime_usesIt() = runBlocking {
        val id = startId(workout(own("Flexão", ExerciseType.BODYWEIGHT)))
        repo.confirm(setId(id, 0, 0))

        assertTrue(repo.finish(id, endedAt = 1234L))

        assertEquals(1234L, session(id).endedAt)
    }

    @Test
    fun discard_removesEverythingOfTheSession() = runBlocking {
        val w = workout(own("Supino"))
        val id = startId(w)

        repo.discard(id)

        assertNull(repo.observeSession(id).first())
        assertNull(repo.observeActiveId().first())
        for (table in listOf("workout_sessions", "workout_session_exercises", "workout_sets")) {
            db.query("SELECT COUNT(*) FROM $table", null).use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0), table)
            }
        }
        assertNotNull(workouts.observeWorkout(w).first())
        Unit
    }

    @Test
    fun finishedSession_ignoresFurtherEdits() = runBlocking {
        val e = own("Flexão", ExerciseType.BODYWEIGHT)
        val other = own("Outro")
        val id = startId(workout(e))
        val (first, second) = exercise(id).sets.map { it.id }
        repo.confirm(first)
        repo.finish(id)
        val before = session(id)
        val sessionExercise = before.exercises[0].id
        advance(60)

        repo.updateValues(first, reps(null, 99))
        assertEquals(ConfirmResult.Unchanged, repo.confirm(second))
        repo.unconfirm(first)
        repo.addSet(sessionExercise, warmup = false)
        repo.removeSet(first)
        repo.applySuggestedLoad(sessionExercise)
        repo.addExercises(id, listOf(other))
        repo.swap(sessionExercise, other)
        repo.removeExercise(sessionExercise)
        repo.startStopwatch(first)
        repo.stopStopwatch(first)
        assertEquals(0, repo.confirmAll(id))
        assertFalse(repo.finish(id))
        repo.touch(id)
        repo.discard(id)

        assertEquals(before, session(id))
    }

    @Test
    fun swap_midSuperset_onlyTheConfirmationThatClosesTheRoundRests() = runBlocking {
        val a = own("A")
        val b = own("B")
        val c = own("C")
        val w = workout(a, b)
        workouts.joinWithNext(workouts.observeWorkout(w).first()!!.items[0].id)
        val id = startId(w)
        confirmWithLoad(setId(id, 0, 0))
        confirmWithLoad(setId(id, 1, 0))

        repo.swap(exercise(id, 1).id, c)
        // B (sozinho), A, C
        val (a2, a3) = exercise(id, 1).sets.drop(1).map { it.id }
        val (c1, c2) = exercise(id, 2).sets.map { it.id }

        val first = confirmWithLoad(c1)
        assertNull(first.restSeconds)
        assertEquals(a2, first.nextSetId)
        assertEquals(90, confirmWithLoad(a2).restSeconds)
        assertNull(confirmWithLoad(c2).restSeconds)
        assertEquals(90, confirmWithLoad(a3).restSeconds)
    }

    @Test
    fun confirm_withRunningStopwatch_recordsElapsedTime() = runBlocking {
        val id = startId(workout(own("Corrida", ExerciseType.CARDIO), own("Prancha", ExerciseType.TIME)))
        val run = setId(id, 0, 0)
        repo.startStopwatch(run)
        advance(754)

        assertIs<ConfirmResult.Confirmed>(repo.confirm(run))

        val confirmed = exercise(id).sets[0]
        assertEquals(754, confirmed.values.seconds)
        assertNull(confirmed.stopwatchStartedAt)

        // Menos de um segundo vale 1; mais de 24 h vale 24 h.
        val (quick, forgotten) = exercise(id, 1).sets.map { it.id }
        repo.startStopwatch(quick)
        repo.confirm(quick)
        repo.startStopwatch(forgotten)
        advance(100_000)
        repo.confirm(forgotten)

        assertEquals(listOf(1, 86_400), exercise(id, 1).sets.take(2).map { it.values.seconds })
    }

    @Test
    fun confirmAll_recordsRunningStopwatch() = runBlocking {
        val id = startId(workout(own("Corrida", ExerciseType.CARDIO)))
        repo.startStopwatch(setId(id, 0, 0))
        advance(300)

        assertEquals(0, repo.confirmAll(id))

        val set = exercise(id).sets[0]
        assertEquals(300, set.values.seconds)
        assertNotNull(set.confirmedAt)
        assertNull(set.stopwatchStartedAt)
    }

    private suspend fun confirmWithLoad(setId: Long): ConfirmResult.Confirmed {
        repo.updateValues(setId, reps(40_000, 8))
        return assertIs<ConfirmResult.Confirmed>(repo.confirm(setId))
    }

    @Test
    fun swap_midSuperset_roundsSurviveAddAndRemove_andASecondSwap() = runBlocking {
        val a = own("A")
        val b = own("B")
        val c = own("C")
        val d = own("D")
        val w = workout(a, b)
        workouts.joinWithNext(workouts.observeWorkout(w).first()!!.items[0].id)
        val id = startId(w)
        repeat(2) { repo.addSet(exercise(id, 0).id, warmup = true) }
        confirmWithLoad(setId(id, 0, 2))
        confirmWithLoad(setId(id, 1, 0))

        repo.swap(exercise(id, 1).id, c)
        suspend fun workRounds() = exercise(id, 2).sets.filterNot { it.warmup }.map { it.round }
        assertEquals(listOf(1, 2), workRounds())
        assertEquals(listOf(0, 1, 2), exercise(id, 1).sets.filterNot { it.warmup }.map { it.round })

        val cId = exercise(id, 2).id
        repo.addSet(cId, warmup = true)
        assertEquals(listOf(0, 1, 2), exercise(id, 2).sets.map { it.round })
        assertEquals(listOf(1, 2), workRounds())
        repo.removeSet(exercise(id, 2).sets[1].id)
        assertEquals(listOf(1), workRounds())
        repo.addSet(cId, warmup = false)
        assertEquals(listOf(1, 2), workRounds())
        repo.removeSet(exercise(id, 2).sets[0].id)
        assertEquals(listOf(1, 2), workRounds())

        repo.swap(cId, d)
        assertEquals(d, exercise(id, 2).exerciseId)
        assertEquals(listOf(1, 2), workRounds())
    }

    @Test
    fun stopwatch_survivesReopen() = runBlocking {
        openFile()
        val id = startId(workout(own("Corrida", ExerciseType.CARDIO)))
        val set = setId(id, 0, 0)
        repo.startStopwatch(set)
        val startedAt = clock.millis()

        openFile()
        advance(754)
        assertEquals(startedAt, exercise(id).sets[0].stopwatchStartedAt)
        repo.stopStopwatch(set)

        val stopped = exercise(id).sets[0]
        assertEquals(754, stopped.values.seconds)
        assertNull(stopped.stopwatchStartedAt)
        assertNull(stopped.confirmedAt)
    }

    @Test
    fun touch_renewsActivity() = runBlocking {
        val id = startId(null)
        advance(3_600)

        repo.touch(id)

        assertEquals(clock.millis(), session(id).lastActivityAt)
    }

    @Test
    fun closeRestored_endsAtLastConfirmedSet() = runBlocking {
        val id = startId(workout(own("Supino"), own("Remada")))
        val set = setId(id, 0, 0)
        repo.updateValues(set, reps(40_000, 8))
        advance(600)
        repo.confirm(set)
        val confirmedAt = clock.millis()
        advance(86_400)

        repo.closeRestored(startedUpTo = clock.millis())

        val closed = session(id)
        assertEquals(confirmedAt, closed.endedAt)
        assertEquals(confirmedAt, closed.lastActivityAt)
        assertEquals(listOf("Supino"), closed.exercises.map { it.name })
        assertEquals(listOf(set), closed.exercises.single().sets.map { it.id })
        assertNull(repo.observeActiveId().first())
    }

    @Test
    fun closeRestored_withoutConfirmedSets_deletes() = runBlocking {
        val id = startId(workout(own("Supino")))

        repo.closeRestored(startedUpTo = clock.millis())

        assertNull(repo.observeSession(id).first())
        assertNull(repo.observeActiveId().first())
    }

    @Test
    fun closeRestored_keepsSessionStartedAfterRestore() = runBlocking {
        val restoredAt = clock.millis()
        advance(60)
        val id = startId(workout(own("Supino")))

        repo.closeRestored(startedUpTo = restoredAt)

        assertNull(session(id).endedAt)
        assertEquals(id, repo.observeActiveId().first())
    }

    @Test
    fun closeRestored_twice_changesNothing() = runBlocking {
        val id = startId(workout(own("Supino")))
        val set = setId(id, 0, 0)
        repo.updateValues(set, reps(40_000, 8))
        repo.confirm(set)
        repo.closeRestored(startedUpTo = clock.millis())
        val closed = session(id)
        advance(600)

        repo.closeRestored(startedUpTo = clock.millis())

        assertEquals(closed, session(id))
    }

    private companion object {
        const val DB_NAME = "session-test.db"
    }
}
