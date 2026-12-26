package com.personalorganizer.data.backup

import android.util.Log
import com.personalorganizer.data.media.MediaDirs
import java.io.File
import java.io.FileOutputStream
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
 *    `restore_pending/<pasta>` → `<pasta>`): antes, o staging anota os arquivos que o backup trouxe; depois,
 *    ganha a marca da pasta;
 * 3. com a marca [COMMITTING] gravada, o banco entra por renomeação, saem os sidecars do banco antigo e
 *    só então entram as preferências;
 * 4. os `<pasta>.bak` e o staging são apagados por último.
 *
 * O `rename` do banco consome o `.restore_tmp` dele, então o disco diz sem dúvida de que lado o banco está:
 * [COMMITTING] sem o temporário significa banco trocado.
 * - Falha antes disso: a restauração é abandonada. `READY` vira [FAILED], as pastas trocadas voltam ([rollback]),
 *   o staging sai e o app abre como estava, com um aviso ([hasFailureToReport]). Ela nunca é tentada de novo
 *   sozinha: dias depois apagaria o que foi registrado nesse meio tempo. Se a volta também falhar, staging e
 *   `.bak` ficam, e o próximo início termina de desfazer.
 * - Morte do processo não é falha: o próximo início continua de onde parou.
 * - Falha depois disso: não há volta. Mídias e banco já são os do backup; o próximo início termina o resto.
 *
 * Um `<pasta>.bak` pode ser a única cópia dos arquivos do usuário: só é apagado com a restauração concluída.
 * Na volta, o que a pasta restaurada tem além do que o backup trouxe foi salvo depois e vai para o `.bak` antes.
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
    /** Gravada antes da troca para virar [SIDECARS_REMOVED] sem precisar de espaço. */
    private const val SIDECARS_SPARE = "SIDECARS_SPARE"
    /** O antigo `READY` de uma restauração que falhou: não se aplica mais, só se desfaz. */
    private const val FAILED = "FAILED"
    /** A pessoa já viu o aviso de uma falha cuja volta ainda não terminou. */
    private const val FAILED_SEEN = "FAILED_SEEN"
    /** O aviso, fora do staging e de tudo o que um backup restaura. */
    private const val FAILURE_RECORD = "restore_failed"
    /** O horário da última restauração aplicada, até o app terminar de acertar o que veio nela. */
    private const val APPLIED_RECORD = "restore_applied"
    private const val FILLING_FOLDERS = "FILLING_FOLDERS"
    /** O staging tem todas as pastas: daqui em diante, uma que falte já foi trocada. */
    private const val FOLDERS_COMPLETE = "FOLDERS_COMPLETE"

    /** Pastas que a versão anterior do app não conhecia. */
    private val WORKOUT_DIRS = listOf(MediaDirs.EXERCISE_MEDIA, MediaDirs.PROGRESS_PHOTOS)

    // Para as fotos de notas os nomes são os da versão anterior (`PHOTOS_DONE`, `photos.bak`): uma restauração
    // começada por ela é retomada daqui.
    private fun doneMark(staging: File, dir: String) = File(staging, "${dir.uppercase()}_DONE")

    /** Os nomes dos arquivos que o backup trouxe para a pasta, um por linha. */
    private fun broughtList(staging: File, dir: String) = File(staging, "${dir.uppercase()}_FILES")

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
        if (File(staging, FAILED).exists() || !File(staging, READY).isFile || !stagedDb.isFile) {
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
                // 3. O banco entra no lugar. Antes, em disco: um corte de energia não pode deixar um banco vazio.
                FileOutputStream(dbTmp, true).use { it.fd.sync() }
                mark(File(staging, SIDECARS_SPARE))
                mark(File(staging, COMMITTING))
                rename(dbTmp, databaseFile)
                databaseReplaced = true
                removeOldSidecars(staging, databaseFile)
            }
            if (stagedSettings != null) rename(settingsTmp, settingsTarget)

            // 4. Só agora, com tudo no lugar, o dado antigo das pastas pode ir embora.
            MediaDirs.ALL.forEach { backupOf(filesDir, it).deleteRecursively() }
            // O aviso de uma falha anterior ficou velho.
            File(filesDir, FAILURE_RECORD).delete()
            markApplied(filesDir)
            // O READY sai primeiro: se o processo morrer apagando o resto, a sobra é descartada em vez de reaplicada.
            delete(File(staging, READY))
            // Uma marca que sobrasse passaria a falar do próximo staging.
            delete(File(staging, COMMITTING))
            deleteStaging(staging)
        } catch (e: Throwable) {
            Log.e(TAG, "Falha ao aplicar a restauração", e)
            if (databaseReplaced) {
                // O app vai abrir o banco novo: o que aparecer ao lado dele daqui em diante é dele.
                try {
                    markSidecarsRemoved(staging)
                } catch (markFailure: Throwable) {
                    Log.e(TAG, "Falha ao marcar os sidecars antigos como removidos", markFailure)
                }
            } else {
                giveUp(filesDir, databaseFile, rename, deleteStaging)
            }
        } finally {
            settingsTmp.delete()
            // Com a marca no disco, a falta do temporário quer dizer "banco trocado": só o rename pode tirá-lo.
            if (!File(staging, COMMITTING).exists()) dbTmp.delete()
        }
    }

    /** Nunca lança: sem a marca, só ficaria aberto o treino que veio no backup. */
    private fun markApplied(filesDir: File) {
        try {
            FileOutputStream(File(filesDir, APPLIED_RECORD)).use {
                it.write(System.currentTimeMillis().toString().toByteArray())
                it.fd.sync()
            }
        } catch (e: IOException) {
            Log.e(TAG, "Falha ao marcar a restauração aplicada", e)
        }
    }

    /** Quando a restauração foi aplicada, se ainda falta acertar o que veio nela. Ilegível vale agora. */
    fun appliedAt(filesDir: File): Long? {
        val record = File(filesDir, APPLIED_RECORD)
        if (!record.exists()) return null
        return runCatching { record.readText().toLong() }.getOrDefault(System.currentTimeMillis())
    }

    fun clearApplied(filesDir: File) {
        File(filesDir, APPLIED_RECORD).delete()
    }

    /** Abandona uma restauração que falhou com o banco antigo ainda no lugar. */
    private fun giveUp(
        filesDir: File,
        databaseFile: File,
        rename: (source: File, target: File) -> Unit,
        deleteStaging: (File) -> Unit,
    ) {
        val staging = File(filesDir, STAGING_DIR)
        val ready = File(staging, READY)
        val failed = File(staging, FAILED)
        var marked = false
        try {
            // Primeiro, e sem precisar de espaço: daqui em diante nenhum início a aplica.
            rename(ready, failed)
            marked = true
        } catch (e: Throwable) {
            Log.e(TAG, "Falha ao marcar a restauração como abandonada", e)
        }
        try {
            discard(filesDir, databaseFile, rename, deleteStaging)
        } catch (e: Throwable) {
            Log.e(TAG, "Falha ao desfazer a restauração; os arquivos antigos ficam em .bak", e)
        }
        // Se renomear READY para FAILED e a volta falharem juntos, cria FAILED e apaga READY para não repetir.
        if (!marked && ready.exists()) {
            try {
                mark(failed)
                delete(ready)
                marked = true
            } catch (e: Throwable) {
                Log.e(TAG, "Falha ao trocar READY por FAILED", e)
            }
        }
        // Sem a marca, o descarte tirou o READY sem deixar aviso.
        if (!marked && !ready.exists()) {
            try {
                mark(File(filesDir, FAILURE_RECORD))
            } catch (e: Throwable) {
                Log.e(TAG, "Falha ao guardar o aviso da restauração", e)
            }
        }
    }

    /**
     * Joga o staging fora, confirmado ou não. Uma restauração confirmada pode estar aplicada pela metade:
     * - banco ainda antigo: as pastas trocadas voltam antes;
     * - banco já trocado: mídias e banco são os do backup e ficam; saem os `.bak`, que eram do banco antigo, e
     *   só as preferências deixam de ser aplicadas.
     * Numa que falhou, o aviso fica guardado. Lança se não der para desfazer (o staging, a sua marca e os `.bak`
     * continuam, e nada é perdido) ou se o staging continuar no disco.
     */
    fun discard(
        filesDir: File,
        databaseFile: File,
        rename: (source: File, target: File) -> Unit = ::replaceFile,
        deleteStaging: (File) -> Unit = { it.deleteRecursively() },
    ) {
        val staging = File(filesDir, STAGING_DIR)
        val ready = File(staging, READY)
        val failed = File(staging, FAILED)
        if (!failed.exists() && ready.exists() && isDatabaseReplaced(staging, databaseFile)) {
            MediaDirs.ALL.forEach { backupOf(filesDir, it).deleteRecursively() }
        } else if (ready.exists() || failed.exists()) {
            rollback(filesDir, staging, rename)
            databaseTmp(databaseFile).delete()
        }
        // O READY sai primeiro: uma exclusão interrompida não pode virar uma restauração reaplicada.
        if (ready.exists()) delete(ready)
        if (failed.exists()) {
            if (File(staging, FAILED_SEEN).exists()) delete(failed)
            else replaceFile(failed, File(filesDir, FAILURE_RECORD))
        }
        delete(File(staging, COMMITTING))
        deleteStaging(staging)
        if (staging.exists()) throw IOException("Não deu para apagar a preparação")
    }

    /**
     * Termina de desfazer uma restauração que falhou, se ficou alguma: até lá, arquivos que o banco cita estão
     * em `.bak`. Não mexe numa que ainda espera o próximo início. Lança se não der.
     */
    fun finishFailedRestore(filesDir: File, databaseFile: File) {
        if (File(File(filesDir, STAGING_DIR), FAILED).exists()) discard(filesDir, databaseFile)
    }

    /** Se uma restauração falhou e a pessoa ainda não viu o aviso. */
    fun hasFailureToReport(filesDir: File): Boolean {
        val staging = File(filesDir, STAGING_DIR)
        return File(filesDir, FAILURE_RECORD).exists() ||
            File(staging, FAILED).exists() && !File(staging, FAILED_SEEN).exists()
    }

    /** A pessoa viu o aviso. */
    fun acknowledgeFailure(filesDir: File) {
        delete(File(filesDir, FAILURE_RECORD))
        val staging = File(filesDir, STAGING_DIR)
        if (File(staging, FAILED).exists()) mark(File(staging, FAILED_SEEN))
    }

    private fun mark(file: File) = file.writeBytes(ByteArray(0))

    private fun delete(file: File) {
        if (!file.delete() && file.exists()) throw IOException("Não deu para apagar ${file.name}")
    }

    private fun removeOldSidecars(staging: File, databaseFile: File) {
        val removed = File(staging, SIDECARS_REMOVED)
        if (removed.exists()) return
        listOf("-journal", "-wal", "-shm").forEach { delete(File(databaseFile.path + it)) }
        markSidecarsRemoved(staging)
    }

    private fun markSidecarsRemoved(staging: File) {
        val removed = File(staging, SIDECARS_REMOVED)
        // Um staging de antes da reserva ganha a marca do jeito comum.
        if (!removed.exists() && !File(staging, SIDECARS_SPARE).renameTo(removed)) mark(removed)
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
        // Antes da troca, para a volta saber o que veio depois. Uma lista cortada no meio só faz guardar demais.
        val list = broughtList(staging, dir)
        val listTmp = File(list.path + TMP_SUFFIX)
        listTmp.writeText(staged.list().orEmpty().joinToString("\n"))
        rename(listTmp, list)
        // Sem a pasta atual e com o .bak: morreu entre os dois renames; basta o segundo.
        if (current.exists()) {
            // Um .bak que já exista pode ser a única cópia: a pasta atual se junta a ele.
            if (backup.exists()) moveInto(current, backup, rename) else rename(current, backup)
        }
        rename(staged, current)
    }

    /** Leva os arquivos de [source] para [target] e apaga [source], já vazia. */
    private fun moveInto(source: File, target: File, rename: (File, File) -> Unit) {
        source.listFiles().orEmpty().forEach { moveKeeping(it, target, rename) }
        delete(source)
    }

    /** Leva [source] para a pasta [target] sem passar por cima de nada: um nome ocupado ganha um prefixo. */
    private fun moveKeeping(source: File, target: File, rename: (File, File) -> Unit) {
        var destination = File(target, source.name)
        var copy = 1
        while (destination.exists()) destination = File(target, "${copy++}_${source.name}")
        rename(source, destination)
    }

    /**
     * Tira da pasta restaurada o que o backup não trouxe: foi salvo depois e só existe ali. Sem a lista (pasta
     * trocada pela versão anterior do app), tudo conta como da pessoa: sobra um órfão, mas nada se perde.
     */
    private fun keepLaterFiles(restored: File, list: File, backup: File, rename: (File, File) -> Unit) {
        val brought = if (list.isFile) list.readLines().toHashSet() else emptySet<String>()
        restored.listFiles().orEmpty().filter { it.name !in brought }.forEach { moveKeeping(it, backup, rename) }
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
        val staged = File(staging, dir)
        val current = File(filesDir, dir)
        // Sem a pasta em staging, a atual é a restaurada.
        val restored = !staged.isDirectory && current.exists()
        // Sem pasta antes da restauração não há `.bak`: um vazio deixa a volta ser retomada já sem a marca.
        if (restored && !backup.isDirectory && !backup.mkdirs()) {
            throw IOException("Não deu para criar a pasta ${backup.name}")
        }
        delete(done)
        if (restored) {
            // Ela volta para o staging só com o que veio do backup.
            keepLaterFiles(current, broughtList(staging, dir), backup, rename)
            rename(current, staged)
        }
        if (backup.exists()) {
            // Se o app recriou a pasta, o que há nela vai junto.
            if (current.exists()) moveInto(current, backup, rename)
            rename(backup, current)
        }
    }
}
