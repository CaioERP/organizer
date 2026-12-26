package com.personalorganizer.core.lock

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.media.WorkoutMediaStore
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.data.repo.WorkoutRepository
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.STALE_AFTER_MS
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class WorkoutPassTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var exercises: ExerciseRepository
    private lateinit var workouts: WorkoutRepository
    private lateinit var sessions: SessionRepository
    private lateinit var pass: WorkoutPass

    private var nowWallMs = Instant.parse("2026-12-24T12:00:00Z").toEpochMilli()
    private var nowElapsedMs = 1_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val clock = object : Clock() {
            override fun getZone(): ZoneId = ZoneOffset.UTC
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant(): Instant = Instant.ofEpochMilli(nowWallMs)
        }
        val media = WorkoutMediaStore(tempFolder.newFolder("files"), tempFolder.newFolder("cache"))
        val logicalDay = LogicalDay(clock) { ZoneId.of("America/Sao_Paulo") }
        exercises = ExerciseRepository(db, clock, media = media)
        workouts = WorkoutRepository(db, clock, exercises)
        sessions = SessionRepository(db, logicalDay, exercises)
        pass = WorkoutPass(
            sessions = sessions,
            nowMillis = { nowWallMs },
            elapsedRealtime = { nowElapsedMs },
            scope = scope,
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    private suspend fun startWorkout(): Long {
        val ex = exercises.create(
            ExerciseDraft(
                name = "Supino",
                muscle = MuscleGroup.CHEST,
                type = ExerciseType.LOAD_REPS,
                equipment = Equipment.BARBELL,
                loadStepGrams = 2_500,
                note = null,
                defaultRestSeconds = 90,
            ),
        )
        val workout = workouts.create("Treino A")
        workouts.addExercises(workout, listOf(ex))
        return (sessions.start(workout) as StartResult.Started).id
    }

    private suspend fun awaitPass(expected: WorkoutPass.Pass) {
        withTimeout(5_000) {
            pass.pass.first { it == expected }
        }
    }

    @Test
    fun noActive_isNone() = runBlocking {
        awaitPass(WorkoutPass.Pass.None)
        assertFalse(pass.canReturn.value)
    }

    @Test
    fun active_isSession() = runBlocking {
        val id = startWorkout()
        awaitPass(WorkoutPass.Pass.Session(id))
        assertFalse(pass.canReturn.value)
    }

    @Test
    fun inactiveFourHours_isNone() = runBlocking {
        val id = startWorkout()
        awaitPass(WorkoutPass.Pass.Session(id))

        nowWallMs += STALE_AFTER_MS
        pass.onStart()

        assertEquals(WorkoutPass.Pass.None, pass.pass.value)
        assertFalse(pass.canReturn.value)
    }

    @Test
    fun finishedElsewhere_isNone() = runBlocking {
        val id = startWorkout()
        awaitPass(WorkoutPass.Pass.Session(id))

        val setId = sessions.observeSession(id).first()!!.exercises[0].sets[0].id
        sessions.updateValues(setId, SetValues(loadGrams = 40_000, reps = 10))
        sessions.confirm(setId)
        assertTrue(sessions.finish(id))

        awaitPass(WorkoutPass.Pass.None)
    }

    @Test
    fun summary_onlyAfterShowSummary() = runBlocking {
        awaitPass(WorkoutPass.Pass.None)
        pass.showSummary(99L)
        assertEquals(WorkoutPass.Pass.None, pass.pass.value)

        val id = startWorkout()
        awaitPass(WorkoutPass.Pass.Session(id))
        val setId = sessions.observeSession(id).first()!!.exercises[0].sets[0].id
        sessions.updateValues(setId, SetValues(loadGrams = 40_000, reps = 10))
        sessions.confirm(setId)

        pass.setFinishing(id, true)
        assertTrue(sessions.finish(id))
        // Ainda finalizando pela própria tela: não pisca para None antes de showSummary.
        assertEquals(WorkoutPass.Pass.Session(id), pass.pass.value)

        pass.showSummary(id)
        assertEquals(WorkoutPass.Pass.Summary(id), pass.pass.value)
    }

    @Test
    fun finishingFailure_dropsHoldAndFollowsDb() = runBlocking {
        val id = startWorkout()
        awaitPass(WorkoutPass.Pass.Session(id))

        pass.setFinishing(id, true)
        pass.setFinishing(id, false)
        assertEquals(WorkoutPass.Pass.Session(id), pass.pass.value)

        sessions.discard(id)
        awaitPass(WorkoutPass.Pass.None)
    }

    @Test
    fun summary_expiresAfter60sInBackground() = runBlocking {
        val id = startWorkout()
        awaitPass(WorkoutPass.Pass.Session(id))
        val setId = sessions.observeSession(id).first()!!.exercises[0].sets[0].id
        sessions.updateValues(setId, SetValues(loadGrams = 40_000, reps = 10))
        sessions.confirm(setId)
        pass.setFinishing(id, true)
        assertTrue(sessions.finish(id))
        pass.showSummary(id)
        assertEquals(WorkoutPass.Pass.Summary(id), pass.pass.value)

        pass.onStop()
        nowElapsedMs += 59_999L
        pass.onStart()
        assertEquals(WorkoutPass.Pass.Summary(id), pass.pass.value)

        pass.onStop()
        nowElapsedMs += 60_000L
        pass.onStart()
        assertEquals(WorkoutPass.Pass.None, pass.pass.value)
    }

    @Test
    fun leave_untilNextOpen() = runBlocking {
        val id = startWorkout()
        awaitPass(WorkoutPass.Pass.Session(id))

        pass.leave()
        assertEquals(WorkoutPass.Pass.None, pass.pass.value)
        assertTrue(pass.canReturn.value)

        // Girar a tela não chama onStop: continua podendo voltar sem reabrir o treino.
        pass.onStart()
        assertEquals(WorkoutPass.Pass.None, pass.pass.value)
        assertTrue(pass.canReturn.value)

        // Voltar explicitamente pelo botão da LockScreen reabre o treino.
        pass.comeBack()
        assertEquals(WorkoutPass.Pass.Session(id), pass.pass.value)
        assertFalse(pass.canReturn.value)

        // Novo leave, seguido de sair e abrir o app de novo, reabre o treino.
        pass.leave()
        assertEquals(WorkoutPass.Pass.None, pass.pass.value)
        pass.onStop()
        nowElapsedMs += 5_000L
        pass.onStart()
        assertEquals(WorkoutPass.Pass.Session(id), pass.pass.value)
        assertFalse(pass.canReturn.value)
    }

    @Test
    fun refresh_dropsAWorkoutThatBecameStaleWithoutWaitingForTheAppToReturn() = runBlocking<Unit> {
        val id = startWorkout()
        awaitPass(WorkoutPass.Pass.Session(id))

        nowWallMs += STALE_AFTER_MS + 1
        assertEquals(WorkoutPass.Pass.Session(id), pass.pass.value)
        pass.refresh()

        assertEquals(WorkoutPass.Pass.None, pass.pass.value)
    }

    @Test
    fun dbError_setsNoneWithoutCrashing() = runBlocking {
        db.openHelper.writableDatabase.execSQL("DROP TABLE workout_sessions")
        val broken = WorkoutPass(
            sessions = sessions,
            nowMillis = { nowWallMs },
            elapsedRealtime = { nowElapsedMs },
            scope = scope,
        )
        withTimeout(5_000) {
            broken.pass.first { it != WorkoutPass.Pass.Loading }
        }
        assertEquals(WorkoutPass.Pass.None, broken.pass.value)
    }

    @Test
    fun dbError_staysNoneThenRecoversWhenTheDatabaseComesBack() = runBlocking<Unit> {
        val sql = db.openHelper.writableDatabase
        sql.execSQL("ALTER TABLE workout_sessions RENAME TO workout_sessions_off")
        val recovering = WorkoutPass(
            sessions = sessions,
            nowMillis = { nowWallMs },
            elapsedRealtime = { nowElapsedMs },
            scope = scope,
            retryDelayMs = 50,
        )
        withTimeout(5_000) { recovering.pass.first { it != WorkoutPass.Pass.Loading } }
        assertEquals(WorkoutPass.Pass.None, recovering.pass.value)

        sql.execSQL("ALTER TABLE workout_sessions_off RENAME TO workout_sessions")
        val id = startWorkout()

        // Um erro de leitura não desliga o passe até reiniciar o app.
        withTimeout(5_000) { recovering.pass.first { it == WorkoutPass.Pass.Session(id) } }
    }

    @Test
    fun dbError_keepsLeftSessionId() = runBlocking<Unit> {
        val id = startWorkout()
        val exId = sessions.observeSession(id).first()!!.exercises[0].exerciseId
        val recovering = WorkoutPass(
            sessions = sessions,
            nowMillis = { nowWallMs },
            elapsedRealtime = { nowElapsedMs },
            scope = scope,
            retryDelayMs = 50,
        )
        withTimeout(5_000) { recovering.pass.first { it == WorkoutPass.Pass.Session(id) } }
        recovering.leave()
        assertEquals(WorkoutPass.Pass.None, recovering.pass.value)
        assertTrue(recovering.canReturn.value)

        val sql = db.openHelper.writableDatabase
        sql.execSQL("ALTER TABLE workout_sessions RENAME TO workout_sessions_off")
        exercises.setNote(exId, "x")
        withTimeout(5_000) { recovering.canReturn.first { !it } }
        assertEquals(WorkoutPass.Pass.None, recovering.pass.value)

        sql.execSQL("ALTER TABLE workout_sessions_off RENAME TO workout_sessions")

        withTimeout(5_000) { recovering.canReturn.first { it } }
        assertEquals(WorkoutPass.Pass.None, recovering.pass.value)
    }
}
