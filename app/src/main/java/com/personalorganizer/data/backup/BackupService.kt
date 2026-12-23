package com.personalorganizer.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import com.personalorganizer.R
import com.personalorganizer.data.db.AppDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** Versão do schema do [AppDatabase]. Um teste confere que continua igual à do banco aberto. */
internal const val BACKUP_DB_VERSION = 1

sealed interface RestoreCheck {
    data class Ok(val createdAt: Instant, val appVersion: String) : RestoreCheck
    data object NotABackup : RestoreCheck
    data object NewerVersion : RestoreCheck
    data object Corrupted : RestoreCheck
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
) : SafetyBackup {
    private val filesDir: File get() = context.filesDir
    private val databaseFile: File get() = context.getDatabasePath(DB_NAME)
    private val photosDir: File get() = File(filesDir, "photos")
    private val settingsFile: File get() = File(filesDir, BackupArchive.SETTINGS_ENTRY)
    private val stagingDir: File get() = File(filesDir, PendingRestore.STAGING_DIR)
    private val internalDir: File get() = File(filesDir, "backups")

    /** Um backup de cada vez: o automático, o de segurança e o manual não se pisam. */
    private val mutex = Mutex()

    /** Escreve o ZIP completo em [out]. Não fecha [out]. Lança em caso de falha de leitura ou escrita. */
    suspend fun exportTo(out: OutputStream) {
        mutex.withLock { withContext(io) { writeZip(out) } }
    }

    private fun writeZip(out: OutputStream) {
        val snapshot = File.createTempFile("backup_db_", ".tmp", context.cacheDir)
        try {
            // Em journal TRUNCATE a transação segura o lock do arquivo: a cópia sai consistente.
            db.runInTransaction(Runnable {
                databaseFile.inputStream().use { input -> snapshot.outputStream().use { input.copyTo(it) } }
            })
            val photos = photosDir.listFiles { file ->
                file.isFile && !file.name.startsWith("import_") && BackupArchive.isValidPhotoName(file.name)
            }.orEmpty().sortedBy { it.name }
            val manifest = BackupManifest(
                format = BackupArchive.FORMAT,
                appVersion = appVersion,
                dbVersion = BACKUP_DB_VERSION,
                createdAt = clock.instant().toString(),
                photoCount = photos.size,
            )
            BackupArchive.write(out, manifest, snapshot, settingsFile.takeIf { it.isFile }, photos)
        } finally {
            snapshot.delete()
        }
    }

    /**
     * Valida o ZIP e o deixa em `filesDir/restore_pending/`, pronto para [PendingRestore.applyIfPresent] no
     * próximo início do processo. Não toca nos dados atuais. Em qualquer recusa a pasta de staging é apagada.
     */
    suspend fun stageRestore(input: InputStream): RestoreCheck = withContext(io) {
        stagingDir.deleteRecursively()
        try {
            stageAndValidate(input).also { if (it !is RestoreCheck.Ok) stagingDir.deleteRecursively() }
        } catch (e: CancellationException) {
            stagingDir.deleteRecursively()
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "Falha ao preparar a restauração", e)
            stagingDir.deleteRecursively()
            RestoreCheck.Corrupted
        }
    }

    suspend fun stageRestore(file: File): RestoreCheck =
        withContext(io) { FileInputStream(file).use { stageRestore(it) } }

    /**
     * Marca a restauração validada como confirmada pelo usuário; ela é aplicada no próximo início do processo.
     * Devolve false se não houver staging validado.
     */
    fun confirmStagedRestore(): Boolean {
        if (!File(stagingDir, VALIDATED).isFile || !File(stagingDir, BackupArchive.DB_ENTRY).isFile) return false
        File(stagingDir, PendingRestore.READY).writeBytes(ByteArray(0))
        return true
    }

    /** Desfaz uma restauração preparada e não confirmada (o usuário cancelou o diálogo). */
    fun discardStagedRestore() {
        stagingDir.deleteRecursively()
    }

    private fun stageAndValidate(input: InputStream): RestoreCheck {
        stagingDir.mkdirs()
        val manifest = when (val extracted = BackupArchive.extract(input, stagingDir)) {
            is ExtractResult.Ok -> extracted.manifest
            ExtractResult.NotABackup -> return RestoreCheck.NotABackup
            ExtractResult.Corrupted -> return RestoreCheck.Corrupted
        }
        if (manifest.dbVersion > BACKUP_DB_VERSION) return RestoreCheck.NewerVersion
        val createdAt = runCatching { Instant.parse(manifest.createdAt) }.getOrNull() ?: return RestoreCheck.NotABackup

        val stagedDb = File(stagingDir, BackupArchive.DB_ENTRY)
        if (!hasSqliteHeader(stagedDb)) return RestoreCheck.Corrupted
        val dbCheck = checkStagedDatabase(stagedDb)
        if (dbCheck != null) return dbCheck

        File(stagingDir, "photos").mkdirs() // um backup sem fotos ainda troca a pasta atual por uma vazia
        // Só validado: o READY é gravado em [confirmStagedRestore], depois de o usuário confirmar. Se o
        // processo morrer com o diálogo aberto, o próximo início descarta este staging sem aplicar.
        File(stagingDir, VALIDATED).writeBytes(ByteArray(0)) // sempre por último
        return RestoreCheck.Ok(createdAt, manifest.appVersion)
    }

    private fun hasSqliteHeader(file: File): Boolean {
        val magic = "SQLite format 3\u0000".toByteArray(Charsets.ISO_8859_1)
        val header = ByteArray(magic.size)
        val read = FileInputStream(file).use { it.read(header) }
        return read == magic.size && header.contentEquals(magic)
    }

    /** Devolve null se o banco em staging está bom; senão, o motivo da recusa. */
    private fun checkStagedDatabase(file: File): RestoreCheck? {
        val opened = try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
        } catch (e: Exception) {
            return RestoreCheck.Corrupted
        }
        try {
            if (opened.version > BACKUP_DB_VERSION) return RestoreCheck.NewerVersion
            val quick = opened.rawQuery("PRAGMA quick_check", null).use { if (it.moveToFirst()) it.getString(0) else null }
            if (quick != "ok") return RestoreCheck.Corrupted
            val hasRoomTable = opened.rawQuery(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'room_master_table'",
                null,
            ).use { it.moveToFirst() }
            if (!hasRoomTable) return RestoreCheck.Corrupted
            return null
        } catch (e: Exception) {
            return RestoreCheck.Corrupted
        } finally {
            opened.close()
        }
    }

    /** Cópia de segurança antes de uma operação destrutiva. Nunca lança: devolve false se não deu. */
    override suspend fun create(): Boolean = try {
        mutex.withLock {
            withContext(io) {
                val name = backupFileName(ZonedDateTime.now(clock).withZoneSameInstant(zone()))
                writeToChosenFolder(name) || writeInternal(name)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Log.e(TAG, "Falha na cópia de segurança", e)
        false
    }

    private suspend fun writeToChosenFolder(name: String): Boolean {
        val tree = prefs.snapshot().treeUri ?: return false
        if (!folder.hasAccess(tree)) return false
        var created: FolderFile? = null
        return try {
            val output = folder.create(tree, name)
            created = output.file
            output.stream.use { writeZip(it) }
            pruneFolder(tree)
            true
        } catch (e: CancellationException) {
            created?.let(::deleteQuietly)
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "Falha ao gravar na pasta escolhida", e)
            created?.let(::deleteQuietly)
            false
        }
    }

    private fun writeInternal(name: String): Boolean {
        val dir = internalDir
        if (!dir.isDirectory && !dir.mkdirs()) return false
        val temp = File(dir, "$name.tmp")
        return try {
            temp.outputStream().use { writeZip(it) }
            val target = File(dir, name)
            target.delete()
            if (!temp.renameTo(target)) return false
            dir.listFiles().orEmpty()
                .filter { isBackupFileName(it.name) }
                .map { it.name }
                .let { names -> names.sortedDescending().drop(INTERNAL_KEEP).forEach { File(dir, it).delete() } }
            true
        } catch (e: CancellationException) {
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
            .maxByOrNull { it.name }

    /** Backup semanal na pasta escolhida. Nunca lança; falhas viram [AutoBackupResult.Failed] e ficam em Ajustes. */
    suspend fun runAutoBackupIfDue(): AutoBackupResult = try {
        mutex.withLock { withContext(io) { autoBackup() } }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Log.e(TAG, "Falha inesperada no backup automático", e)
        AutoBackupResult.Failed(e.message ?: "erro")
    }

    private suspend fun autoBackup(): AutoBackupResult {
        val current = prefs.snapshot()
        val tree = current.treeUri
        if (!current.autoEnabled || tree == null) return AutoBackupResult.Skipped
        val now = clock.millis()
        if (!isAutoBackupDue(current.lastAutoBackupAt, now)) return AutoBackupResult.Skipped

        if (!folder.hasAccess(tree)) {
            val reason = context.getString(R.string.backup_error_folder_access)
            prefs.recordAutoFailure(reason)
            return AutoBackupResult.Failed(reason)
        }
        val name = backupFileName(ZonedDateTime.now(clock).withZoneSameInstant(zone()))
        var created: FolderFile? = null
        return try {
            val output = folder.create(tree, name)
            created = output.file
            output.stream.use { writeZip(it) }
            runCatching { pruneFolder(tree) }.onFailure { Log.e(TAG, "Falha ao limpar backups antigos", it) }
            prefs.recordAutoSuccess(now)
            AutoBackupResult.Done(name)
        } catch (e: CancellationException) {
            created?.let(::deleteQuietly)
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "Falha no backup automático", e)
            created?.let(::deleteQuietly)
            val reason = context.getString(R.string.backup_error_write)
            prefs.recordAutoFailure(reason)
            AutoBackupResult.Failed(reason)
        }
    }

    private fun deleteQuietly(file: FolderFile) {
        try {
            folder.delete(file)
        } catch (e: Exception) {
            Log.e(TAG, "Não deu para apagar o backup incompleto ${file.name}", e)
        }
    }

    private fun pruneFolder(tree: String) {
        val files = folder.list(tree)
        val doomed = backupsToDelete(files.map { it.name }, FOLDER_KEEP).toSet()
        files.filter { it.name in doomed }.forEach { folder.delete(it) }
    }

    fun folderName(treeUri: String): String? = folder.displayName(treeUri)

    fun hasFolderAccess(treeUri: String): Boolean = folder.hasAccess(treeUri)

    private companion object {
        const val TAG = "BackupService"
        const val VALIDATED = "VALIDATED"
        const val DB_NAME = "organizer.db"
        const val INTERNAL_KEEP = 3
        const val FOLDER_KEEP = 5
    }
}
