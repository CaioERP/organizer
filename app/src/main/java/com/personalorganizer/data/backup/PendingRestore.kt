package com.personalorganizer.data.backup

import android.util.Log
import java.io.File

/**
 * Aplica uma restauração preparada por [BackupService.stageRestore]. Roda no início do processo, antes de o
 * Room e o DataStore abrirem os arquivos. Nunca lança: uma falha aqui não pode impedir o app de abrir.
 */
object PendingRestore {
    const val STAGING_DIR = "restore_pending"
    const val READY = "READY"
    private const val PHOTOS_DONE = "PHOTOS_DONE"
    private const val TAG = "PendingRestore"

    fun applyIfPresent(filesDir: File, databaseFile: File) {
        val staging = File(filesDir, STAGING_DIR)
        if (!staging.exists()) return
        try {
            val stagedDb = File(staging, BackupArchive.DB_ENTRY)
            if (!File(staging, READY).isFile || !stagedDb.isFile) {
                staging.deleteRecursively()
                return
            }

            // Fotos primeiro, banco por último: se o processo morrer no meio, o staging continua com READY e
            // o próximo início refaz o que faltou (PHOTOS_DONE evita apagar de novo as fotos já trocadas).
            val photosDone = File(staging, PHOTOS_DONE)
            if (!photosDone.exists()) {
                val photos = File(filesDir, "photos")
                photos.deleteRecursively()
                val stagedPhotos = File(staging, "photos")
                if (stagedPhotos.isDirectory && !stagedPhotos.renameTo(photos)) {
                    stagedPhotos.copyRecursively(photos, overwrite = true)
                }
                photosDone.writeBytes(ByteArray(0))
            }

            val stagedSettings = File(staging, BackupArchive.SETTINGS_ENTRY)
            if (stagedSettings.isFile) {
                val target = File(filesDir, BackupArchive.SETTINGS_ENTRY)
                target.parentFile?.mkdirs()
                stagedSettings.copyTo(target, overwrite = true)
            }

            listOf("", "-journal", "-wal", "-shm").forEach { File(databaseFile.path + it).delete() }
            databaseFile.parentFile?.mkdirs()
            stagedDb.copyTo(databaseFile, overwrite = true)

            staging.deleteRecursively()
        } catch (e: Throwable) {
            Log.e(TAG, "Falha ao aplicar a restauração; o app abre com o que está no aparelho", e)
        }
    }
}
