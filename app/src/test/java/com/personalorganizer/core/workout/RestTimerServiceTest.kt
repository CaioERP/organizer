package com.personalorganizer.core.workout

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.Vibrator
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.App
import com.personalorganizer.AppContainer
import com.personalorganizer.MainActivity
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.settings.WorkoutAlert
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.ui.nav.AppDeepLink
import java.io.File
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowPowerManager

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
class RestTimerServiceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app: App = ApplicationProvider.getApplicationContext()
    private val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val alarms = shadowOf(app.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
    private val vibrator = shadowOf(app.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
    /** O que derrubaria o app: exceção que ninguém tratou no escopo dele. */
    private val crashes = CopyOnWriteArrayList<Throwable>()
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Unconfined + CoroutineExceptionHandler { _, e -> crashes += e },
    )
    private lateinit var db: AppDatabase
    private lateinit var container: AppContainer

    private val controller by lazy { Robolectric.buildService(RestTimerService::class.java).create() }
    private val service get() = controller.get()
    private var startId = 0
    private val audio = shadowOf(app.getSystemService(Context.AUDIO_SERVICE) as AudioManager)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(folder.newFolder(), "rest.preferences_pb") },
        )
        container = AppContainer(context = app, db = db, dataStore = dataStore, appScope = scope)
        app.container = container
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun tearDown() {
        controller.destroy()
        scope.cancel()
        db.close()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun idleFor(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))

    /** A gravação no banco e a leitura da preferência rodam fora da thread principal. */
    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Tempo esgotado: $what" }
            Thread.sleep(10)
            idle()
        }
    }

    private fun deliver(intent: Intent?) {
        service.onStartCommand(intent, 0, ++startId)
        idle()
    }

    /** Começa o timer e entrega ao serviço o intent que o timer mandou. */
    private fun startTimer(kind: TimerKind = TimerKind.REST, seconds: Int = 90): TimerRun {
        container.restTimer.start(kind, sessionId = 1, setId = 2, seconds = seconds)
        deliver(assertNotNull(shadowOf(app).nextStartedService))
        return assertIs<TimerState.Running>(container.restTimer.state.value).run
    }

    private fun foreground(): Notification = assertNotNull(shadowOf(service).lastForegroundNotification)

    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()

    private fun Notification.tap(label: String) {
        val action = actions.single { it.title.toString() == label }
        deliver(shadowOf(action.actionIntent).savedIntent)
    }

    private fun ended(): Notification? = shadowOf(manager).getNotification(RestNotification.ENDED_ID)

    @Test
    fun running_isForegroundWithCountdown() {
        startTimer(seconds = 90)

        val notification = foreground()
        assertEquals("Descanso", notification.title())
        assertEquals("workout_timer", notification.channelId)
        assertTrue(notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(notification.extras.getBoolean("android.chronometerCountDown"))
        val left = notification.`when` - System.currentTimeMillis()
        assertTrue(left in 85_000..90_000, "faltam $left ms")
        assertEquals(listOf("+15 s", "Pular"), notification.actions.map { it.title.toString() })
        assertEquals(NotificationManager.IMPORTANCE_LOW, manager.getNotificationChannel("workout_timer").importance)
        assertNull(manager.getNotificationChannel("workout_timer").sound)
        assertFalse(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun plank_isCountingWithStop() {
        startTimer(kind = TimerKind.SET, seconds = 45)

        assertEquals("Contagem", foreground().title())
        assertEquals(listOf("Parar"), foreground().actions.map { it.title.toString() })
    }

    @Test
    fun notification_neverNamesTheWorkout() {
        val set = runBlocking {
            val exercise = container.exercises.create(
                ExerciseDraft(
                    "Supino secreto",
                    MuscleGroup.CHEST,
                    ExerciseType.LOAD_REPS,
                    Equipment.BARBELL,
                    2_500,
                    null,
                    90,
                ),
            )
            val workout = container.workouts.create("Peito secreto")
            container.workouts.addExercises(workout, listOf(exercise))
            val session = assertIs<StartResult.Started>(container.workoutRunner.start(workout)).id
            val set = container.sessions.observeSession(session).first()!!.exercises[0].sets[0].id
            container.sessions.updateValues(set, SetValues(loadGrams = 40_000, reps = 8))
            container.workoutRunner.confirm(set)
            set
        }
        assertEquals(set, assertIs<TimerState.Running>(container.restTimer.state.value).run.setId)
        deliver(assertNotNull(shadowOf(app).nextStartedService))

        val running = foreground()
        idleFor(91)
        await("aviso de fim") { ended() != null }

        listOf(running, running.publicVersion, ended()!!, ended()!!.publicVersion).forEach { notification ->
            val texts = notification.extras.keySet().map { notification.extras.get(it).toString() } +
                notification.actions.orEmpty().map { it.title.toString() }
            assertFalse(texts.any { "secreto" in it }, texts.toString())
        }
    }

    @Test
    fun publicVersion_hasNoActions() {
        startTimer()

        val notification = foreground()

        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertEquals("Descanso", notification.publicVersion.title())
        assertTrue(notification.publicVersion.actions.isNullOrEmpty())
    }

    @Test
    fun tap_opensWorkoutWithoutId() {
        startTimer()

        val intent = shadowOf(foreground().contentIntent).savedIntent

        assertEquals(AppDeepLink.Workout(), AppDeepLink.fromIntent(intent))
        assertEquals(setOf(AppDeepLink.EXTRA_TYPE), intent.extras!!.keySet())
    }

    @Test
    fun actions_addAndSkip() {
        val run = startTimer(seconds = 90)

        foreground().tap("+15 s")

        val longer = assertIs<TimerState.Running>(container.restTimer.state.value).run
        assertEquals(run.endsAtElapsed + 15_000, longer.endsAtElapsed)
        assertFalse(shadowOf(service).isStoppedBySelf)

        foreground().tap("Pular")

        assertEquals(TimerState.Idle, container.restTimer.state.value)
        await("serviço parado") { shadowOf(service).isStoppedBySelf }
        assertTrue(shadowOf(service).isForegroundStopped)
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun end_leavesTimedOutNotification() {
        startTimer(seconds = 90)

        idleFor(90)

        assertIs<TimerState.Ended>(container.restTimer.state.value)
        await("serviço parado") { shadowOf(service).isStoppedBySelf }
        val ended = assertNotNull(ended())
        assertEquals("Hora da próxima série", ended.title())
        assertEquals(30 * 60_000L, ended.timeoutAfter)
        assertTrue(ended.actions.isNullOrEmpty())
        assertTrue(shadowOf(service).isForegroundStopped)
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun startRefused_keepsBackup() {
        val refusing = object : ContextWrapper(app) {
            override fun startForegroundService(service: Intent?) = throw IllegalStateException("recusado")
        }
        val timer = RestTimer(
            RestTimerStore(folder.newFolder()),
            AndroidRestTimerPlatform(refusing, container.restAlertPlayer),
            SystemClock::elapsedRealtime,
            { 1 },
        )

        timer.start(TimerKind.REST, sessionId = 1, setId = 2, seconds = 90)

        assertIs<TimerState.Running>(timer.state.value)
        assertEquals(1, alarms.scheduledAlarms.size)
    }

    @Test
    fun unknownIntentOrDeadTimer_stopsItself() {
        listOf(null, Intent("desconhecido"), Intent(RestTimerService.ACTION_SKIP)).forEach { intent ->
            val controller = Robolectric.buildService(RestTimerService::class.java).create()
            controller.get().onStartCommand(intent, 0, 1)

            assertNotNull(shadowOf(controller.get()).lastForegroundNotification, "$intent: startForeground a tempo")
            await("$intent: serviço parado") { shadowOf(controller.get()).isStoppedBySelf }
            controller.destroy()
        }
    }

    @Test
    fun notificationsDenied_stillAlerts() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(manager).setNotificationsEnabled(false)
        startTimer(seconds = 30)

        idleFor(30)

        assertIs<TimerState.Ended>(container.restTimer.state.value)
        await("vibração") { vibrator.isVibrating }
        assertNull(ended())
    }

    /** Uma prancha de 30 s, com 45 s de descanso, já contando. Devolve o id do treino. */
    private fun startPlank(): Long = runBlocking {
        val exercise = container.exercises.create(
            ExerciseDraft("Prancha", MuscleGroup.ABS, ExerciseType.TIME, null, 2_500, null, 45),
        )
        val workout = container.workouts.create("A")
        container.workouts.addExercises(workout, listOf(exercise))
        val session = assertIs<StartResult.Started>(container.workoutRunner.start(workout)).id
        val set = container.sessions.observeSession(session).first()!!.exercises[0].sets[0].id
        container.workoutRunner.startTimedSet(set)
        session
    }

    /** Disco cheio: nenhuma série se deixa gravar. */
    private fun breakSetWrites() = db.openHelper.writableDatabase.execSQL(
        "CREATE TRIGGER disco_cheio BEFORE UPDATE ON workout_sets BEGIN SELECT RAISE(ABORT, 'disco cheio'); END",
    )

    private fun assertStoppedWithoutCrash(lock: PowerManager.WakeLock) {
        await("serviço parado") { shadowOf(service).isStoppedBySelf }
        assertTrue(shadowOf(service).isForegroundStopped)
        assertFalse(lock.isHeld, "o wake lock do serviço é solto")
        assertFalse(RestTimerService.isCounting)
        assertEquals(emptyList(), crashes.toList())
    }

    @Test
    fun databaseErrorAtTheEnd_stopsServiceWithoutCrash() {
        startPlank()
        deliver(assertNotNull(shadowOf(app).nextStartedService))
        val lock = assertNotNull(ShadowPowerManager.getLatestWakeLock())
        assertTrue(lock.isHeld)
        breakSetWrites()

        idleFor(31)

        assertStoppedWithoutCrash(lock)
    }

    @Test
    fun databaseErrorOnStop_stopsServiceWithoutCrash() {
        startPlank()
        deliver(assertNotNull(shadowOf(app).nextStartedService))
        val lock = assertNotNull(ShadowPowerManager.getLatestWakeLock())
        assertTrue(lock.isHeld)
        breakSetWrites()
        idleFor(10)

        foreground().tap("Parar")

        assertStoppedWithoutCrash(lock)
    }

    @Test
    fun databaseErrorOnStop_cancelsBackupAlarmSoTargetIsNotRecorded() {
        val session = startPlank()
        deliver(assertNotNull(shadowOf(app).nextStartedService))
        val lock = assertNotNull(ShadowPowerManager.getLatestWakeLock())
        val backupIntent = shadowOf(alarms.scheduledAlarms.single().operation).savedIntent
        breakSetWrites()
        idleFor(10)

        foreground().tap("Parar")

        assertStoppedWithoutCrash(lock)
        assertTrue(alarms.scheduledAlarms.isEmpty())
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER disco_cheio")
        SystemClock.sleep(30_000)
        app.sendBroadcast(backupIntent)
        idle()
        val set = runBlocking { container.sessions.observeSession(session).first()!!.exercises[0].sets[0] }
        assertNull(set.confirmedAt)
    }

    /** A tela do app é que diz se a contagem nasceu à vista. */
    @Test
    fun countdownFromTheAppScreen_keepsTheSoundPreference() {
        fun mayBeMuted(): Boolean {
            container.restTimer.start(TimerKind.REST, sessionId = 1, setId = 2, seconds = 90)
            return assertIs<TimerState.Running>(container.restTimer.state.value).run.mayBeMuted
        }
        assertTrue(mayBeMuted())

        val activity = Robolectric.buildActivity(MainActivity::class.java).create().start()
        assertFalse(mayBeMuted())

        activity.stop()
        assertTrue(mayBeMuted())
        activity.destroy()
    }

    /** Uma prancha começada com o app à vista, preferência "só som", e a tela apagada em seguida. */
    private fun startPlankThenTurnScreenOff() {
        runBlocking { container.settings.setWorkoutAlert(WorkoutAlert.SOUND) }
        val activity = Robolectric.buildActivity(MainActivity::class.java).create().start()
        shadowOf(app).clearStartedServices()
        startPlank()
        activity.stop()
    }

    /** O descanso que a prancha começou, no mesmo serviço: som, como a preferência pede, e nada de vibração. */
    private fun assertRestEndsWithSoundOnly() {
        await("descanso") { (container.restTimer.state.value as? TimerState.Running)?.run?.kind == TimerKind.REST }
        await("notificação do descanso") { foreground().title() == "Descanso" }
        val plankSound = audio.lastAudioFocusRequest
        val rest = assertIs<TimerState.Running>(container.restTimer.state.value).run

        // Exatamente até o prazo: adiante dele a vibração do aparelho simulado já teria parado.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(container.restTimer.remainingMs(rest)))

        // O serviço só para depois de o aviso terminar.
        await("serviço parado") { shadowOf(service).isStoppedBySelf }
        assertNotNull(ended())
        assertNotSame(plankSound, audio.lastAudioFocusRequest, "o fim do descanso toca")
        assertFalse(vibrator.isVibrating, "o fim do descanso não vibra")
    }

    @Test
    fun plankEndedWithScreenOff_restFollowsTheSoundPreference() {
        startPlankThenTurnScreenOff()
        deliver(assertNotNull(shadowOf(app).nextStartedService))

        idleFor(31)
        await("som da prancha") { audio.lastAudioFocusRequest != null }

        assertRestEndsWithSoundOnly()
    }

    @Test
    fun plankStoppedByNotification_restFollowsTheSoundPreference() {
        startPlankThenTurnScreenOff()
        deliver(assertNotNull(shadowOf(app).nextStartedService))
        idleFor(10)

        foreground().tap("Parar")

        assertRestEndsWithSoundOnly()
    }

    @Test
    fun plankEndedByBackup_restVibratesEvenWithSoundOnly() {
        // O processo morre no meio da prancha: o serviço não roda, só o alarme reserva.
        startPlankThenTurnScreenOff()
        shadowOf(app).clearStartedServices()
        val intent = shadowOf(alarms.scheduledAlarms.single().operation).savedIntent
        SystemClock.sleep(30_000)
        app.sendBroadcast(intent)
        idle()
        await("descanso") { (container.restTimer.state.value as? TimerState.Running)?.run?.kind == TimerKind.REST }
        await("aviso da prancha") { vibrator.isVibrating }
        app.getSystemService(Vibrator::class.java).cancel()

        deliver(assertNotNull(shadowOf(app).nextStartedService))
        idleFor(45)

        await("fim do descanso") { ended() != null }
        await("vibração no fim do descanso") { vibrator.isVibrating }
    }

    @Test
    fun plankEnd_recordsAndKeepsTheSameServiceForTheRest() {
        val session = startPlank()
        deliver(assertNotNull(shadowOf(app).nextStartedService))

        idleFor(31)

        await("descanso") { (container.restTimer.state.value as? TimerState.Running)?.run?.kind == TimerKind.REST }
        await("notificação do descanso") { foreground().title() == "Descanso" }
        assertFalse(shadowOf(service).isStoppedBySelf)
        val set = runBlocking { container.sessions.observeSession(session).first()!!.exercises[0].sets[0] }
        assertNotNull(set.confirmedAt)
    }

    @Test
    fun backupAlarm_alertsOnce() {
        container.restTimer.start(TimerKind.REST, sessionId = 1, setId = 2, seconds = 30)
        val alarm = alarms.scheduledAlarms.single()
        assertEquals(AlarmManager.ELAPSED_REALTIME_WAKEUP, alarm.type)
        val intent = shadowOf(alarm.operation).savedIntent
        SystemClock.sleep(30_000)

        repeat(2) { app.sendBroadcast(intent) }
        idle()

        await("fim") { container.restTimer.state.value is TimerState.Ended }
        await("aviso") { ended() != null }
        assertTrue(vibrator.isVibrating)
    }
}
