package com.personalorganizer

import android.content.Intent
import android.os.Bundle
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.fragment.app.FragmentActivity
import com.personalorganizer.core.lock.BiometricGate
import com.personalorganizer.core.lock.LockAvailability
import com.personalorganizer.data.settings.Settings
import com.personalorganizer.ui.nav.AppDeepLink
import com.personalorganizer.ui.lock.LockScreen
import com.personalorganizer.ui.nav.AppNav
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val deepLinkFlow = MutableStateFlow<AppDeepLink?>(null)
    private val container get() = (application as App).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        deepLinkFlow.value = AppDeepLink.fromLaunch(intent, restored = savedInstanceState != null)
        val container = container
        container.appScope.launch {
            container.updates.checkIfDue()
        }
        setContent {
            val settings by container.settings.settings.collectAsState(initial = Settings())
            val pendingDeepLink by deepLinkFlow.collectAsState()
            val lockReady by container.appLock.ready.collectAsState()
            val locked by container.appLock.locked.collectAsState()
            val lockEnabled by container.lockPreferences.enabled.collectAsState(initial = null)
            LaunchedEffect(lockEnabled) {
                lockEnabled?.let { container.appLock.onEnabledLoaded(it) }
            }
            // A miniatura em "recentes" só mostra o conteúdo com o bloqueio desligado e já lido.
            LaunchedEffect(lockEnabled) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    setRecentsScreenshotEnabled(lockEnabled == false)
                }
            }
            val covered = !lockReady || locked
            OrganizerTheme(mode = settings.theme) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // O AppNav continua composto por baixo (o estado da navegação se mantém),
                    // mas some para o leitor de tela enquanto estiver coberto.
                    Box(modifier = if (covered) Modifier.clearAndSetSemantics { } else Modifier) {
                        AppNav(
                            container = container,
                            pendingDeepLink = pendingDeepLink,
                            onConsumeDeepLink = {
                                deepLinkFlow.value = null
                                AppDeepLink.strip(intent)
                            },
                        )
                    }
                    if (!lockReady) {
                        // Preferência ainda não lida: só o fundo, nada do conteúdo.
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background),
                        )
                    } else if (locked) {
                        LockScreen(onUnlock = { requestUnlock() })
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

    private var unlocking = false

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
        if (unlocking) return
        unlocking = true
        BiometricGate.authenticate(
            activity = this,
            onSuccess = {
                unlocking = false
                container.appLock.unlock()
            },
            onCancel = { unlocking = false },
        )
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
