package com.personalorganizer.data.backup

import com.personalorganizer.data.media.MediaDirs
import com.personalorganizer.domain.model.appJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.EOFException
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.Deflater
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
    // Padrão 0: os backups da versão 1 do banco não têm estes campos.
    val exerciseMediaCount: Int = 0,
    val progressPhotoCount: Int = 0,
)

/** O conteúdo passa de um limite de [BackupArchive.extract]: um backup assim não poderia ser restaurado. */
class BackupTooLargeException(val bytes: Long) : IOException("Backup acima do limite de restauração: $bytes bytes")

sealed interface ExtractResult {
    data class Ok(val manifest: BackupManifest) : ExtractResult
    data object NotABackup : ExtractResult
    data object Corrupted : ExtractResult
}

/**
 * Formato do ZIP de backup, escrita e extração segura. Não depende de Android: só de `java.io`/`java.util.zip`.
 *
 * Entradas aceitas: `manifest.json`, `organizer.db`, `datastore/settings.preferences_pb` e `<pasta>/<nome>`,
 * com `<pasta>` em [MediaDirs.ALL]. Qualquer outra entrada faz o arquivo ser recusado inteiro.
 */
object BackupArchive {
    const val FORMAT = 1
    const val MANIFEST_ENTRY = "manifest.json"
    const val DB_ENTRY = "organizer.db"
    const val SETTINGS_ENTRY = "datastore/settings.preferences_pb"
    const val PHOTOS_PREFIX = "${MediaDirs.PHOTOS}/"
    const val EXERCISE_MEDIA_PREFIX = "${MediaDirs.EXERCISE_MEDIA}/"
    const val PROGRESS_PHOTOS_PREFIX = "${MediaDirs.PROGRESS_PHOTOS}/"

    const val MAX_DB_BYTES = 200L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 2L * 1024 * 1024 * 1024
    const val MAX_SETTINGS_BYTES = 1L * 1024 * 1024
    const val MAX_FILES = 20_000
    private const val MAX_MANIFEST_BYTES = 64 * 1024

    fun encodeManifest(manifest: BackupManifest): ByteArray =
        appJson.encodeToString(manifest).toByteArray(Charsets.UTF_8)

    fun isValidPhotoName(name: String): Boolean =
        name.isNotEmpty() &&
            name.none { it == '/' || it == '\\' || it == '\u0000' } &&
            !name.contains("..") &&
            !name.startsWith(".")

    /**
     * Escreve o ZIP. `settings` é opcional; `photos`, `exerciseMedia` e `progressPhotos` são arquivos regulares,
     * gravados em `<pasta>/<nome>`. Arquivo que sumiu entre a listagem e a cópia é ignorado; por isso o manifest
     * vai por último, com as contagens do que foi de fato gravado (as de [manifest] são ignoradas).
     *
     * Os limites são os de [extract]. Se o conteúdo passar deles, lança [BackupTooLargeException] antes de
     * escrever qualquer byte. Se um arquivo crescer depois de medido, lança a mesma exceção no meio da escrita,
     * sem passar do limite: quem chama apaga o que ficou pela metade.
     */
    fun write(
        out: OutputStream,
        manifest: BackupManifest,
        db: File,
        settings: File?,
        photos: List<File>,
        exerciseMedia: List<File> = emptyList(),
        progressPhotos: List<File> = emptyList(),
        maxTotalBytes: Long = MAX_TOTAL_BYTES,
        maxDbBytes: Long = MAX_DB_BYTES,
        maxFiles: Int = MAX_FILES,
    ) {
        val folders = listOf(
            PHOTOS_PREFIX to photos,
            EXERCISE_MEDIA_PREFIX to exerciseMedia,
            PROGRESS_PHOTOS_PREFIX to progressPhotos,
        )
        val dbBytes = db.length()
        val settingsBytes = settings?.length() ?: 0L
        val total = dbBytes + settingsBytes + folders.sumOf { (_, files) -> files.sumOf { it.length() } }
        if (
            dbBytes > maxDbBytes || settingsBytes > MAX_SETTINGS_BYTES || total > maxTotalBytes ||
            folders.sumOf { (_, files) -> files.size } > maxFiles
        ) {
            throw BackupTooLargeException(total)
        }

        val zip = ZipOutputStream(out)
        var used = 0L

        /** Devolve false só se [skipIfMissing] e o arquivo não existe mais; nada é gravado nesse caso. */
        fun add(name: String, file: File, limit: Long = maxTotalBytes, skipIfMissing: Boolean = false): Boolean {
            val input = try {
                file.inputStream()
            } catch (e: FileNotFoundException) {
                if (skipIfMissing && !file.exists()) return false
                throw e
            }
            input.use {
                zip.putNextEntry(ZipEntry(name))
                used += copyLimited(it, zip, minOf(limit, maxTotalBytes - used))
                    ?: throw BackupTooLargeException(used + file.length())
                zip.closeEntry()
            }
            return true
        }

        zip.setLevel(Deflater.DEFAULT_COMPRESSION)
        add(DB_ENTRY, db, maxDbBytes)
        if (settings != null) add(SETTINGS_ENTRY, settings, MAX_SETTINGS_BYTES)
        // Fotos e vídeos já são comprimidos; recomprimir só gasta tempo e bateria na cópia.
        zip.setLevel(Deflater.NO_COMPRESSION)
        val (photoCount, exerciseMediaCount, progressPhotoCount) = folders.map { (prefix, files) ->
            files.count { add(prefix + it.name, it, skipIfMissing = true) }
        }
        val counted = manifest.copy(
            photoCount = photoCount,
            exerciseMediaCount = exerciseMediaCount,
            progressPhotoCount = progressPhotoCount,
        )
        zip.setLevel(Deflater.DEFAULT_COMPRESSION)
        zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
        zip.write(encodeManifest(counted))
        zip.closeEntry()
        zip.finish()
        zip.flush()
    }

    /**
     * Extrai o ZIP em [target] (organizer.db, datastore/settings.preferences_pb, <pasta>/<nome>) sem nunca
     * escrever fora dele. O manifest fica só em memória. Não apaga [target] em caso de erro: quem chama limpa.
     */
    fun extract(
        input: InputStream,
        target: File,
        maxDbBytes: Long = MAX_DB_BYTES,
        maxTotalBytes: Long = MAX_TOTAL_BYTES,
        maxSettingsBytes: Long = MAX_SETTINGS_BYTES,
        maxFiles: Int = MAX_FILES,
    ): ExtractResult {
        val root = target.canonicalFile
        return read(input, maxDbBytes, maxTotalBytes, maxSettingsBytes, maxFiles) { name ->
            val dest = File(root, name).canonicalFile
            if (!isInside(root, dest)) return@read null
            dest.parentFile?.mkdirs()
            dest.outputStream()
        }
    }

    /**
     * Lê o ZIP inteiro com as mesmas regras de [extract], sem gravar nada. [ExtractResult.Ok] quer dizer que o
     * arquivo está completo. Erro de leitura que não seja do formato é lançado.
     */
    fun verify(input: InputStream): ExtractResult =
        read(input, MAX_DB_BYTES, MAX_TOTAL_BYTES, MAX_SETTINGS_BYTES, MAX_FILES) { DiscardOutputStream() }

    private class DiscardOutputStream : OutputStream() {
        override fun write(b: Int) = Unit

        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }

    /** [sink] devolve onde gravar cada entrada que não é o manifest, ou null para recusar o arquivo. */
    private inline fun read(
        input: InputStream,
        maxDbBytes: Long,
        maxTotalBytes: Long,
        maxSettingsBytes: Long,
        maxFiles: Int,
        sink: (name: String) -> OutputStream?,
    ): ExtractResult {
        val seen = mutableSetOf<String>()
        var manifestBytes: ByteArray? = null
        var total = 0L
        val counts = mutableMapOf<String, Int>() // arquivos por pasta; o limite vale para a soma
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
                val limit = when (name) {
                    DB_ENTRY -> maxDbBytes
                    SETTINGS_ENTRY -> maxSettingsBytes
                    else -> maxTotalBytes
                }
                mediaPrefix(name)?.let { prefix ->
                    counts[prefix] = (counts[prefix] ?: 0) + 1
                    if (counts.values.sum() > maxFiles) return ExtractResult.NotABackup
                }
                val output = sink(name) ?: return ExtractResult.NotABackup
                val written = output.use { out -> copyLimited(zip, out, minOf(limit, maxTotalBytes - total)) }
                    ?: return ExtractResult.NotABackup
                total += written
            }
        } catch (e: EOFException) {
            return ExtractResult.Corrupted
        } catch (e: ZipException) {
            return ExtractResult.Corrupted
        }
        val bytes = manifestBytes ?: return ExtractResult.NotABackup
        if (DB_ENTRY !in seen) return ExtractResult.NotABackup
        val manifest = runCatching { appJson.decodeFromString<BackupManifest>(bytes.toString(Charsets.UTF_8)) }
            .getOrNull() ?: return ExtractResult.NotABackup
        if (manifest.format != FORMAT) return ExtractResult.NotABackup
        if (
            manifest.photoCount != (counts[PHOTOS_PREFIX] ?: 0) ||
            manifest.exerciseMediaCount != (counts[EXERCISE_MEDIA_PREFIX] ?: 0) ||
            manifest.progressPhotoCount != (counts[PROGRESS_PHOTOS_PREFIX] ?: 0)
        ) {
            return ExtractResult.Corrupted
        }
        return ExtractResult.Ok(manifest)
    }

    /** [file] (já canônico) está estritamente dentro de [root] (já canônico). */
    private fun isInside(root: File, file: File): Boolean =
        file.path == root.path || file.path.startsWith(root.path + File.separator)

    private fun isAllowedEntry(name: String): Boolean = when {
        name == MANIFEST_ENTRY || name == DB_ENTRY || name == SETTINGS_ENTRY -> true
        else -> mediaPrefix(name)?.let { isValidPhotoName(name.removePrefix(it)) } ?: false
    }

    /** O prefixo `<pasta>/` de [name], ou null se não for um arquivo de [MediaDirs.ALL]. */
    private fun mediaPrefix(name: String): String? =
        MediaDirs.ALL.map { "$it/" }.firstOrNull { name.startsWith(it) }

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
