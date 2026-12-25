package com.personalorganizer.core.workout

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.App
import com.personalorganizer.data.backup.PendingRestore
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.StartResult
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
class RestTimerStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app: App = ApplicationProvider.getApplicationContext()
    private val notifications = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Tempo esgotado: $what" }
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    /** A contagem gravada antes de existir o campo "nasceu fora da tela" continua legível. */
    @Test
    fun fileWithoutOffScreenField_isStillRead() {
        val dir = folder.newFolder()
        File(dir, "rest_timer").writeText("7;REST;1;2;90;1000;91000;3;false")

        val saved = assertNotNull(RestTimerStore(dir).read())

        assertEquals(TimerRun(7, TimerKind.REST, 1, 2, 90, 1_000, 91_000, 3, startedOffScreen = false), saved.run)
        assertFalse(saved.alerted)
    }

    /** O processo morre depois do aviso e antes de a série ser gravada. */
    @Test
    fun recreated_alertedPlankStillOpen_isRecordedWithTheRestThatIsLeft() {
        val first = app.container
        val (session, run) = runBlocking {
            val exercise = first.exercises.create(
                ExerciseDraft("Prancha", MuscleGroup.ABS, ExerciseType.TIME, null, 2_500, null, 45),
            )
            val workout = first.workouts.create("A")
            first.workouts.addExercises(workout, listOf(exercise))
            val session = assertIs<StartResult.Started>(first.workoutRunner.start(workout)).id
            val set = first.sessions.observeSession(session).first()!!.exercises[0].sets[0].id
            first.workoutRunner.startTimedSet(set)
            session to assertIs<TimerState.Running>(first.restTimer.state.value).run
        }
        SystemClock.sleep(30_000 + 20_000)
        assertTrue(first.restTimer.finishIfDue(run.token, fromBackup = false))

        app.onCreate()

        fun set() = runBlocking { app.container.sessions.observeSession(session).first()!!.exercises[0].sets[0] }
        await("série gravada") { set().confirmedAt != null }
        await("descanso") { app.container.restTimer.state.value is TimerState.Running }
        assertEquals(30, set().values.seconds)
        val rest = assertNotNull(app.container.restTimer.state.value.currentRun)
        assertEquals(TimerKind.REST, rest.kind)
        assertEquals(25, rest.totalSeconds, "o que resta dos 45 s, 20 s depois do fim")
    }

    @Test
    fun restoredBackup_startsIdleAndCancelsNotification() {
        app.container.restTimer.start(TimerKind.REST, sessionId = 1, setId = 2, seconds = 90)
        notifications.notify(RestNotification.ENDED_ID, Notification.Builder(app).build())
        File(app.filesDir, "restore_applied").writeText(System.currentTimeMillis().toString())

        app.onCreate()

        assertEquals(TimerState.Idle, app.container.restTimer.state.value)
        assertNull(RestTimerStore(app.noBackupFilesDir).read())
        assertNull(shadowOf(notifications).getNotification(RestNotification.ENDED_ID))
        // A marca só sai depois de o treino restaurado ser encerrado, fora da thread principal.
        val deadline = System.currentTimeMillis() + 10_000
        while (PendingRestore.appliedAt(app.filesDir) != null && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertNull(PendingRestore.appliedAt(app.filesDir))
    }
}
