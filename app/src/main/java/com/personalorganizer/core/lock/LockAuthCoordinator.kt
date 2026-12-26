package com.personalorganizer.core.lock

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Liga o resultado do prompt de autenticação à ação que o pediu, sem depender da Activity que o
 * abriu. Vive no AppContainer: girar a tela recria a Activity com o prompt ainda aberto, e o
 * resultado precisa chegar do mesmo jeito (a Activity nova registra o prompt no `onCreate` e o
 * callback dele chama [onSuccess]/[onCancel] aqui).
 */
class LockAuthCoordinator(
    private val appLock: AppLockController,
    private val lockPreferences: LockPreferences,
    private val appScope: CoroutineScope,
) {
    enum class Purpose {
        /** Destravar o app. */
        Unlock,

        /** Confirmar a identidade antes de ligar o bloqueio (Ajustes). */
        Enable,

        /** Destravar o app para abrir o diálogo de descarte do treino em andamento. */
        DiscardWorkout,
    }

    private var launcher: ((Purpose) -> Unit)? = null

    /** O que o prompt aberto vai fazer ao terminar; null quando não há prompt pendente. */
    var pendingPurpose: Purpose? = null
        private set

    private val _pendingDiscardWorkout = MutableStateFlow(false)
    val pendingDiscardWorkout: StateFlow<Boolean> = _pendingDiscardWorkout.asStateFlow()

    /** O treino que a pessoa pediu para descartar; vale enquanto [pendingDiscardWorkout] estiver ligado. */
    var discardSessionId: Long? = null
        private set

    val inFlight: Boolean get() = pendingPurpose != null

    /** A Activity que consegue abrir o prompt. Chamado no `onCreate`. */
    fun attach(launcher: (Purpose) -> Unit) {
        this.launcher = launcher
    }

    /** Só remove se ainda for o [launcher] registrado: o `onDestroy` da Activity antiga vem depois do `onCreate` da nova. */
    fun detach(launcher: (Purpose) -> Unit) {
        if (this.launcher === launcher) this.launcher = null
    }

    /** Abre o prompt. false se já há um aberto ou se nenhuma Activity está pronta. */
    fun request(purpose: Purpose, sessionId: Long? = null): Boolean {
        if (pendingPurpose != null) return false
        val launch = launcher ?: return false
        pendingPurpose = purpose
        if (purpose == Purpose.DiscardWorkout) discardSessionId = sessionId
        launch(purpose)
        return true
    }

    fun onSuccess() {
        val purpose = pendingPurpose ?: return
        pendingPurpose = null
        when (purpose) {
            Purpose.Unlock -> appLock.unlock()
            Purpose.Enable -> appScope.launch { lockPreferences.setEnabled(true) }
            Purpose.DiscardWorkout -> {
                _pendingDiscardWorkout.value = true
                appLock.unlock()
            }
        }
    }

    fun consumeDiscardWorkout() {
        _pendingDiscardWorkout.value = false
        discardSessionId = null
    }

    fun onCancel() {
        if (pendingPurpose == Purpose.DiscardWorkout) discardSessionId = null
        pendingPurpose = null
    }
}
