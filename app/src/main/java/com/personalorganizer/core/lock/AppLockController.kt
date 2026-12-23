package com.personalorganizer.core.lock

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Estado do bloqueio do app, em memória. Vive no processo (via AppContainer), então girar a
 * tela não pede a digital de novo. Lógica pura: o relógio entra por parâmetro.
 */
class AppLockController(
    private val elapsedRealtime: () -> Long,
    private val timeoutMs: Long = 60_000,
) {
    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private val _ready = MutableStateFlow(false)

    /** Só vira true depois que a preferência foi lida; até lá a UI mostra apenas o fundo. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private var loaded = false
    private var enabled = false
    private var stoppedAt: Long? = null

    /**
     * Recebe o valor salvo da preferência. No primeiro carregamento com o bloqueio ligado, trava
     * (abertura do app). Ligar depois, em Ajustes, não trava: o usuário acabou de se autenticar.
     * Desligar destrava.
     */
    fun onEnabledLoaded(enabled: Boolean) {
        val first = !loaded
        loaded = true
        this.enabled = enabled
        if (!enabled) {
            _locked.value = false
        } else if (first) {
            _locked.value = true
        }
        _ready.value = true
    }

    fun onStop() {
        stoppedAt = elapsedRealtime()
    }

    fun onStart() {
        val stopped = stoppedAt ?: return
        stoppedAt = null
        if (enabled && elapsedRealtime() - stopped >= timeoutMs) {
            _locked.value = true
        }
    }

    fun unlock() {
        // Um onStop antigo (ex.: a tela de credencial do sistema) não pode travar de novo logo depois.
        stoppedAt = null
        _locked.value = false
    }
}
