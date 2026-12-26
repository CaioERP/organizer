package com.personalorganizer.data.media

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.data.backup.BackupArchive
import com.personalorganizer.data.backup.BackupManifest
import com.personalorganizer.data.backup.ExtractResult
import com.personalorganizer.domain.workout.ExerciseMediaKind
import com.personalorganizer.testing.FakeMediaProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.util.DataSource
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
// No modo legado o BitmapFactory é de mentira e "decodifica" qualquer coisa.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorkoutMediaStoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var filesDir: File
    private lateinit var cacheDir: File
    private lateinit var resolver: ContentResolver
    private lateinit var provider: FakeMediaProvider
    private lateinit var store: WorkoutMediaStore

    @Before
    fun setUp() {
        filesDir = temp.newFolder("files")
        cacheDir = temp.newFolder("cache")
        resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        provider = FakeMediaProvider.install()
        store = store()
    }

    // stage

    @Test
    fun stage_videoAtLimit_isAccepted() = runBlocking {
        val bytes = bytes(MAX_VIDEO.toInt())
        val source = provider.add("v", "video/mp4", file(bytes), declaredSize = MAX_VIDEO)

        val media = ready(store.stage(source, resolver))

        assertEquals(ExerciseMediaKind.VIDEO, media.kind)
        assertEquals(MAX_VIDEO, media.bytes)
        assertEquals(File(cacheDir, "media_draft"), File(media.path).parentFile)
        assertContentEquals(bytes, File(media.path).readBytes())
        assertEquals(listOf(File(media.path)), draftFiles())
    }

    @Test
    fun stage_videoOneByteOver_isRefusedAndLeavesNothing() = runBlocking {
        val source = provider.add("v", "video/mp4", file(bytes(MAX_VIDEO.toInt() + 1)))

        assertEquals(StageResult.VideoTooLarge, store.stage(source, resolver))

        assertEquals(emptyList(), draftFiles())
    }

    @Test
    fun stage_declaredTooLarge_isRefusedWithoutReading() = runBlocking {
        val source = provider.add("v", "video/mp4", declaredSize = MAX_VIDEO + 1)
        val stream = EndlessStream()
        shadowOf(resolver).registerInputStream(source, stream)

        assertEquals(StageResult.VideoTooLarge, store.stage(source, resolver))

        assertEquals(0L, stream.served)
    }

    /** Sem tamanho declarado (ou com um mentiroso), quem decide é a contagem: a cópia para logo depois do limite. */
    @Test
    fun stage_unknownSize_stopsAtLimit() = runBlocking {
        val source = provider.add("v", "video/mp4")
        val stream = EndlessStream()
        shadowOf(resolver).registerInputStream(source, stream)

        assertEquals(StageResult.VideoTooLarge, store.stage(source, resolver))

        assertTrue(stream.served <= MAX_VIDEO + 64 * 1024, "${stream.served}")
        assertEquals(emptyList(), draftFiles())
    }

    @Test
    fun stage_readFailure_leavesNothing() = runBlocking {
        for (type in listOf("video/mp4", "image/jpeg")) {
            val source = provider.add(type.substringBefore('/'), type)
            shadowOf(resolver).registerInputStream(source, FailingStream(IOException("conexão caiu")))

            assertEquals(StageResult.Unreadable, store.stage(source, resolver), type)

            assertEquals(emptyList(), draftFiles(), type)
        }
    }

    @Test
    fun stage_noSpace_saysSoAndLeavesNothing() = runBlocking {
        for (type in listOf("video/mp4", "image/jpeg")) {
            val source = provider.add(type.substringBefore('/'), type)
            val full = IOException("write failed: ENOSPC (No space left on device)")
            shadowOf(resolver).registerInputStream(source, FailingStream(full))

            assertEquals(StageResult.NoSpace, store.stage(source, resolver), type)

            assertEquals(emptyList(), draftFiles(), type)
        }
    }

    @Test
    fun stage_textFile_isUnreadable() = runBlocking {
        val source = provider.add("t", "text/plain", file("notas".toByteArray()))

        assertEquals(StageResult.Unreadable, store.stage(source, resolver))

        assertEquals(emptyList(), draftFiles())
    }

    @Test
    fun stage_corruptImage_isUnreadable() = runBlocking {
        val source = provider.add("p", "image/jpeg", file("não é uma foto".toByteArray()))

        assertEquals(StageResult.Unreadable, store.stage(source, resolver))

        assertEquals(emptyList(), draftFiles().withoutHostHeldTemps())
    }

    @Test
    fun stage_videoWithoutVideoTrack_isUnreadable() = runBlocking {
        // Com o verificador de verdade: o arquivo diz que é vídeo, mas não tem faixa legível.
        val real = WorkoutMediaStore(filesDir, cacheDir)
        val source = provider.add("v", "video/mp4", file("só o nome".toByteArray()))

        assertEquals(StageResult.Unreadable, real.stage(source, resolver))

        assertEquals(emptyList(), draftFiles())
    }

    @Test
    fun hasReadableVideoTrack_readsTheMetadata() {
        val video = file(bytes(10))
        val audio = file(bytes(10))
        ShadowMediaMetadataRetriever.addMetadata(
            DataSource.toDataSource(video.absolutePath), MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO, "yes",
        )

        assertTrue(hasReadableVideoTrack(video))
        assertFalse(hasReadableVideoTrack(audio))
    }

    @Test
    fun stage_photo_isAResizedJpeg() = runBlocking {
        val source = provider.add("p", "image/png", file(png(3200, 2400)))

        val media = ready(store.stage(source, resolver))

        assertEquals(ExerciseMediaKind.PHOTO, media.kind)
        assertEquals("jpg", File(media.path).extension)
        assertEquals(File(media.path).length(), media.bytes)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(media.path, bounds)
        assertEquals(1600, bounds.outWidth)
        assertEquals("image/jpeg", bounds.outMimeType)
        assertEquals(listOf(File(media.path)), draftFiles().withoutHostHeldTemps())
    }

    @Test
    fun stage_cancelledWhileCopying_leavesNothing() = runBlocking {
        for (type in listOf("video/mp4", "image/jpeg")) {
            val source = provider.add(type.substringBefore('/'), type)
            lateinit var job: Job
            shadowOf(resolver).registerInputStream(source, EndlessStream(onRead = { job.cancel() }))
            var result: StageResult? = null
            job = launch(Dispatchers.Default, start = CoroutineStart.LAZY) { result = store.stage(source, resolver) }

            job.start()
            job.join()

            assertTrue(job.isCancelled, type)
            assertEquals(null, result, type)
            assertEquals(emptyList(), draftFiles(), type)
        }
    }

    /** A leitura costuma falhar justamente porque quem pediu desistiu: não pode virar um resultado. */
    @Test
    fun stage_cancelledAndFailing_doesNotSwallowTheCancellation() = runBlocking {
        lateinit var job: Job
        val source = provider.add("v", "video/mp4")
        shadowOf(resolver).registerInputStream(
            source,
            EndlessStream(onRead = { job.cancel(); throw IOException("fechado") }),
        )
        var result: StageResult? = null
        // Já em IO: o withContext não troca de dispatcher e devolve a falha da leitura, não o cancelamento.
        job = launch(Dispatchers.IO, start = CoroutineStart.LAZY) { result = store.stage(source, resolver) }

        job.start()
        job.join()

        assertEquals(null, result)
        assertEquals(emptyList(), draftFiles())
    }

    @Test
    fun stage_cancelledAfterTheCopy_leavesNothing() = runBlocking {
        lateinit var job: Job
        val cancelling = store(hasVideoTrack = { job.cancel(); true })
        val source = provider.add("v", "video/mp4", file(bytes(100)))
        var result: StageResult? = null
        job = launch(Dispatchers.Default, start = CoroutineStart.LAZY) { result = cancelling.stage(source, resolver) }

        job.start()
        job.join()

        assertEquals(null, result)
        assertEquals(emptyList(), draftFiles())
    }

    @Test
    fun discard_removesTheDraft() = runBlocking {
        val media = ready(store.stage(provider.add("v", "video/mp4", file(bytes(10))), resolver))

        store.discard(media)

        assertEquals(emptyList(), draftFiles())
    }

    // commit

    @Test
    fun commit_movesAndNamesValidForBackup() = runBlocking {
        val big = store(maxTotalBytes = 1_000_000)
        val sources = listOf(
            provider.add("a", "video/mp4", file(bytes(11))) to "mp4",
            provider.add("b", "video/webm", file(bytes(12))) to "webm",
            provider.add("c", "video/3gpp", file(bytes(13))) to "3gp",
            provider.add("d", "video/x-matroska", file(bytes(14))) to "mp4",
            provider.add("e", "image/png", file(png(40, 30))) to "jpg",
        )
        val exercise = sources.map { (source, extension) ->
            val staged = ready(big.stage(source, resolver))
            val name = big.commitExercise(staged, replacing = null) { it }
            assertEquals(extension, name.substringAfterLast('.'))
            assertFalse(File(staged.path).exists())
            assertEquals(staged.bytes, big.exerciseFile(name).length())
            big.exerciseFile(name)
        }
        val progressName = big.commitProgress(draft(15, "jpg")) { it }
        val progress = big.progressFile(progressName)
        assertEquals(File(filesDir, "progress_photos"), progress.parentFile)
        assertEquals(File(filesDir, "exercise_media"), exercise.first().parentFile)

        val zip = ByteArrayOutputStream()
        BackupArchive.write(
            out = zip,
            manifest = BackupManifest(1, "1.0.0", 2, "2026-12-24T00:00:00Z", photoCount = 0),
            db = file(bytes(20)),
            settings = null,
            photos = emptyList(),
            exerciseMedia = exercise,
            progressPhotos = listOf(progress),
        )
        val target = temp.newFolder("restored")
        val extracted = BackupArchive.extract(zip.toByteArray().inputStream(), target)

        assertIs<ExtractResult.Ok>(extracted)
        exercise.forEach { assertContentEquals(it.readBytes(), File(target, "exercise_media/${it.name}").readBytes()) }
        assertContentEquals(progress.readBytes(), File(target, "progress_photos/$progressName").readBytes())
    }

    @Test
    fun commit_recordFails_keepsOldAndRemovesNew() = runBlocking {
        val old = exerciseMedia("old.mp4", 10)
        val staged = draft(20)

        assertFailsWith<IllegalStateException> {
            store.commitExercise(staged, replacing = old.name) { error("banco") }
        }

        assertEquals(listOf(old), exerciseFiles())
        // O rascunho continua lá: "Salvar" de novo funciona.
        assertEquals(20L, File(staged.path).length())
    }

    @Test
    fun commit_replacing_deletesOldOnlyAfterRecord() = runBlocking {
        val old = exerciseMedia("old.mp4", 10)
        var oldExistedDuringRecord = false
        var newExistedDuringRecord = false

        val name = store.commitExercise(draft(20), replacing = old.name) {
            oldExistedDuringRecord = old.exists()
            newExistedDuringRecord = store.exerciseFile(it).isFile
            it
        }

        assertTrue(oldExistedDuringRecord)
        assertTrue(newExistedDuringRecord)
        assertEquals(listOf(store.exerciseFile(name)), exerciseFiles())
    }

    @Test
    fun commit_overTotal_throwsAndChangesNothing() = runBlocking {
        val old = exerciseMedia("old.mp4", 1_500)
        val progress = progressPhoto("p.jpg", 1_000)
        val staged = draft(501)
        var recorded = false

        assertFailsWith<MediaQuotaException> { store.commitExercise(staged, replacing = null) { recorded = true } }
        assertFailsWith<MediaQuotaException> { store.commitProgress(staged) { recorded = true } }

        assertFalse(recorded)
        assertEquals(listOf(old), exerciseFiles())
        assertEquals(listOf(progress), progressFiles())
        assertTrue(File(staged.path).isFile)
    }

    @Test
    fun commit_exactlyAtTotal_isAccepted() = runBlocking {
        exerciseMedia("old.mp4", 2_500)

        store.commitProgress(draft(500, "jpg")) {}

        assertEquals(MAX_TOTAL, store.usedBytes())
    }

    @Test
    fun commit_replacing_discountsOld() = runBlocking {
        val old = exerciseMedia("old.mp4", 2_900)

        val name = store.commitExercise(draft(3_000), replacing = old.name) { it }

        assertEquals(listOf(store.exerciseFile(name)), exerciseFiles())
    }

    @Test
    fun commit_lostDraft_throwsAndRecordsNothing() = runBlocking {
        val staged = draft(20)
        File(staged.path).delete()
        var recorded = false

        assertFailsWith<IOException> { store.commitProgress(staged) { recorded = true } }

        assertFalse(recorded)
        assertEquals(emptyList(), progressFiles())
    }

    /** Cancelado depois de começar, o commit vai até o fim: desfazer poderia apagar um arquivo que o banco já cita. */
    @Test
    fun commit_cancelledDuringRecord_keepsFileAndRecord() = runBlocking {
        val old = exerciseMedia("old.mp4", 10)
        val inRecord = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var recorded: String? = null
        var returned = false
        val job = launch(Dispatchers.Default) {
            store.commitExercise(draft(20), replacing = old.name) { name ->
                inRecord.complete(Unit)
                release.await()
                recorded = name
            }
            returned = true
        }
        inRecord.await()

        job.cancel()
        release.complete(Unit)
        job.join()

        assertTrue(job.isCancelled)
        assertFalse(returned, "o cancelamento não pode ser engolido")
        assertEquals(listOf(recorded), exerciseFiles().map { it.name })
        assertEquals(emptyList(), draftFiles())
    }

    @Test
    fun delete_removesFromItsFolder() = runBlocking {
        exerciseMedia("a.mp4", 1)
        progressPhoto("b.jpg", 1)

        store.deleteExercise("a.mp4")
        store.deleteProgress("b.jpg")
        store.deleteProgress("não_existe.jpg")

        assertEquals(emptyList(), exerciseFiles() + progressFiles())
    }

    @Test
    fun fileNames_cannotLeaveTheFolder() {
        for (name in listOf("", "..", "../x", "a/b", "a\\b", "https://exemplo.test/v")) {
            assertFailsWith<IllegalArgumentException>(name) { store.exerciseFile(name) }
            assertFailsWith<IllegalArgumentException>(name) { store.progressFile(name) }
        }
    }

    @Test
    fun usedBytes_sumsBothFolders() = runBlocking {
        assertEquals(0L, store.usedBytes())
        exerciseMedia("a.mp4", 100)
        progressPhoto("b.jpg", 20)
        draft(5)

        assertEquals(120L, store.usedBytes())
    }

    // sweep

    @Test
    fun sweep_removesOnlyUncited() = runBlocking {
        val cited = exerciseMedia("cited.mp4", 1)
        exerciseMedia("orphan.mp4", 1)
        val citedPhoto = progressPhoto("cited.jpg", 1)
        progressPhoto("orphan.jpg", 1)
        val notePhoto = File(filesDir, "photos/note.jpg").apply { parentFile!!.mkdirs(); writeBytes(bytes(1)) }

        store.sweep { setOf("cited.mp4", "cited.jpg") }

        assertEquals(listOf(cited), exerciseFiles())
        assertEquals(listOf(citedPhoto), progressFiles())
        assertTrue(notePhoto.exists())
    }

    @Test
    fun sweep_whenCitedEmpty_deletesNothingInFolders() = runBlocking {
        val media = exerciseMedia("a.mp4", 1)
        val photo = progressPhoto("b.jpg", 1)

        store.sweep { emptySet() }

        assertEquals(listOf(media), exerciseFiles())
        assertEquals(listOf(photo), progressFiles())
    }

    @Test
    fun sweep_removesOnlyOldDrafts() = runBlocking {
        val old = File(draft(1).path)
        val recent = File(draft(1).path)
        val oldWork = File(cacheDir, "media_draft/work-x").apply { mkdirs() }
        File(oldWork, "video.mp4").writeBytes(bytes(1))
        val twoDaysAgo = System.currentTimeMillis() - 2 * 24 * 60 * 60 * 1000L
        assertTrue(old.setLastModified(twoDaysAgo))
        assertTrue(oldWork.setLastModified(twoDaysAgo))

        store.sweep { emptySet() }

        assertFalse(old.exists())
        assertFalse(oldWork.exists())
        assertTrue(recent.exists())
    }

    @Test
    fun sweep_waitsForCommit() = runBlocking {
        val inRecord = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var cited = emptySet<String>()
        val commit = launch(Dispatchers.Default) {
            store.commitExercise(draft(20), replacing = null) { name ->
                inRecord.complete(Unit)
                release.await()
                cited = setOf(name)
            }
        }
        inRecord.await()

        val sweep = launch(start = CoroutineStart.UNDISPATCHED) { store.sweep { cited } }
        delay(200)
        assertFalse(sweep.isCompleted)
        release.complete(Unit)
        joinAll(commit, sweep)

        assertEquals(cited.toList(), exerciseFiles().map { it.name })
        assertEquals(1, exerciseFiles().size)
    }

    @Test
    fun sweep_whileRestorePendingOrBak_deletesNothing() = runBlocking {
        val media = exerciseMedia("orphan.mp4", 1)
        val photo = progressPhoto("orphan.jpg", 1)
        val oldDraft = File(draft(1).path).apply { setLastModified(0) }

        for (dir in listOf("restore_pending", "photos.bak", "exercise_media.bak", "progress_photos.bak")) {
            val blocker = File(filesDir, dir).apply { mkdirs() }

            store.sweep { emptySet() }

            assertTrue(media.exists() && photo.exists() && oldDraft.exists(), dir)
            assertTrue(blocker.delete())
        }
    }

    @Test
    fun sweep_citedFails_deletesNothing() = runBlocking {
        val media = exerciseMedia("orphan.mp4", 1)

        assertFailsWith<IllegalStateException> { store.sweep { error("banco") } }

        assertTrue(media.exists())
    }

    // apoio

    private fun store(
        maxTotalBytes: Long = MAX_TOTAL,
        hasVideoTrack: (File) -> Boolean = { true },
    ) = WorkoutMediaStore(filesDir, cacheDir, MAX_VIDEO, maxTotalBytes, hasVideoTrack)

    private fun ready(result: StageResult): StagedMedia = assertIs<StageResult.Ready>(result).media

    private fun bytes(size: Int) = ByteArray(size) { (it % 251).toByte() }

    private fun file(content: ByteArray): File = temp.newFile().apply { writeBytes(content) }

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun draft(size: Int, extension: String = "mp4"): StagedMedia {
        val dir = File(cacheDir, "media_draft").apply { mkdirs() }
        val file = File.createTempFile("draft", ".$extension", dir).apply { writeBytes(bytes(size)) }
        val kind = if (extension == "jpg") ExerciseMediaKind.PHOTO else ExerciseMediaKind.VIDEO
        return StagedMedia(file.absolutePath, kind, size.toLong())
    }

    private fun exerciseMedia(name: String, size: Int) = put("exercise_media/$name", size)
    private fun progressPhoto(name: String, size: Int) = put("progress_photos/$name", size)
    private fun put(path: String, size: Int) =
        File(filesDir, path).apply { parentFile!!.mkdirs(); writeBytes(bytes(size)) }

    private fun exerciseFiles() = File(filesDir, "exercise_media").listFiles().orEmpty().toList()
    private fun progressFiles() = File(filesDir, "progress_photos").listFiles().orEmpty().toList()

    /** Tudo o que há em `media_draft/`, inclusive o que sobrou em subpastas. */
    private fun draftFiles() = File(cacheDir, "media_draft").walk().filter { it.isFile }.toList()

    /**
     * No Windows, o BitmapFactory nativo do Robolectric não solta o arquivo que decodificou, e o temporário do
     * PhotoStore não sai. No Android (e no CI) apagar um arquivo aberto funciona.
     */
    private fun List<File>.withoutHostHeldTemps() =
        if (File.separatorChar == '\\') filterNot { it.name.startsWith("import_") } else this

    private class EndlessStream(private val onRead: () -> Unit = {}) : InputStream() {
        var served = 0L
            private set

        override fun read(): Int {
            served++
            onRead()
            return 0
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            served += len
            onRead()
            check(served < 10_000_000) { "A cópia não parou" }
            return len
        }
    }

    private class FailingStream(private val failure: IOException) : InputStream() {
        private var first = true

        override fun read(): Int = throw failure

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (!first) throw failure
            first = false
            return minOf(len, 100)
        }
    }

    private companion object {
        const val MAX_VIDEO = 1_000L
        const val MAX_TOTAL = 3_000L
    }
}
