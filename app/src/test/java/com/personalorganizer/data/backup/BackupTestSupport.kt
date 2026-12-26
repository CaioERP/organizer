package com.personalorganizer.data.backup

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.RoomDatabase
import com.personalorganizer.data.db.ALL_MIGRATIONS
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.CategoryEntity
import com.personalorganizer.data.db.EntryEntity
import com.personalorganizer.data.db.NoteEntity
import com.personalorganizer.data.db.NotePhotoEntity
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.domain.model.AnswerType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MutableClock(var now: Instant, private val zone: ZoneId = ZoneId.of("UTC")) : Clock() {
    override fun getZone(): ZoneId = zone
    override fun withZone(zone: ZoneId): Clock = MutableClock(now, zone)
    override fun instant(): Instant = now
}

/** Pasta de backup falsa: guarda os arquivos em memória. */
class FakeBackupFolder : BackupFolder {
    var access = true
    var failOnCreate = false
    var failOnList = false
    var failOnWrite = false
    var onFirstWrite: ((FolderFile) -> Unit)? = null
    val undeletableIds = mutableSetOf<String>()
    val unreadableIds = mutableSetOf<String>()
    val customIds = mutableMapOf<String, String>()
    val files = linkedMapOf<String, ByteArray>()

    override fun hasAccess(treeUri: String): Boolean = access
    override fun displayName(treeUri: String): String? = "Backups"

    override fun create(treeUri: String, fileName: String): FolderOutput {
        if (failOnCreate) throw java.io.IOException("sem espaço")
        val file = FolderFile(fileName, customIds[fileName] ?: fileName)
        var started = false
        var failed = false
        val buffer = object : ByteArrayOutputStream() {
            private fun beforeWrite() {
                if (!started) {
                    started = true
                    onFirstWrite?.invoke(file)
                }
                if (failOnWrite) {
                    failed = true
                    files[fileName] = byteArrayOf(0x50, 0x4B) // ZIP parcial deixado para trás
                    throw java.io.IOException("falha na escrita")
                }
            }

            override fun write(b: Int) {
                beforeWrite()
                super.write(b)
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                beforeWrite()
                super.write(b, off, len)
            }

            override fun close() {
                super.close()
                if (!failed) files[fileName] = toByteArray()
            }
        }
        return FolderOutput(file, buffer as OutputStream)
    }

    override fun list(treeUri: String): List<FolderFile> {
        if (failOnList) throw java.io.IOException("pasta indisponível")
        return files.keys.map { FolderFile(it, customIds[it] ?: it) }
    }

    override fun open(file: FolderFile): java.io.InputStream {
        if (file.id in unreadableIds) throw java.io.IOException("provedor indisponível")
        val name = files.keys.first { (customIds[it] ?: it) == file.id }
        return files.getValue(name).inputStream()
    }

    override fun delete(file: FolderFile): Boolean {
        if (file.id in undeletableIds) return false
        val name = files.keys.firstOrNull { (customIds[it] ?: it) == file.id } ?: return false
        files.remove(name)
        customIds.remove(name)
        return true
    }
}

/** Ambiente de teste: banco Room em arquivo, DataStore `settings` em arquivo e a pasta de fotos. */
class BackupEnv(val context: Context, startAt: Instant = Instant.parse("2026-12-23T21:30:00Z")) {
    val clock = MutableClock(startAt)
    val folder = FakeBackupFolder()
    val dbFile: File = context.getDatabasePath("organizer.db")
    val photosDir = File(context.filesDir, "photos")
    val exerciseMediaDir = File(context.filesDir, "exercise_media")
    val progressPhotosDir = File(context.filesDir, "progress_photos")
    val settingsFile = File(context.filesDir, "datastore/settings.preferences_pb")
    val stagingDir = File(context.filesDir, "restore_pending")
    val internalBackups = File(context.filesDir, "backups")

    lateinit var db: AppDatabase
        private set
    private var settingsJob: Job? = null
    private var settingsScope: CoroutineScope? = null
    private var prefsJob: Job? = null

    val prefs: BackupPreferences by lazy {
        val job = Job().also { prefsJob = it }
        BackupPreferences(
            PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
                File(context.cacheDir, "backup-test/backup.preferences_pb")
            },
        )
    }

    init {
        openDb()
    }

    fun openDb() {
        dbFile.parentFile?.mkdirs()
        db = Room.databaseBuilder(context, AppDatabase::class.java, "organizer.db")
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .addMigrations(*ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        db.openHelper.writableDatabase // abre o arquivo agora
    }

    fun closeDb() {
        db.close()
    }

    fun openSettings(): SettingsRepository {
        settingsFile.parentFile?.mkdirs()
        val job = Job().also { settingsJob = it }
        val scope = CoroutineScope(Dispatchers.IO + job).also { settingsScope = it }
        return SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { settingsFile })
    }

    suspend fun closeSettings() {
        settingsJob?.cancelAndJoin()
        settingsJob = null
    }

    suspend fun shutdown() {
        closeSettings()
        prefsJob?.cancelAndJoin()
        runCatching { db.close() }
    }

    fun service(
        appVersion: String = "0.9.1",
        maxTotalBytes: Long = BackupArchive.MAX_TOTAL_BYTES,
    ): BackupService = BackupService(
        context = context,
        db = db,
        prefs = prefs,
        appVersion = appVersion,
        clock = clock,
        zone = { ZoneId.of("UTC") },
        folder = folder,
        maxTotalBytes = maxTotalBytes,
    )

    /** Insere um exercício com a mídia dada; para PHOTO e VIDEO, [value] é um nome em `exercise_media/`. */
    fun addExercise(kind: String?, value: String?) {
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO exercises (name, muscle, type, loadStepGrams, defaultRestSeconds, mediaKind, mediaValue, " +
                "createdAt) VALUES ('Supino', 'CHEST', 'LOAD_REPS', 2500, 90, ?, ?, 1)",
            arrayOf<Any?>(kind, value),
        )
    }

    fun addProgressPhoto(fileName: String) {
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO progress_photos (epochDay, fileName, createdAt) VALUES (20000, ?, 1)",
            arrayOf<Any?>(fileName),
        )
    }

    fun writeFile(dir: File, name: String, vararg bytes: Byte): File {
        dir.mkdirs()
        return File(dir, name).apply { writeBytes(bytes) }
    }

    suspend fun seedData(): Seeded {
        val categoryId = db.categories().insert(
            CategoryEntity(
                catalogKey = "agua",
                name = "Água",
                emoji = "💧",
                colorIndex = 1,
                prompt = "Quanto?",
                type = AnswerType.NUMBER,
                configJson = "{}",
                frequencyJson = """{"t":"daily"}""",
                sortOrder = 0,
                createdEpochDay = 20000L,
                archivedRangesJson = "[]",
            ),
        )
        db.entries().upsert(
            EntryEntity(
                epochDay = 20001L,
                categoryId = categoryId,
                valueJson = "3",
                skipped = false,
                ruleJson = "{}",
                updatedAt = 1L,
            ),
        )
        val noteId = db.notes().insert(
            NoteEntity(epochDay = 20001L, title = "Ideia", body = "Corpo da nota", createdAt = 1L, updatedAt = 1L),
        )
        photosDir.mkdirs()
        val photoBytes = byteArrayOf(1, 2, 3, 4, 5)
        File(photosDir, "foto-1.jpg").writeBytes(photoBytes)
        db.notes().insertPhoto(
            NotePhotoEntity(noteId = noteId, fileName = "foto-1.jpg", width = 10, height = 20, sortOrder = 0),
        )
        return Seeded(categoryId, noteId, photoBytes)
    }

    class Seeded(val categoryId: Long, val noteId: Long, val photoBytes: ByteArray)

    /** Banco SQLite mínimo e válido (com a tabela do Room), para montar backups à mão. */
    fun buildValidDatabaseFile(
        userVersion: Int = BACKUP_DB_VERSION,
        withRoomTable: Boolean = true,
        identityHash: String? = ROOM_IDENTITY_HASHES.getValue(BACKUP_DB_VERSION),
    ): File {
        val file = File(context.cacheDir, "handmade-${System.nanoTime()}.db")
        val handmade = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            if (withRoomTable) {
                handmade.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
                if (identityHash != null) {
                    handmade.execSQL("INSERT INTO room_master_table (id, identity_hash) VALUES (42, '$identityHash')")
                }
            }
            handmade.execSQL("CREATE TABLE categories (id INTEGER PRIMARY KEY)")
            handmade.version = userVersion
        } finally {
            handmade.close()
        }
        return file
    }

    fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            entries.forEach { (name, data) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    fun manifestJson(dbVersion: Int = BACKUP_DB_VERSION, format: Int = 1, photoCount: Int = 0): ByteArray =
        BackupArchive.encodeManifest(
            BackupManifest(
                format = format,
                appVersion = "0.9.1",
                dbVersion = dbVersion,
                createdAt = "2026-12-23T21:30:00Z",
                photoCount = photoCount,
            ),
        )
}
