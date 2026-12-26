package com.personalorganizer.core.workout

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.HistoryRepository
import com.personalorganizer.data.repo.WorkoutCheckIn
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.appJson
import java.io.File
import java.time.LocalDate
import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.data.repo.WorkoutRepository
import com.personalorganizer.domain.workout.ConfirmResult
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SessionSet
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.domain.workout.WorkoutSession
import com.personalorganizer.domain.workout.WorkoutTarget
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WorkoutRunnerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val clock = Clock.fixed(Instant.parse("2026-12-24T15:00:00Z"), ZoneOffset.UTC)
    private var elapsed = 1_000_000L
    private val platform = FakeRestTimerPlatform()

    private lateinit var db: AppDatabase
    private lateinit var exercises: ExerciseRepository
    private lateinit var workouts: WorkoutRepository
    private lateinit var sessions: SessionRepository
    private lateinit var timer: RestTimer
    private lateinit var runner: WorkoutRunner
    private lateinit var categories: CategoryRepository
    private lateinit var checkIns: CheckInRepository
    private lateinit var workoutCheckIn: WorkoutCheckIn

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        exercises = ExerciseRepository(db, clock)
        workouts = WorkoutRepository(db, clock, exercises)
        sessions = SessionRepository(db, LogicalDay(clock) { ZoneId.of("America/Sao_Paulo") }, exercises)
        timer = RestTimer(RestTimerStore(folder.root), platform, { elapsed }, { 1 })
        val logicalDay = LogicalDay(clock) { ZoneId.of("America/Sao_Paulo") }
        categories = CategoryRepository(db, logicalDay)
        val store = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            produceFile = { File(folder.newFolder(), "settings.preferences_pb") },
        )
        checkIns = CheckInRepository(db, logicalDay, categories, SettingsRepository(store))
        workoutCheckIn = WorkoutCheckIn(db, checkIns, categories)
        runner = WorkoutRunner(sessions, timer, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), workoutCheckIn)
    }

    @After
    fun tearDown() {
        db.close()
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

    private suspend fun startSession(vararg exerciseIds: Long, edit: suspend (workoutId: Long) -> Unit = {}): Long {
        val workout = workouts.create("Treino A")
        workouts.addExercises(workout, exerciseIds.toList())
        edit(workout)
        return assertIs<StartResult.Started>(runner.start(workout)).id
    }

    private suspend fun session(id: Long): WorkoutSession = assertNotNull(sessions.observeSession(id).first())

    private suspend fun set(sessionId: Long, exercise: Int, set: Int): SessionSet =
        session(sessionId).exercises[exercise].sets[set]

    /** Confirma uma série de carga e repetições. */
    private suspend fun confirm(sessionId: Long, exercise: Int, set: Int): Long {
        val id = set(sessionId, exercise, set).id
        sessions.updateValues(id, SetValues(loadGrams = 40_000, reps = 8))
        assertIs<ConfirmResult.Confirmed>(runner.confirm(id))
        return id
    }

    private fun running(): TimerRun = assertIs<TimerState.Running>(timer.state.value).run

    @Test
    fun confirm_startsRest() = runBlocking {
        val id = startSession(own("Supino", rest = 90))

        val setId = confirm(id, 0, 0)

        val run = running()
        assertEquals(TimerKind.REST, run.kind)
        assertEquals(id, run.sessionId)
        assertEquals(setId, run.setId)
        assertEquals(90, run.totalSeconds)
    }

    @Test
    fun confirm_warmup_clearsOldTimerAndStartsNone() = runBlocking {
        val id = startSession(own("Supino")) { workout ->
            val item = workouts.observeWorkout(workout).first()!!.items.single()
            workouts.updateTarget(item.id, WorkoutTarget(2, 1, 8, 10, null, 90))
        }
        confirm(id, 0, 1)
        running()

        confirm(id, 0, 0)

        assertEquals(TimerState.Idle, timer.state.value)
    }

    @Test
    fun confirm_firstHalfOfPair_startsNone() = runBlocking {
        val id = startSession(own("Supino"), own("Remada", rest = 60)) { workout ->
            workouts.joinWithNext(workouts.observeWorkout(workout).first()!!.items.first().id)
        }

        confirm(id, 0, 0)

        assertEquals(TimerState.Idle, timer.state.value)
        confirm(id, 1, 0)
        assertEquals(60, running().totalSeconds)
    }

    @Test
    fun unconfirm_otherSet_keepsRest() = runBlocking {
        val id = startSession(own("Supino"))
        val first = confirm(id, 0, 0)
        val second = confirm(id, 0, 1)
        val rest = running()

        runner.unconfirm(first)

        assertEquals(TimerState.Running(rest), timer.state.value)
        assertNull(set(id, 0, 0).confirmedAt)
        runner.unconfirm(second)
        assertEquals(TimerState.Idle, timer.state.value)
    }

    @Test
    fun timedSet_finish_recordsTargetAndStartsRest() = runBlocking {
        val id = startSession(own("Prancha", ExerciseType.TIME, rest = 45))
        val setId = set(id, 0, 0).id

        runner.startTimedSet(setId)

        val plank = running()
        assertEquals(TimerKind.SET, plank.kind)
        assertEquals(30, plank.totalSeconds)
        assertNull(set(id, 0, 0).confirmedAt)

        elapsed += 30_000
        runner.onDeadline(plank.token, fromBackup = false)

        val done = set(id, 0, 0)
        assertEquals(30, done.values.seconds)
        assertNotNull(done.confirmedAt)
        val rest = running()
        assertEquals(TimerKind.REST, rest.kind)
        assertEquals(45, rest.totalSeconds)
        assertEquals(listOf(plank to false), platform.alerts)
    }

    @Test
    fun timedSet_finish_afterSetWasRemoved_doesNothing() = runBlocking {
        val id = startSession(own("Prancha", ExerciseType.TIME))
        val setId = set(id, 0, 0).id
        runner.startTimedSet(setId)
        val plank = running()
        sessions.removeSet(setId)
        val before = session(id)

        runner.onTimedSetFinished(plank)

        assertEquals(before, session(id))
        assertEquals(TimerState.Idle, timer.state.value)
    }

    /** Um processo novo: o mesmo arquivo, outro timer e outra plataforma. */
    private fun recreated(platform: FakeRestTimerPlatform): Pair<RestTimer, WorkoutRunner> {
        val timer = RestTimer(RestTimerStore(folder.root), platform, { elapsed }, { 1 })
        return timer to WorkoutRunner(sessions, timer, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), workoutCheckIn)
    }

    /** O "Parar" da notificação depois de o processo morrer: o serviço da prancha já não é o que a começou. */
    @Test
    fun restoredPlank_stopped_restAlwaysVibrates() = runBlocking {
        val id = startSession(own("Prancha", ExerciseType.TIME, rest = 45))
        val setId = set(id, 0, 0).id
        runner.startTimedSet(setId)
        val platform = FakeRestTimerPlatform()
        val (timer, runner) = recreated(platform)
        elapsed += 10_000

        runner.stopTimedSet(setId)
        val rest = assertIs<TimerState.Running>(timer.state.value).run
        elapsed += 45_000
        runner.onDeadline(rest.token, fromBackup = false)

        assertEquals(TimerKind.REST, rest.kind)
        assertTrue(platform.alerts.single().second)
    }

    /** A prancha de 30 s, com 45 s de descanso, avisada e ainda não gravada. */
    private suspend fun alertedPlank(): Pair<Long, TimerRun> {
        val id = startSession(own("Prancha", ExerciseType.TIME, rest = 45))
        runner.startTimedSet(set(id, 0, 0).id)
        val plank = running()
        elapsed += 30_000
        timer.finishIfDue(plank.token, fromBackup = false)
        return id to plank
    }

    @Test
    fun recoverTimedSet_longAfter_recordsWithoutRest() = runBlocking {
        val (id, plank) = alertedPlank()
        elapsed += 45_000
        val platform = FakeRestTimerPlatform()
        val (timer, runner) = recreated(platform)

        runner.recoverTimedSet(plank)

        assertNotNull(set(id, 0, 0).confirmedAt)
        assertEquals(TimerState.Idle, timer.state.value)
        assertTrue(platform.alerts.isEmpty())
    }

    @Test
    fun recoverTimedSet_twice_recordsOnceAndKeepsTheRest() = runBlocking {
        val (id, plank) = alertedPlank()
        val (timer, runner) = recreated(FakeRestTimerPlatform())
        runner.recoverTimedSet(plank)
        val rest = assertIs<TimerState.Running>(timer.state.value)
        val confirmed = set(id, 0, 0)

        runner.recoverTimedSet(plank)

        assertEquals(rest, timer.state.value)
        assertEquals(confirmed, set(id, 0, 0))
    }

    /** O alarme reserva que subiu o processo e o início do app disputam a mesma contagem: um aviso, um descanso. */
    @Test
    fun recoverTimedSet_beforeTheBackupAlarm_alertsOnce() = runBlocking {
        val id = startSession(own("Prancha", ExerciseType.TIME, rest = 45))
        runner.startTimedSet(set(id, 0, 0).id)
        val plank = running()
        elapsed += 30_000
        val platform = FakeRestTimerPlatform()
        val (timer, runner) = recreated(platform)

        runner.recoverTimedSet(plank)
        runner.onDeadline(plank.token, fromBackup = true)

        assertEquals(listOf(plank.copy(mayBeMuted = true) to true), platform.alerts)
        assertNotNull(set(id, 0, 0).confirmedAt)
        assertEquals(TimerKind.REST, assertIs<TimerState.Running>(timer.state.value).run.kind)
    }

    @Test
    fun timedSet_stopEarly_recordsElapsed() = runBlocking {
        val id = startSession(own("Prancha", ExerciseType.TIME, rest = 45))
        val setId = set(id, 0, 0).id
        runner.startTimedSet(setId)
        elapsed += 12_400

        runner.stopTimedSet(setId)

        val done = set(id, 0, 0)
        assertEquals(12, done.values.seconds)
        assertNotNull(done.confirmedAt)
        assertEquals(TimerKind.REST, running().kind)
        assertEquals(45, running().totalSeconds)
    }

    /** Uma prancha de 30 s parada aos 12 s com o banco recusando a gravação. */
    private suspend fun failedStop(setId: Long): Pair<TimerRun, Int> {
        runner.startTimedSet(setId)
        val sql = db.openHelper.writableDatabase
        sql.execSQL(
            "CREATE TRIGGER disco_cheio BEFORE UPDATE ON workout_sets BEGIN SELECT RAISE(ABORT, 'disco cheio'); END",
        )
        elapsed += 12_000
        var measured: Pair<TimerRun, Int>? = null
        assertFailsWith<Exception> { runner.stopTimedSet(setId) { measured = it } }
        sql.execSQL("DROP TRIGGER disco_cheio")
        return assertNotNull(measured)
    }

    /** O "Parar" da notificação não tem quem repita: o tempo medido espera em disco o próximo início do app. */
    @Test
    fun failedStop_keepsTheMeasuredTimeForTheNextStart() = runBlocking {
        val id = startSession(own("Prancha", ExerciseType.TIME, rest = 45))
        failedStop(set(id, 0, 0).id)
        assertEquals(TimerState.Idle, timer.state.value)
        elapsed += 5_000
        val platform = FakeRestTimerPlatform()

        val (timer, runner) = recreated(platform)
        runner.recoverTimedSet(assertIs<TimerState.Ended>(timer.state.value).run)

        val done = set(id, 0, 0)
        assertEquals(12, done.values.seconds)
        assertNotNull(done.confirmedAt)
        assertEquals(40, assertIs<TimerState.Running>(timer.state.value).run.totalSeconds)
        assertTrue(platform.alerts.isEmpty())
    }

    @Test
    fun failedStop_retried_leavesNothingForTheNextStart() = runBlocking {
        val id = startSession(own("Prancha", ExerciseType.TIME, rest = 0))
        val setId = set(id, 0, 0).id
        val measured = failedStop(setId)

        runner.stopTimedSet(setId, previous = measured)

        assertEquals(12, set(id, 0, 0).values.seconds)
        assertEquals(TimerState.Idle, recreated(FakeRestTimerPlatform()).first.state.value)
    }

    /** O descanso conta do toque em "Parar", não do prazo que a prancha tinha. */
    @Test
    fun failedStop_retriedLater_restsOnlyWhatIsLeft() = runBlocking {
        val id = startSession(own("Prancha", ExerciseType.TIME, rest = 45))
        val setId = set(id, 0, 0).id
        val measured = failedStop(setId)
        elapsed += 35_000

        runner.stopTimedSet(setId, previous = measured)

        assertEquals(12, set(id, 0, 0).values.seconds)
        assertEquals(10, running().totalSeconds)
    }

    /** O prazo venceu enquanto o "Parar" ainda gravava: o alarme esperou na fila e não troca o medido pelo alvo. */
    @Test
    fun failedStop_deadlineWaitingInLine_doesNotRecordTheTarget() = runBlocking {
        val id = startSession(own("Prancha", ExerciseType.TIME))
        val (plank, _) = failedStop(set(id, 0, 0).id)

        runner.onTimedSetFinished(plank)

        assertNull(set(id, 0, 0).confirmedAt)
        assertEquals(30, set(id, 0, 0).values.seconds)
    }

    /** Outra série já trocou o descanso; repetir a prancha grava o tempo sem abrir um descanso atrasado. */
    @Test
    fun failedStop_retriedAfterAnotherSet_doesNotOpenARest() = runBlocking {
        val id = startSession(own("Prancha", ExerciseType.TIME, rest = 45), own("Supino", rest = 0))
        val setId = set(id, 0, 0).id
        val measured = failedStop(setId)
        confirm(id, 1, 0)

        runner.stopTimedSet(setId, previous = measured)

        assertEquals(12, set(id, 0, 0).values.seconds)
        assertNotNull(set(id, 0, 0).confirmedAt)
        assertEquals(TimerState.Idle, timer.state.value)
    }

    @Test
    fun timedSet_stoppedAtOnce_recordsNothing() = runBlocking {
        val id = startSession(own("Prancha", ExerciseType.TIME))
        val setId = set(id, 0, 0).id
        runner.startTimedSet(setId)
        elapsed += 900

        runner.stopTimedSet(setId)

        assertEquals(30, set(id, 0, 0).values.seconds)
        assertNull(set(id, 0, 0).confirmedAt)
        assertEquals(TimerState.Idle, timer.state.value)
    }

    @Test
    fun finishAndDiscard_clearTimer() = runBlocking {
        val bench = own("Supino")
        val first = startSession(bench)
        confirm(first, 0, 0)

        assertEquals(true, runner.finish(first))
        assertEquals(TimerState.Idle, timer.state.value)

        val second = startSession(bench)
        confirm(second, 0, 0)
        runner.discard(second)
        assertEquals(TimerState.Idle, timer.state.value)
        assertNull(sessions.observeActiveId().first())
    }

    private suspend fun exerciseAnswer(): AnswerValue? {
        val habit = db.categories().getByKey("exercicio") ?: return null
        val today = LocalDate.of(2026, 12, 24).toEpochDay()
        return db.entries().get(today, habit.id)?.valueJson?.let { appJson.decodeFromString<AnswerValue>(it) }
    }

    @Test
    fun finish_marksCheckIn() = runBlocking {
        categories.activateFromCatalog(listOf("exercicio"))
        val id = startSession(own("Supino"))
        confirm(id, 0, 0)

        assertEquals(true, runner.finish(id))

        val answer = assertIs<AnswerValue.YesDetail>(exerciseAnswer())
        assertEquals(true, answer.yes)
        assertEquals("Academia", answer.option)
    }

    @Test
    fun finish_nothingConfirmed_doesNotMark() = runBlocking {
        categories.activateFromCatalog(listOf("exercicio"))
        val id = startSession(own("Supino"))

        assertEquals(false, runner.finish(id))

        assertNull(exerciseAnswer())
    }

    @Test
    fun finish_checkInFails_stillFinishes() = runBlocking {
        val failing = object : WorkoutCheckIn(db, checkIns, categories) {
            override suspend fun markFinished(sessionId: Long): Boolean = error("boom")
        }
        val failingRunner = WorkoutRunner(sessions, timer, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), failing)
        val id = startSession(own("Supino"))
        confirm(id, 0, 0)

        assertEquals(true, failingRunner.finish(id))

        assertNull(sessions.observeActiveId().first())
        assertEquals(TimerState.Idle, timer.state.value)
    }

    @Test
    fun deleteAfterwards_keepsAnswer() = runBlocking {
        categories.activateFromCatalog(listOf("exercicio"))
        val id = startSession(own("Supino"))
        confirm(id, 0, 0)
        runner.finish(id)
        val marked = exerciseAnswer()

        HistoryRepository(db, LogicalDay(clock) { ZoneId.of("America/Sao_Paulo") }).delete(id)

        assertEquals(marked, exerciseAnswer())
        assertTrue(marked is AnswerValue.YesDetail)
    }

    @Test
    fun swap_whileTimedSetCounting_clearsTimer() = runBlocking {
        val plank = own("Prancha", ExerciseType.TIME)
        val hollow = own("Canoinha", ExerciseType.TIME)
        val id = startSession(plank)
        val exId = session(id).exercises[0].id
        val setId = set(id, 0, 0).id
        runner.startTimedSet(setId)
        running()

        runner.swap(exId, hollow)

        assertEquals(TimerState.Idle, timer.state.value)
        assertEquals("Canoinha", session(id).exercises[0].name)
    }
}
