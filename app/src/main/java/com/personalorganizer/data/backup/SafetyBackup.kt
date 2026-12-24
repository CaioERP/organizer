package com.personalorganizer.data.backup

/**
 * Faz uma cópia de segurança completa antes de uma operação destrutiva. Devolve true só se a cópia foi gravada.
 * Lança [BackupTooLargeException] se ela for recusada por passar dos limites, para a tela poder dizer o motivo.
 * Uma restauração pendente é descartada antes da cópia.
 */
fun interface SafetyBackup {
    suspend fun create(): Boolean
}
