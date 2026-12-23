package com.personalorganizer.data.backup

/** Faz uma cópia de segurança completa antes de uma operação destrutiva. Devolve true só se a cópia foi gravada. */
fun interface SafetyBackup {
    suspend fun create(): Boolean
}
