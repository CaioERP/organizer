package com.personalorganizer.data.backup

import android.util.Log
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Troca [target] por [source] de uma vez, sem nunca apagar [target] antes. Os dois ficam no mesmo diretório. */
internal fun replaceFile(source: File, target: File) {
    try {
        Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}

/**
 * Aplica uma restauração preparada por [BackupService.stageRestore]. Roda no início do processo, antes de o
 * Room e o DataStore abrirem os arquivos. Nunca lança: uma falha aqui não pode impedir o app de abrir.
 *
 * Nenhuma etapa apaga o dado atual antes de o novo estar no lugar:
 * 1. banco e preferências são copiados para irmãos `*.restore_tmp` (se a cópia falhar, nada mudou);
 * 2. a pasta de fotos é trocada por renomeações (`photos` → `photos.bak`, `restore_pending/photos` → `photos`);
 * 3. as preferências e o banco entram no lugar por renomeação, e só então os sidecars do banco antigo saem;
 * 4. `photos.bak` e o staging são apagados por último.
 * Se o processo morrer ou algo falhar no meio, o staging continua com `READY` e o próximo início refaz o que faltou.
 */
object PendingRestore {
    const val STAGING_DIR = "restore_pending"
    const val READY = "READY"
    internal const val PHOTOS_DONE = "PHOTOS_DONE"
    internal const val TMP_SUFFIX = ".restore_tmp"
    internal const val PHOTOS_BACKUP = "photos.bak"
    private const val TAG = "PendingRestore"

    fun applyIfPresent(
        filesDir: File,
        databaseFile: File,
        copy: (source: File, target: File) -> Unit = { source, target -> source.copyTo(target, overwrite = true) },
    ) {
        val staging = File(filesDir, STAGING_DIR)
        val photosBackup = File(filesDir, PHOTOS_BACKUP)
        if (!staging.exists()) {
            // Sobra de uma restauração que morreu entre apagar o backup das fotos e o staging.
            if (photosBackup.exists()) photosBackup.deleteRecursively()
            return
        }
        val tmpFiles = mutableListOf<File>()
        try {
            val stagedDb = File(staging, BackupArchive.DB_ENTRY)
            if (!File(staging, READY).isFile || !stagedDb.isFile) {
                staging.deleteRecursively()
                return
            }

            // 1. Cópias para irmãos temporários: a parte que pode falhar por falta de espaço ou E/S.
            val dbTmp = File(databaseFile.path + TMP_SUFFIX).also { tmpFiles += it }
            databaseFile.parentFile?.mkdirs()
            copy(stagedDb, dbTmp)
            val stagedSettings = File(staging, BackupArchive.SETTINGS_ENTRY).takeIf { it.isFile }
            val settingsTarget = File(filesDir, BackupArchive.SETTINGS_ENTRY)
            val settingsTmp = File(settingsTarget.path + TMP_SUFFIX).also { tmpFiles += it }
            if (stagedSettings != null) {
                settingsTarget.parentFile?.mkdirs()
                copy(stagedSettings, settingsTmp)
            }

            // 2. Fotos.
            val photosDone = File(staging, PHOTOS_DONE)
            if (!photosDone.exists()) {
                swapPhotos(filesDir, File(staging, "photos"), photosBackup)
                photosDone.writeBytes(ByteArray(0))
            }

            // 3. Preferências e banco entram no lugar por renomeação.
            if (stagedSettings != null) replaceFile(settingsTmp, settingsTarget)
            replaceFile(dbTmp, databaseFile)
            listOf("-journal", "-wal", "-shm").forEach { File(databaseFile.path + it).delete() }

            // 4. Só agora o dado antigo das fotos pode ir embora.
            photosBackup.deleteRecursively()
            staging.deleteRecursively()
        } catch (e: Throwable) {
            Log.e(TAG, "Falha ao aplicar a restauração; o app abre com o que está no aparelho", e)
        } finally {
            tmpFiles.forEach { it.delete() }
        }
    }

    /**
     * Troca `photos` pela pasta em staging. Retomável: se o processo morreu depois do primeiro ou do segundo
     * rename, o estado em disco diz o que já foi feito e a pasta com as fotos atuais nunca é apagada antes da hora.
     */
    private fun swapPhotos(filesDir: File, stagedPhotos: File, photosBackup: File) {
        val photos = File(filesDir, "photos")
        if (!stagedPhotos.isDirectory) return // já trocada (photos.bak existe) ou o backup não tem pasta de fotos
        if (photos.exists()) {
            // photos é o dado atual: um photos.bak que já exista é sobra e pode sair.
            photosBackup.deleteRecursively()
            if (!photos.renameTo(photosBackup)) throw java.io.IOException("Não deu para guardar a pasta de fotos atual")
        }
        // Sem photos e com photos.bak: morreu entre os dois renames; basta o segundo.
        if (!stagedPhotos.renameTo(photos)) {
            if (photosBackup.exists()) photosBackup.renameTo(photos)
            throw java.io.IOException("Não deu para colocar as fotos restauradas no lugar")
        }
    }
}
