package com.personalorganizer

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.fragment.app.FragmentActivity
import com.personalorganizer.R
import com.personalorganizer.core.lock.BiometricGate
import com.personalorganizer.core.lock.LockAuthCoordinator
import com.personalorganizer.core.lock.LockAvailability
import com.personalorganizer.data.settings.Settings
import com.personalorganizer.ui.nav.AppDeepLink
import com.personalorganizer.ui.lock.LockScreen
import com.personalorganizer.ui.lock.deepLinkForNav
import com.personalorganizer.ui.nav.AppNav
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val deepLinkFlow = MutableStateFlow<AppDeepLink?>(null)
    private val container get() = (application as App).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A miniatura em "recentes" nasce escondida: só é liberada quando a preferência carrega como desligada.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(false)
        }
        enableEdgeToEdge()
        deepLinkFlow.value = AppDeepLink.fromLaunch(intent, restored = savedInstanceState != null)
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
        val launcher: (LockAuthCoordinator.Purpose) -> Unit = { purpose ->
            val title = when (purpose) {
                LockAuthCoordinator.Purpose.Unlock -> getString(R.string.lock_prompt_title)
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
            LaunchedEffect(lockEnabled) {
                lockEnabled?.let { container.appLock.onEnabledLoaded(it) }
            }
            LaunchedEffect(lockEnabled) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    lockEnabled?.let { setRecentsScreenshotEnabled(!it) }
                }
            }
            val covered = !lockReady || locked
            OrganizerTheme(mode = settings.theme) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // O AppNav continua composto por baixo (o estado da navegação se mantém),
                    // mas some para o leitor de tela enquanto estiver coberto.
                    // Também fora do foco, para teclado/D-pad não chegarem ao conteúdo escondido.
                    Box(
                        modifier = if (covered) {
                            Modifier
                                .focusProperties { canFocus = false }
                                .clearAndSetSemantics { }
                        } else {
                            Modifier
                        },
                    ) {
                        AppNav(
                            container = container,
                            // Coberto, o link (inclusive um ACTION_SEND) fica guardado e chega depois do desbloqueio.
                            pendingDeepLink = deepLinkForNav(covered, pendingDeepLink),
                            onConsumeDeepLink = {
                                deepLinkFlow.value = null
                                AppDeepLink.strip(intent)
                            },
                        )
                    }
                    if (!lockReady) {
                        // Preferência ainda não lida: só o fundo, nada do conteúdo.
                        BackHandler { moveTaskToBack(true) }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background),
                        )
                    } else if (locked) {
                        LockScreen(
                            onUnlock = { requestUnlock() },
                            onBack = { moveTaskToBack(true) },
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        container.appLock.onStart()
    }

    override fun onStop() {
        container.appLock.onStop()
        super.onStop()
    }

    private var promptLauncher: ((LockAuthCoordinator.Purpose) -> Unit)? = null

    override fun onDestroy() {
        promptLauncher?.let { container.lockAuth.detach(it) }
        // Fechar de verdade leva o prompt junto; girar a tela não (o resultado ainda chega à Activity nova).
        if (isFinishing) container.lockAuth.onCancel()
        super.onDestroy()
    }

    /**
     * Abre o prompt do sistema. Se o aparelho perdeu o bloqueio de tela (o PIN foi removido),
     * destrava e desliga a preferência: o usuário não pode ficar preso.
     */
    private fun requestUnlock() {
        val container = container
        if (BiometricGate.availability(this) != LockAvailability.Available) {
            container.appLock.unlock()
            container.appScope.launch { container.lockPreferences.setEnabled(false) }
            return
        }
        // Se já há um prompt aberto (ex.: a Activity foi recriada), o pedido é ignorado.
        container.lockAuth.request(LockAuthCoordinator.Purpose.Unlock)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val link = AppDeepLink.fromIntent(intent)
        if (link != null) {
            deepLinkFlow.value = link
        }
    }
}
