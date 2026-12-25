package com.personalorganizer.feature.training.session

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SessionSet
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.domain.workout.WorkoutSession
import java.io.File
import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout

/** Um container de verdade, com banco em memória e relógio que o teste adianta. */
internal class SessionFixture {
    val context: Context = ApplicationProvider.getApplicationContext()
    var now: Instant = Instant.parse("2026-12-24T15:00:00Z")

    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = now
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val folder: File = Files.createTempDirectory("session").toFile()

    val db: AppDatabase = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val container = AppContainer(
        context = context,
        clock = clock,
        zone = { ZoneId.of("America/Sao_Paulo") },
        db = db,
        dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(folder, "session.preferences_pb") },
        ),
        appScope = scope,
    )

    fun close() {
        container.restTimer.clear()
        scope.cancel()
        db.close()
        folder.deleteRecursively()
    }

    suspend fun own(name: String, type: ExerciseType = ExerciseType.LOAD_REPS, rest: Int = 90): Long =
        container.exercises.create(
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

    suspend fun start(vararg exerciseIds: Long): Long {
        val workout = container.workouts.create("Treino ${now.toEpochMilli()}")
        container.workouts.addExercises(workout, exerciseIds.toList())
        return (container.sessions.start(workout) as StartResult.Started).id
    }

    /** Um treino encerrado há uma semana, com uma série de [exerciseId] para cada valor. */
    suspend fun past(exerciseId: Long, vararg values: SetValues) {
        val today = now
        now = today.minusSeconds(6 * 24 * 60 * 60)
        val id = start(exerciseId)
        session(id).exercises[0].sets.zip(values.toList()).forEach { (set, value) ->
            container.sessions.updateValues(set.id, value)
            container.sessions.confirm(set.id)
        }
        container.sessions.finish(id)
        now = today
    }

    suspend fun session(id: Long): WorkoutSession = checkNotNull(container.sessions.observeSession(id).first())

    suspend fun set(sessionId: Long, set: Int, exercise: Int = 0): SessionSet = session(sessionId).exercises[exercise].sets[set]

    /** Espera a gravação, que roda em outra thread. */
    suspend fun await(condition: suspend () -> Boolean) {
        withTimeout(5_000) { while (!condition()) delay(10) }
    }
}
