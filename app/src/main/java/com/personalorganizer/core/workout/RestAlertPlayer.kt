package com.personalorganizer.core.workout

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.personalorganizer.R
import com.personalorganizer.data.settings.WorkoutAlert
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

private const val TAG = "RestAlertPlayer"
private val VIBRATION_PATTERN = longArrayOf(0, 400, 200, 400)
private val VIBRATION_MS = VIBRATION_PATTERN.sum()
private const val PREFERENCE_TIMEOUT_MS = 500L
private const val BEEP_TIMEOUT_MS = 3_000L
private const val WAKE_LOCK_MS = 10_000L

/** O aviso de fim: dois bipes por cima da música, que só abaixa, e a vibração, conforme os Ajustes. */
class RestAlertPlayer(
    context: Context,
    private val preference: suspend () -> WorkoutAlert,
    private val scope: CoroutineScope,
    private val beep: suspend (AudioAttributes) -> Unit = { playRestEnd(context.applicationContext, it) },
) {
    private val context = context.applicationContext

    /** Avisos ainda tocando. Sobe já na chamada, para quem esperar logo em seguida. */
    private val busy = MutableStateFlow(0)

    /** [fromBackup]: o serviço falhou ou não nasceu do app à vista e o sistema pode calar o som: vibra sempre. */
    fun play(fromBackup: Boolean) {
        busy.update { it + 1 }
        val wakeLock = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "${context.packageName}:rest-alert")
        wakeLock.acquire(WAKE_LOCK_MS)
        scope.launch {
            try {
                val alert = readPreference()
                supervisorScope {
                    if (fromBackup || alert != WorkoutAlert.SOUND) {
                        launch {
                            vibrate()
                            // O processo que morre cancela a vibração: o aviso dura pelo menos o padrão.
                            delay(VIBRATION_MS)
                        }
                    }
                    if (alert != WorkoutAlert.VIBRATION) {
                        launch {
                            try {
                                sound()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                Log.e(TAG, "Falha ao tocar o aviso", e)
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "Falha no aviso de fim", e)
            } finally {
                if (wakeLock.isHeld) wakeLock.release()
                busy.update { it - 1 }
            }
        }
    }

    suspend fun awaitIdle() {
        busy.first { it == 0 }
    }

    private suspend fun readPreference(): WorkoutAlert = try {
        withTimeoutOrNull(PREFERENCE_TIMEOUT_MS) { preference() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Falha ao ler o tipo de aviso", e)
        null
    } ?: WorkoutAlert.BOTH

    private suspend fun sound() {
        val audio = context.getSystemService(AudioManager::class.java)
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .build()
        // Foco negado não impede o bipe: ele só toca sem abaixar a música.
        audio.requestAudioFocus(focus)
        try {
            beep(attributes)
        } finally {
            audio.abandonAudioFocusRequest(focus)
        }
    }

    /** Uma falha aqui não pode cancelar o som, que toca ao lado. */
    private fun vibrate() {
        try {
            startVibration()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "Falha ao vibrar", e)
        }
    }

    private fun startVibration() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        val effect = VibrationEffect.createWaveform(VIBRATION_PATTERN, -1)
        // Uso de alarme: vibra com o app em segundo plano e com a vibração de toque desligada.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }
}

private suspend fun playRestEnd(context: Context, attributes: AudioAttributes) {
    val audio = context.getSystemService(AudioManager::class.java)
    val player = MediaPlayer.create(context, R.raw.rest_end, attributes, audio.generateAudioSessionId()) ?: return
    try {
        withTimeoutOrNull(BEEP_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                player.setOnCompletionListener { continuation.resume(Unit) }
                player.setOnErrorListener { _, _, _ ->
                    continuation.resume(Unit)
                    true
                }
                player.start()
            }
        }
    } finally {
        player.release()
    }
}
