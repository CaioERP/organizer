package com.personalorganizer.feature.training

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.WorkoutRepository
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TrainingViewModelTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant(), sp)
    private lateinit var db: AppDatabase
    private lateinit var workouts: WorkoutRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        workouts = WorkoutRepository(db, clock, ExerciseRepository(db, clock))
    }

    @After
    fun tearDown() {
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
        val vm = TrainingViewModel(workouts, LogicalDay(clock) { sp })
        val job = launch { vm.state.collect {} }
        val loaded = withTimeout(5_000) { vm.state.first { it.loaded && it.workouts.size == 2 } }
        assertEquals(listOf(a), loaded.workouts.filter { it.suggested }.map { it.id })

        vm.deleteWorkout(a, windowMs = Long.MAX_VALUE)

        val after = withTimeout(5_000) { vm.state.first { it.workouts.size == 1 } }
        assertEquals(listOf(b to true), after.workouts.map { it.id to it.suggested })
        job.cancel()
    }
}
