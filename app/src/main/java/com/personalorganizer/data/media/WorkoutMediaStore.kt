package com.personalorganizer.data.media

import android.content.ContentResolver
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.personalorganizer.data.backup.BackupArchive
import com.personalorganizer.data.backup.PendingRestore
import com.personalorganizer.data.backup.isNoSpaceError
import com.personalorganizer.data.photos.PhotoStore
import com.personalorganizer.domain.workout.ExerciseMediaKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlin.coroutines.CoroutineContext

const val MAX_VIDEO_BYTES = 50L * 1024 * 1024
const val MAX_WORKOUT_MEDIA_BYTES = 1024L * 1024 * 1024

private const val DRAFT_DIR = "media_draft"
private const val DRAFT_MAX_AGE_MILLIS = 24L * 60 * 60 * 1000

/** Com menos que isto livre, uma falha sem causa reconhecida é tratada como disco cheio. */
private const val LOW_SPACE_BYTES = 1024L * 1024

/** Arquivo já validado, ainda em `cacheDir/media_draft/`. */
data class StagedMedia(val path: String, val kind: ExerciseMediaKind, val bytes: Long)

sealed interface StageResult {
    data class Ready(val media: StagedMedia) : StageResult
    data object VideoTooLarge : StageResult

    /** Falha de leitura, ou um arquivo que não é foto nem vídeo. */
    data object Unreadable : StageResult

    /** Disco cheio. */
    data object NoSpace : StageResult
}

/** Passaria do total de mídia dos treinos. */
class MediaQuotaException : IOException("Limite de mídia dos treinos atingido")

internal fun hasReadableVideoTrack(file: File): Boolean = runCatching {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(file.absolutePath)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
    } finally {
        retriever.release()
    }
}.getOrDefault(false)

/**
 * Fotos e vídeos dos treinos: a mídia dos exercícios e as fotos de progresso. São a única cópia da pessoa.
 *
 * Um arquivo nasce como rascunho ([stage]) e só entra numa pasta definitiva junto do registro que o cita
 * ([commitExercise], [commitProgress]). O que sobrar de um processo morto no meio sai na [sweep].
 */
class WorkoutMediaStore(
    private val filesDir: File,
    private val cacheDir: File,
    private val maxVideoBytes: Long = MAX_VIDEO_BYTES,
    private val maxTotalBytes: Long = MAX_WORKOUT_MEDIA_BYTES,
    private val hasVideoTrack: (File) -> Boolean = ::hasReadableVideoTrack,
) {
    private val draftDir = File(cacheDir, DRAFT_DIR)
    private val exerciseDir = File(filesDir, MediaDirs.EXERCISE_MEDIA)
    private val progressDir = File(filesDir, MediaDirs.PROGRESS_PHOTOS)

    /** Entre um arquivo entrar na pasta definitiva e o registro dele existir, a [sweep] não pode olhar. */
    private val mutex = Mutex()

    /**
     * PHOTO ou VIDEO pelo tipo do conteúdo. Para de copiar ao passar do limite.
     *
     * [source] precisa informar o tipo, como os URIs `content://` do seletor e da câmera: sem tipo é
     * [StageResult.Unreadable]. A foto sai reduzida e em JPEG; o vídeo é copiado como está.
     */
    suspend fun stage(source: Uri, resolver: ContentResolver): StageResult = stageInWork { work ->
        val type = resolver.getType(source).orEmpty()
        when {
            type.startsWith("image/") ->
                StageWork.FileReady(copyPhotoStream(work) { openSource(source, resolver) }, ExerciseMediaKind.PHOTO)
            type.startsWith("video/") -> {
                val copy = File(work, "video.${videoExtension(type)}")
                when {
                    !copyVideo(source, resolver, copy) -> StageWork.Failure(StageResult.VideoTooLarge)
                    !hasVideoTrack(copy) -> StageWork.Failure(StageResult.Unreadable)
                    else -> StageWork.FileReady(copy, ExerciseMediaKind.VIDEO)
                }
            }
            else -> StageWork.Failure(StageResult.Unreadable)
        }
    }

    /**
     * Como [stage], mas para uma foto já gravada em arquivo local (como a saída da câmera em `cacheDir/camera`).
     */
    suspend fun stagePhotoFile(sourceFile: File): StageResult = stageInWork { work ->
        if (!sourceFile.isFile) {
            StageWork.Failure(StageResult.Unreadable)
        } else {
            StageWork.FileReady(copyPhotoStream(work) { sourceFile.inputStream() }, ExerciseMediaKind.PHOTO)
        }
    }

    private sealed interface StageWork {
        data class FileReady(val file: File, val kind: ExerciseMediaKind) : StageWork
        data class Failure(val result: StageResult) : StageWork
    }

    private suspend fun stageInWork(prepare: suspend (work: File) -> StageWork): StageResult {
        // Fora do withContext: um cancelamento na volta dele ainda precisa apagar o rascunho pronto.
        var draft: File? = null
        try {
            return withContext(Dispatchers.IO) {
                // Tudo o que é parcial fica numa pasta só desta cópia, apagada em qualquer saída.
                val work = File(draftDir, "work-${UUID.randomUUID()}")
                try {
                    if (!work.mkdirs()) throw IOException("Não foi possível criar ${work.path}")
                    val prepared = when (val result = prepare(work)) {
                        is StageWork.FileReady -> result
                        is StageWork.Failure -> return@withContext result.result
                    }
                    ensureActive()
                    val ready = File(draftDir, "${UUID.randomUUID()}.${prepared.file.extension}")
                    if (!prepared.file.renameTo(ready)) throw IOException("Não foi possível guardar o rascunho")
                    draft = ready
                    StageResult.Ready(StagedMedia(ready.absolutePath, prepared.kind, ready.length()))
                } finally {
                    work.deleteRecursively()
                }
            }
        } catch (e: CancellationException) {
            draft?.delete()
            throw e
        } catch (e: Exception) {
            draft?.delete()
            // A leitura pode ter falhado porque quem pediu desistiu: o cancelamento vence o resultado.
            currentCoroutineContext().ensureActive()
            val full = isNoSpaceError(e) || cacheDir.usableSpace < LOW_SPACE_BYTES
            return if (full) StageResult.NoSpace else StageResult.Unreadable
        }
    }

    /** Ocupado pelas duas pastas definitivas. Rascunhos não contam. */
    suspend fun usedBytes(): Long = withContext(Dispatchers.IO) { totalBytes() }

    fun exerciseFile(name: String): File = fileIn(exerciseDir, name)

    fun progressFile(name: String): File = fileIn(progressDir, name)

    /**
     * Move para a pasta definitiva e chama [record] com o nome novo; se [record] falhar, desfaz e o rascunho
     * continua lá. Depois apaga [replacing], que já não conta no limite. Lança [MediaQuotaException].
     *
     * Cancelar enquanto espera a vez não muda nada; depois de começar, vai até o fim. [record] é a gravação
     * inteira: só pode falhar se nada foi salvo, não pode estar dentro de outra transação (o arquivo anterior
     * sai assim que ele volta) e não pode chamar `commit*` nem [sweep].
     */
    suspend fun <T> commitExercise(staged: StagedMedia, replacing: String?, record: suspend (name: String) -> T): T =
        commit(exerciseDir, staged, replacing?.let(::exerciseFile), record)

    /** Como [commitExercise], sem arquivo anterior. */
    suspend fun <T> commitProgress(staged: StagedMedia, record: suspend (name: String) -> T): T =
        commit(progressDir, staged, null, record)

    suspend fun deleteExercise(name: String) = delete(exerciseFile(name))

    suspend fun deleteProgress(name: String) = delete(progressFile(name))

    fun discard(staged: StagedMedia) {
        File(staged.path).delete()
    }

    /**
     * Apaga das duas pastas o que [cited] não cita, e rascunhos com mais de 1 dia.
     *
     * Não faz nada com uma restauração de backup pela metade (`restore_pending/` ou `<pasta>.bak`): o banco
     * e as pastas podem não ser do mesmo momento.
     */
    suspend fun sweep(cited: suspend () -> Set<String>) = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (restoreUnfinished()) return@withContext
            val files = mediaFiles()
            if (files.isNotEmpty()) {
                val keep = cited()
                // Se o banco não cita nenhuma mídia enquanto a pasta tem arquivos (ex.: banco recém-criado após corrupção), preserva os arquivos.
                if (keep.isNotEmpty()) {
                    files.filterNot { it.name in keep }.forEach { it.delete() }
                }
            }
            val cutoff = System.currentTimeMillis() - DRAFT_MAX_AGE_MILLIS
            draftDir.listFiles().orEmpty().filter { it.lastModified() < cutoff }.forEach { it.deleteRecursively() }
        }
    }

    private suspend fun <T> commit(
        dir: File,
        staged: StagedMedia,
        replacing: File?,
        record: suspend (String) -> T,
    ): T {
        val result = mutex.withLock {
            withContext(NonCancellable + Dispatchers.IO) {
                val draft = File(staged.path)
                if (!draft.isFile) throw FileNotFoundException("O rascunho da mídia não existe mais")
                if (totalBytes() - (replacing?.length() ?: 0) + draft.length() > maxTotalBytes) {
                    throw MediaQuotaException()
                }
                // No disco antes de o banco citar: é a única cópia.
                FileOutputStream(draft, true).use { it.fd.sync() }
                dir.mkdirs()
                val target = File(dir, "${UUID.randomUUID()}.${draft.extension}")
                if (!draft.renameTo(target)) throw IOException("Não foi possível guardar a mídia")
                val recorded = try {
                    record(target.name)
                } catch (e: Throwable) {
                    if (!target.renameTo(draft)) target.delete()
                    throw e
                }
                replacing?.delete()
                recorded
            }
        }
        // O NonCancellable não pode engolir um cancelamento que chegou no meio.
        currentCoroutineContext().ensureActive()
        return result
    }

    private suspend fun delete(file: File) {
        withContext(Dispatchers.IO) { file.delete() }
    }

    private fun fileIn(dir: File, name: String): File {
        require(BackupArchive.isValidPhotoName(name)) { "Nome de arquivo inválido: $name" }
        return File(dir, name)
    }

    private fun mediaFiles(): List<File> =
        listOf(exerciseDir, progressDir).flatMap { it.listFiles().orEmpty().asList() }.filter { it.isFile }

    private fun totalBytes(): Long = mediaFiles().sumOf { it.length() }

    private fun restoreUnfinished(): Boolean =
        File(filesDir, PendingRestore.STAGING_DIR).exists() ||
            filesDir.listFiles().orEmpty().any { it.isDirectory && it.name.endsWith(".bak") }

    private suspend fun copyPhotoStream(work: File, openStream: () -> InputStream): File {
        val context = currentCoroutineContext()
        val open = { CancellableInputStream(openStream(), context) }
        val stored = open().use { input -> PhotoStore(work).save(input) { open() } }
        return File(work, stored.fileName)
    }

    /** Falso se passar do limite. O tamanho declarado só serve para recusar cedo: quem decide é a contagem. */
    private suspend fun copyVideo(source: Uri, resolver: ContentResolver, target: File): Boolean {
        if ((declaredSize(source, resolver) ?: 0) > maxVideoBytes) return false
        val context = currentCoroutineContext()
        openSource(source, resolver).use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    context.ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxVideoBytes) return false
                    output.write(buffer, 0, read)
                }
            }
        }
        return true
    }

    private fun openSource(source: Uri, resolver: ContentResolver): InputStream =
        resolver.openInputStream(source) ?: throw IOException("Origem indisponível")

    private fun declaredSize(source: Uri, resolver: ContentResolver): Long? = runCatching {
        resolver.query(source, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (column >= 0 && cursor.moveToFirst() && !cursor.isNull(column)) cursor.getLong(column) else null
        }
    }.getOrNull()

    /** Sempre uma extensão que o backup aceita; outro contêiner de vídeo fica como mp4. */
    private fun videoExtension(type: String): String = when (type) {
        "video/webm" -> "webm"
        "video/3gpp" -> "3gp"
        else -> "mp4"
    }

    /** A cópia da foto é do [PhotoStore]: o cancelamento entra pela leitura. */
    private class CancellableInputStream(input: InputStream, private val context: CoroutineContext) :
        FilterInputStream(input) {
        override fun read(): Int {
            context.ensureActive()
            return super.read()
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            context.ensureActive()
            return super.read(b, off, len)
        }
    }
}
