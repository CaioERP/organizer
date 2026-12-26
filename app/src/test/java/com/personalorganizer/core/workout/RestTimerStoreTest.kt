package com.personalorganizer.core.workout

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.App
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.killProcess
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
class RestTimerStoreTest {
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

        app.killProcess()
        app.onCreate()

        fun set() = runBlocking { app.container.sessions.observeSession(session).first()!!.exercises[0].sets[0] }
        await("série gravada") { set().confirmedAt != null }
        await("descanso") { app.container.restTimer.state.value is TimerState.Running }
        assertEquals(30, set().values.seconds)
        val rest = assertNotNull(app.container.restTimer.state.value.currentRun)
        assertEquals(TimerKind.REST, rest.kind)
        assertEquals(25, rest.totalSeconds, "o que resta dos 45 s, 20 s depois do fim")
        assertTrue(rest.mayBeMuted, "o serviço morreu com o processo: o fim vibra")
    }

    @Test
    fun restoredBackup_startsIdleAndCancelsNotification() {
        app.container.restTimer.start(TimerKind.REST, sessionId = 1, setId = 2, seconds = 90)
        notifications.notify(RestNotification.ENDED_ID, Notification.Builder(app).build())
        val mark = File(app.filesDir, "restore_applied")
        mark.writeText(System.currentTimeMillis().toString())

        app.killProcess()
        app.onCreate()

        assertEquals(TimerState.Idle, app.container.restTimer.state.value)
        assertNull(RestTimerStore(app.noBackupFilesDir).read())
        assertNull(shadowOf(notifications).getNotification(RestNotification.ENDED_ID))
        // A marca só sai depois de o treino restaurado ser encerrado, fora da thread principal. A espera não pode
        // abrir o arquivo: no Windows ele não se apaga aberto, e a marca ficaria até o próximo início.
        await("marca da restauração apagada") { !mark.exists() }
    }
}
