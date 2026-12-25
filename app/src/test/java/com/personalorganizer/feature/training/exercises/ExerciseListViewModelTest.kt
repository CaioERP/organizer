package com.personalorganizer.feature.training.exercises

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.WorkoutRepository
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import kotlinx.coroutines.Dispatchers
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

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        exercises = ExerciseRepository(db, clock)
        workouts = WorkoutRepository(db, clock, exercises)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun loading_isNotEmpty() = runBlocking {
        val vm = ExerciseListViewModel(exercises)
        assertFalse(vm.state.value.loaded)
        assertTrue(vm.state.value.exercises.isEmpty())
    }

    @Test
    fun search_ignoresAccentsAndCase() = runBlocking {
        val vm = ExerciseListViewModel(exercises)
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
        val vm = ExerciseListViewModel(exercises)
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
        val vm = ExerciseListViewModel(exercises, workouts, pickForWorkoutId = workoutId)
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
        val vm = ExerciseListViewModel(exercises, workouts, pickForWorkoutId = workoutId)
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
        val vm = ExerciseListViewModel(exercises, workouts, pickForWorkoutId = workoutId)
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

        val libraryVm = ExerciseListViewModel(exercises)
        val libJob = launch { libraryVm.state.collect {} }
        val libState = withTimeout(5_000) { libraryVm.state.first { it.loaded && it.hiddenReady.isNotEmpty() } }
        assertEquals(listOf(supino.id), libState.hiddenReady.map { it.id })
        libJob.cancel()

        val pickerVm = ExerciseListViewModel(exercises, workouts, pickForWorkoutId = workoutId)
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
        val vm = ExerciseListViewModel(exercises, workouts, pickForWorkoutId = workoutId)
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
}
