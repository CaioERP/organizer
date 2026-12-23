package com.personalorganizer.data.backup

import com.personalorganizer.domain.model.appJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.EOFException
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** `manifest.json` do ZIP de backup. `createdAt` é um instante ISO-8601 em UTC. */
@Serializable
data class BackupManifest(
    val format: Int,
    val appVersion: String,
    val dbVersion: Int,
    val createdAt: String,
    val photoCount: Int,
)

sealed interface ExtractResult {
    data class Ok(val manifest: BackupManifest) : ExtractResult
    data object NotABackup : ExtractResult
    data object Corrupted : ExtractResult
}

/**
 * Formato do ZIP de backup, escrita e extração segura. Não depende de Android: só de `java.io`/`java.util.zip`.
 *
 * Entradas aceitas: `manifest.json`, `organizer.db`, `datastore/settings.preferences_pb` e `photos/<nome>`.
 * Qualquer outra entrada faz o arquivo ser recusado inteiro.
 */
object BackupArchive {
    const val FORMAT = 1
    const val MANIFEST_ENTRY = "manifest.json"
    const val DB_ENTRY = "organizer.db"
    const val SETTINGS_ENTRY = "datastore/settings.preferences_pb"
    const val PHOTOS_PREFIX = "photos/"

    const val MAX_DB_BYTES = 200L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 2L * 1024 * 1024 * 1024
    const val MAX_SETTINGS_BYTES = 1L * 1024 * 1024
    const val MAX_PHOTOS = 20_000
    private const val MAX_MANIFEST_BYTES = 64 * 1024

    fun encodeManifest(manifest: BackupManifest): ByteArray =
        appJson.encodeToString(manifest).toByteArray(Charsets.UTF_8)

    fun isValidPhotoName(name: String): Boolean =
        name.isNotEmpty() &&
            name.none { it == '/' || it == '\\' || it == '\u0000' } &&
            !name.contains("..") &&
            !name.startsWith(".")

    /**
     * Escreve o ZIP. `settings` é opcional; `photos` são arquivos regulares, gravados em `photos/<nome>`.
     * Foto que sumiu entre a listagem e a cópia é ignorada; por isso o manifest vai por último, com o
     * `photoCount` das fotos de fato gravadas (o valor de [manifest] é ignorado).
     */
    fun write(out: OutputStream, manifest: BackupManifest, db: File, settings: File?, photos: List<File>) {
        val zip = ZipOutputStream(out)
        copyEntry(zip, DB_ENTRY, db)
        if (settings != null) copyEntry(zip, SETTINGS_ENTRY, settings)
        var written = 0
        for (photo in photos) {
            if (copyEntry(zip, PHOTOS_PREFIX + photo.name, photo, skipIfMissing = true)) written++
        }
        zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
        zip.write(encodeManifest(manifest.copy(photoCount = written)))
        zip.closeEntry()
        zip.finish()
        zip.flush()
    }

    /** Devolve false só se [skipIfMissing] e o arquivo não existe mais; nada é gravado nesse caso. */
    private fun copyEntry(zip: ZipOutputStream, name: String, file: File, skipIfMissing: Boolean = false): Boolean {
        val input = try {
            file.inputStream()
        } catch (e: FileNotFoundException) {
            if (skipIfMissing && !file.exists()) return false
            throw e
        }
        input.use {
            zip.putNextEntry(ZipEntry(name))
            it.copyTo(zip)
            zip.closeEntry()
        }
        return true
    }

    /**
     * Extrai o ZIP em [target] (organizer.db, datastore/settings.preferences_pb, photos/<nome>) sem nunca
     * escrever fora dele. O manifest fica só em memória. Não apaga [target] em caso de erro: quem chama limpa.
     */
    fun extract(
        input: InputStream,
        target: File,
        maxDbBytes: Long = MAX_DB_BYTES,
        maxTotalBytes: Long = MAX_TOTAL_BYTES,
        maxSettingsBytes: Long = MAX_SETTINGS_BYTES,
        maxPhotos: Int = MAX_PHOTOS,
    ): ExtractResult {
        val root = target.canonicalFile
        val seen = mutableSetOf<String>()
        var manifestBytes: ByteArray? = null
        var total = 0L
        var photoCount = 0
        try {
            val zip = ZipInputStream(input)
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (entry.isDirectory || !isAllowedEntry(name) || !seen.add(name)) return ExtractResult.NotABackup
                if (name == MANIFEST_ENTRY) {
                    val bytes = readLimited(zip, MAX_MANIFEST_BYTES.toLong()) ?: return ExtractResult.NotABackup
                    total += bytes.size
                    manifestBytes = bytes
                    continue
                }
                val dest = File(root, name).canonicalFile
                if (!isInside(root, dest)) return ExtractResult.NotABackup
                dest.parentFile?.mkdirs()
                val limit = when (name) {
                    DB_ENTRY -> maxDbBytes
                    SETTINGS_ENTRY -> maxSettingsBytes
                    else -> maxTotalBytes
                }
                if (name.startsWith(PHOTOS_PREFIX) && ++photoCount > maxPhotos) return ExtractResult.NotABackup
                val written = dest.outputStream().use { out -> copyLimited(zip, out, minOf(limit, maxTotalBytes - total)) }
                    ?: return ExtractResult.NotABackup
                total += written
            }
        } catch (e: EOFException) {
            return ExtractResult.Corrupted
        } catch (e: ZipException) {
            return ExtractResult.Corrupted
        }
        val bytes = manifestBytes ?: return ExtractResult.NotABackup
        if (!File(root, DB_ENTRY).isFile) return ExtractResult.NotABackup
        val manifest = runCatching { appJson.decodeFromString<BackupManifest>(bytes.toString(Charsets.UTF_8)) }
            .getOrNull() ?: return ExtractResult.NotABackup
        if (manifest.format != FORMAT) return ExtractResult.NotABackup
        if (manifest.photoCount != photoCount) return ExtractResult.Corrupted
        return ExtractResult.Ok(manifest)
    }

    /** [file] (já canônico) está estritamente dentro de [root] (já canônico). */
    private fun isInside(root: File, file: File): Boolean =
        file.path == root.path || file.path.startsWith(root.path + File.separator)

    private fun isAllowedEntry(name: String): Boolean = when {
        name == MANIFEST_ENTRY || name == DB_ENTRY || name == SETTINGS_ENTRY -> true
        name.startsWith(PHOTOS_PREFIX) -> isValidPhotoName(name.removePrefix(PHOTOS_PREFIX))
        else -> false
    }

    private fun readLimited(input: InputStream, limit: Long): ByteArray? {
        val buffer = java.io.ByteArrayOutputStream()
        return if (copyLimited(input, buffer, limit) != null) buffer.toByteArray() else null
    }

    /** Copia no máximo [limit] bytes. Devolve quantos copiou, ou null se o stream tinha mais do que isso. */
    private fun copyLimited(input: InputStream, out: OutputStream, limit: Long): Long? {
        if (limit < 0) return null
        val buffer = ByteArray(64 * 1024)
        var copied = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return copied
            copied += read
            if (copied > limit) return null
            out.write(buffer, 0, read)
        }
    }
}

private const val AUTO_BACKUP_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000
private val BACKUP_NAME_REGEX = Regex("""^organizer-backup-.+\.zip$""")
private val BACKUP_NAME_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")

/** `organizer-backup-AAAA-MM-DD-HHmm.zip` */
fun backupFileName(at: ZonedDateTime): String = "organizer-backup-${BACKUP_NAME_TIME.format(at)}.zip"

/** Verdadeiro se nunca houve backup automático ou se passaram 7 dias ou mais desde o último. */
fun isAutoBackupDue(lastAt: Long?, now: Long): Boolean =
    lastAt == null || now - lastAt >= AUTO_BACKUP_INTERVAL_MS

private val DUPLICATE_SUFFIX = Regex("""^(.*?)(?: \((\d+)\))?\.zip$""")

/**
 * Ordem do mais antigo para o mais novo: pela data embutida no nome e, na mesma data, pelo sufixo " (N)" que o
 * sistema acrescenta quando já existe um arquivo igual (`... (1).zip` é mais novo que `....zip`).
 */
internal val backupNameOrder: Comparator<String> = compareBy<String>(
    { DUPLICATE_SUFFIX.matchEntire(it)?.groupValues?.get(1) ?: it },
    { DUPLICATE_SUFFIX.matchEntire(it)?.groupValues?.get(2)?.toIntOrNull() ?: 0 },
)

/** Nomes `organizer-backup-*.zip` a apagar para ficar só com os [keep] mais novos (ver [backupNameOrder]). Mais antigo primeiro. */
fun backupsToDelete(names: List<String>, keep: Int = 5): List<String> {
    val valid = names.filter { BACKUP_NAME_REGEX.matches(it) }.sortedWith(backupNameOrder)
    return valid.take((valid.size - keep).coerceAtLeast(0))
}

fun isBackupFileName(name: String): Boolean = BACKUP_NAME_REGEX.matches(name)
