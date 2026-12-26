package com.personalorganizer.feature.training.exercises

import android.content.Context
import android.util.Log
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import org.robolectric.shadows.ShadowLog
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.data.repo.WorkoutRepository
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.StartResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ExerciseListViewModelTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant(), sp)
    private lateinit var db: AppDatabase
    private lateinit var exercises: ExerciseRepository
    private lateinit var workouts: WorkoutRepository
    private lateinit var sessions: SessionRepository
    private lateinit var runner: com.personalorganizer.core.workout.WorkoutRunner
    private lateinit var runnerScope: kotlinx.coroutines.CoroutineScope
    private val runnerDir = java.nio.file.Files.createTempDirectory("exercise_list_vm").toFile()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        exercises = ExerciseRepository(db, clock)
        workouts = WorkoutRepository(db, clock, exercises)
        sessions = SessionRepository(db, LogicalDay(clock, { sp }), exercises)
        runnerScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Unconfined)
        runner = com.personalorganizer.core.workout.testWorkoutRunner(db, sessions, LogicalDay(clock, { sp }), runnerDir, runnerScope)
    }

    @After
    fun tearDown() {
        runnerScope.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun loading_isNotEmpty() = runBlocking {
        val vm = newVm()
        assertFalse(vm.state.value.loaded)
        assertTrue(vm.state.value.exercises.isEmpty())
    }

    @Test
    fun search_ignoresAccentsAndCase() = runBlocking {
        val vm = newVm()
        val job = launch { vm.state.collect {} }
        val loaded = withTimeout(5_000) { vm.state.first { it.loaded } }
        assertTrue(loaded.exercises.isNotEmpty())

        vm.setQuery("triceps")
        val filtered = withTimeout(5_000) { vm.state.first { it.query == "triceps" } }
        assertTrue(filtered.exercises.any { it.name == "Tríceps testa" })
        job.cancel()
    }

    @Test
    fun filterAndSearch_combine() = runBlocking {
        val vm = newVm()
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded } }

        vm.selectMuscle(MuscleGroup.CHEST)
        vm.setQuery("supino")
        val state = withTimeout(5_000) {
            vm.state.first { it.selectedMuscle == MuscleGroup.CHEST && it.query == "supino" }
        }
        assertTrue(state.exercises.isNotEmpty())
        assertTrue(state.exercises.all { it.muscle == MuscleGroup.CHEST && it.name.contains("Supino", ignoreCase = true) })
        job.cancel()
    }

    @Test
    fun pick_keepsSelectionAcrossFilters() = runBlocking {
        exercises.ensureCatalog()
        val all = exercises.observeVisible().first()
        val supino = all.first { it.catalogKey == "supino_reto" }
        val rosca = all.first { it.catalogKey == "rosca_direta" }
        val workoutId = workouts.create("Treino A")
        val vm = newVm(ExercisePick.ForWorkout(workoutId))
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded } }

        vm.toggleSelection(supino.id)
        vm.selectMuscle(MuscleGroup.BICEPS)
        vm.setQuery("rosca")
        vm.toggleSelection(rosca.id)
        vm.selectMuscle(MuscleGroup.QUADS)

        assertEquals(listOf(supino.id, rosca.id), vm.state.value.selectedIds)
        job.cancel()
    }

    @Test
    fun pick_addsInSelectionOrder() = runBlocking {
        exercises.ensureCatalog()
        val all = exercises.observeVisible().first()
        val a = all.first { it.catalogKey == "prancha" }
        val b = all.first { it.catalogKey == "supino_reto" }
        val workoutId = workouts.create("Treino A")
        val vm = newVm(ExercisePick.ForWorkout(workoutId))
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded } }

        vm.toggleSelection(a.id)
        vm.toggleSelection(b.id)
        var done = false
        vm.addSelected { done = true }

        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }
        assertEquals(listOf(a.id, b.id), workouts.observeWorkout(workoutId).first()!!.items.map { it.exercise.id })
        job.cancel()
    }

    @Test
    fun pick_doubleTapAdd_addsOnce() = runBlocking {
        exercises.ensureCatalog()
        val supino = exercises.observeVisible().first().first { it.catalogKey == "supino_reto" }
        val workoutId = workouts.create("Treino A")
        val vm = newVm(ExercisePick.ForWorkout(workoutId))
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded } }

        vm.toggleSelection(supino.id)
        var doneCount = 0
        vm.addSelected { doneCount++ }
        vm.addSelected { doneCount++ }

        withTimeout(5_000) { while (doneCount == 0) kotlinx.coroutines.yield() }
        assertEquals(1, workouts.observeWorkout(workoutId).first()!!.items.size)
        job.cancel()
    }

    @Test
    fun hidden_onlyInLibraryMode() = runBlocking {
        exercises.ensureCatalog()
        val supino = exercises.observeVisible().first().first { it.catalogKey == "supino_reto" }
        exercises.setHidden(supino.id, true)
        val workoutId = workouts.create("Treino A")

        val libraryVm = newVm()
        val libJob = launch { libraryVm.state.collect {} }
        val libState = withTimeout(5_000) { libraryVm.state.first { it.loaded && it.hiddenReady.isNotEmpty() } }
        assertEquals(listOf(supino.id), libState.hiddenReady.map { it.id })
        libJob.cancel()

        val pickerVm = newVm(ExercisePick.ForWorkout(workoutId))
        val pickJob = launch { pickerVm.state.collect {} }
        val pickState = withTimeout(5_000) { pickerVm.state.first { it.loaded } }
        assertTrue(pickState.hiddenReady.isEmpty())
        pickJob.cancel()
    }

    @Test
    fun pick_tapAfterDone_doesNotAddAgain() = runBlocking {
        exercises.ensureCatalog()
        val supino = exercises.observeVisible().first().first { it.catalogKey == "supino_reto" }
        val workoutId = workouts.create("Treino A")
        val vm = newVm(ExercisePick.ForWorkout(workoutId))
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded } }

        vm.toggleSelection(supino.id)
        var doneCount = 0
        vm.addSelected { doneCount++ }
        withTimeout(5_000) { while (doneCount == 0) kotlinx.coroutines.yield() }
        vm.addSelected { doneCount++ }
        kotlinx.coroutines.delay(500)

        assertEquals(1, doneCount)
        assertEquals(1, workouts.observeWorkout(workoutId).first()!!.items.size)
        job.cancel()
    }

    @Test
    fun add_fromSessionPicker_appendsWithDefaults() = runBlocking {
        exercises.ensureCatalog()
        val prancha = exercises.observeVisible().first().first { it.catalogKey == "prancha" }
        val sessionId = (sessions.start(null) as StartResult.Started).id
        val vm = newVm(ExercisePick.ForSession(sessionId))
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded } }

        vm.toggleSelection(prancha.id)
        var done = false
        vm.addSelected { done = true }

        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }
        val session = sessions.observeSession(sessionId).first()!!
        assertEquals(listOf("Prancha"), session.exercises.map { it.name })
        assertEquals(3, session.exercises.single().sets.size)
        assertEquals(30, session.exercises.single().targetSeconds)
        job.cancel()
    }

    @Test
    fun swap_list_isFilteredByMuscleAndSingleChoice() = runBlocking {
        val supino = exercises.create(
            ExerciseDraft("Supino", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
        )
        val crucifixo = exercises.create(
            ExerciseDraft("Crucifixo", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.DUMBBELL, 2_000, null),
        )
        val agachamento = exercises.create(
            ExerciseDraft("Agachamento", MuscleGroup.QUADS, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
        )
        val workoutId = workouts.create("Push")
        workouts.addExercises(workoutId, listOf(supino, crucifixo))
        val sessionId = (sessions.start(workoutId) as StartResult.Started).id
        val sessionExerciseId = sessions.observeSession(sessionId).first()!!.exercises[0].id

        val vm = newVm(ExercisePick.Swap(sessionExerciseId))
        val job = launch { vm.state.collect {} }
        val loaded = withTimeout(5_000) { vm.state.first { it.loaded } }

        assertEquals(MuscleGroup.CHEST, loaded.selectedMuscle)
        assertEquals(supino, loaded.currentExerciseId)
        assertTrue(loaded.exercises.any { it.id == supino })
        assertTrue(loaded.exercises.any { it.id == crucifixo })
        assertTrue(loaded.exercises.none { it.id == agachamento })

        // O próprio exercício não é escolhível.
        var doneCount = 0
        vm.pickSingle(supino) { doneCount++ }
        kotlinx.coroutines.delay(100)
        assertEquals(0, doneCount)
        assertEquals(supino, sessions.observeSession(sessionId).first()!!.exercises[0].exerciseId)

        // Outro exercício (mesmo já estando no treino) troca com um toque e volta.
        vm.pickSingle(crucifixo) { doneCount++ }
        withTimeout(5_000) { while (doneCount == 0) kotlinx.coroutines.yield() }
        assertEquals(1, doneCount)
        assertEquals(crucifixo, sessions.observeSession(sessionId).first()!!.exercises[0].exerciseId)
        job.cancel()
    }

    @Test
    fun swap_keepsWorkoutUntouched() = runBlocking {
        val supino = exercises.create(
            ExerciseDraft("Supino", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
        )
        val crucifixo = exercises.create(
            ExerciseDraft("Crucifixo", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.DUMBBELL, 2_000, null),
        )
        val workoutId = workouts.create("Push")
        workouts.addExercises(workoutId, listOf(supino))
        val sessionId = (sessions.start(workoutId) as StartResult.Started).id
        val sessionExerciseId = sessions.observeSession(sessionId).first()!!.exercises[0].id

        val vm = newVm(ExercisePick.Swap(sessionExerciseId))
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded } }

        var done = false
        vm.pickSingle(crucifixo) { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }

        assertEquals(listOf(supino), workouts.observeWorkout(workoutId).first()!!.items.map { it.exercise.id })
        assertEquals(listOf(crucifixo), sessions.observeSession(sessionId).first()!!.exercises.map { it.exerciseId })
        job.cancel()
    }

    private fun newVm(pick: ExercisePick = ExercisePick.Library) =
        ExerciseListViewModel(exercises, sessions, runner, workouts, pick)

    private fun storeVm(store: androidx.lifecycle.ViewModelStore, pick: ExercisePick): ExerciseListViewModel =
        androidx.lifecycle.ViewModelProvider(
            store,
            object : androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = newVm(pick) as T
            },
        )[ExerciseListViewModel::class.java]

    @Test
    fun add_fromSessionPicker_leavingBeforeCommit_stillAdds() = runBlocking {
        exercises.ensureCatalog()
        val prancha = exercises.observeVisible().first().first { it.catalogKey == "prancha" }
        val sessionId = (sessions.start(null) as StartResult.Started).id
        val store = androidx.lifecycle.ViewModelStore()
        val vm = storeVm(store, ExercisePick.ForSession(sessionId))
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded } }
        vm.toggleSelection(prancha.id)

        // O banco está ocupado: a pessoa toca em "Adicionar" e em Voltar antes de a gravação terminar.
        val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val hold = launch(Dispatchers.IO) {
            db.withTransaction {
                entered.complete(Unit)
                release.await()
            }
        }
        entered.await()
        vm.addSelected {}
        store.clear()
        release.complete(Unit)
        hold.join()

        withTimeout(5_000) {
            while (sessions.observeSession(sessionId).first()!!.exercises.none { it.name == "Prancha" }) {
                kotlinx.coroutines.delay(10)
            }
        }
        job.cancel()
    }

    @Test
    fun add_fromSessionPicker_databaseFailure_showsErrorAndUnlocks() = runBlocking {
        exercises.ensureCatalog()
        val prancha = exercises.observeVisible().first().first { it.catalogKey == "prancha" }
        val sessionId = (sessions.start(null) as StartResult.Started).id
        val vm = newVm(ExercisePick.ForSession(sessionId))
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded } }
        vm.toggleSelection(prancha.id)
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_add BEFORE INSERT ON workout_session_exercises BEGIN SELECT RAISE(ABORT, 'falhou'); END",
        )

        var done = false
        vm.addSelected { done = true }
        val failed = withTimeout(5_000) { vm.state.first { it.saveFailed } }

        assertFalse(done)
        assertFalse(failed.saving)
        // A seleção continua e a pessoa pode tentar de novo.
        assertEquals(listOf(prancha.id), failed.selectedIds)
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_add")
        vm.addSelected { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }
        assertFalse(vm.state.value.saveFailed)
        job.cancel()
    }

    @Test
    fun swap_databaseFailure_showsErrorAndUnlocks() = runBlocking {
        val supino = exercises.create(
            ExerciseDraft("Supino", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
        )
        val crucifixo = exercises.create(
            ExerciseDraft("Crucifixo", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.DUMBBELL, 2_000, null),
        )
        val workoutId = workouts.create("Push")
        workouts.addExercises(workoutId, listOf(supino))
        val sessionId = (sessions.start(workoutId) as StartResult.Started).id
        val sessionExerciseId = sessions.observeSession(sessionId).first()!!.exercises[0].id
        val vm = newVm(ExercisePick.Swap(sessionExerciseId))
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded } }
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_swap BEFORE UPDATE ON workout_session_exercises BEGIN SELECT RAISE(ABORT, 'falhou'); END",
        )

        var done = false
        vm.pickSingle(crucifixo) { done = true }
        val failed = withTimeout(5_000) { vm.state.first { it.saveFailed } }

        assertFalse(done)
        assertFalse(failed.saving)
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_swap")
        vm.pickSingle(crucifixo) { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }
        assertEquals(crucifixo, sessions.observeSession(sessionId).first()!!.exercises[0].exerciseId)
        job.cancel()
    }

    @Test
    fun add_fromWorkoutBuilder_leavingBeforeCommit_stillAdds() = runBlocking {
        exercises.ensureCatalog()
        val prancha = exercises.observeVisible().first().first { it.catalogKey == "prancha" }
        val workoutId = workouts.create("Core")
        val store = androidx.lifecycle.ViewModelStore()
        val vm = storeVm(store, ExercisePick.ForWorkout(workoutId))
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded } }
        vm.toggleSelection(prancha.id)

        val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val hold = launch(Dispatchers.IO) {
            db.withTransaction {
                entered.complete(Unit)
                release.await()
            }
        }
        entered.await()
        vm.addSelected {}
        store.clear()
        release.complete(Unit)
        hold.join()

        withTimeout(5_000) {
            while (workouts.observeWorkout(workoutId).first()!!.items.none { it.exercise.id == prancha.id }) {
                kotlinx.coroutines.delay(10)
            }
        }
        job.cancel()
    }

    @Test
    fun showAgain_databaseFailure_showsErrorInsteadOfCrashing() = runBlocking {
        exercises.ensureCatalog()
        val prancha = exercises.observeVisible().first().first { it.catalogKey == "prancha" }
        exercises.setHidden(prancha.id, true)
        val vm = newVm()
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded && it.hiddenReady.isNotEmpty() } }
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_show BEFORE UPDATE ON exercises BEGIN SELECT RAISE(ABORT, 'falhou'); END",
        )

        vm.showAgain(prancha.id)

        withTimeout(5_000) { vm.state.first { it.saveFailed } }
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_show")
        vm.showAgain(prancha.id)
        withTimeout(5_000) { vm.state.first { !it.saveFailed && it.hiddenReady.isEmpty() } }
        job.cancel()
    }

    @Test
    fun swap_initDatabaseFailure_showsErrorInsteadOfCrashing() = runBlocking {
        exercises.ensureCatalog()
        db.openHelper.writableDatabase.execSQL("DROP TABLE workout_session_exercises")
        val vm = newVm(ExercisePick.Swap(1L))
        val job = launch { vm.state.collect {} }

        val failed = withTimeout(5_000) { vm.state.first { it.saveFailed } }
        assertTrue(failed.saveFailed)
        job.cancel()
    }

    @Test
    fun add_fromWorkoutBuilder_databaseFailureAfterLeaving_logsError() = runBlocking {
        exercises.ensureCatalog()
        val prancha = exercises.observeVisible().first().first { it.catalogKey == "prancha" }
        val workoutId = workouts.create("Core")
        val store = androidx.lifecycle.ViewModelStore()
        val vm = storeVm(store, ExercisePick.ForWorkout(workoutId))
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded } }
        vm.toggleSelection(prancha.id)
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_add_after_leave BEFORE INSERT ON workout_items BEGIN SELECT RAISE(ABORT, 'falhou'); END",
        )
        ShadowLog.clear()

        val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val hold = launch(Dispatchers.IO) {
            db.withTransaction {
                entered.complete(Unit)
                release.await()
            }
        }
        entered.await()
        vm.addSelected {}
        store.clear()
        release.complete(Unit)
        hold.join()

        withTimeout(5_000) {
            while (ShadowLog.getLogs().none { it.type == Log.ERROR && it.tag == "ExerciseListViewModel" }) {
                kotlinx.coroutines.delay(10)
            }
        }
        job.cancel()
    }

    @Test
    fun add_fromSessionPicker_databaseFailureAfterLeaving_logsError() = runBlocking {
        exercises.ensureCatalog()
        val prancha = exercises.observeVisible().first().first { it.catalogKey == "prancha" }
        val sessionId = (sessions.start(null) as StartResult.Started).id
        val store = androidx.lifecycle.ViewModelStore()
        val vm = storeVm(store, ExercisePick.ForSession(sessionId))
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded } }
        vm.toggleSelection(prancha.id)
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_add_session_after_leave BEFORE INSERT ON workout_session_exercises BEGIN SELECT RAISE(ABORT, 'falhou'); END",
        )
        ShadowLog.clear()

        val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val hold = launch(Dispatchers.IO) {
            db.withTransaction {
                entered.complete(Unit)
                release.await()
            }
        }
        entered.await()
        vm.addSelected {}
        store.clear()
        release.complete(Unit)
        hold.join()

        withTimeout(5_000) {
            while (ShadowLog.getLogs().none { it.type == Log.ERROR && it.tag == "ExerciseListViewModel" }) {
                kotlinx.coroutines.delay(10)
            }
        }
        job.cancel()
    }
}
