package com.personalorganizer.data.backup

import com.personalorganizer.domain.model.appJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.EOFException
import java.io.File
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
    private const val MAX_MANIFEST_BYTES = 64 * 1024

    fun encodeManifest(manifest: BackupManifest): ByteArray =
        appJson.encodeToString(manifest).toByteArray(Charsets.UTF_8)

    fun isValidPhotoName(name: String): Boolean =
        name.isNotEmpty() &&
            name.none { it == '/' || it == '\\' || it == '\u0000' } &&
            !name.contains("..") &&
            !name.startsWith(".")

    /** Escreve o ZIP. `settings` é opcional; `photos` são arquivos regulares, gravados em `photos/<nome>`. */
    fun write(out: OutputStream, manifest: BackupManifest, db: File, settings: File?, photos: List<File>) {
        val zip = ZipOutputStream(out)
        zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
        zip.write(encodeManifest(manifest))
        zip.closeEntry()
        copyEntry(zip, DB_ENTRY, db)
        if (settings != null) copyEntry(zip, SETTINGS_ENTRY, settings)
        for (photo in photos) copyEntry(zip, PHOTOS_PREFIX + photo.name, photo)
        zip.finish()
        zip.flush()
    }

    private fun copyEntry(zip: ZipOutputStream, name: String, file: File) {
        zip.putNextEntry(ZipEntry(name))
        file.inputStream().use { it.copyTo(zip) }
        zip.closeEntry()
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
    ): ExtractResult {
        val root = target.canonicalFile
        val seen = mutableSetOf<String>()
        var manifestBytes: ByteArray? = null
        var total = 0L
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
                if (dest.parentFile?.canonicalPath?.startsWith(root.path) != true) return ExtractResult.NotABackup
                dest.parentFile?.mkdirs()
                val limit = if (name == DB_ENTRY) maxDbBytes else maxTotalBytes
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
        return ExtractResult.Ok(manifest)
    }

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

/** Nomes `organizer-backup-*.zip` a apagar para ficar só com os [keep] mais novos (pela ordem do nome). Mais antigo primeiro. */
fun backupsToDelete(names: List<String>, keep: Int = 5): List<String> {
    val valid = names.filter { BACKUP_NAME_REGEX.matches(it) }.sorted()
    return valid.take((valid.size - keep).coerceAtLeast(0))
}

fun isBackupFileName(name: String): Boolean = BACKUP_NAME_REGEX.matches(name)
