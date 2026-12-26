package com.personalorganizer.feature.training

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.core.workout.WorkoutRunner
import com.personalorganizer.core.workout.testWorkoutRunner
import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.data.repo.WorkoutRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TrainingViewModelTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant(), sp)
    private lateinit var db: AppDatabase
    private lateinit var workouts: WorkoutRepository
    private lateinit var sessions: SessionRepository
    private lateinit var runner: WorkoutRunner
    private lateinit var runnerScope: CoroutineScope
    private val runnerDir = java.nio.file.Files.createTempDirectory("training_vm").toFile()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repoExercises = ExerciseRepository(db, clock)
        workouts = WorkoutRepository(db, clock, repoExercises)
        val logicalDay = LogicalDay(clock) { sp }
        sessions = SessionRepository(db, logicalDay, repoExercises)
        runnerScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        runner = testWorkoutRunner(db, sessions, logicalDay, runnerDir, runnerScope)
    }

    @After
    fun tearDown() {
        runnerScope.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun pendingDeleteOfSuggested_passesTheBadgeOn() = runBlocking {
        val exercises = ExerciseRepository(db, clock)
        exercises.ensureCatalog()
        val exercise = exercises.observeVisible().first().first()
        val a = workouts.create("A")
        val b = workouts.create("B")
        workouts.addExercises(a, listOf(exercise.id))
        workouts.addExercises(b, listOf(exercise.id))
        val vm = TrainingViewModel(workouts, LogicalDay(clock) { sp }, sessions, runner)
        val job = launch { vm.state.collect {} }
        val loaded = withTimeout(5_000) { vm.state.first { it.loaded && it.workouts.size == 2 } }
        assertEquals(listOf(a), loaded.workouts.filter { it.suggested }.map { it.id })

        vm.deleteWorkout(a, windowMs = Long.MAX_VALUE)

        val after = withTimeout(5_000) { vm.state.first { it.workouts.size == 1 } }
        assertEquals(listOf(b to true), after.workouts.map { it.id to it.suggested })
        job.cancel()
    }

    @Test
    fun renameFailure_setsActionFailedWithoutCrashing() = runBlocking {
        val a = workouts.create("A")
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_rename BEFORE UPDATE ON workouts BEGIN SELECT RAISE(ABORT, 'falha'); END",
        )
        val vm = TrainingViewModel(workouts, LogicalDay(clock) { sp }, sessions, runner)
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded } }

        vm.rename(a, "Novo nome")

        withTimeout(5_000) { vm.state.first { it.actionFailed } }
        assertEquals("A", workouts.observeSummaries().first().single().name)
        job.cancel()
    }

    @Test
    fun duplicateFailure_setsActionFailedWithoutCrashing() = runBlocking {
        val a = workouts.create("A")
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_dup BEFORE INSERT ON workouts BEGIN SELECT RAISE(ABORT, 'falha'); END",
        )
        val vm = TrainingViewModel(workouts, LogicalDay(clock) { sp }, sessions, runner)
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded } }

        vm.duplicate(a, " (cópia)")

        withTimeout(5_000) { vm.state.first { it.actionFailed } }
        assertEquals(1, workouts.observeSummaries().first().size)
        job.cancel()
    }

    @Test
    fun moveWorkoutFailure_setsActionFailedWithoutCrashing() = runBlocking {
        val a = workouts.create("A")
        val b = workouts.create("B")
        val c = workouts.create("C")
        val vm = TrainingViewModel(workouts, LogicalDay(clock) { sp }, sessions, runner)
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded && it.workouts.size == 3 } }
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_move BEFORE UPDATE ON workouts BEGIN SELECT RAISE(ABORT, 'falha'); END",
        )

        // b e c não são o treino sugerido (a está no topo como sugerido), então b pode descer para c.
        vm.moveWorkout(b, +1)

        withTimeout(5_000) { vm.state.first { it.actionFailed } }
        assertEquals(listOf(a, b, c), workouts.observeSummaries().first().map { it.id })
        job.cancel()
    }
}
