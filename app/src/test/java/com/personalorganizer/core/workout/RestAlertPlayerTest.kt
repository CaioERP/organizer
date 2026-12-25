package com.personalorganizer.core.workout

import android.content.Context
import android.content.ContextWrapper
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Vibrator
import android.os.VibratorManager
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.data.settings.WorkoutAlert
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowPowerManager
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
class RestAlertPlayerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val audio = shadowOf(context.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
    private val vibrator = shadowOf(context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
    private var beeps = 0
    private var attributes: AudioAttributes? = null
    private var playing = CompletableDeferred<Unit>().apply { complete(Unit) }

    private fun player(
        alert: WorkoutAlert,
        beep: suspend (AudioAttributes) -> Unit = { used ->
            beeps++
            attributes = used
            playing.await()
        },
    ) = RestAlertPlayer(context, { alert }, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), beep)

    private fun RestAlertPlayer.awaitDone() = runBlocking { withTimeout(5_000) { awaitIdle() } }

    @Test
    fun sound_requestsDuckAndReleases() {
        playing = CompletableDeferred()
        val player = player(WorkoutAlert.SOUND)

        player.play(fromBackup = false)

        val request = assertNotNull(audio.lastAudioFocusRequest).audioFocusRequest
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, request.focusGain)
        assertEquals(AudioAttributes.USAGE_MEDIA, attributes?.usage)
        assertEquals(AudioAttributes.CONTENT_TYPE_SONIFICATION, attributes?.contentType)
        assertEquals(attributes, request.audioAttributes)
        assertNull(audio.lastAbandonedAudioFocusRequest, "o foco fica enquanto toca")
        assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld)
        assertFalse(vibrator.isVibrating)

        playing.complete(Unit)
        player.awaitDone()

        assertEquals(request, audio.lastAbandonedAudioFocusRequest)
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
    }

    @Test
    fun vibrationOnly_doesNotTouchAudio() {
        val player = player(WorkoutAlert.VIBRATION)

        player.play(fromBackup = false)

        assertTrue(vibrator.isVibrating)
        player.awaitDone()
        assertEquals(0, beeps)
        assertNull(audio.lastAudioFocusRequest)
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
    }

    @Test
    fun backup_vibratesEvenWhenSoundOnly() {
        val player = player(WorkoutAlert.SOUND)

        player.play(fromBackup = true)

        assertTrue(vibrator.isVibrating)
        player.awaitDone()
        assertEquals(1, beeps)
    }

    @Test
    fun playerFailure_releasesFocus() {
        val player = player(WorkoutAlert.SOUND, beep = { error("sem player") })

        player.play(fromBackup = false)
        player.awaitDone()

        val request = assertNotNull(audio.lastAudioFocusRequest).audioFocusRequest
        assertEquals(request, audio.lastAbandonedAudioFocusRequest)
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
    }

    @Test
    fun both_whenBeepFailsImmediately_stillVibrates() {
        val player = player(WorkoutAlert.BOTH, beep = { error("sem player") })

        player.play(fromBackup = false)

        assertTrue(vibrator.isVibrating)
        player.awaitDone()
        val request = assertNotNull(audio.lastAudioFocusRequest).audioFocusRequest
        assertEquals(request, audio.lastAbandonedAudioFocusRequest)
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
    }

    @Test
    fun both_whenVibrationFailsImmediately_stillPlaysSound() {
        val failingContext = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
            override fun getSystemService(name: String): Any? = when (name) {
                Context.VIBRATOR_MANAGER_SERVICE, Context.VIBRATOR_SERVICE -> null
                else -> super.getSystemService(name)
            }
        }
        val player = RestAlertPlayer(
            failingContext,
            { WorkoutAlert.BOTH },
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        ) { used ->
            beeps++
            attributes = used
        }

        player.play(fromBackup = false)
        player.awaitDone()

        assertEquals(1, beeps)
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
    }
}
