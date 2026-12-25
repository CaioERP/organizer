package com.personalorganizer.feature.training.exercises

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.R
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.media.StageResult
import com.personalorganizer.data.media.WorkoutMediaStore
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseMediaKind
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.testing.FakeMediaProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExerciseEditorViewModelTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant(), sp)
    private lateinit var context: Context
    private lateinit var resolver: ContentResolver
    private lateinit var provider: FakeMediaProvider
    private lateinit var db: AppDatabase
    private lateinit var filesDir: File
    private lateinit var cacheDir: File
    private lateinit var media: WorkoutMediaStore
    private lateinit var repo: ExerciseRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        resolver = context.contentResolver
        provider = FakeMediaProvider.install()
        filesDir = temp.newFolder("files")
        cacheDir = temp.newFolder("cache")
        media = WorkoutMediaStore(
            filesDir = filesDir,
            cacheDir = cacheDir,
            maxVideoBytes = 10_000L,
            maxTotalBytes = 20_000L,
            hasVideoTrack = { it.isFile && it.length() > 0L },
        )
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = ExerciseRepository(db, clock, media = media)
    }

    @After
    fun tearDown() {
        File(context.cacheDir, "camera").deleteRecursively()
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun new_blankName_showsErrorAndDoesNotSave() = runBlocking {
        val vm = ExerciseEditorViewModel(exerciseId = null, prefillName = "   ", repo = repo)
        var done = false

        vm.save { done = true }

        assertFalse(done)
        assertEquals(R.string.exercise_error_name_required, vm.state.value.nameErrorRes)
        assertTrue(repo.observeVisible().first().none { !it.isReady })
    }

    @Test
    fun equipmentChange_updatesUntouchedStep() = runBlocking {
        val vm = ExerciseEditorViewModel(exerciseId = null, repo = repo)
        assertEquals(2_500, vm.state.value.loadStepGrams)

        vm.setEquipment(Equipment.DUMBBELL)
        assertEquals(2_000, vm.state.value.loadStepGrams)

        vm.setEquipment(Equipment.MACHINE)
        assertEquals(2_500, vm.state.value.loadStepGrams)
    }

    @Test
    fun equipmentChange_keepsCustomStep() = runBlocking {
        val vm = ExerciseEditorViewModel(exerciseId = null, repo = repo)
        vm.stepLoadGrams(500) // 3_000
        assertEquals(3_000, vm.state.value.loadStepGrams)

        vm.setEquipment(Equipment.DUMBBELL)
        assertEquals(3_000, vm.state.value.loadStepGrams)
    }

    @Test
    fun typeWithHistory_isLocked() = runBlocking {
        val id = repo.create(
            ExerciseDraft("Meu", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
        )
        db.openHelper.writableDatabase.execSQL("INSERT INTO workouts (name, sortOrder, createdAt) VALUES ('T', 0, 0)")
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO workout_sessions (workoutId, name, epochDay, startedAt, endedAt, lastActivityAt) " +
                "VALUES (1, 'T', 20811, 1, 2, 2)",
        )
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO workout_session_exercises (sessionId, exerciseId, position, name, muscle, type, " +
                "targetRepsMin, targetRepsMax, targetSeconds, restSeconds, supersetWithNext) " +
                "VALUES (1, $id, 0, 'Meu', 'CHEST', 'LOAD_REPS', 8, 12, NULL, 90, 0)",
        )

        val vm = ExerciseEditorViewModel(exerciseId = id, repo = repo)
        withTimeout(5_000) { vm.state.first { it.loaded } }
        assertTrue(vm.state.value.hasHistory)

        vm.setType(ExerciseType.TIME)
        assertEquals(ExerciseType.LOAD_REPS, vm.state.value.type)
    }

    @Test
    fun edit_keepsMedia() = runBlocking {
        repo.ensureCatalog()
        val supino = repo.observeVisible().first().first { it.catalogKey == "supino_reto" }
        db.openHelper.writableDatabase.execSQL(
            "UPDATE exercises SET mediaKind = 'LINK', mediaValue = 'https://exemplo.test/v' WHERE id = ${supino.id}",
        )
        val vm = ExerciseEditorViewModel(exerciseId = supino.id, repo = repo)
        withTimeout(5_000) { vm.state.first { it.loaded } }
        vm.setName("Supino novo")
        var done = false
        vm.save { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }

        val updated = repo.get(supino.id)!!
        assertEquals("Supino novo", updated.name)
        assertEquals(ExerciseMediaKind.LINK, updated.mediaKind)
        assertEquals("https://exemplo.test/v", updated.mediaValue)
    }

    @Test
    fun delete_own_callsRepository() = runBlocking {
        val id = repo.create(
            ExerciseDraft("Meu", MuscleGroup.ABS, ExerciseType.BODYWEIGHT, null, 2_500, null),
        )
        val vm = ExerciseEditorViewModel(exerciseId = id, repo = repo)
        withTimeout(5_000) { vm.state.first { it.loaded } }

        var done = false
        vm.delete { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }

        assertNull(repo.get(id))
    }

    @Test
    fun hide_ready_closes() = runBlocking {
        repo.ensureCatalog()
        val supino = repo.observeVisible().first().first { it.catalogKey == "supino_reto" }
        val vm = ExerciseEditorViewModel(exerciseId = supino.id, repo = repo)
        withTimeout(5_000) { vm.state.first { it.loaded } }

        var done = false
        vm.toggleHidden { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }

        assertTrue(repo.get(supino.id)!!.archived)
    }

    @Test
    fun save_doubleTap_createsOne() = runBlocking {
        val vm = ExerciseEditorViewModel(exerciseId = null, prefillName = "Único", repo = repo)
        var doneCount = 0

        vm.save { doneCount++ }
        vm.save { doneCount++ }

        withTimeout(5_000) { while (doneCount == 0) kotlinx.coroutines.yield() }
        val own = repo.observeVisible().first().filter { !it.isReady }
        assertEquals(listOf("Único"), own.map { it.name })
    }

    @Test
    fun save_tapAfterDone_savesOnce() = runBlocking {
        val vm = ExerciseEditorViewModel(exerciseId = null, prefillName = "Único", repo = repo)
        var doneCount = 0

        vm.save { doneCount++ }
        withTimeout(5_000) { while (doneCount == 0) kotlinx.coroutines.yield() }
        vm.save { doneCount++ }
        kotlinx.coroutines.delay(500)

        assertEquals(1, doneCount)
        assertEquals(1, repo.observeVisible().first().count { !it.isReady })
    }

    @Test
    fun delete_tapAfterDone_closesOnce() = runBlocking {
        val id = repo.create(
            ExerciseDraft("Meu", MuscleGroup.ABS, ExerciseType.BODYWEIGHT, null, 2_500, null),
        )
        val vm = ExerciseEditorViewModel(exerciseId = id, repo = repo)
        withTimeout(5_000) { vm.state.first { it.loaded } }
        var doneCount = 0

        vm.delete { doneCount++ }
        withTimeout(5_000) { while (doneCount == 0) kotlinx.coroutines.yield() }
        vm.delete { doneCount++ }
        kotlinx.coroutines.delay(500)

        assertEquals(1, doneCount)
    }

    @Test
    fun hide_tapAfterDone_closesOnce() = runBlocking {
        repo.ensureCatalog()
        val supino = repo.observeVisible().first().first { it.catalogKey == "supino_reto" }
        val vm = ExerciseEditorViewModel(exerciseId = supino.id, repo = repo)
        withTimeout(5_000) { vm.state.first { it.loaded } }
        var doneCount = 0

        vm.toggleHidden { doneCount++ }
        withTimeout(5_000) { while (doneCount == 0) kotlinx.coroutines.yield() }
        vm.toggleHidden { doneCount++ }
        kotlinx.coroutines.delay(500)

        assertEquals(1, doneCount)
    }

    @Test
    fun typeRoundTrip_keepsEquipmentAndStep() = runBlocking {
        val vm = ExerciseEditorViewModel(exerciseId = null, repo = repo)
        vm.setEquipment(Equipment.DUMBBELL)

        vm.setType(ExerciseType.TIME)
        vm.setType(ExerciseType.LOAD_REPS)

        assertEquals(Equipment.DUMBBELL, vm.state.value.equipment)
        assertEquals(2_000, vm.state.value.loadStepGrams)
    }

    @Test
    fun unknownId_isReportedAsNotFound() = runBlocking {
        val vm = ExerciseEditorViewModel(exerciseId = 999_999, repo = repo)

        val state = withTimeout(5_000) { vm.state.first { it.loaded } }

        assertTrue(state.notFound)
    }

    // --- Task 4: Mídia e estado salvo ---

    private fun vmFor(
        exerciseId: Long? = null,
        prefillName: String? = null,
        store: WorkoutMediaStore = media,
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ) = ExerciseEditorViewModel(
        exerciseId = exerciseId,
        prefillName = prefillName,
        repo = repo,
        media = store,
        contentResolver = resolver,
        savedStateHandle = savedStateHandle,
    )

    private fun videoFile(size: Int = 256, content: Byte = 5): File =
        temp.newFile("vid_${System.nanoTime()}.mp4").apply {
            writeBytes(ByteArray(size) { content })
        }

    private fun seedExerciseWithMedia(kind: ExerciseMediaKind, fileBytes: Int = 200): Pair<Long, String> = runBlocking {
        val id = repo.create(
            ExerciseDraft("Supino", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
        )
        if (kind == ExerciseMediaKind.LINK) {
            repo.setMedia(id, ExerciseMediaKind.LINK, "https://exemplo.test/v")
            id to "https://exemplo.test/v"
        } else {
            val uri = if (kind == ExerciseMediaKind.VIDEO) {
                provider.add("seed.mp4", "video/mp4", videoFile(fileBytes))
            } else {
                val f = temp.newFile("seed_${System.nanoTime()}.jpg")
                val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.RGB_565)
                FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                bmp.recycle()
                provider.add("seed.jpg", "image/jpeg", f)
            }
            val staged = (media.stage(uri, resolver) as StageResult.Ready).media
            val name = media.commitExercise(staged, replacing = null) { fileName ->
                repo.setMedia(id, kind, fileName)
                fileName
            }
            id to name
        }
    }

    @Test
    fun leaveWithoutSaving_keepsOldMediaAndDeletesDraft() = runBlocking {
        val (id, oldFile) = seedExerciseWithMedia(ExerciseMediaKind.VIDEO)
        val vm = vmFor(exerciseId = id)
        withTimeout(5_000) { vm.state.first { it.loaded } }

        val newUri = provider.add("new.mp4", "video/mp4", videoFile(300, content = 9))
        vm.onMediaPicked(newUri)
        val withDraft = withTimeout(5_000) { vm.state.first { it.mediaDraft is MediaDraft.New } }
        val draftPath = (withDraft.mediaDraft as MediaDraft.New).staged.path
        assertTrue(File(draftPath).isFile)
        assertTrue(withDraft.dirty)

        var closed = false
        vm.discardChanges { closed = true }
        assertTrue(closed)
        assertFalse(File(draftPath).exists())
        assertTrue(media.exerciseFile(oldFile).isFile)
        assertEquals(oldFile, repo.get(id)!!.mediaValue)
    }

    @Test
    fun save_newVideo_replacesOld() = runBlocking {
        val (id, oldFile) = seedExerciseWithMedia(ExerciseMediaKind.VIDEO, fileBytes = 128)
        val vm = vmFor(exerciseId = id)
        withTimeout(5_000) { vm.state.first { it.loaded } }

        val newBytes = ByteArray(400) { 42 }
        val newFile = temp.newFile("new_vid.mp4").apply { writeBytes(newBytes) }
        vm.onMediaPicked(provider.add("new.mp4", "video/mp4", newFile))
        withTimeout(5_000) { vm.state.first { it.mediaDraft is MediaDraft.New } }

        var done = false
        vm.save { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }

        val updated = repo.get(id)!!
        assertEquals(ExerciseMediaKind.VIDEO, updated.mediaKind)
        val newName = requireNotNull(updated.mediaValue)
        assertFalse(media.exerciseFile(oldFile).exists())
        assertContentEquals(newBytes, media.exerciseFile(newName).readBytes())
    }

    @Test
    fun remove_thenSave_deletesFile() = runBlocking {
        val (id, oldFile) = seedExerciseWithMedia(ExerciseMediaKind.VIDEO)
        val vm = vmFor(exerciseId = id)
        withTimeout(5_000) { vm.state.first { it.loaded } }

        vm.removeMedia()
        assertEquals(MediaDraft.None, vm.state.value.mediaDraft)
        assertTrue(vm.state.value.dirty)
        assertTrue(media.exerciseFile(oldFile).isFile, "arquivo não pode sumir antes de salvar")

        var done = false
        vm.save { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }

        val updated = repo.get(id)!!
        assertNull(updated.mediaKind)
        assertNull(updated.mediaValue)
        assertFalse(media.exerciseFile(oldFile).exists())
    }

    @Test
    fun remove_thenLeave_keepsFile() = runBlocking {
        val (id, oldFile) = seedExerciseWithMedia(ExerciseMediaKind.VIDEO)
        val vm = vmFor(exerciseId = id)
        withTimeout(5_000) { vm.state.first { it.loaded } }

        vm.removeMedia()
        var closed = false
        vm.discardChanges { closed = true }

        assertTrue(closed)
        assertTrue(media.exerciseFile(oldFile).isFile)
        assertEquals(oldFile, repo.get(id)!!.mediaValue)
    }

    @Test
    fun newExercise_withMedia_savesBoth() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Supino inclinado")
        val bytes = ByteArray(350) { 3 }
        val raw = temp.newFile("inc.mp4").apply { writeBytes(bytes) }
        vm.onMediaPicked(provider.add("inc.mp4", "video/mp4", raw))
        withTimeout(5_000) { vm.state.first { it.mediaDraft is MediaDraft.New } }

        var done = false
        vm.save { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }

        val created = repo.observeVisible().first().single { !it.isReady }
        assertEquals("Supino inclinado", created.name)
        assertEquals(ExerciseMediaKind.VIDEO, created.mediaKind)
        assertContentEquals(bytes, media.exerciseFile(created.mediaValue!!).readBytes())
    }

    @Test
    fun save_quotaExceeded_keepsEverythingTyped(): Unit = runBlocking {
        val tinyStore = WorkoutMediaStore(
            filesDir = filesDir,
            cacheDir = cacheDir,
            maxVideoBytes = 10_000L,
            maxTotalBytes = 100L,
            hasVideoTrack = { true },
        )
        val vm = vmFor(exerciseId = null, prefillName = "Agachamento livre", store = tinyStore)
        vm.setNote("Descer controlado")
        vm.onMediaPicked(provider.add("v.mp4", "video/mp4", videoFile(250)))
        withTimeout(5_000) { vm.state.first { it.mediaDraft is MediaDraft.New } }

        var done = false
        vm.save { done = true }
        val errState = withTimeout(5_000) { vm.state.first { it.mediaErrorRes != null && !it.saving } }

        assertFalse(done)
        assertEquals(R.string.progress_photos_quota_exceeded, errState.mediaErrorRes)
        assertEquals("Agachamento livre", errState.name)
        assertEquals("Descer controlado", errState.note)
        assertIs<MediaDraft.New>(errState.mediaDraft)
    }

    @Test
    fun save_newExercise_quotaExceeded_retryDoesNotCreateDuplicate() = runBlocking {
        val tinyStore = WorkoutMediaStore(
            filesDir = filesDir,
            cacheDir = cacheDir,
            maxVideoBytes = 10_000L,
            maxTotalBytes = 100L,
            hasVideoTrack = { true },
        )
        val handle = SavedStateHandle()
        val vm = vmFor(exerciseId = null, prefillName = "Barra fixa", store = tinyStore, savedStateHandle = handle)
        vm.onMediaPicked(provider.add("v.mp4", "video/mp4", videoFile(250)))
        withTimeout(5_000) { vm.state.first { it.mediaDraft is MediaDraft.New } }

        var done = false
        vm.save { done = true }
        withTimeout(5_000) { vm.state.first { it.mediaErrorRes != null && !it.saving } }
        assertFalse(done)

        // Recria o ViewModel depois de o processo morrer e tenta salvar agora com mídia que cabe (link).
        val recreated = vmFor(exerciseId = null, store = tinyStore, savedStateHandle = SavedStateHandle(handle.keys().associateWith { handle.get<Any?>(it) }))
        withTimeout(5_000) { recreated.state.first { it.loaded } }
        recreated.openLinkDialog()
        recreated.setLinkInputText("youtube.com/watch?v=1")
        recreated.confirmLink()
        recreated.setName("Barra fixa editada")

        recreated.save { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }

        val own = repo.observeVisible().first().filter { !it.isReady }
        assertEquals(1, own.size)
        assertEquals("Barra fixa editada", own.single().name)
        assertEquals(ExerciseMediaKind.LINK, own.single().mediaKind)
    }

    @Test
    fun save_typeLocked_keepsOldMediaUntouched() = runBlocking {
        val (id, oldFile) = seedExerciseWithMedia(ExerciseMediaKind.VIDEO)
        db.openHelper.writableDatabase.execSQL("INSERT INTO workouts (name, sortOrder, createdAt) VALUES ('T', 0, 0)")
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO workout_sessions (workoutId, name, epochDay, startedAt, endedAt, lastActivityAt) " +
                "VALUES (1, 'T', 20811, 1, 2, 2)",
        )
        val vm2 = vmFor(exerciseId = id)
        withTimeout(5_000) { vm2.state.first { it.loaded } }
        vm2.setType(ExerciseType.TIME)
        vm2.removeMedia()
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO workout_session_exercises (sessionId, exerciseId, position, name, muscle, type, " +
                "targetRepsMin, targetRepsMax, targetSeconds, restSeconds, supersetWithNext) " +
                "VALUES (1, $id, 0, 'Supino', 'CHEST', 'LOAD_REPS', 8, 12, NULL, 90, 0)",
        )
        var done = false
        vm2.save { done = true }
        val err = withTimeout(5_000) { vm2.state.first { it.typeErrorRes != null && !it.saving } }
        assertFalse(done)
        assertEquals(R.string.exercise_type_locked_hint, err.typeErrorRes)
        assertTrue(media.exerciseFile(oldFile).isFile)
        assertEquals(oldFile, repo.get(id)!!.mediaValue)
    }

    @Test
    fun save_replaceFileWithLink_deletesOldFileAfterDbUpdate() = runBlocking {
        val (id, oldFile) = seedExerciseWithMedia(ExerciseMediaKind.VIDEO)
        val vm = vmFor(exerciseId = id)
        withTimeout(5_000) { vm.state.first { it.loaded } }

        vm.openLinkDialog()
        vm.setLinkInputText("youtu.be/abc")
        vm.confirmLink()
        var done = false
        vm.save { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }

        val updated = repo.get(id)!!
        assertEquals(ExerciseMediaKind.LINK, updated.mediaKind)
        assertEquals("https://youtu.be/abc", updated.mediaValue)
        assertFalse(media.exerciseFile(oldFile).exists())
    }

    @Test
    fun save_replaceLinkWithVideo_commitsCleanly() = runBlocking {
        val (id, _) = seedExerciseWithMedia(ExerciseMediaKind.LINK)
        val vm = vmFor(exerciseId = id)
        withTimeout(5_000) { vm.state.first { it.loaded } }

        vm.onMediaPicked(provider.add("v.mp4", "video/mp4", videoFile(220)))
        withTimeout(5_000) { vm.state.first { it.mediaDraft is MediaDraft.New } }
        var done = false
        vm.save { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }

        val updated = repo.get(id)!!
        assertEquals(ExerciseMediaKind.VIDEO, updated.mediaKind)
        assertTrue(media.exerciseFile(updated.mediaValue!!).isFile)
    }

    @Test
    fun videoTooLarge_showsMessage() = runBlocking {
        val (id, oldFile) = seedExerciseWithMedia(ExerciseMediaKind.VIDEO)
        val vm = vmFor(exerciseId = id)
        withTimeout(5_000) { vm.state.first { it.loaded } }

        val big = videoFile(size = 10_001)
        vm.onMediaPicked(provider.add("big.mp4", "video/mp4", big))
        val err = withTimeout(5_000) { vm.state.first { it.mediaErrorRes != null } }

        assertEquals(R.string.exercise_media_error_video_too_large, err.mediaErrorRes)
        assertEquals(MediaDraft.Saved(ExerciseMediaKind.VIDEO, oldFile), err.mediaDraft)
    }

    /** Leitura presa até [gate] abrir; depois entrega [payload] bytes e acaba. */
    private class GatedStream(private val gate: CountDownLatch, private val payload: Int) : InputStream() {
        @Volatile
        var closed = false
        private var sent = false

        override fun read(): Int {
            gate.await()
            if (sent) return -1
            sent = true
            return 7
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            gate.await()
            if (sent) return -1
            sent = true
            val n = minOf(len, payload)
            for (i in 0 until n) b[off + i] = 7
            return n
        }

        override fun close() {
            closed = true
        }
    }

    private fun gatedUri(name: String, gate: CountDownLatch, payload: Int): Pair<Uri, GatedStream> {
        val stream = GatedStream(gate, payload)
        val uri = provider.add(name, "video/mp4")
        shadowOf(resolver).registerInputStream(uri, stream)
        return uri to stream
    }

    @Test
    fun copying_blocksSaveAndCanBeCancelled() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Rosca")
        val gate = CountDownLatch(1)
        val (slowUri, _) = gatedUri("slow.mp4", gate, 100)
        vm.onMediaPicked(slowUri)
        withTimeout(5_000) { vm.state.first { it.copying } }

        var done = false
        vm.save { done = true }
        kotlinx.coroutines.delay(300)

        // Sem a trava o save correria: criaria o exercício e fecharia a tela.
        assertFalse(done)
        assertTrue(repo.observeVisible().first().none { it.name == "Rosca" })
        assertTrue(vm.state.value.copying)
        assertFalse(vm.state.value.saving)

        vm.cancelCopy()
        gate.countDown()
        val cancelledState = withTimeout(5_000) { vm.state.first { !it.copying } }
        assertEquals(MediaDraft.None, cancelledState.mediaDraft)
        withTimeout(5_000) {
            while (File(cacheDir, "media_draft").walk().any { it.isFile }) {
                kotlinx.coroutines.delay(20)
            }
        }
    }

    @Test
    fun copy_cancelledReadReturningLate_keepsSaveBlockedDuringNextCopy() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Rosca")
        val gateA = CountDownLatch(1)
        val gateB = CountDownLatch(1)
        val (uriA, streamA) = gatedUri("a.mp4", gateA, 150)
        val (uriB, _) = gatedUri("b.mp4", gateB, 220)

        vm.onMediaPicked(uriA)
        withTimeout(5_000) { vm.state.first { it.copying } }
        vm.cancelCopy()
        assertFalse(vm.state.value.copying)
        vm.onMediaPicked(uriB)
        assertTrue(vm.state.value.copying)

        // A leitura da primeira cópia volta tarde, já cancelada.
        gateA.countDown()
        withTimeout(5_000) { while (!streamA.closed) kotlinx.coroutines.delay(10) }
        kotlinx.coroutines.delay(300)
        assertTrue(vm.state.value.copying, "a cópia antiga liberou o Salvar durante a nova")

        var done = false
        vm.save { done = true }
        kotlinx.coroutines.delay(200)
        assertFalse(done)
        assertTrue(repo.observeVisible().first().none { it.name == "Rosca" })

        gateB.countDown()
        val finalState = withTimeout(5_000) { vm.state.first { it.mediaDraft is MediaDraft.New && !it.copying } }
        assertEquals(220L, File((finalState.mediaDraft as MediaDraft.New).staged.path).length())
        assertNull(finalState.mediaErrorRes)
    }

    @Test
    fun cancelCopy_keepsPreviousDraft() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Rosca")
        vm.onMediaPicked(provider.add("first.mp4", "video/mp4", videoFile(180)))
        val firstState = withTimeout(5_000) { vm.state.first { it.mediaDraft is MediaDraft.New } }
        val firstDraft = firstState.mediaDraft as MediaDraft.New

        val slowUri = provider.add("slow2.mp4", "video/mp4")
        shadowOf(resolver).registerInputStream(
            slowUri,
            object : InputStream() {
                override fun read(): Int {
                    Thread.sleep(50)
                    return 0
                }
            },
        )
        vm.onMediaPicked(slowUri)
        withTimeout(5_000) { vm.state.first { it.copying } }
        vm.cancelCopy()

        val afterCancel = withTimeout(5_000) { vm.state.first { !it.copying } }
        assertEquals(firstDraft, afterCancel.mediaDraft)
        assertTrue(File(firstDraft.staged.path).isFile)
    }

    @Test
    fun replaceNewDraftWithAnotherNew_discardsPreviousDraft() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Rosca")
        vm.onMediaPicked(provider.add("first.mp4", "video/mp4", videoFile(180)))
        val firstPath = (withTimeout(5_000) { vm.state.first { it.mediaDraft is MediaDraft.New } }.mediaDraft as MediaDraft.New).staged.path
        assertTrue(File(firstPath).isFile)

        vm.onMediaPicked(provider.add("second.mp4", "video/mp4", videoFile(220)))
        val secondPath = (withTimeout(5_000) {
            vm.state.first { (it.mediaDraft as? MediaDraft.New)?.staged?.path != firstPath }
        }.mediaDraft as MediaDraft.New).staged.path

        assertFalse(File(firstPath).exists())
        assertTrue(File(secondPath).isFile)
    }

    @Test
    fun link_withoutScheme_getsHttps() {
        assertEquals("https://youtube.com/watch?v=x", normalizeExerciseLink("youtube.com/watch?v=x"))
        assertEquals("https://youtu.be/abc", normalizeExerciseLink("  youtu.be/abc  "))
        assertEquals("https://Example.COM/Watch?v=x", normalizeExerciseLink("HTTPS://Example.COM/Watch?v=x"))
        assertEquals("http://example.com:8080/v", normalizeExerciseLink("http://example.com:8080/v"))
        assertEquals("https://example.com:8080/v", normalizeExerciseLink("example.com:8080/v"))
    }

    @Test
    fun link_otherScheme_isRefused() {
        assertNull(normalizeExerciseLink("javascript:alert(1)"))
        assertNull(normalizeExerciseLink("file:///etc/passwd"))
        assertNull(normalizeExerciseLink("intent://scan/#Intent;scheme=zxing;end"))
        assertNull(normalizeExerciseLink("http://banco.com@outro.com"))
        assertNull(normalizeExerciseLink("https://user:pass@example.com"))
        assertNull(normalizeExerciseLink("https://a b.com"))
        assertNull(normalizeExerciseLink("http://localhost"))
        assertNull(normalizeExerciseLink("   "))
    }

    @Test
    fun lostDraft_asksAgain() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Supino perdido")
        vm.setNote("Anotação digitada")
        vm.onMediaPicked(provider.add("v.mp4", "video/mp4", videoFile(200)))
        val withDraft = withTimeout(5_000) { vm.state.first { it.mediaDraft is MediaDraft.New } }
        val draftFile = File((withDraft.mediaDraft as MediaDraft.New).staged.path)
        assertTrue(draftFile.delete())

        var done = false
        vm.save { done = true }
        val err = withTimeout(5_000) { vm.state.first { it.mediaErrorRes != null && !it.saving } }

        assertFalse(done)
        assertEquals(R.string.exercise_media_error_lost_draft, err.mediaErrorRes)
        assertEquals("Supino perdido", err.name)
        assertEquals("Anotação digitada", err.note)
        assertTrue(repo.observeVisible().first().none { !it.isReady }, "não pode salvar pela metade")
    }

    @Test
    fun draft_survivesRecreationAfterCamera() = runBlocking {
        val handle = SavedStateHandle()
        val vm1 = vmFor(exerciseId = null, prefillName = "", savedStateHandle = handle)
        vm1.setName("Desenvolvimento")
        vm1.setNote("Cotovelos à frente")
        val cameraDir = File(cacheDir, "camera").apply { mkdirs() }
        val videoTemp = File(cameraDir, "cap.mp4")
        val uri = provider.add("cap.mp4", "video/mp4", videoTemp)
        vm1.prepareCapture(ExerciseMediaKind.VIDEO, videoTemp, uri)

        // Simula morte de processo enquanto a câmera gravava.
        videoTemp.writeBytes(ByteArray(320) { 11 })
        val restoredHandle = SavedStateHandle(handle.keys().associateWith { handle.get<Any?>(it) })
        val vm2 = vmFor(exerciseId = null, savedStateHandle = restoredHandle)
        vm2.onCaptureResult(success = true)

        val state = withTimeout(5_000) { vm2.state.first { it.mediaDraft is MediaDraft.New } }
        assertEquals("Desenvolvimento", state.name)
        assertEquals("Cotovelos à frente", state.note)
        assertEquals(ExerciseMediaKind.VIDEO, (state.mediaDraft as MediaDraft.New).staged.kind)
        assertFalse(videoTemp.exists())
        assertTrue(state.dirty)
    }

    @Test
    fun draft_andTypedFields_beatDbOnRecreationAndKeepDirty() = runBlocking {
        val (id, _) = seedExerciseWithMedia(ExerciseMediaKind.LINK)
        val handle = SavedStateHandle()
        val vm1 = vmFor(exerciseId = id, savedStateHandle = handle)
        withTimeout(5_000) { vm1.state.first { it.loaded } }

        vm1.setName("Supino alterado")
        vm1.setMuscle(MuscleGroup.SHOULDERS)
        vm1.setType(ExerciseType.BODYWEIGHT)
        vm1.stepLoadGrams(500)
        vm1.setNote("Nota nova")
        vm1.stepRestSeconds(30)
        vm1.openLinkDialog()
        vm1.setLinkInputText("youtu.be/draft")

        val restored = vmFor(
            exerciseId = id,
            savedStateHandle = SavedStateHandle(handle.keys().associateWith { handle.get<Any?>(it) }),
        )
        val state = withTimeout(5_000) { restored.state.first { it.loaded } }

        assertEquals("Supino alterado", state.name)
        assertEquals(MuscleGroup.SHOULDERS, state.muscle)
        assertEquals(ExerciseType.BODYWEIGHT, state.type)
        assertEquals(3_000, state.loadStepGrams)
        assertEquals("Nota nova", state.note)
        assertEquals(120, state.defaultRestSeconds)
        assertTrue(state.linkDialogOpen)
        assertEquals("youtu.be/draft", state.linkInputText)
        assertTrue(state.dirty)
    }

    @Test
    fun cameraResult_arrivesBeforeExerciseLoads_isKept() = runBlocking {
        val (id, _) = seedExerciseWithMedia(ExerciseMediaKind.LINK)
        val handle = SavedStateHandle()
        val videoTemp = File(cacheDir, "camera/early.mp4").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(210) { 4 }) }
        val uri = provider.add("early.mp4", "video/mp4", videoTemp)
        handle["pending_capture_path"] = videoTemp.absolutePath
        handle["pending_capture_kind"] = ExerciseMediaKind.VIDEO.name
        handle["pending_capture_uri"] = uri.toString()

        val vm = vmFor(exerciseId = id, savedStateHandle = handle)
        // Entrega antes do load terminar:
        vm.onCaptureResult(success = true)

        val state = withTimeout(5_000) { vm.state.first { it.loaded && it.mediaDraft is MediaDraft.New } }
        assertEquals(ExerciseMediaKind.VIDEO, (state.mediaDraft as MediaDraft.New).staged.kind)
        assertTrue(state.dirty)
    }

    @Test
    fun captureVideo_falseResultWithEmptyFile_showsNoMessageAndDeletesFile() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Supino")
        val videoTemp = File(cacheDir, "camera/empty.mp4").apply { parentFile!!.mkdirs(); createNewFile() }
        val uri = provider.add("empty.mp4", "video/mp4", videoTemp)
        vm.prepareCapture(ExerciseMediaKind.VIDEO, videoTemp, uri)

        vm.onCaptureResult(success = false)
        withTimeout(5_000) { while (videoTemp.exists()) kotlinx.coroutines.delay(10) }

        assertFalse(videoTemp.exists())
        assertNull(vm.state.value.mediaErrorRes)
        assertEquals(MediaDraft.None, vm.state.value.mediaDraft)
    }

    @Test
    fun captureVideo_falseResultWithNonEmptyFile_usesVideo() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Supino")
        val videoTemp = File(cacheDir, "camera/limit_stopped.mp4").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(260) { 8 })
        }
        val uri = provider.add("limit_stopped.mp4", "video/mp4", videoTemp)
        vm.prepareCapture(ExerciseMediaKind.VIDEO, videoTemp, uri)

        vm.onCaptureResult(success = false)
        val state = withTimeout(5_000) { vm.state.first { it.mediaDraft is MediaDraft.New } }

        assertEquals(ExerciseMediaKind.VIDEO, (state.mediaDraft as MediaDraft.New).staged.kind)
        assertFalse(videoTemp.exists())
        assertNull(state.mediaErrorRes)
    }

    @Test
    fun cameraVideo_mp4Extension_stagesAndDeletesCameraTemp() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Supino")
        val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
        val videoTemp = com.personalorganizer.ui.common.newCameraFile(context.cacheDir, extension = "mp4").apply {
            writeBytes(ByteArray(300) { 6 })
        }
        assertEquals("mp4", videoTemp.extension)
        assertEquals("camera", videoTemp.parentFile?.name)
        val uri = provider.add(videoTemp.name, "video/mp4", videoTemp)

        vm.prepareCapture(ExerciseMediaKind.VIDEO, videoTemp, uri)
        vm.onCaptureResult(success = true)
        val state = withTimeout(5_000) { vm.state.first { it.mediaDraft is MediaDraft.New } }

        assertEquals(ExerciseMediaKind.VIDEO, (state.mediaDraft as MediaDraft.New).staged.kind)
        assertFalse(videoTemp.exists())
    }

    @Test
    fun readyExercise_canAttachMedia() = runBlocking {
        repo.ensureCatalog()
        val supino = repo.observeVisible().first().first { it.catalogKey == "supino_reto" }
        val vm = vmFor(exerciseId = supino.id)
        withTimeout(5_000) { vm.state.first { it.loaded } }

        vm.onMediaPicked(provider.add("v.mp4", "video/mp4", videoFile(250)))
        withTimeout(5_000) { vm.state.first { it.mediaDraft is MediaDraft.New } }
        var done = false
        vm.save { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }

        val updated = repo.get(supino.id)!!
        assertEquals(ExerciseMediaKind.VIDEO, updated.mediaKind)
        assertTrue(media.exerciseFile(updated.mediaValue!!).isFile)
    }

    // --- Rodada de correção 1 ---

    /**
     * Faz o banco falhar na próxima gravação que casar com [condition]. Com [full], enche o banco de verdade:
     * o gatilho tenta gravar um bloco grande com o limite de páginas já no teto (SQLiteFullException).
     */
    private fun breakWrites(event: String, condition: String, full: Boolean) {
        val sql = db.openHelper.writableDatabase
        if (full) {
            sql.execSQL("CREATE TABLE fill_scratch (b BLOB)")
            sql.execSQL("INSERT INTO fill_scratch (b) VALUES (zeroblob(10))")
        }
        val action = if (full) {
            "INSERT INTO fill_scratch (b) VALUES (zeroblob(400000));"
        } else {
            "SELECT RAISE(ABORT, 'falha simulada');"
        }
        sql.execSQL("CREATE TRIGGER fail_write BEFORE $event ON exercises WHEN $condition BEGIN $action END")
        if (full) {
            val pages = sql.query("PRAGMA page_count").use { it.moveToFirst(); it.getLong(0) }
            sql.query("PRAGMA max_page_count = $pages").use { it.moveToFirst() }
        }
    }

    private fun expectedFailureRes(full: Boolean) =
        if (full) R.string.progress_photos_no_space else R.string.session_save_failed

    private suspend fun saveExpectingFailure(vm: ExerciseEditorViewModel): ExerciseEditorUiState {
        var done = false
        vm.save { done = true }
        val failed = withTimeout(5_000) { vm.state.first { it.mediaErrorRes != null && !it.saving } }
        assertFalse(done)
        return failed
    }

    private fun createFails(full: Boolean) = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Barra")
        vm.setNote("Pegada aberta")
        breakWrites("INSERT", "1", full)

        val failed = saveExpectingFailure(vm)

        assertEquals(expectedFailureRes(full), failed.mediaErrorRes)
        assertEquals("Barra", failed.name)
        assertEquals("Pegada aberta", failed.note)
        assertTrue(failed.loaded)
    }

    private fun updateFails(full: Boolean) = runBlocking {
        val id = repo.create(ExerciseDraft("Remo", MuscleGroup.BACK, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null))
        val vm = vmFor(exerciseId = id)
        withTimeout(5_000) { vm.state.first { it.loaded } }
        vm.setName("Remo curvado")
        breakWrites("UPDATE", "1", full)

        val failed = saveExpectingFailure(vm)

        assertEquals(expectedFailureRes(full), failed.mediaErrorRes)
        assertEquals("Remo curvado", failed.name)
    }

    private fun setMediaFails(full: Boolean) = runBlocking {
        val id = repo.create(ExerciseDraft("Remo", MuscleGroup.BACK, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null))
        val vm = vmFor(exerciseId = id)
        withTimeout(5_000) { vm.state.first { it.loaded } }
        vm.openLinkDialog()
        vm.setLinkInputText("https://exemplo.test/remo")
        vm.confirmLink()
        breakWrites("UPDATE", "NEW.mediaKind IS NOT OLD.mediaKind", full)

        val failed = saveExpectingFailure(vm)

        assertEquals(expectedFailureRes(full), failed.mediaErrorRes)
        assertEquals(MediaDraft.Link("https://exemplo.test/remo"), failed.mediaDraft)
        assertNull(repo.get(id)!!.mediaKind)
    }

    @Test
    fun save_create_databaseFull_keepsScreenAndShowsNoSpace() = createFails(full = true)

    @Test
    fun save_update_databaseFull_keepsScreenAndShowsNoSpace() = updateFails(full = true)

    @Test
    fun save_setMedia_databaseFull_keepsScreenAndShowsNoSpace() = setMediaFails(full = true)

    @Test
    fun save_create_otherDatabaseFailure_keepsScreenAndShowsNotSaved() = createFails(full = false)

    @Test
    fun save_update_otherDatabaseFailure_keepsScreenAndShowsNotSaved() = updateFails(full = false)

    @Test
    fun save_setMedia_otherDatabaseFailure_keepsScreenAndShowsNotSaved() = setMediaFails(full = false)

    @Test
    fun save_afterDatabaseFailure_canBeRetried() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Barra")
        breakWrites("INSERT", "1", full = false)
        saveExpectingFailure(vm)
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_write")

        var done = false
        vm.save { done = true }
        withTimeout(5_000) { while (!done) kotlinx.coroutines.yield() }

        assertEquals(1, repo.observeVisible().first().count { it.name == "Barra" })
    }

    private fun preparePhotoCapture(vm: ExerciseEditorViewModel, name: String, bytes: Int): File {
        val file = File(cacheDir, "camera/$name").apply {
            parentFile!!.mkdirs()
            if (bytes == 0) createNewFile() else writeBytes(ByteArray(bytes) { 3 })
        }
        vm.prepareCapture(ExerciseMediaKind.PHOTO, file, provider.add(name, "image/jpeg", file))
        return file
    }

    private fun prepareVideoCapture(vm: ExerciseEditorViewModel, name: String, bytes: Int): File {
        val file = File(cacheDir, "camera/$name").apply {
            parentFile!!.mkdirs()
            if (bytes == 0) createNewFile() else writeBytes(ByteArray(bytes) { 3 })
        }
        vm.prepareCapture(ExerciseMediaKind.VIDEO, file, provider.add(name, "video/mp4", file))
        return file
    }

    @Test
    fun captureVideo_trueResultWithEmptyFile_showsUnreadable() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Supino")
        val file = prepareVideoCapture(vm, "empty_true.mp4", bytes = 0)

        vm.onCaptureResult(success = true)
        withTimeout(5_000) { while (file.exists()) kotlinx.coroutines.delay(10) }

        assertEquals(R.string.exercise_media_error_unreadable, vm.state.value.mediaErrorRes)
        assertEquals(MediaDraft.None, vm.state.value.mediaDraft)
    }

    @Test
    fun captureVideo_trueResultWithMissingFile_showsUnreadable() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Supino")
        val file = prepareVideoCapture(vm, "gone_true.mp4", bytes = 10)
        file.delete()

        vm.onCaptureResult(success = true)

        assertEquals(R.string.exercise_media_error_unreadable, vm.state.value.mediaErrorRes)
    }

    @Test
    fun capturePhoto_trueResultWithEmptyFile_showsUnreadable() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Supino")
        val file = preparePhotoCapture(vm, "empty_true.jpg", bytes = 0)

        vm.onCaptureResult(success = true)
        withTimeout(5_000) { while (file.exists()) kotlinx.coroutines.delay(10) }

        assertEquals(R.string.exercise_media_error_unreadable, vm.state.value.mediaErrorRes)
        assertEquals(MediaDraft.None, vm.state.value.mediaDraft)
    }

    @Test
    fun capturePhoto_trueResultWithMissingFile_showsUnreadable() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Supino")
        val file = preparePhotoCapture(vm, "gone_true.jpg", bytes = 10)
        file.delete()

        vm.onCaptureResult(success = true)

        assertEquals(R.string.exercise_media_error_unreadable, vm.state.value.mediaErrorRes)
    }

    @Test
    fun capturePhoto_falseResultWithEmptyFile_staysSilent() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Supino")
        val file = preparePhotoCapture(vm, "empty_false.jpg", bytes = 0)

        vm.onCaptureResult(success = false)
        withTimeout(5_000) { while (file.exists()) kotlinx.coroutines.delay(10) }

        assertNull(vm.state.value.mediaErrorRes)
        assertEquals(MediaDraft.None, vm.state.value.mediaDraft)
    }

    @Test
    fun save_newExercise_mediaFailure_marksExerciseAsAlreadyCreated() = runBlocking {
        val tinyStore = WorkoutMediaStore(
            filesDir = filesDir,
            cacheDir = cacheDir,
            maxVideoBytes = 10_000L,
            maxTotalBytes = 100L,
            hasVideoTrack = { true },
        )
        val handle = SavedStateHandle()
        val vm = vmFor(exerciseId = null, prefillName = "Barra fixa", store = tinyStore, savedStateHandle = handle)
        assertFalse(vm.state.value.alreadyCreated)
        vm.onMediaPicked(provider.add("v.mp4", "video/mp4", videoFile(250)))
        withTimeout(5_000) { vm.state.first { it.mediaDraft is MediaDraft.New } }

        vm.save {}
        val failed = withTimeout(5_000) { vm.state.first { it.mediaErrorRes != null && !it.saving } }
        assertTrue(failed.alreadyCreated)

        val recreated = vmFor(
            exerciseId = null,
            store = tinyStore,
            savedStateHandle = SavedStateHandle(handle.keys().associateWith { handle.get<Any?>(it) }),
        )
        assertTrue(recreated.state.value.alreadyCreated)
    }

    @Test
    fun beginPick_secondTapBeforeTheResult_isRefused() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Rosca")
        assertTrue(vm.beginPick())
        assertFalse(vm.beginPick())

        vm.onPickCancelled()
        assertTrue(vm.beginPick())

        val gate = CountDownLatch(1)
        val (uri, _) = gatedUri("pick.mp4", gate, 100)
        vm.onMediaPicked(uri)
        withTimeout(5_000) { vm.state.first { it.copying } }
        assertFalse(vm.beginPick(), "não abre seletor durante a cópia")

        vm.cancelCopy()
        gate.countDown()
        assertTrue(vm.beginPick(), "a escolha anterior já foi entregue")
    }

    @Test
    fun pickVideo_diskFull_showsNoSpaceMessage() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Rosca")
        val uri = provider.add("full.mp4", "video/mp4")
        shadowOf(resolver).registerInputStream(
            uri,
            object : InputStream() {
                override fun read(): Int = throw IOException("No space left on device")
                override fun read(b: ByteArray, off: Int, len: Int): Int = throw IOException("No space left on device")
            },
        )

        vm.onMediaPicked(uri)
        val failed = withTimeout(5_000) { vm.state.first { !it.copying && it.mediaErrorRes != null } }

        assertEquals(R.string.progress_photos_no_space, failed.mediaErrorRes)
        assertEquals(MediaDraft.None, failed.mediaDraft)
    }

    @Test
    fun pickFile_unreadableType_showsUnreadableMessage() = runBlocking {
        val vm = vmFor(exerciseId = null, prefillName = "Rosca")

        vm.onMediaPicked(provider.add("x.bin", "application/octet-stream", videoFile(100)))
        val failed = withTimeout(5_000) { vm.state.first { !it.copying && it.mediaErrorRes != null } }

        assertEquals(R.string.exercise_media_error_unreadable, failed.mediaErrorRes)
        assertEquals(MediaDraft.None, failed.mediaDraft)
    }
}
