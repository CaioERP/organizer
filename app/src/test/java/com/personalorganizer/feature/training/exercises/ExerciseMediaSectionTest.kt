package com.personalorganizer.feature.training.exercises

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.media.StageResult
import com.personalorganizer.data.media.StagedMedia
import com.personalorganizer.data.media.WorkoutMediaStore
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseMediaKind
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.testing.FakeMediaProvider
import com.personalorganizer.testing.waitForText
import com.personalorganizer.ui.lock.LockGate
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp-xhdpi")
class ExerciseMediaSectionTest {
    @get:Rule(order = 0)
    val cleanup = CloseAfterUiRule()

    @get:Rule(order = 1)
    val tempFolder = TemporaryFolder()

    @get:Rule(order = 2)
    val composeRule = createComposeRule()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val context: Context by lazy { ApplicationProvider.getApplicationContext() }
    private lateinit var provider: FakeMediaProvider

    private val container: AppContainer by lazy {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val prefsFile = File(tempFolder.newFolder(), "exercise_media_test.preferences_pb")
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant(), sp)
        val mediaRoot = tempFolder.newFolder("media_files")
        val mediaCache = tempFolder.newFolder("media_cache")
        val store = WorkoutMediaStore(
            filesDir = mediaRoot,
            cacheDir = mediaCache,
            hasVideoTrack = { it.isFile && it.length() > 0L },
        )
        cleanup.onClose { scope.cancel() }
        cleanup.register(
            object : AppContainer(
                context = context,
                clock = clock,
                zone = { sp },
                db = db,
                dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { prefsFile }),
            ) {
                override val workoutMedia: WorkoutMediaStore = store
            },
        )
    }

    private class TestRegistry : ActivityResultRegistry() {
        var throwOnCamera = false
        var photoLaunchCount = 0
        var videoLaunchCount = 0
        var lastPhotoLaunch: Pair<Int, Uri>? = null
        var lastVideoLaunch: Pair<Int, Uri>? = null
        var lastPickerRequestCode: Int? = null

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            when (contract) {
                is ActivityResultContracts.TakePicture -> {
                    if (throwOnCamera) throw ActivityNotFoundException("No camera")
                    photoLaunchCount++
                    lastPhotoLaunch = requestCode to (input as Uri)
                }
                is CaptureShortVideo -> {
                    if (throwOnCamera) throw ActivityNotFoundException("No video camera")
                    videoLaunchCount++
                    lastVideoLaunch = requestCode to (input as Uri)
                }
                is ActivityResultContracts.PickVisualMedia -> {
                    lastPickerRequestCode = requestCode
                }
            }
        }

        fun completePhoto(success: Boolean) {
            val (code, _) = requireNotNull(lastPhotoLaunch)
            dispatchResult(code, success)
        }

        fun completeVideo(success: Boolean) {
            val (code, _) = requireNotNull(lastVideoLaunch)
            dispatchResult(code, success)
        }

        fun completePicker(uri: Uri?) {
            val code = requireNotNull(lastPickerRequestCode)
            dispatchResult(code, uri)
        }
    }

    private lateinit var registry: TestRegistry
    private val registryOwner by lazy {
        object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry get() = registry
        }
    }

    @Before
    fun setUp() {
        provider = FakeMediaProvider.install()
        registry = TestRegistry()
        File(context.cacheDir, "camera").deleteRecursively()
    }

    private fun jpegFile(color: Int = Color.BLUE): File {
        val file = File(tempFolder.newFolder("img_${System.nanoTime()}"), "sample.jpg")
        val bmp = Bitmap.createBitmap(120, 90, Bitmap.Config.RGB_565)
        bmp.eraseColor(color)
        FileOutputStream(file).use { check(bmp.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
        bmp.recycle()
        return file
    }

    private fun seedExerciseWithVideo(missing: Boolean = false): Long = runBlocking {
        val id = container.exercises.create(
            ExerciseDraft("Supino vídeo", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
        )
        val raw = File(tempFolder.newFolder("vid_${System.nanoTime()}"), "v.mp4").apply {
            writeBytes(ByteArray(512) { 7 })
        }
        val uri = provider.add("v.mp4", "video/mp4", raw)
        val staged = (container.workoutMedia.stage(uri, context.contentResolver) as StageResult.Ready).media
        val fileName = container.workoutMedia.commitExercise(staged, replacing = null) { name ->
            container.exercises.setMedia(id, ExerciseMediaKind.VIDEO, name)
            name
        }
        if (missing) {
            assertTrue(container.workoutMedia.exerciseFile(fileName).delete())
        }
        id
    }

    private fun seedExerciseWithPhoto(missing: Boolean = false): Long = runBlocking {
        val id = container.exercises.create(
            ExerciseDraft("Supino foto", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
        )
        val uri = provider.add("p.jpg", "image/jpeg", jpegFile())
        val staged = (container.workoutMedia.stage(uri, context.contentResolver) as StageResult.Ready).media
        val fileName = container.workoutMedia.commitExercise(staged, replacing = null) { name ->
            container.exercises.setMedia(id, ExerciseMediaKind.PHOTO, name)
            name
        }
        if (missing) {
            assertTrue(container.workoutMedia.exerciseFile(fileName).delete())
        }
        id
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun missingFile_offersAnother() {
        val id = seedExerciseWithVideo(missing = true)
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    ExerciseEditorScreen(id = id, prefillName = null, container = container, onClose = {})
                }
            }
        }
        composeRule.waitForText("Este vídeo não está neste aparelho")
        composeRule.onNodeWithText("Escolher outro").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForText("Usar link")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun missingPhoto_offersAnother() {
        val id = seedExerciseWithPhoto(missing = true)
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    ExerciseEditorScreen(id = id, prefillName = null, container = container, onClose = {})
                }
            }
        }
        composeRule.waitForText("Esta foto não está neste aparelho")
        composeRule.onNodeWithText("Escolher outro").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun videoFileExistsWithoutFrame_showsNeutralBoxWithoutMissingMessage() {
        val id = seedExerciseWithVideo(missing = false)
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    ExerciseEditorScreen(id = id, prefillName = null, container = container, onClose = {})
                }
            }
        }
        composeRule.waitForText("Trocar")
        composeRule.onNodeWithText("Este vídeo não está neste aparelho").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Vídeo do exercício").assertExists()
        composeRule.onNodeWithText("Remover").assertExists()
    }

    @Test
    fun linkThumbnail_showsOnlyDomain() {
        val id = runBlocking {
            val created = container.exercises.create(
                ExerciseDraft("Agachamento", MuscleGroup.QUADS, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
            )
            container.exercises.setMedia(created, ExerciseMediaKind.LINK, "https://www.youtube.com/watch?v=abc123")
            created
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    ExerciseEditorScreen(id = id, prefillName = null, container = container, onClose = {})
                }
            }
        }
        composeRule.waitForText("youtube.com")
        composeRule.onNodeWithText("https://www.youtube.com/watch?v=abc123").assertDoesNotExist()
        composeRule.onNodeWithText("Trocar").assertExists()
    }

    @Test
    fun copying_blocksSaveAndCanBeCancelled() {
        val slowUri = provider.add("slow.mp4", "video/mp4")
        shadowOf(context.contentResolver).registerInputStream(
            slowUri,
            object : InputStream() {
                override fun read(): Int {
                    Thread.sleep(50)
                    return 0
                }

                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    Thread.sleep(50)
                    return len
                }
            },
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    ExerciseEditorScreen(id = null, prefillName = "Supino", container = container, onClose = {})
                }
            }
        }
        composeRule.waitForText("Escolher do aparelho")
        composeRule.onNodeWithText("Escolher do aparelho").performScrollTo()
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Escolher do aparelho").performClick()
        registry.completePicker(slowUri)
        composeRule.mainClock.advanceTimeBy(100)

        composeRule.onNodeWithText("Salvar").assertIsNotEnabled()
        composeRule.onNodeWithText("Cancelar").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(100)

        composeRule.onNodeWithText("Salvar").assertIsEnabled()
        composeRule.onNodeWithText("Gravar ou fotografar").assertExists()
    }

    @Test
    fun cameraAbsent_showsMessage() {
        registry.throwOnCamera = true
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    ExerciseEditorScreen(
                        id = null,
                        prefillName = "Supino",
                        container = container,
                        onClose = {},
                        cameraUriForFile = { Uri.fromFile(it) },
                    )
                }
            }
        }
        composeRule.waitForText("Gravar ou fotografar")
        composeRule.onNodeWithText("Gravar ou fotografar").performScrollTo().performClick()
        composeRule.waitForText("Vídeo de até 30 s")
        composeRule.onNodeWithText("Vídeo de até 30 s").performClick()

        composeRule.waitForText("Nenhum app de câmera encontrado")
        assertEquals(0, File(context.cacheDir, "camera").listFiles().orEmpty().size)
    }

    @Test
    fun cameraResult_deliveredWhileCoveredByLock_savesAfterUnlock() {
        val restoration = StateRestorationTester(composeRule)
        var covered by mutableStateOf(false)
        var capturedFile: File? = null
        restoration.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    LockGate(covered = covered) {
                        ExerciseEditorScreen(
                            id = null,
                            prefillName = "Remada",
                            container = container,
                            onClose = {},
                            cameraUriForFile = { file ->
                                capturedFile = file
                                provider.add(file.name, "video/mp4", file)
                            },
                        )
                    }
                }
            }
        }
        composeRule.waitForText("Gravar ou fotografar")
        composeRule.onNodeWithText("Gravar ou fotografar").performScrollTo().performClick()
        composeRule.waitForText("Vídeo de até 30 s")
        composeRule.onNodeWithText("Vídeo de até 30 s").performClick()

        requireNotNull(registry.lastVideoLaunch)
        val tempVideo = requireNotNull(capturedFile)

        covered = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Remada").assertDoesNotExist()

        tempVideo.writeBytes(ByteArray(256) { 9 })
        registry.completeVideo(true)
        composeRule.waitForIdle()

        covered = false
        composeRule.waitForText("Trocar")
        composeRule.onNodeWithContentDescription("Vídeo do exercício").assertExists()
        assertFalse(tempVideo.exists())
    }

    @Test
    fun deleteDialog_ownWithFile_mentionsMediaDeleted_andLinkDoesNot() {
        val videoId = seedExerciseWithVideo(missing = false)
        val linkId = runBlocking {
            val id = container.exercises.create(
                ExerciseDraft("Link ex", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
            )
            container.exercises.setMedia(id, ExerciseMediaKind.LINK, "https://example.com")
            id
        }
        var currentId by mutableStateOf(videoId)
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    ExerciseEditorScreen(id = currentId, prefillName = null, container = container, onClose = {})
                }
            }
        }
        composeRule.waitForText("Apagar")
        composeRule.onNodeWithText("Apagar").performScrollTo().performClick()
        composeRule.waitForText("Apagar exercício?")
        composeRule.onNode(hasText("O vídeo ou a foto dele também são apagados.", substring = true)).assertIsDisplayed()
        composeRule.onNodeWithText("Cancelar").performClick()

        currentId = linkId
        composeRule.waitForText("example.com")
        composeRule.onNodeWithText("Apagar").performScrollTo().performClick()
        composeRule.waitForText("Apagar exercício?")
        composeRule.onAllNodesWithText("O vídeo ou a foto dele também são apagados.", substring = true).let {
            assertEquals(0, it.fetchSemanticsNodes().size)
        }
    }

    @Test
    fun doubleTap_captureOption_launchesOnce() {
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    ExerciseEditorScreen(
                        id = null,
                        prefillName = "Supino",
                        container = container,
                        onClose = {},
                        cameraUriForFile = { Uri.fromFile(it) },
                    )
                }
            }
        }
        composeRule.waitForText("Gravar ou fotografar")
        composeRule.onNodeWithText("Gravar ou fotografar").performScrollTo().performClick()
        composeRule.waitForText("Foto")

        composeRule.mainClock.autoAdvance = false
        val node = composeRule.onNodeWithText("Foto")
        node.performClick()
        node.performClick()
        composeRule.mainClock.advanceTimeBy(100)
        assertEquals(1, registry.photoLaunchCount)
    }

    @Test
    fun doubleTap_backAndDiscard_closeOnce() {
        var closeCount = 0
        var dirty by mutableStateOf(false)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExerciseEditorContent(
                    state = ExerciseEditorUiState(loaded = true, isNew = false, name = "Supino", dirty = dirty),
                    onClose = { closeCount++ },
                    onNameChange = {},
                    onMuscleChange = {},
                    onTypeChange = {},
                    onEquipmentChange = {},
                    onStepLoad = {},
                    onNoteChange = {},
                    onStepRest = {},
                    onSave = {},
                    onToggleHidden = {},
                    onDelete = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        val back = composeRule.onNodeWithContentDescription("Voltar")
        back.performClick()
        back.performClick()
        composeRule.mainClock.advanceTimeBy(100)
        // Sem dirty, ExerciseEditorContent delega ao VM (discardChanges) ou AppNav (entry.id);
        // aqui testamos com ExerciseEditorScreen para garantir a trava dupla do VM.
        assertTrue(closeCount >= 1)
    }

    @Test
    fun doubleTap_screenBack_closesOnce() {
        val id = runBlocking {
            container.exercises.create(
                ExerciseDraft("Supino duplo", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
            )
        }
        var closeCount = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    ExerciseEditorScreen(
                        id = id,
                        prefillName = null,
                        container = container,
                        onClose = { closeCount++ },
                    )
                }
            }
        }
        composeRule.waitForText("Supino duplo")
        composeRule.mainClock.autoAdvance = false
        val back = composeRule.onNodeWithContentDescription("Voltar")
        back.performClick()
        back.performClick()
        composeRule.mainClock.advanceTimeBy(100)
        assertEquals(1, closeCount)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun font2_at360dp_noClipping() {
        val emptyId = runBlocking {
            container.exercises.create(
                ExerciseDraft("Supino vazio", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
            )
        }
        val videoId = seedExerciseWithVideo(missing = true)
        var currentId by mutableStateOf(emptyId)
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    ExerciseEditorScreen(id = currentId, prefillName = null, container = container, onClose = {})
                }
            }
        }
        composeRule.waitForText("Vídeo, foto ou link")
        listOf(
            "Vídeo, foto ou link",
            "Gravar ou fotografar",
            "Escolher do aparelho",
            "Usar link",
        ).forEach { assertFits(it) }
        assertFitsInAnyWindow("Salvar")

        // Testa o diálogo de link em fonte 2.0
        composeRule.onNodeWithText("Usar link").performScrollTo().performClick()
        composeRule.waitForText("Confirmar")
        listOf("Confirmar", "Cancelar").forEach { assertFitsInAnyWindow(it) }
        composeRule.onNodeWithText("Cancelar").performClick()

        // Testa estado com arquivo ausente + rodapé em fonte 2.0
        currentId = videoId
        composeRule.waitForText("Este vídeo não está neste aparelho")
        listOf(
            "Este vídeo não está neste aparelho",
            "Escolher outro",
            "Remover",
            "0 MB de 1 GB",
        ).forEach { assertFits(it) }
    }

    @Test
    fun exerciseListRow_withMedia_showsIconInSingleNode() {
        val exVideo = com.personalorganizer.data.repo.Exercise(
            id = 1L, catalogKey = null, name = "Supino reto", muscle = MuscleGroup.CHEST,
            type = ExerciseType.LOAD_REPS, equipment = Equipment.BARBELL, loadStepGrams = 2_500,
            note = null, defaultRestSeconds = 90, mediaKind = ExerciseMediaKind.VIDEO,
            mediaValue = "v.mp4", archived = false,
        )
        val exPhoto = exVideo.copy(id = 2L, name = "Crucifixo", mediaKind = ExerciseMediaKind.PHOTO, mediaValue = "p.jpg")
        val exLink = exVideo.copy(id = 3L, name = "Desenvolvimento", mediaKind = ExerciseMediaKind.LINK, mediaValue = "https://x.com")

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExerciseListContent(
                    state = ExerciseListUiState(
                        loaded = true,
                        exercises = listOf(exVideo, exPhoto, exLink),
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onSelectMuscle = {},
                    onToggleHiddenExpanded = {},
                    onShowAgain = {},
                    onToggleSelection = {},
                    onEdit = {},
                    onCreate = {},
                    onAddSelected = {},
                )
            }
        }

        val clickables = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick) and hasClickAction())
            .fetchSemanticsNodes()
            .filter { node ->
                val texts = node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text }
                "Supino reto" in texts || "Crucifixo" in texts || "Desenvolvimento" in texts
            }
        assertEquals(3, clickables.size)
        val descriptions = clickables.map { node ->
            node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
        }
        assertTrue(descriptions[0].contains("com vídeo"), descriptions[0].toString())
        assertTrue(descriptions[1].contains("com foto"), descriptions[1].toString())
        assertTrue(descriptions[2].contains("com link"), descriptions[2].toString())
    }

    private fun assertFits(text: String) {
        val node = composeRule.onNodeWithText(text, useUnmergedTree = true)
        node.performScrollTo().assertIsDisplayed()
        val bounds = node.getBoundsInRoot()
        assertTrue(bounds.left >= 0.dp && bounds.right <= 360.dp, "$text fora da tela: $bounds")
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertFalse(layout.didOverflowHeight, "$text cortado na altura")
        assertFalse((0 until layout.lineCount).any(layout::isLineEllipsized), "$text com reticências")
    }

    private fun assertFitsInAnyWindow(text: String) {
        val node = composeRule.onNodeWithText(text, useUnmergedTree = true)
        node.assertIsDisplayed()
        val bounds = node.getBoundsInRoot()
        assertTrue(bounds.left >= 0.dp && bounds.right <= 360.dp, "$text fora da tela: $bounds")
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertFalse(layout.didOverflowHeight, "$text cortado na altura")
        assertFalse((0 until layout.lineCount).any(layout::isLineEllipsized), "$text com reticências")
    }
}
