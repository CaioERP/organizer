package com.personalorganizer.data.backup

import android.util.Log
import com.personalorganizer.data.media.MediaDirs
import java.io.File
import java.io.IOException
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
 * 2. cada pasta de [MediaDirs.ALL] é trocada por renomeações (`<pasta>` → `<pasta>.bak`,
 *    `restore_pending/<pasta>` → `<pasta>`) e ganha a sua marca no staging;
 * 3. as preferências e o banco entram no lugar por renomeação, e só então os sidecars do banco antigo saem;
 * 4. os `<pasta>.bak` e o staging são apagados por último.
 * Se o processo morrer ou algo falhar no meio, o staging continua com `READY` e o próximo início refaz o que faltou.
 */
object PendingRestore {
    const val STAGING_DIR = "restore_pending"
    const val READY = "READY"
    internal const val TMP_SUFFIX = ".restore_tmp"
    private const val TAG = "PendingRestore"

    /** Pastas que a versão anterior do app não conhecia. */
    private val WORKOUT_DIRS = listOf(MediaDirs.EXERCISE_MEDIA, MediaDirs.PROGRESS_PHOTOS)

    // Para as fotos de notas os nomes são os da versão anterior (`PHOTOS_DONE`, `photos.bak`): uma restauração
    // começada por ela é retomada daqui.
    private fun doneMark(staging: File, dir: String) = File(staging, "${dir.uppercase()}_DONE")

    private fun backupOf(filesDir: File, dir: String) = File(filesDir, "$dir.bak")

    fun applyIfPresent(
        filesDir: File,
        databaseFile: File,
        copy: (source: File, target: File) -> Unit = { source, target -> source.copyTo(target, overwrite = true) },
        deleteStaging: (File) -> Unit = { it.deleteRecursively() },
    ) {
        val staging = File(filesDir, STAGING_DIR)
        if (!staging.exists()) {
            // Sobra de uma restauração que morreu entre apagar os backups das pastas e o staging.
            MediaDirs.ALL.forEach { backupOf(filesDir, it).deleteRecursively() }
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

            // 2. Pastas de arquivos.
            fillFoldersOfPreviousVersion(staging)
            for (dir in MediaDirs.ALL) {
                val done = doneMark(staging, dir)
                if (done.exists()) continue
                swapFolder(filesDir, staging, dir)
                done.writeBytes(ByteArray(0))
            }

            // 3. Preferências e banco entram no lugar por renomeação.
            if (stagedSettings != null) replaceFile(settingsTmp, settingsTarget)
            replaceFile(dbTmp, databaseFile)
            listOf("-journal", "-wal", "-shm").forEach { File(databaseFile.path + it).delete() }

            // 4. Só agora, com as três pastas no lugar, o dado antigo delas pode ir embora.
            MediaDirs.ALL.forEach { backupOf(filesDir, it).deleteRecursively() }
            // O READY sai primeiro: se o processo morrer apagando o resto, a sobra é descartada em vez de reaplicada.
            File(staging, READY).delete()
            deleteStaging(staging)
        } catch (e: Throwable) {
            Log.e(TAG, "Falha ao aplicar a restauração; o app abre com o que está no aparelho", e)
        } finally {
            tmpFiles.forEach { it.delete() }
        }
    }

    /**
     * Um staging confirmado na versão anterior do app só tem `photos`: as pastas que faltam contam como vazias.
     * Só vale sem nenhuma pasta nem marca de treino. Havendo uma, a pasta que falta já foi trocada (o processo
     * morreu antes de gravar a marca) e esvaziá-la perderia os arquivos restaurados.
     */
    private fun fillFoldersOfPreviousVersion(staging: File) {
        val previousVersion = WORKOUT_DIRS.none { File(staging, it).exists() || doneMark(staging, it).exists() }
        if (previousVersion) WORKOUT_DIRS.forEach { File(staging, it).mkdirs() }
    }

    /**
     * Troca `filesDir/<dir>` pela pasta em staging. Retomável: se o processo morreu depois do primeiro ou do
     * segundo rename, o estado em disco diz o que já foi feito e a pasta atual nunca é apagada antes da hora.
     */
    private fun swapFolder(filesDir: File, staging: File, dir: String) {
        val staged = File(staging, dir)
        val current = File(filesDir, dir)
        val backup = backupOf(filesDir, dir)
        if (!staged.isDirectory) return // já trocada
        if (current.exists()) {
            // A pasta é o dado atual: um .bak que já exista é sobra e pode sair.
            backup.deleteRecursively()
            if (!current.renameTo(backup)) throw IOException("Não deu para guardar a pasta $dir atual")
        }
        // Sem a pasta e com o .bak: morreu entre os dois renames; basta o segundo.
        if (!staged.renameTo(current)) {
            if (backup.exists()) backup.renameTo(current)
            throw IOException("Não deu para colocar a pasta $dir restaurada no lugar")
        }
    }
}
