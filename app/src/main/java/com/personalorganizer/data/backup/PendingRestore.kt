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
 * 3. com a marca [COMMITTING] gravada, o banco entra por renomeação, saem os sidecars do banco antigo e
 *    só então entram as preferências;
 * 4. os `<pasta>.bak` e o staging são apagados por último.
 *
 * O `rename` do banco consome o `.restore_tmp` dele, então o disco diz sem dúvida de que lado o banco está:
 * [COMMITTING] sem o temporário significa banco trocado.
 * - Falha antes disso: as pastas trocadas voltam ([rollback]) e o app abre como estava. O staging continua com
 *   `READY` e o próximo início tenta de novo.
 * - Falha depois disso: não há volta. Mídias e banco já são os do backup; o próximo início termina o resto.
 *
 * Um `<pasta>.bak` pode ser a única cópia dos arquivos do usuário: só é apagado com a restauração concluída.
 */
object PendingRestore {
    const val STAGING_DIR = "restore_pending"
    const val READY = "READY"
    internal const val TMP_SUFFIX = ".restore_tmp"
    private const val TAG = "PendingRestore"

    /** Gravada logo antes de o banco entrar no lugar. */
    private const val COMMITTING = "COMMITTING"
    /** Os sidecars do banco antigo já saíram: os que existirem agora são do banco novo. */
    private const val SIDECARS_REMOVED = "SIDECARS_REMOVED"
    private const val FILLING_FOLDERS = "FILLING_FOLDERS"
    /** O staging tem todas as pastas: daqui em diante, uma que falte já foi trocada. */
    private const val FOLDERS_COMPLETE = "FOLDERS_COMPLETE"

    /** Pastas que a versão anterior do app não conhecia. */
    private val WORKOUT_DIRS = listOf(MediaDirs.EXERCISE_MEDIA, MediaDirs.PROGRESS_PHOTOS)

    // Para as fotos de notas os nomes são os da versão anterior (`PHOTOS_DONE`, `photos.bak`): uma restauração
    // começada por ela é retomada daqui.
    private fun doneMark(staging: File, dir: String) = File(staging, "${dir.uppercase()}_DONE")

    private fun backupOf(filesDir: File, dir: String) = File(filesDir, "$dir.bak")

    private fun databaseTmp(databaseFile: File) = File(databaseFile.path + TMP_SUFFIX)

    private fun isDatabaseReplaced(staging: File, databaseFile: File) =
        File(staging, COMMITTING).exists() && !databaseTmp(databaseFile).exists()

    fun applyIfPresent(
        filesDir: File,
        databaseFile: File,
        copy: (source: File, target: File) -> Unit = { source, target -> source.copyTo(target, overwrite = true) },
        deleteStaging: (File) -> Unit = { it.deleteRecursively() },
        rename: (source: File, target: File) -> Unit = ::replaceFile,
    ) {
        val staging = File(filesDir, STAGING_DIR)
        if (!staging.exists()) {
            // Sobra de uma restauração que morreu entre apagar os backups das pastas e o staging.
            MediaDirs.ALL.forEach { backupOf(filesDir, it).deleteRecursively() }
            return
        }
        val stagedDb = File(staging, BackupArchive.DB_ENTRY)
        if (!File(staging, READY).isFile || !stagedDb.isFile) {
            try {
                discard(filesDir, databaseFile, rename)
            } catch (e: Throwable) {
                Log.e(TAG, "Falha ao descartar a restauração", e)
            }
            return
        }

        val dbTmp = databaseTmp(databaseFile)
        val settingsTarget = File(filesDir, BackupArchive.SETTINGS_ENTRY)
        val settingsTmp = File(settingsTarget.path + TMP_SUFFIX)
        var databaseReplaced = false
        try {
            databaseReplaced = isDatabaseReplaced(staging, databaseFile)
            if (databaseReplaced) {
                // Antes de tudo que possa falhar: um journal do banco antigo estragaria o novo.
                removeOldSidecars(staging, databaseFile)
            } else {
                // Uma marca que sobrou é de um rename que não aconteceu; sai antes de o temporário ser refeito.
                delete(File(staging, COMMITTING))
                completeStagedFolders(staging)
                // 1. Cópias para irmãos temporários: a parte que pode falhar por falta de espaço ou E/S.
                databaseFile.parentFile?.mkdirs()
                copy(stagedDb, dbTmp)
            }
            val stagedSettings = File(staging, BackupArchive.SETTINGS_ENTRY).takeIf { it.isFile }
            if (stagedSettings != null) {
                settingsTarget.parentFile?.mkdirs()
                copy(stagedSettings, settingsTmp)
            }

            if (!databaseReplaced) {
                // 2. Pastas de arquivos.
                for (dir in MediaDirs.ALL) {
                    val done = doneMark(staging, dir)
                    if (done.exists()) continue
                    swapFolder(filesDir, staging, dir, rename)
                    mark(done)
                }
                // 3. O banco entra no lugar.
                mark(File(staging, COMMITTING))
                rename(dbTmp, databaseFile)
                databaseReplaced = true
                removeOldSidecars(staging, databaseFile)
            }
            if (stagedSettings != null) rename(settingsTmp, settingsTarget)

            // 4. Só agora, com tudo no lugar, o dado antigo das pastas pode ir embora.
            MediaDirs.ALL.forEach { backupOf(filesDir, it).deleteRecursively() }
            // O READY sai primeiro: se o processo morrer apagando o resto, a sobra é descartada em vez de reaplicada.
            delete(File(staging, READY))
            deleteStaging(staging)
        } catch (e: Throwable) {
            Log.e(TAG, "Falha ao aplicar a restauração", e)
            if (!databaseReplaced) {
                try {
                    rollback(filesDir, staging, rename)
                } catch (rollbackFailure: Throwable) {
                    Log.e(TAG, "Falha ao desfazer a troca das pastas; os arquivos antigos ficam em .bak", rollbackFailure)
                }
            }
        } finally {
            settingsTmp.delete()
            // Com a marca no disco, a falta do temporário quer dizer "banco trocado": só o rename pode tirá-lo.
            if (!File(staging, COMMITTING).exists()) dbTmp.delete()
        }
    }

    /**
     * Joga o staging fora, confirmado ou não. Uma restauração confirmada pode estar aplicada pela metade:
     * - banco ainda antigo: as pastas trocadas voltam antes;
     * - banco já trocado: mídias e banco são os do backup e ficam; saem os `.bak`, que eram do banco antigo, e
     *   só as preferências deixam de ser aplicadas.
     * Lança se não der para desfazer; o staging e o `READY` continuam, e nada é perdido.
     */
    fun discard(
        filesDir: File,
        databaseFile: File,
        rename: (source: File, target: File) -> Unit = ::replaceFile,
        deleteStaging: (File) -> Unit = { it.deleteRecursively() },
    ) {
        val staging = File(filesDir, STAGING_DIR)
        val ready = File(staging, READY)
        if (ready.exists()) {
            if (isDatabaseReplaced(staging, databaseFile)) {
                MediaDirs.ALL.forEach { backupOf(filesDir, it).deleteRecursively() }
            } else {
                rollback(filesDir, staging, rename)
                databaseTmp(databaseFile).delete()
            }
            // O READY sai primeiro: uma exclusão interrompida não pode virar uma restauração reaplicada.
            delete(ready)
        }
        deleteStaging(staging)
    }

    private fun mark(file: File) = file.writeBytes(ByteArray(0))

    private fun delete(file: File) {
        if (!file.delete() && file.exists()) throw IOException("Não deu para apagar ${file.name}")
    }

    private fun removeOldSidecars(staging: File, databaseFile: File) {
        val removed = File(staging, SIDECARS_REMOVED)
        if (removed.exists()) return
        listOf("-journal", "-wal", "-shm").forEach { delete(File(databaseFile.path + it)) }
        mark(removed)
    }

    /**
     * Um staging confirmado na versão anterior do app só tem `photos`: as pastas que faltam contam como vazias.
     * Só vale sem nenhuma pasta nem marca de treino, ou retomando um preenchimento interrompido.
     */
    private fun completeStagedFolders(staging: File) {
        val complete = File(staging, FOLDERS_COMPLETE)
        if (complete.exists()) return
        val filling = File(staging, FILLING_FOLDERS)
        val previousVersion = WORKOUT_DIRS.none { File(staging, it).exists() || doneMark(staging, it).exists() }
        if (filling.exists() || previousVersion) {
            mark(filling)
            WORKOUT_DIRS.map { File(staging, it) }.forEach {
                if (!it.isDirectory && !it.mkdirs()) throw IOException("Não deu para criar a pasta ${it.name}")
            }
        }
        mark(complete)
    }

    /**
     * Troca `filesDir/<dir>` pela pasta em staging. Retomável: se o processo morreu depois do primeiro ou do
     * segundo rename, o estado em disco diz o que já foi feito.
     */
    private fun swapFolder(filesDir: File, staging: File, dir: String, rename: (File, File) -> Unit) {
        val staged = File(staging, dir)
        val current = File(filesDir, dir)
        val backup = backupOf(filesDir, dir)
        if (!staged.isDirectory) return // já trocada
        // Sem a pasta atual e com o .bak: morreu entre os dois renames; basta o segundo.
        if (current.exists()) {
            // Um .bak que já exista pode ser a única cópia: a pasta atual se junta a ele.
            if (backup.exists()) moveInto(current, backup, rename) else rename(current, backup)
        }
        rename(staged, current)
    }

    /** Leva os arquivos de [source] para [target] e apaga [source], já vazia. */
    private fun moveInto(source: File, target: File, rename: (File, File) -> Unit) {
        source.listFiles().orEmpty().forEach { rename(it, File(target, it.name)) }
        delete(source)
    }

    /**
     * Desfaz as trocas de pasta. Só pode rodar com o banco antigo no lugar. Uma pasta que falha não impede as
     * outras; a primeira falha é lançada no fim.
     */
    private fun rollback(filesDir: File, staging: File, rename: (File, File) -> Unit) {
        // Sai antes de tudo: sem o temporário, esta marca diria que o banco foi trocado.
        delete(File(staging, COMMITTING))
        var failure: IOException? = null
        for (dir in MediaDirs.ALL) {
            try {
                rollbackFolder(filesDir, staging, dir, rename)
            } catch (e: IOException) {
                if (failure == null) failure = e
            }
        }
        failure?.let { throw it }
    }

    /**
     * A ordem inversa de [swapFolder], começando pela marca: cada passo deixa o disco num estado que a troca
     * também sabe retomar, então tanto ela quanto esta volta podem ser repetidas depois de o processo morrer.
     */
    private fun rollbackFolder(filesDir: File, staging: File, dir: String, rename: (File, File) -> Unit) {
        val done = doneMark(staging, dir)
        val backup = backupOf(filesDir, dir)
        if (!done.exists() && !backup.exists()) return // nada foi trocado
        delete(done)
        val staged = File(staging, dir)
        val current = File(filesDir, dir)
        // Sem a pasta em staging, a atual é a restaurada: volta para lá.
        if (!staged.isDirectory && current.exists()) rename(current, staged)
        if (backup.exists()) {
            // Se o app recriou a pasta, o que há nela vai junto.
            if (current.exists()) moveInto(current, backup, rename)
            rename(backup, current)
        }
    }
}
