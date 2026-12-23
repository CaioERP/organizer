package com.personalorganizer.core.lock

enum class LockGate {
    /** Pode mostrar o conteúdo. */
    Open,

    /** Precisa autenticar antes. */
    Authenticate,
}

/**
 * Decide se uma tela de entrada (ex.: a configuração do widget) exige autenticação.
 * Sem bloqueio de tela no aparelho, libera: mesmo comportamento da MainActivity, para o usuário não ficar preso.
 */
fun lockGate(enabled: Boolean, availability: LockAvailability): LockGate =
    if (enabled && availability == LockAvailability.Available) LockGate.Authenticate else LockGate.Open
