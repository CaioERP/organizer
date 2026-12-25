package com.personalorganizer.feature.training.history

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.HistoryRepository
import com.personalorganizer.data.repo.SaveDraftResult
import com.personalorganizer.data.repo.SessionDraft
import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.data.repo.WorkoutRepository
import com.personalorganizer.domain.workout.ConfirmResult
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.feature.training.session.FieldErrorKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SessionEditorViewModelTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private var now: Instant = Instant.EPOCH

    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = now
    }

    private lateinit var db: AppDatabase
    private lateinit var exercises: ExerciseRepository
    private lateinit var workouts: WorkoutRepository
    private lateinit var sessions: SessionRepository
    private lateinit var history: HistoryRepository
    private lateinit var logicalDay: LogicalDay

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        now = LocalDateTime.of(2026, 12, 24, 21, 0).atZone(sp).toInstant()
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        logicalDay = LogicalDay(clock) { sp }
        exercises = ExerciseRepository(db, clock)
        workouts = WorkoutRepository(db, clock, exercises)
        sessions = SessionRepository(db, logicalDay, exercises)
        history = HistoryRepository(db, logicalDay)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private suspend fun own(
        name: String,
        type: ExerciseType = ExerciseType.LOAD_REPS,
        muscle: MuscleGroup = MuscleGroup.CHEST,
    ): Long = exercises.create(
        ExerciseDraft(
            name = name,
            muscle = muscle,
            type = type,
            equipment = if (type == ExerciseType.LOAD_REPS) Equipment.BARBELL else null,
            loadStepGrams = 2_500,
            note = null,
            defaultRestSeconds = 90,
        ),
    )

    private suspend fun finishedSession(
        exerciseId: Long,
        values: SetValues,
        start: Instant = LocalDateTime.of(2026, 12, 24, 19, 10, 37).atZone(sp).toInstant(),
        end: Instant = LocalDateTime.of(2026, 12, 24, 20, 2, 49).atZone(sp).toInstant(),
    ): Long {
        now = start
        val workoutId = workouts.create("Treino A")
        workouts.addExercises(workoutId, listOf(exerciseId))
        val sessionId = assertIs<StartResult.Started>(sessions.start(workoutId)).id
        val setId = sessions.observeSession(sessionId).first()!!.exercises.first().sets.first().id
        sessions.updateValues(setId, values)
        assertIs<ConfirmResult.Confirmed>(sessions.confirm(setId))
        now = end
        assertTrue(sessions.finish(sessionId, endedAt = end.toEpochMilli()))
        now = LocalDateTime.of(2026, 12, 24, 21, 0).atZone(sp).toInstant()
        return sessionId
    }

    private suspend fun openVm(
        sessionId: Long,
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
        saveDraft: suspend (SessionDraft) -> SaveDraftResult = history::save,
    ): SessionEditorViewModel {
        val vm = SessionEditorViewModel(
            sessionId = sessionId,
            history = history,
            sessions = sessions,
            exercises = exercises,
            logicalDay = logicalDay,
            savedStateHandle = savedStateHandle,
            saveDraft = saveDraft,
        )
        withTimeout(5_000) { vm.state.first { it.loaded } }
        return vm
    }

    @Test
    fun editor_saveOnce_onDoubleTap() = runBlocking {
        val bench = own("Supino")
        val id = finishedSession(bench, SetValues(loadGrams = 40_000, reps = 10))
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        var savedCallbacks = 0
        val vm = openVm(id) { draft ->
            calls++
            gate.await()
            history.save(draft)
        }
        val setKey = vm.state.value.exercises.first().sets.first().key
        vm.typeLoad(setKey, "45")

        vm.save { savedCallbacks++ }
        vm.save { savedCallbacks++ }
        assertTrue(vm.state.value.saving)
        assertEquals(1, calls)

        gate.complete(Unit)
        withTimeout(5_000) { vm.state.first { !it.saving } }
        assertEquals(1, calls)
        assertEquals(1, savedCallbacks)
    }

    @Test
    fun editor_unchangedTimes_keepSeconds() = runBlocking {
        val bench = own("Supino")
        val id = finishedSession(bench, SetValues(loadGrams = 40_000, reps = 10))
        var received: SessionDraft? = null
        val vm = openVm(id) { draft ->
            received = draft
            history.save(draft)
        }
        val setKey = vm.state.value.exercises.first().sets.first().key
        vm.typeLoad(setKey, "42,5")

        var saved = false
        vm.save { saved = true }
        withTimeout(5_000) { while (!saved) kotlinx.coroutines.yield() }

        assertEquals(LocalTime.of(19, 10, 37), received?.start)
        assertEquals(LocalTime.of(20, 2, 49), received?.end)
        val stored = sessions.observeSession(id).first()!!
        assertEquals(37, logicalDay.timeOf(Instant.ofEpochMilli(stored.startedAt)).second)
        assertEquals(49, logicalDay.timeOf(Instant.ofEpochMilli(stored.endedAt!!)).second)
    }

    @Test
    fun editor_todayFutureStart_rejectedKeepingText() = runBlocking {
        val bench = own("Supino")
        val id = finishedSession(bench, SetValues(loadGrams = 40_000, reps = 10))
        var calls = 0
        val vm = openVm(id) { draft ->
            calls++
            history.save(draft)
        }
        val setKey = vm.state.value.exercises.first().sets.first().key
        vm.typeLoad(setKey, "50")
        vm.setStart(LocalTime.of(22, 0))

        vm.save {}

        assertEquals(0, calls)
        assertTrue(vm.state.value.futureStartError)
        assertEquals("50", vm.state.value.exercises.first().sets.first().loadText)
    }

    @Test
    fun editor_gone_closesWithNotice() = runBlocking {
        val bench = own("Supino")
        val id = finishedSession(bench, SetValues(loadGrams = 40_000, reps = 10))
        val vm = openVm(id)
        history.delete(id)

        vm.save {}
        val state = withTimeout(5_000) { vm.state.first { it.gone } }

        assertTrue(state.gone)
        assertTrue(state.closed)
    }

    @Test
    fun editor_dbFailure_keepsScreenAndRetries() = runBlocking {
        val bench = own("Supino")
        val id = finishedSession(bench, SetValues(loadGrams = 40_000, reps = 10))
        var fail = true
        val vm = openVm(id) { draft ->
            if (fail) throw IllegalStateException("disk full")
            history.save(draft)
        }
        val setKey = vm.state.value.exercises.first().sets.first().key
        vm.typeLoad(setKey, "45")

        vm.save {}
        val failedState = withTimeout(5_000) { vm.state.first { it.saveFailed } }
        assertFalse(failedState.closed)
        assertEquals("45", failedState.exercises.first().sets.first().loadText)

        fail = false
        var saved = false
        vm.save { saved = true }
        withTimeout(5_000) { while (!saved) kotlinx.coroutines.yield() }
        assertFalse(vm.state.value.saveFailed)
    }

    @Test
    fun editor_missingLoad_showsErrorKeepingText() = runBlocking {
        val bench = own("Supino")
        val id = finishedSession(bench, SetValues(loadGrams = 40_000, reps = 10))
        val vm = openVm(id)
        val setKey = vm.state.value.exercises.first().sets.first().key
        vm.typeLoad(setKey, "")
        vm.typeReps(setKey, "12")

        vm.save {}

        val state = vm.state.value
        assertEquals(FieldErrorKind.MISSING_LOAD, state.setErrors[setKey])
        assertEquals("", state.exercises.first().sets.first().loadText)
        assertEquals("12", state.exercises.first().sets.first().repsText)
    }

    @Test
    fun editor_noSets_showsError() = runBlocking {
        val bench = own("Supino")
        val id = finishedSession(bench, SetValues(loadGrams = 40_000, reps = 10))
        val vm = openVm(id)
        val exercise = vm.state.value.exercises.first()
        exercise.sets.forEach { vm.removeSet(it.key) }

        vm.save {}

        assertTrue(vm.state.value.noSetsError)
    }

    @Test
    fun editor_cardioAndTimeLimits_enforced() = runBlocking {
        val cardio = own("Corrida", ExerciseType.CARDIO, MuscleGroup.CARDIO)
        val id = finishedSession(cardio, SetValues(seconds = 600, distanceMeters = 3_000))
        val vm = openVm(id)
        val setKey = vm.state.value.exercises.first().sets.first().key

        vm.typeSeconds(setKey, "65")
        vm.save {}
        assertEquals(FieldErrorKind.CARDIO_SECONDS_RANGE, vm.state.value.setErrors[setKey])

        vm.typeSeconds(setKey, "30")
        vm.typeDistance(setKey, "1001")
        vm.save {}
        assertEquals(FieldErrorKind.DISTANCE_RANGE, vm.state.value.setErrors[setKey])
    }

    @Test
    fun editor_savedStateHandle_restoresInvalidDraft() = runBlocking {
        val bench = own("Supino")
        val id = finishedSession(bench, SetValues(loadGrams = 40_000, reps = 10))
        val handle = SavedStateHandle()
        val firstVm = openVm(id, savedStateHandle = handle)
        val setKey = firstVm.state.value.exercises.first().sets.first().key
        firstVm.typeLoad(setKey, "")
        firstVm.typeReps(setKey, "14")
        firstVm.setStart(LocalTime.of(23, 30))
        firstVm.setEnd(LocalTime.of(0, 15))

        val restoredVm = openVm(id, savedStateHandle = handle)
        val restoredSet = restoredVm.state.value.exercises.first().sets.first()
        assertEquals("", restoredSet.loadText)
        assertEquals("14", restoredSet.repsText)
        assertTrue(restoredVm.state.value.dirty)
        assertTrue(restoredVm.state.value.endsNextDay)
    }
}
