package com.personalorganizer.feature.training.builder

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
import com.personalorganizer.domain.workout.WorkoutTarget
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
class WorkoutBuilderViewModelTest {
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

    private suspend fun own(name: String): Long = exercises.create(
        ExerciseDraft(name, MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
    )

    @Test
    fun targetSummary_allShapes() {
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals(
            "3 séries de 8 a 10, descanso 1min30",
            targetSummary(resources, WorkoutTarget(3, 0, 8, 10, null, 90), ExerciseType.LOAD_REPS),
        )
        assertEquals(
            "3 séries de 10, descanso 1min30",
            targetSummary(resources, WorkoutTarget(3, 0, 10, 10, null, 90), ExerciseType.BODYWEIGHT),
        )
        assertEquals(
            "1 série de 20min, descanso 1min30",
            targetSummary(resources, WorkoutTarget(1, 0, null, null, 1_200, 90), ExerciseType.CARDIO),
        )
        assertEquals(
            "2 de aquecimento, 3 séries de 8 a 10, descanso 1min30",
            targetSummary(resources, WorkoutTarget(3, 2, 8, 10, null, 90), ExerciseType.LOAD_REPS),
        )
        assertEquals(
            "3 séries de 8 a 10, sem descanso",
            targetSummary(resources, WorkoutTarget(3, 0, 8, 10, null, 0), ExerciseType.LOAD_REPS),
        )
    }

    @Test
    fun loading_isNotEmpty() = runBlocking {
        val w = workouts.create("A")
        val vm = WorkoutBuilderViewModel(w, workouts)
        assertFalse(vm.state.value.loaded)
        assertFalse(vm.state.value.deleted)
    }

    @Test
    fun remove_undo_restoresSamePosition() = runBlocking {
        val w = workouts.create("A")
        val a = own("A")
        val b = own("B")
        val c = own("C")
        workouts.addExercises(w, listOf(a, b, c))
        val vm = WorkoutBuilderViewModel(w, workouts)
        val job = launch { vm.state.collect {} }
        val loaded = withTimeout(5_000) { vm.state.first { it.loaded && it.blocks.size == 3 } }
        val bItemId = loaded.blocks[1].single().id

        vm.removeItem(bItemId, windowMs = Long.MAX_VALUE)
        val afterRemove = withTimeout(5_000) { vm.state.first { it.blocks.size == 2 } }
        assertEquals(listOf("A", "C"), afterRemove.blocks.map { it.single().exercise.name })

        vm.undoRemove()
        val afterUndo = withTimeout(5_000) { vm.state.first { it.blocks.size == 3 } }
        assertEquals(listOf("A", "B", "C"), afterUndo.blocks.map { it.single().exercise.name })
        job.cancel()
    }

    @Test
    fun remove_flush_writes() = runBlocking {
        val w = workouts.create("A")
        val a = own("A")
        workouts.addExercises(w, listOf(a))
        val vm = WorkoutBuilderViewModel(w, workouts)
        val job = launch { vm.state.collect {} }
        val loaded = withTimeout(5_000) { vm.state.first { it.loaded && it.blocks.size == 1 } }

        vm.removeItem(loaded.blocks[0].single().id, windowMs = Long.MAX_VALUE)
        vm.flushPending()

        withTimeout(5_000) { while (workouts.observeWorkout(w).first()!!.items.isNotEmpty()) kotlinx.coroutines.yield() }
        assertTrue(workouts.observeWorkout(w).first()!!.items.isEmpty())
        job.cancel()
    }

    @Test
    fun remove_halfOfPair_undo_restoresPair() = runBlocking {
        val w = workouts.create("A")
        val a = own("A")
        val b = own("B")
        workouts.addExercises(w, listOf(a, b))
        val initial = workouts.observeWorkout(w).first()!!.items
        assertTrue(workouts.joinWithNext(initial[0].id))

        val vm = WorkoutBuilderViewModel(w, workouts)
        val job = launch { vm.state.collect {} }
        val loaded = withTimeout(5_000) { vm.state.first { it.loaded && it.blocks.size == 1 && it.blocks[0].size == 2 } }

        vm.removeItem(loaded.blocks[0][0].id, windowMs = Long.MAX_VALUE)
        val broken = withTimeout(5_000) { vm.state.first { it.blocks.size == 1 && it.blocks[0].size == 1 } }
        assertEquals("B", broken.blocks[0].single().exercise.name)
        assertFalse(broken.blocks[0].single().supersetWithNext)

        vm.undoRemove()
        val restored = withTimeout(5_000) { vm.state.first { it.blocks.size == 1 && it.blocks[0].size == 2 } }
        assertEquals(listOf("A", "B"), restored.blocks[0].map { it.exercise.name })
        assertEquals(listOf(true, false), restored.blocks[0].map { it.supersetWithNext })
        job.cancel()
    }

    @Test
    fun move_announcesBlockPosition() = runBlocking {
        val w = workouts.create("A")
        val a = own("Supino reto")
        val b = own("Crucifixo")
        workouts.addExercises(w, listOf(a, b))
        val vm = WorkoutBuilderViewModel(w, workouts)
        val job = launch { vm.state.collect {} }
        val loaded = withTimeout(5_000) { vm.state.first { it.loaded && it.blocks.size == 2 } }

        vm.moveBlock(loaded.blocks[0].single().id, +1)

        val announced = withTimeout(5_000) { vm.state.first { it.announcement != null } }
        assertEquals(MovedBlock("Supino reto", 2, 2), announced.announcement)
        job.cancel()
    }

    @Test
    fun move_twiceInARow_announcesTheFinalPosition() = runBlocking {
        val w = workouts.create("A")
        workouts.addExercises(w, listOf(own("Supino reto"), own("Crucifixo"), own("Voador")))
        val vm = WorkoutBuilderViewModel(w, workouts)
        val job = launch { vm.state.collect {} }
        val loaded = withTimeout(5_000) { vm.state.first { it.loaded && it.blocks.size == 3 } }
        val id = loaded.blocks[0].single().id

        vm.moveBlock(id, +1)
        vm.moveBlock(id, +1)
        kotlinx.coroutines.delay(1_000)

        assertEquals(MovedBlock("Supino reto", 3, 3), vm.state.value.announcement)
        job.cancel()
    }

    @Test
    fun deletedWorkout_closes() = runBlocking {
        val w = workouts.create("A")
        val vm = WorkoutBuilderViewModel(w, workouts)
        val job = launch { vm.state.collect {} }
        withTimeout(5_000) { vm.state.first { it.loaded && !it.deleted } }

        workouts.delete(w)

        val state = withTimeout(5_000) { vm.state.first { it.deleted } }
        assertTrue(state.deleted)
        job.cancel()
    }
}
