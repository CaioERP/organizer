package com.personalorganizer

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import com.personalorganizer.core.lock.BiometricGate
import com.personalorganizer.core.lock.LockAuthCoordinator
import com.personalorganizer.core.lock.LockAvailability
import com.personalorganizer.core.lock.WorkoutPass
import com.personalorganizer.data.settings.Settings
import com.personalorganizer.ui.lock.LockGate
import com.personalorganizer.ui.lock.LockScreen
import com.personalorganizer.ui.lock.LockedWorkoutHost
import com.personalorganizer.ui.nav.AppDeepLink
import com.personalorganizer.ui.nav.AppNav
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val deepLinkFlow = MutableStateFlow<AppDeepLink?>(null)
    private val container get() = (application as App).container
    private var promptLauncher: ((LockAuthCoordinator.Purpose) -> Unit)? = null
    private var biometricPrompt: BiometricPrompt? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A miniatura em "recentes" nasce escondida: só é liberada quando a preferência carrega como desligada.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(false)
        }
        enableEdgeToEdge()
        deepLinkFlow.value = if (savedInstanceState != null) {
            AppDeepLink.fromBundle(savedInstanceState)
        } else {
            AppDeepLink.fromLaunch(intent, restored = false)
        }
        val container = container
        container.appScope.launch {
            container.updates.checkIfDue()
        }
        // O prompt é registrado no ciclo de vida desta Activity e entrega o resultado ao container:
        // girar a tela com o prompt aberto não perde a resposta.
        val prompt = BiometricGate.createPrompt(
            activity = this,
            onSuccess = { container.lockAuth.onSuccess() },
            onCancel = { container.lockAuth.onCancel() },
        )
        biometricPrompt = prompt
        val launcher: (LockAuthCoordinator.Purpose) -> Unit = { purpose ->
            val title = when (purpose) {
                LockAuthCoordinator.Purpose.Unlock,
                LockAuthCoordinator.Purpose.DiscardWorkout,
                -> getString(R.string.lock_prompt_title)
                LockAuthCoordinator.Purpose.Enable -> getString(R.string.settings_app_lock_prompt_title)
            }
            prompt.authenticate(BiometricGate.promptInfo(this, title))
        }
        promptLauncher = launcher
        container.lockAuth.attach(launcher)
        setContent {
            val settings by container.settings.settings.collectAsState(initial = Settings())
            val pendingDeepLink by deepLinkFlow.collectAsState()
            val lockReady by container.appLock.ready.collectAsState()
            val locked by container.appLock.locked.collectAsState()
            val lockEnabled by container.lockPreferences.enabled.collectAsState(initial = null)
            val workoutPass by container.workoutPass.pass.collectAsState()
            val canReturnToWorkout by container.workoutPass.canReturn.collectAsState()
            val pendingDiscardWorkout by container.lockAuth.pendingDiscardWorkout.collectAsState()

            LaunchedEffect(lockEnabled) {
                lockEnabled?.let { container.appLock.onEnabledLoaded(it) }
            }
            LaunchedEffect(lockEnabled) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    lockEnabled?.let { setRecentsScreenshotEnabled(!it) }
                }
            }
            LaunchedEffect(pendingDiscardWorkout) {
                if (pendingDiscardWorkout) {
                    deliverWorkoutDiscard(container.lockAuth.discardSessionId)
                    container.lockAuth.consumeDiscardWorkout()
                }
            }

            val covered = !lockReady || locked
            OrganizerTheme(mode = settings.theme) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Coberto, o AppNav não existe; um link (inclusive um ACTION_SEND) espera aqui e chega depois.
                    LockGate(covered = covered) {
                        AppNav(
                            container = container,
                            pendingDeepLink = pendingDeepLink,
                            onConsumeDeepLink = {
                                deepLinkFlow.value = null
                                AppDeepLink.strip(intent)
                            },
                        )
                    }
                    if (!lockReady || (locked && workoutPass == WorkoutPass.Pass.Loading)) {
                        // Preferência ou passe ainda não lido: só o fundo, nada do conteúdo.
                        BackHandler { moveTaskToBack(true) }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background),
                        )
                    } else if (locked) {
                        when (workoutPass) {
                            WorkoutPass.Pass.Loading -> Unit
                            is WorkoutPass.Pass.Session, is WorkoutPass.Pass.Summary -> {
                                LockedWorkoutHost(
                                    pass = workoutPass,
                                    container = container,
                                    onLeave = { container.workoutPass.leave() },
                                    onDiscard = { sessionId -> requestUnlock(LockAuthCoordinator.Purpose.DiscardWorkout, sessionId) },
                                )
                            }
                            WorkoutPass.Pass.None -> {
                                LockScreen(
                                    onUnlock = { requestUnlock(LockAuthCoordinator.Purpose.Unlock) },
                                    onBack = { moveTaskToBack(true) },
                                    onReturnToWorkout = if (canReturnToWorkout) {
                                        {
                                            if (container.lockAuth.pendingPurpose == LockAuthCoordinator.Purpose.Unlock) {
                                                try {
                                                    biometricPrompt?.cancelAuthentication()
                                                } catch (_: Exception) {
                                                }
                                                container.lockAuth.onCancel()
                                            }
                                            container.workoutPass.comeBack()
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        AppDeepLink.writeToBundle(outState, deepLinkFlow.value)
    }

    override fun onStart() {
        super.onStart()
        container.visibleScreens.incrementAndGet()
        container.workoutPass.onStart()
        container.appLock.onStart()
    }

    override fun onStop() {
        container.appLock.onStop()
        if (!isChangingConfigurations && !container.lockAuth.inFlight) {
            container.workoutPass.onStop()
        }
        container.visibleScreens.decrementAndGet()
        super.onStop()
    }

    override fun onDestroy() {
        promptLauncher?.let { container.lockAuth.detach(it) }
        biometricPrompt = null
        // Fechar de verdade leva o prompt junto; girar a tela não (o resultado ainda chega à Activity nova).
        if (isFinishing) container.lockAuth.onCancel()
        super.onDestroy()
    }

    /**
     * Abre o prompt do sistema. Se o aparelho perdeu o bloqueio de tela (o PIN foi removido),
     * destrava e desliga a preferência: o usuário não pode ficar preso.
     */
    private fun requestUnlock(
        purpose: LockAuthCoordinator.Purpose = LockAuthCoordinator.Purpose.Unlock,
        sessionId: Long? = null,
    ) {
        val container = container
        if (BiometricGate.availability(this) != LockAvailability.Available) {
            if (purpose == LockAuthCoordinator.Purpose.DiscardWorkout) {
                deliverWorkoutDiscard(sessionId)
            }
            container.appLock.unlock()
            container.appScope.launch { container.lockPreferences.setEnabled(false) }
            return
        }
        // Se já há um prompt aberto (ex.: a Activity foi recriada), o pedido é ignorado.
        container.lockAuth.request(purpose, sessionId)
    }

    /** Só entrega o pedido de descarte quando não há outro link (ex.: texto compartilhado) esperando. */
    private fun deliverWorkoutDiscard(sessionId: Long?) {
        val current = deepLinkFlow.value
        if (current == null || current is AppDeepLink.Workout) {
            deepLinkFlow.value = AppDeepLink.Workout(discard = true, sessionId = sessionId)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val link = AppDeepLink.fromIntent(intent)
        if (link != null) {
            if (link is AppDeepLink.Workout) {
                container.workoutPass.comeBack()
            }
            deepLinkFlow.value = link
        }
    }
}
