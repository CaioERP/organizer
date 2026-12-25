package com.personalorganizer.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteFullException
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import androidx.datastore.preferences.core.PreferencesFileSerializer
import com.personalorganizer.R
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.media.MediaDirs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** Versão do schema do [AppDatabase]. Um teste confere que continua igual à do banco aberto. */
internal const val BACKUP_DB_VERSION = 2

/**
 * `identityHash` de cada versão do schema (`app/schemas/.../<versão>.json`). Um backup só é aceito se o
 * `room_master_table` dele tiver o hash esperado; um teste confere que o mapa bate com os JSONs exportados.
 */
internal val ROOM_IDENTITY_HASHES: Map<Int, String> = mapOf(
    1 to "c7936afa5d2727978903e09b7e2229fb",
    2 to "48b93987c6ccf8281d4f64417d4c5fc5",
)

sealed interface RestoreCheck {
    data class Ok(val createdAt: Instant, val appVersion: String) : RestoreCheck
    data object NotABackup : RestoreCheck
    data object NewerVersion : RestoreCheck
    data object Corrupted : RestoreCheck
    data object NoSpace : RestoreCheck
    data object ReadFailed : RestoreCheck
}

sealed interface AutoBackupResult {
    data object Skipped : AutoBackupResult
    data class Done(val fileName: String) : AutoBackupResult
    data class Failed(val reason: String) : AutoBackupResult
}

/**
 * Exporta todos os dados para um ZIP, prepara a restauração (staging) e faz os backups automáticos.
 * Também é a [SafetyBackup] usada antes de operações destrutivas.
 */
class BackupService(
    private val context: Context,
    private val db: AppDatabase,
    private val prefs: BackupPreferences,
    private val appVersion: String,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val folder: BackupFolder = SafBackupFolder(context),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val maxTotalBytes: Long = BackupArchive.MAX_TOTAL_BYTES,
) : SafetyBackup {
    private val filesDir: File get() = context.filesDir
    private val databaseFile: File get() = context.getDatabasePath(DB_NAME)
    private val settingsFile: File get() = File(filesDir, BackupArchive.SETTINGS_ENTRY)
    private val stagingDir: File get() = File(filesDir, PendingRestore.STAGING_DIR)
    private val internalDir: File get() = File(filesDir, "backups")

    /** Um backup de cada vez: o automático, o de segurança, o manual e a preparação de uma restauração não se pisam. */
    private val mutex = Mutex()

    /**
     * Escreve o ZIP completo em [out]. Não fecha [out]. Lança em caso de falha de leitura ou escrita, e sem
     * escrever nada se uma restauração que falhou não puder ser desfeita: a cópia sairia sem parte das mídias.
     */
    suspend fun exportTo(out: OutputStream) {
        mutex.withLock {
            withContext(io) {
                PendingRestore.finishFailedRestore(filesDir, databaseFile)
                writeZip(out)
            }
        }
    }

    /** Devolve se o backup levou algum vídeo, o que decide quantas cópias guardar. */
    private fun writeZip(out: OutputStream): Boolean {
        val snapshot = File.createTempFile("backup_db_", ".tmp", context.cacheDir)
        try {
            // Em journal TRUNCATE a transação segura o lock do arquivo: a cópia sai consistente.
            // As mídias vêm das linhas do mesmo snapshot: o backup nunca cita um arquivo que o banco não conhece.
            var photoNames = emptyList<String>()
            var exerciseNames = emptyList<String>()
            var videoNames = emptyList<String>()
            var progressNames = emptyList<String>()
            db.runInTransaction(Runnable {
                databaseFile.inputStream().use { input -> snapshot.outputStream().use { input.copyTo(it) } }
                photoNames = queryNames("SELECT fileName FROM note_photos")
                // Em LINK, mediaValue é uma URL, não um arquivo.
                exerciseNames = queryNames(
                    "SELECT mediaValue FROM exercises WHERE mediaKind IN ('PHOTO', 'VIDEO') AND mediaValue IS NOT NULL",
                )
                videoNames = queryNames(
                    "SELECT mediaValue FROM exercises WHERE mediaKind = 'VIDEO' AND mediaValue IS NOT NULL",
                )
                progressNames = queryNames("SELECT fileName FROM progress_photos")
            })
            val photos = existingFiles(MediaDirs.PHOTOS, photoNames)
            val exerciseMedia = existingFiles(MediaDirs.EXERCISE_MEDIA, exerciseNames)
            val progressPhotos = existingFiles(MediaDirs.PROGRESS_PHOTOS, progressNames)
            val manifest = BackupManifest(
                format = BackupArchive.FORMAT,
                appVersion = appVersion,
                dbVersion = BACKUP_DB_VERSION,
                createdAt = clock.instant().toString(),
                photoCount = photos.size, // BackupArchive.write grava as contagens do que de fato incluiu
            )
            BackupArchive.write(
                out = out,
                manifest = manifest,
                db = snapshot,
                settings = settingsFile.takeIf { it.isFile },
                photos = photos,
                exerciseMedia = exerciseMedia,
                progressPhotos = progressPhotos,
                maxTotalBytes = maxTotalBytes,
            )
            val videos = videoNames.toSet()
            return exerciseMedia.any { it.name in videos }
        } finally {
            snapshot.delete()
        }
    }

    private fun queryNames(sql: String): List<String> = db.query(sql, null).use { cursor ->
        buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }

    /**
     * Os arquivos de `filesDir/<dir>` citados em [names]. Quem sumiu do disco é ignorado;
     * [BackupArchive.write] também tolera o que sumir durante a cópia.
     */
    private fun existingFiles(dir: String, names: List<String>): List<File> = names
        .filter { !it.startsWith("import_") && BackupArchive.isValidPhotoName(it) }
        .distinct() // uma entrada repetida impediria de escrever o ZIP
        .sorted()
        .map { File(File(filesDir, dir), it) }
        .filter { it.isFile }

    /**
     * Valida o ZIP e o deixa em `filesDir/restore_pending/`, pronto para [PendingRestore.applyIfPresent] no
     * próximo início do processo. Não troca os dados atuais por nada do arquivo. Em qualquer recusa a pasta de
     * staging é apagada. Lança, sem ler o arquivo, se houver uma restauração pela metade que não dá para desfazer
     * ou um staging que não sai do disco.
     */
    suspend fun stageRestore(input: InputStream): RestoreCheck = mutex.withLock {
        withContext(io) {
            // Pode haver uma restauração aplicada pela metade, que precisa ser desfeita antes.
            PendingRestore.discard(filesDir, databaseFile)
            try {
                stageAndValidate(input).also { if (it !is RestoreCheck.Ok) stagingDir.deleteRecursively() }
            } catch (e: CancellationException) {
                stagingDir.deleteRecursively()
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "Falha ao preparar a restauração", e)
                stagingDir.deleteRecursively()
                when {
                    isNoSpaceError(e) -> RestoreCheck.NoSpace
                    e is IOException -> RestoreCheck.ReadFailed
                    else -> RestoreCheck.Corrupted
                }
            }
        }
    }

    suspend fun stageRestore(file: File): RestoreCheck =
        withContext(io) { FileInputStream(file).use { stageRestore(it) } }

    /**
     * Marca a restauração validada como confirmada pelo usuário; ela é aplicada no próximo início do processo.
     * Devolve false se não houver staging validado.
     */
    suspend fun confirmStagedRestore(): Boolean = mutex.withLock {
        withContext(io) {
            if (!File(stagingDir, VALIDATED).isFile || !File(stagingDir, BackupArchive.DB_ENTRY).isFile) {
                false
            } else {
                File(stagingDir, PendingRestore.READY).writeBytes(ByteArray(0))
                true
            }
        }
    }

    /**
     * Desfaz uma restauração preparada (o usuário cancelou o diálogo). Nunca lança: se não der, o staging fica
     * e o próximo início tenta de novo.
     */
    suspend fun discardStagedRestore() {
        mutex.withLock {
            withContext(io) {
                try {
                    PendingRestore.discard(filesDir, databaseFile)
                } catch (e: Exception) {
                    Log.e(TAG, "Falha ao descartar a restauração", e)
                }
            }
        }
    }

    /** Se a última restauração falhou e a pessoa ainda não viu o aviso. */
    fun hasFailedRestore(): Boolean = PendingRestore.hasFailureToReport(filesDir)

    /** Nunca lança: se não der para apagar o registro, o aviso volta a aparecer. */
    fun acknowledgeFailedRestore() {
        try {
            PendingRestore.acknowledgeFailure(filesDir)
        } catch (e: IOException) {
            Log.e(TAG, "Falha ao apagar o aviso de restauração", e)
        }
    }

    private suspend fun stageAndValidate(input: InputStream): RestoreCheck {
        stagingDir.mkdirs()
        val manifest = when (val extracted = BackupArchive.extract(input, stagingDir)) {
            is ExtractResult.Ok -> extracted.manifest
            ExtractResult.NotABackup -> return RestoreCheck.NotABackup
            ExtractResult.Corrupted -> return RestoreCheck.Corrupted
        }
        if (manifest.dbVersion > BACKUP_DB_VERSION) return RestoreCheck.NewerVersion
        if (manifest.dbVersion !in ROOM_IDENTITY_HASHES) return RestoreCheck.NotABackup
        val createdAt = runCatching { Instant.parse(manifest.createdAt) }.getOrNull() ?: return RestoreCheck.NotABackup

        val stagedDb = File(stagingDir, BackupArchive.DB_ENTRY)
        if (!hasSqliteHeader(stagedDb)) return RestoreCheck.Corrupted
        val dbCheck = checkStagedDatabase(stagedDb, manifest.dbVersion)
        if (dbCheck != null) return dbCheck
        val stagedSettings = File(stagingDir, BackupArchive.SETTINGS_ENTRY)
        if (stagedSettings.isFile && !isParsablePreferences(stagedSettings)) return RestoreCheck.Corrupted

        // As três pastas sempre existem no staging: a que o backup não tiver fica vazia.
        MediaDirs.ALL.forEach { File(stagingDir, it).mkdirs() }
        // Só validado: o READY é gravado em [confirmStagedRestore], depois de o usuário confirmar. Se o
        // processo morrer com o diálogo aberto, o próximo início descarta este staging sem aplicar.
        File(stagingDir, VALIDATED).writeBytes(ByteArray(0)) // sempre por último
        return RestoreCheck.Ok(createdAt, manifest.appVersion)
    }

    /** As preferências restauradas precisam abrir com o serializer do DataStore, senão o app falharia ao ler. */
    private suspend fun isParsablePreferences(file: File): Boolean = try {
        file.inputStream().use { PreferencesFileSerializer.readFrom(it) }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    private fun hasSqliteHeader(file: File): Boolean {
        val magic = "SQLite format 3\u0000".toByteArray(Charsets.ISO_8859_1)
        val header = ByteArray(magic.size)
        val read = FileInputStream(file).use { it.read(header) }
        return read == magic.size && header.contentEquals(magic)
    }

    /**
     * Devolve null se o banco em staging está bom; senão, o motivo da recusa. [version] é a do manifest: o
     * `user_version` e o hash do banco têm de ser os dela. O Room migra uma versão antiga ao abrir.
     */
    private fun checkStagedDatabase(file: File, version: Int): RestoreCheck? {
        val opened = try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
        } catch (e: Exception) {
            return if (isNoSpaceError(e)) RestoreCheck.NoSpace else RestoreCheck.Corrupted
        }
        try {
            if (opened.version > BACKUP_DB_VERSION) return RestoreCheck.NewerVersion
            if (opened.version != version) return RestoreCheck.Corrupted
            val quick = opened.rawQuery("PRAGMA quick_check", null).use { if (it.moveToFirst()) it.getString(0) else null }
            if (quick != "ok") return RestoreCheck.Corrupted
            val hasRoomTable = opened.rawQuery(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'room_master_table'",
                null,
            ).use { it.moveToFirst() }
            if (!hasRoomTable) return RestoreCheck.Corrupted
            val hash = opened.rawQuery("SELECT identity_hash FROM room_master_table WHERE id = 42", null)
                .use { if (it.moveToFirst()) it.getString(0) else null }
            if (hash != ROOM_IDENTITY_HASHES.getValue(version)) return RestoreCheck.Corrupted
            return null
        } catch (e: Exception) {
            return if (isNoSpaceError(e)) RestoreCheck.NoSpace else RestoreCheck.Corrupted
        } finally {
            opened.close()
        }
    }

    private fun isNoSpaceError(error: Throwable): Boolean {
        val visited = mutableSetOf<Throwable>()
        var current: Throwable? = error
        while (current != null && visited.add(current)) {
            if (current is ErrnoException && current.errno == OsConstants.ENOSPC) return true
            if (current is SQLiteFullException) return true
            val message = current.message
            if (message != null && (
                    message.contains("ENOSPC", ignoreCase = true) ||
                        message.contains("No space left on device", ignoreCase = true) ||
                        message.contains("There is not enough space on the disk", ignoreCase = true)
                    )
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    /**
     * Cópia de segurança antes de uma operação destrutiva. Devolve false se não deu; só lança
     * [BackupTooLargeException] (ver [SafetyBackup]).
     *
     * Descarta antes uma restauração pendente, confirmada ou não: uma aplicada pela metade deixa os arquivos do
     * usuário em `<pasta>.bak`, e a cópia sairia sem eles. Se não der para descartar, devolve false.
     */
    override suspend fun create(): Boolean = try {
        mutex.withLock {
            withContext(io) {
                PendingRestore.discard(filesDir, databaseFile)
                val name = backupFileName(ZonedDateTime.now(clock).withZoneSameInstant(zone()))
                writeToChosenFolder(name) || writeInternal(name)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: BackupTooLargeException) {
        Log.e(TAG, "Cópia de segurança recusada", e)
        throw e
    } catch (e: Throwable) {
        Log.e(TAG, "Falha na cópia de segurança", e)
        false
    }

    private suspend fun writeToChosenFolder(name: String): Boolean {
        val tree = prefs.snapshot().treeUri ?: return false
        if (!folder.hasAccess(tree)) return false
        return try {
            writeAndPruneInFolder(tree, name)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "Falha ao gravar na pasta escolhida", e)
            // A cópia interna teria o mesmo conteúdo: a recusa por tamanho vale para ela também.
            if (e is BackupTooLargeException) throw e
            false
        }
    }

    /**
     * Resolve as marcas de gravação na pasta atual: um backup marcado que está completo só perde a marca (pode ser
     * a única cópia); um incompleto é apagado. Devolve os IDs que continuam marcados, para que nunca contem no
     * limite de cópias mantidas.
     */
    private suspend fun cleanPendingFolderWrites(tree: String): Set<String> {
        val pending = prefs.snapshot().inProgressDocUris
        if (pending.isEmpty()) return emptySet()
        val files = runCatching { folder.list(tree) }.getOrElse {
            Log.e(TAG, "Falha ao listar a pasta para limpar sobras", it)
            return pending
        }
        val byId = files.associateBy { it.id }
        val uncleaned = mutableSetOf<String>()
        for (uri in pending) {
            val file = byId[uri]
            if (file == null || !isBackupFileName(file.name)) {
                runCatching { prefs.removeInProgressDoc(uri) }
                continue
            }
            val complete = isCompleteBackup(file)
            if (complete == true || (complete == false && deleteQuietly(file))) {
                runCatching { prefs.removeInProgressDoc(uri) }
            } else {
                uncleaned += uri
            }
        }
        return uncleaned
    }

    /** Null se não deu para saber: o arquivo não pôde ser lido. */
    private fun isCompleteBackup(file: FolderFile): Boolean? = try {
        folder.open(file).use { BackupArchive.verify(it) } is ExtractResult.Ok
    } catch (e: Exception) {
        Log.e(TAG, "Não deu para conferir o backup ${file.name}", e)
        null
    }

    private suspend fun writeAndPruneInFolder(tree: String, name: String) {
        val excluded = cleanPendingFolderWrites(tree)
        val output = folder.create(tree, name)
        val created = output.file
        var finished = false
        try {
            val hasVideo = output.stream.use { stream ->
                prefs.addInProgressDoc(created.id)
                writeZip(stream)
            }
            finished = true
            runCatching { prefs.removeInProgressDoc(created.id) }
                .onFailure { Log.e(TAG, "Falha ao limpar marca do backup ${created.name}", it) }
            runCatching { pruneFolder(tree, created, hasVideo, excluded) }
                .onFailure { Log.e(TAG, "Falha ao limpar backups antigos", it) }
        } catch (e: CancellationException) {
            if (!finished && deleteQuietly(created)) {
                withContext(NonCancellable) { runCatching { prefs.removeInProgressDoc(created.id) } }
            }
            throw e
        } catch (e: Throwable) {
            if (!finished && deleteQuietly(created)) {
                runCatching { prefs.removeInProgressDoc(created.id) }
            }
            throw e
        }
    }

    private fun writeInternal(name: String): Boolean {
        val dir = internalDir
        if (!dir.isDirectory && !dir.mkdirs()) return false
        // Um processo morto no meio de uma escrita deixa o temporário para trás, e ele pode ter quase 2 GB.
        // Nenhuma outra escrita está em andamento: o mutex serializa todas.
        dir.listFiles().orEmpty().filter { it.name.endsWith(".zip.tmp") }.forEach { it.delete() }
        val temp = File(dir, "$name.tmp")
        return try {
            val hasVideo = temp.outputStream().use { writeZip(it) }
            replaceFile(temp, File(dir, name)) // sem apagar o destino antes: um mesmo minuto não perde o backup anterior
            val others = dir.listFiles().orEmpty().map { it.name }.filter { it != name }
            val keep = if (hasVideo) INTERNAL_KEEP_WITH_VIDEO else INTERNAL_KEEP
            // Limpar sobras não pode transformar um backup gravado em falha.
            // A cópia recém-gravada fica de fora da conta: com o relógio atrasado, ela pareceria a mais antiga.
            runCatching { backupsToDelete(others, keep - 1).forEach { File(dir, it).delete() } }
                .onFailure { Log.e(TAG, "Falha ao limpar cópias internas antigas", it) }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackupTooLargeException) {
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "Falha ao gravar a cópia interna", e)
            false
        } finally {
            temp.delete()
        }
    }

    /** A cópia interna mais recente (feita quando não havia pasta escolhida), ou null. */
    fun latestInternalBackup(): File? =
        internalDir.listFiles().orEmpty()
            .filter { it.isFile && isBackupFileName(it.name) }
            .maxWithOrNull(compareBy(backupNameOrder) { it.name })

    /**
     * Backup semanal na pasta escolhida. Nunca lança; falhas viram [AutoBackupResult.Failed] e ficam em Ajustes.
     * Com [force] ignora o intervalo de 7 dias (usado ao escolher uma pasta nova, para testá-la na hora).
     */
    suspend fun runAutoBackupIfDue(force: Boolean = false): AutoBackupResult = try {
        mutex.withLock { withContext(io) { autoBackup(force) } }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Log.e(TAG, "Falha inesperada no backup automático", e)
        AutoBackupResult.Failed(e.message ?: "erro")
    }

    private suspend fun autoBackup(force: Boolean): AutoBackupResult {
        val current = prefs.snapshot()
        val tree = current.treeUri
        if (!current.autoEnabled || tree == null) return AutoBackupResult.Skipped
        val now = clock.millis()
        if (!force && !isAutoBackupDue(current.lastAutoBackupAt, now)) return AutoBackupResult.Skipped

        if (!folder.hasAccess(tree)) {
            val reason = context.getString(R.string.backup_error_folder_access)
            prefs.recordAutoFailure(reason)
            return AutoBackupResult.Failed(reason)
        }
        val name = backupFileName(ZonedDateTime.now(clock).withZoneSameInstant(zone()))
        return try {
            PendingRestore.finishFailedRestore(filesDir, databaseFile)
            writeAndPruneInFolder(tree, name)
            prefs.recordAutoSuccess(now)
            AutoBackupResult.Done(name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "Falha no backup automático", e)
            val reason = context.getString(
                if (e is BackupTooLargeException) R.string.backup_error_too_large else R.string.backup_error_write,
            )
            prefs.recordAutoFailure(reason)
            AutoBackupResult.Failed(reason)
        }
    }

    private fun deleteQuietly(file: FolderFile): Boolean = try {
        folder.delete(file)
    } catch (e: Exception) {
        Log.e(TAG, "Não deu para apagar o backup incompleto ${file.name}", e)
        false
    }

    /** Apaga os backups antigos. [written], o que acabou de ser gravado, conta como um dos que ficam e nunca sai. */
    private fun pruneFolder(tree: String, written: FolderFile, hasVideo: Boolean, excludedIds: Set<String> = emptySet()) {
        val keep = if (hasVideo) FOLDER_KEEP_WITH_VIDEO else FOLDER_KEEP
        val others = folder.list(tree).filterNot { it.id == written.id || it.name == written.name || it.id in excludedIds }
        val doomed = backupsToDelete(others.map { it.name }, keep - 1).toSet()
        others.filter { it.name in doomed }.forEach { folder.delete(it) }
    }

    fun folderName(treeUri: String): String? = folder.displayName(treeUri)

    fun hasFolderAccess(treeUri: String): Boolean = folder.hasAccess(treeUri)

    private companion object {
        const val TAG = "BackupService"
        const val VALIDATED = "VALIDATED"
        const val DB_NAME = "organizer.db"
        const val INTERNAL_KEEP = 3
        const val FOLDER_KEEP = 5

        // Com vídeo cada cópia é grande: guardar muitas encheria o aparelho.
        const val INTERNAL_KEEP_WITH_VIDEO = 1
        const val FOLDER_KEEP_WITH_VIDEO = 2
    }
}
