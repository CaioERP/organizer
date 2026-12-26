package com.personalorganizer.feature.training.body

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.media.StageResult
import com.personalorganizer.data.media.WorkoutMediaStore
import com.personalorganizer.data.repo.BodyRepository
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.testing.FakeMediaProvider
import com.personalorganizer.testing.waitForText
import com.personalorganizer.testing.waitUntilIdle
import com.personalorganizer.ui.lock.LockGate
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xhdpi")
class ProgressPhotosScreenTest {
    @get:Rule(order = 0)
    val cleanup = CloseAfterUiRule()

    @get:Rule(order = 1)
    val tempFolder = TemporaryFolder()

    @get:Rule(order = 2)
    val composeRule = createComposeRule()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.of(2026, 12, 24)
    private val dec18 = LocalDate.of(2026, 12, 18)
    private val dec12 = LocalDate.of(2026, 12, 12)
    private val context: Context by lazy { ApplicationProvider.getApplicationContext() }
    private lateinit var provider: FakeMediaProvider
    private var maxMediaBytes = 1024L * 1024 * 1024

    private val container: AppContainer by lazy {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(tempFolder.newFolder(), "photos_test.preferences_pb")
        var millis = LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant().toEpochMilli()
        val clock = object : Clock() {
            override fun getZone(): ZoneId = sp
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant() = java.time.Instant.ofEpochMilli(millis++)
        }
        val mediaRoot = tempFolder.newFolder("media_files")
        val mediaCache = tempFolder.newFolder("media_cache")
        val store = WorkoutMediaStore(mediaRoot, mediaCache, maxTotalBytes = maxMediaBytes)
        val repo = BodyRepository(db, store, clock)
        cleanup.onClose { scope.cancel() }
        cleanup.register(
            object : AppContainer(
                context = context,
                clock = clock,
                zone = { sp },
                db = db,
                dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }),
            ) {
                override val workoutMedia: WorkoutMediaStore = store
                override val body: BodyRepository = repo
            },
        )
    }

    private class TestActivityResultRegistry : ActivityResultRegistry() {
        var throwOnCamera = false
        var lastCameraLaunch: Pair<Int, Uri>? = null
        var lastGalleryRequestCode: Int? = null

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            when (contract) {
                is ActivityResultContracts.TakePicture -> {
                    if (throwOnCamera) throw ActivityNotFoundException("No camera")
                    lastCameraLaunch = requestCode to (input as Uri)
                }
                is ActivityResultContracts.PickMultipleVisualMedia -> {
                    lastGalleryRequestCode = requestCode
                }
            }
        }

        fun completeCamera(success: Boolean) {
            val (code, _) = requireNotNull(lastCameraLaunch)
            dispatchResult(code, success)
        }

        fun completeGallery(uris: List<Uri>) {
            val code = requireNotNull(lastGalleryRequestCode)
            dispatchResult(code, uris)
        }
    }

    private lateinit var registry: TestActivityResultRegistry
    private val registryOwner by lazy {
        object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry get() = registry
        }
    }

    @Before
    fun setUp() {
        provider = FakeMediaProvider.install()
        registry = TestActivityResultRegistry()
        File(context.cacheDir, "camera").deleteRecursively()
    }

    private fun jpegFile(name: String = "sample.jpg", color: Int = Color.BLUE): File {
        val file = File(tempFolder.newFolder("src_${System.nanoTime()}"), name)
        val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.RGB_565)
        bmp.eraseColor(color)
        FileOutputStream(file).use { check(bmp.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
        bmp.recycle()
        return file
    }

    private fun seedPhoto(day: LocalDate, color: Int = Color.BLUE): Long = runBlocking {
        val uri = provider.add("seed_${System.nanoTime()}.jpg", "image/jpeg", jpegFile(color = color))
        val staged = (container.workoutMedia.stage(uri, context.contentResolver) as StageResult.Ready).media
        container.body.addPhoto(day, staged)
        container.body.observePhotos().first().first { it.day == day }.id
    }

    private fun showScreen(
        onOpenPhoto: (Long) -> Unit = {},
        onCompare: (Long, Long) -> Unit = { _, _ -> },
        deletedPhotoId: () -> Long? = { null },
        onConsumeDeletedPhoto: () -> Unit = {},
        undoTimeoutMs: Long? = null,
    ) {
        composeRule.setContent {
            val baseA11y = LocalAccessibilityManager.current
            val a11y = if (undoTimeoutMs != null) {
                object : AccessibilityManager {
                    override fun calculateRecommendedTimeoutMillis(
                        originalTimeoutMillis: Long,
                        containsIcons: Boolean,
                        containsText: Boolean,
                        containsControls: Boolean,
                    ): Long = undoTimeoutMs
                }
            } else {
                baseA11y
            }
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides registryOwner,
                LocalAccessibilityManager provides a11y,
            ) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    ProgressPhotosScreen(
                        container = container,
                        onBack = {},
                        onOpenPhoto = onOpenPhoto,
                        onCompare = onCompare,
                        deletedPhotoId = deletedPhotoId(),
                        onConsumeDeletedPhoto = onConsumeDeletedPhoto,
                        cameraUriForFile = { Uri.fromFile(it) },
                    )
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun photos_groupedByDay() {
        seedPhoto(LocalDate.of(2025, 11, 5))
        seedPhoto(dec12)
        seedPhoto(dec18)
        seedPhoto(dec18)
        seedPhoto(dec18)
        seedPhoto(dec18)

        showScreen()
        composeRule.waitForText("18 de dezembro")

        val h18 = composeRule.onNodeWithText("18 de dezembro")
        val h12 = composeRule.onNodeWithText("12 de dezembro")
        h18.assert(isHeading())
        h12.assert(isHeading())
        assertTrue(h18.getBoundsInRoot().top < h12.getBoundsInRoot().top)

        // Pelo menos 3 células por linha em 360 dp, quadradas e com 8 dp entre elas.
        val first = composeRule.onNodeWithContentDescription("Foto de 18 de dezembro, 1 de 4").getBoundsInRoot()
        val second = composeRule.onNodeWithContentDescription("Foto de 18 de dezembro, 2 de 4").getBoundsInRoot()
        val third = composeRule.onNodeWithContentDescription("Foto de 18 de dezembro, 3 de 4").getBoundsInRoot()
        assertEquals(first.top, second.top)
        assertEquals(second.top, third.top)
        assertTrue(abs((first.right - first.left).value - (first.bottom - first.top).value) < 1f)
        assertTrue(abs((second.left - first.right).value - 8f) < 1f)

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("5 de novembro de 2025"))
        composeRule.onNodeWithText("5 de novembro de 2025").assertIsDisplayed().assert(isHeading())
    }

    @Test
    fun photos_cellDescription() {
        seedPhoto(dec12)
        seedPhoto(dec12)
        seedPhoto(dec12)

        showScreen()
        composeRule.waitForText("12 de dezembro")

        composeRule.onNodeWithContentDescription("Foto de 12 de dezembro, 1 de 3").assertExists()
        composeRule.onNodeWithContentDescription("Foto de 12 de dezembro, 2 de 3").assertExists()
        composeRule.onNodeWithContentDescription("Foto de 12 de dezembro, 3 de 3").assertExists()
    }

    @Test
    fun add_usesChosenDay() {
        showScreen()
        composeRule.waitForText("Adicionar fotos")

        composeRule.onNodeWithText("Adicionar fotos").performClick()
        composeRule.waitForText("Câmera")

        composeRule.onNodeWithText("Data").performClick()
        composeRule.onNode(hasText("December 18, 2026", substring = true) or hasContentDescription("December 18, 2026", substring = true))
            .performClick()
        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitForIdle()

        val uri = provider.add("picked.jpg", "image/jpeg", jpegFile())
        composeRule.onNodeWithText("Galeria").performClick()
        registry.completeGallery(listOf(uri))

        composeRule.waitForText("18 de dezembro")
        val photos = runBlocking { container.body.observePhotos().first() }
        assertEquals(1, photos.size)
        assertEquals(dec18, photos.single().day)
    }

    @Test
    fun add_secondOpen_resetsToToday() {
        showScreen()
        composeRule.waitForText("Adicionar fotos")

        // 1ª abertura: escolhe 18/12 e adiciona uma foto.
        composeRule.onNodeWithText("Adicionar fotos").performClick()
        composeRule.waitForText("Data")
        composeRule.onNodeWithText("Data").performClick()
        composeRule.onNode(hasText("December 18, 2026", substring = true) or hasContentDescription("December 18, 2026", substring = true))
            .performClick()
        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitForIdle()
        val firstUri = provider.add("first.jpg", "image/jpeg", jpegFile())
        composeRule.onNodeWithText("Galeria").performClick()
        registry.completeGallery(listOf(firstUri))
        composeRule.waitForText("18 de dezembro")

        // 2ª abertura: a folha precisa voltar para hoje (24/12).
        composeRule.onNodeWithText("Adicionar fotos").performClick()
        composeRule.waitForText("Hoje, 24 de dez")
        val secondUri = provider.add("second.jpg", "image/jpeg", jpegFile())
        composeRule.onNodeWithText("Galeria").performClick()
        registry.completeGallery(listOf(secondUri))

        composeRule.waitForText("24 de dezembro")
        val photos = runBlocking { container.body.observePhotos().first() }
        assertEquals(2, photos.size)
        assertEquals(setOf(today, dec18), photos.map { it.day }.toSet())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun add_partialFailure_saysHowMany() {
        showScreen()
        composeRule.waitForText("Adicionar fotos")

        composeRule.onNodeWithText("Adicionar fotos").performClick()
        composeRule.waitForText("Galeria")

        val good = provider.add("good.jpg", "image/jpeg", jpegFile())
        val bad1File = File(tempFolder.newFolder("bad1"), "bad1.jpg").apply { writeText("nao eh imagem") }
        val bad2File = File(tempFolder.newFolder("bad2"), "bad2.jpg").apply { writeText("tambem nao") }
        val bad1 = provider.add("bad1.jpg", "image/jpeg", bad1File)
        val bad2 = provider.add("bad2.jpg", "image/jpeg", bad2File)

        composeRule.onNodeWithText("Galeria").performClick()
        registry.completeGallery(listOf(good, bad1, bad2))

        composeRule.waitForText("2 fotos não puderam ser adicionadas")
        composeRule.waitForText("24 de dezembro")
        val photos = runBlocking { container.body.observePhotos().first() }
        assertEquals(1, photos.size)
    }

    @Test
    fun add_overQuota_showsMessage() {
        maxMediaBytes = 100L
        showScreen()
        composeRule.waitForText("Adicionar fotos")

        composeRule.onNodeWithText("Adicionar fotos").performClick()
        composeRule.waitForText("Galeria")

        val uri = provider.add("big.jpg", "image/jpeg", jpegFile())
        composeRule.onNodeWithText("Galeria").performClick()
        registry.completeGallery(listOf(uri))

        composeRule.waitForText("As fotos do treino chegaram a 1 GB. Apague algumas para adicionar outras.")
        val photos = runBlocking { container.body.observePhotos().first() }
        assertEquals(0, photos.size)
    }

    private fun noisyJpegFile(): File {
        val file = File(tempFolder.newFolder("noisy_${System.nanoTime()}"), "noisy.jpg")
        val bmp = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        val rng = java.util.Random(42)
        val pixels = IntArray(400 * 400) { rng.nextInt() or (0xFF shl 24) }
        bmp.setPixels(pixels, 0, 400, 0, 0, 400, 400)
        FileOutputStream(file).use { check(bmp.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
        bmp.recycle()
        return file
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun add_quotaExceededMidBatch_reportsCauseAndCount() {
        val small = jpegFile()
        val large1 = noisyJpegFile()
        val large2 = noisyJpegFile()
        // Cabe a primeira (~1 KB) e estoura na segunda (~40+ KB).
        maxMediaBytes = 5_000L
        showScreen()
        composeRule.waitForText("Adicionar fotos")

        composeRule.onNodeWithText("Adicionar fotos").performClick()
        composeRule.waitForText("Galeria")

        val u1 = provider.add("small.jpg", "image/jpeg", small)
        val u2 = provider.add("large1.jpg", "image/jpeg", large1)
        val u3 = provider.add("large2.jpg", "image/jpeg", large2)
        composeRule.onNodeWithText("Galeria").performClick()
        registry.completeGallery(listOf(u1, u2, u3))

        composeRule.waitForText(
            "As fotos do treino chegaram a 1 GB. Apague algumas para adicionar outras. 2 fotos não puderam ser adicionadas",
        )
        val photos = runBlocking { container.body.observePhotos().first() }
        assertEquals(1, photos.size)
    }

    @Test
    fun camera_cancel_deletesTemp() {
        showScreen()
        composeRule.waitForText("Adicionar fotos")

        composeRule.onNodeWithText("Adicionar fotos").performClick()
        composeRule.waitForText("Câmera")
        composeRule.onNodeWithText("Câmera").performClick()

        val (_, uri) = requireNotNull(registry.lastCameraLaunch)
        val tempFile = File(requireNotNull(uri.path))
        tempFile.writeBytes(byteArrayOf(1, 2, 3))
        val cameraDir = File(context.cacheDir, "camera")
        assertEquals(1, cameraDir.listFiles().orEmpty().size)

        registry.completeCamera(success = false)
        composeRule.waitForIdle()

        assertEquals(0, cameraDir.listFiles().orEmpty().size)
        assertTrue(runBlocking { container.body.observePhotos().first().isEmpty() })
    }

    @Test
    fun camera_absent_showsMessage() {
        registry.throwOnCamera = true
        showScreen()
        composeRule.waitForText("Adicionar fotos")

        composeRule.onNodeWithText("Adicionar fotos").performClick()
        composeRule.waitForText("Câmera")
        composeRule.onNodeWithText("Câmera").performClick()

        composeRule.waitForText("Nenhum app de câmera encontrado")
        assertEquals(0, File(context.cacheDir, "camera").listFiles().orEmpty().size)
    }

    @Test
    fun camera_survivesLockGateAndRotation() {
        val restoration = StateRestorationTester(composeRule)
        var covered by mutableStateOf(false)
        restoration.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    LockGate(covered = covered) {
                        ProgressPhotosScreen(
                            container = container,
                            onBack = {},
                            onOpenPhoto = {},
                            onCompare = { _, _ -> },
                            cameraUriForFile = { Uri.fromFile(it) },
                        )
                    }
                }
            }
        }
        composeRule.waitForText("Adicionar fotos")

        composeRule.onNodeWithText("Adicionar fotos").performClick()
        composeRule.waitForText("Data")
        composeRule.onNodeWithText("Data").performClick()
        composeRule.onNode(hasText("December 18, 2026", substring = true) or hasContentDescription("December 18, 2026", substring = true))
            .performClick()
        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Câmera").performClick()
        val (_, uri) = requireNotNull(registry.lastCameraLaunch)

        // App bloqueado (> 60s fora) e estado recriado antes de destravar.
        covered = true
        composeRule.waitForIdle()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("Fotos de progresso").assertDoesNotExist()

        File(requireNotNull(uri.path)).outputStream().use { out ->
            jpegFile().inputStream().use { it.copyTo(out) }
        }

        covered = false
        composeRule.waitForText("Fotos de progresso")
        registry.completeCamera(success = true)

        composeRule.waitForText("18 de dezembro")
        val photos = runBlocking { container.body.observePhotos().first() }
        assertEquals(1, photos.size)
        assertEquals(dec18, photos.single().day)
        assertEquals(0, File(context.cacheDir, "camera").listFiles().orEmpty().size)
    }

    @Test
    fun camera_resultDeliveredWhileCoveredByLock_savesAfterUnlock() {
        var covered by mutableStateOf(false)
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    LockGate(covered = covered) {
                        ProgressPhotosScreen(
                            container = container,
                            onBack = {},
                            onOpenPhoto = {},
                            onCompare = { _, _ -> },
                            cameraUriForFile = { Uri.fromFile(it) },
                        )
                    }
                }
            }
        }
        composeRule.waitForText("Adicionar fotos")

        composeRule.onNodeWithText("Adicionar fotos").performClick()
        composeRule.waitForText("Data")
        composeRule.onNodeWithText("Data").performClick()
        composeRule.onNode(hasText("December 18, 2026", substring = true) or hasContentDescription("December 18, 2026", substring = true))
            .performClick()
        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Câmera").performClick()
        val (_, uri) = requireNotNull(registry.lastCameraLaunch)

        // Bloqueio cobre o app antes de a câmera devolver o resultado.
        covered = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Fotos de progresso").assertDoesNotExist()

        File(requireNotNull(uri.path)).outputStream().use { out ->
            jpegFile().inputStream().use { it.copyTo(out) }
        }
        registry.completeCamera(success = true)
        composeRule.waitForIdle()

        // Destrava depois: a entrega pendente entra e salva na data escolhida.
        covered = false
        composeRule.waitForText("18 de dezembro")
        val photos = runBlocking { container.body.observePhotos().first() }
        assertEquals(1, photos.size)
        assertEquals(dec18, photos.single().day)
        assertEquals(0, File(context.cacheDir, "camera").listFiles().orEmpty().size)
    }

    @Test
    fun delete_undo_keepsFile() {
        val id = seedPhoto(dec18)
        val fileName = runBlocking { container.body.observePhotos().first().single().fileName }
        val file = container.workoutMedia.progressFile(fileName)
        assertTrue(file.isFile)

        var deletedId by mutableStateOf<Long?>(null)
        showScreen(
            deletedPhotoId = { deletedId },
            onConsumeDeletedPhoto = { deletedId = null },
            undoTimeoutMs = 2_000L,
        )
        composeRule.waitForText("18 de dezembro")

        deletedId = id
        composeRule.waitForText("Foto apagada")
        composeRule.onNodeWithContentDescription("Foto de 18 de dezembro, 1 de 1").assertDoesNotExist()
        assertTrue(file.isFile, "arquivo deve continuar no disco durante o Desfazer")

        composeRule.onNodeWithText("Desfazer").performClick()
        composeRule.waitForText("18 de dezembro")
        // Espera além do prazo de 2 s do Desfazer para garantir que o arquivo continua intacto.
        runBlocking { delay(2_300) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Foto de 18 de dezembro, 1 de 1").assertExists()
        assertTrue(file.isFile)
        assertEquals(1, runBlocking { container.body.observePhotos().first().size })
    }

    @Test
    fun delete_leavingScreen_removesFile() {
        val id = seedPhoto(dec18)
        val fileName = runBlocking { container.body.observePhotos().first().single().fileName }
        val file = container.workoutMedia.progressFile(fileName)
        assertTrue(file.isFile)

        var visible by mutableStateOf(true)
        var deletedId by mutableStateOf<Long?>(null)
        composeRule.setContent {
            val longUndo = object : AccessibilityManager {
                override fun calculateRecommendedTimeoutMillis(
                    originalTimeoutMillis: Long,
                    containsIcons: Boolean,
                    containsText: Boolean,
                    containsControls: Boolean,
                ): Long = 60_000L
            }
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides registryOwner,
                LocalAccessibilityManager provides longUndo,
            ) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    if (visible) {
                        ProgressPhotosScreen(
                            container = container,
                            onBack = {},
                            onOpenPhoto = {},
                            onCompare = { _, _ -> },
                            deletedPhotoId = deletedId,
                            onConsumeDeletedPhoto = { deletedId = null },
                        )
                    }
                }
            }
        }
        composeRule.waitForText("18 de dezembro")

        deletedId = id
        composeRule.waitForText("Foto apagada")
        assertTrue(file.isFile, "arquivo não pode sair antes do prazo (60 s) ou de sair da tela")

        visible = false
        composeRule.waitUntilIdle(timeoutMillis = 2_000) {
            !file.exists() && runBlocking { container.body.observePhotos().first().isEmpty() }
        }
    }

    @Test
    fun moveDay_regroups() {
        val id = seedPhoto(dec18)
        var openId by mutableStateOf<Long?>(id)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                if (openId != null) {
                    ProgressPhotoScreen(
                        photoId = openId!!,
                        container = container,
                        onBack = { openId = null },
                        onDeleted = { openId = null },
                    )
                } else {
                    ProgressPhotosScreen(
                        container = container,
                        onBack = {},
                        onOpenPhoto = { openId = it },
                        onCompare = { _, _ -> },
                    )
                }
            }
        }
        composeRule.waitForText("18 de dezembro")

        composeRule.onNodeWithContentDescription("Mais opções").performClick()
        composeRule.onNodeWithText("Mudar data").performClick()
        composeRule.onNode(hasText("December 12, 2026", substring = true) or hasContentDescription("December 12, 2026", substring = true))
            .performClick()
        composeRule.onNodeWithText("OK").performClick()

        composeRule.waitForText("12 de dezembro")
        composeRule.onNodeWithContentDescription("Voltar").performClick()

        composeRule.waitForText("12 de dezembro")
        composeRule.onNodeWithText("18 de dezembro").assertDoesNotExist()
        assertEquals(dec12, runBlocking { container.body.observePhotos().first().single().day })
    }

    @Test
    fun moveDay_failure_showsSnackbarAndDoesNotCrash() {
        val id = seedPhoto(dec18)
        container.db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_move BEFORE UPDATE ON progress_photos BEGIN SELECT RAISE(ABORT, 'falha'); END",
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ProgressPhotoScreen(
                    photoId = id,
                    container = container,
                    onBack = {},
                    onDeleted = {},
                )
            }
        }
        composeRule.waitForText("18 de dezembro")

        composeRule.onNodeWithContentDescription("Mais opções").performClick()
        composeRule.onNodeWithText("Mudar data").performClick()
        composeRule.onNode(hasText("December 12, 2026", substring = true) or hasContentDescription("December 12, 2026", substring = true))
            .performClick()
        composeRule.onNodeWithText("OK").performClick()

        composeRule.waitForText("Não foi possível salvar")
        assertEquals(dec18, runBlocking { container.body.observePhotos().first().single().day })
    }

    @Test
    fun compare_hiddenWithOnePhoto() {
        seedPhoto(dec18)
        showScreen()
        composeRule.waitForText("18 de dezembro")

        composeRule.onNodeWithText("Comparar").assertDoesNotExist()

        seedPhoto(dec12)
        composeRule.waitForText("Comparar")
    }

    @Test
    fun compare_thirdIsNotAdded() {
        seedPhoto(dec18)
        seedPhoto(dec18)
        seedPhoto(dec18)
        val compared = mutableListOf<Pair<Long, Long>>()
        showScreen(onCompare = { a, b -> compared += a to b })
        composeRule.waitForText("Comparar")

        composeRule.onNodeWithText("Comparar").performClick()
        composeRule.waitForText("0 de 2")

        val checkboxMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
        val c1 = composeRule.onNode(checkboxMatcher and hasContentDescription("Foto de 18 de dezembro, 1 de 3"))
        val c2 = composeRule.onNode(checkboxMatcher and hasContentDescription("Foto de 18 de dezembro, 2 de 3"))
        val c3 = composeRule.onNode(checkboxMatcher and hasContentDescription("Foto de 18 de dezembro, 3 de 3"))

        c1.performClick()
        composeRule.onNodeWithText("1 de 2").assertIsDisplayed()
        c1.assertIsOn()
        composeRule.onNode(hasText("Comparar") and hasClickAction()).assertIsNotEnabled()

        c2.performClick()
        composeRule.onNodeWithText("2 de 2").assertIsDisplayed()
        c2.assertIsOn()
        composeRule.onNode(hasText("Comparar") and hasClickAction()).assertIsEnabled()

        // Terceira não entra.
        c3.performClick()
        composeRule.onNodeWithText("2 de 2").assertIsDisplayed()
        c3.assertIsOff()

        // Voltar sai da seleção.
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitForText("Adicionar fotos")
        composeRule.onNodeWithText("1 de 2").assertDoesNotExist()
        assertTrue(compared.isEmpty())
    }

    @Test
    fun selection_survivesRotation() {
        seedPhoto(dec18)
        seedPhoto(dec12)
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    ProgressPhotosScreen(
                        container = container,
                        onBack = {},
                        onOpenPhoto = {},
                        onCompare = { _, _ -> },
                    )
                }
            }
        }
        composeRule.waitForText("Comparar")

        composeRule.onNodeWithText("Comparar").performClick()
        composeRule.waitForText("0 de 2")
        composeRule.onNodeWithContentDescription("Foto de 18 de dezembro, 1 de 1").performClick()
        composeRule.onNodeWithText("1 de 2").assertIsDisplayed()

        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForText("1 de 2")
        composeRule.onNodeWithContentDescription("Foto de 18 de dezembro, 1 de 1").assertIsOn()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun font2_at360dp_noClipping() {
        seedPhoto(dec18)
        seedPhoto(dec12)
        showScreen()
        composeRule.waitForText("18 de dezembro")

        listOf("Fotos de progresso", "Comparar", "18 de dezembro", "Adicionar fotos").forEach { assertFits(it) }
        composeRule.onNodeWithText("0 MB de 1 GB usados por fotos do treino").assertExists()
        val button = composeRule.onNodeWithText("Adicionar fotos").getBoundsInRoot()
        assertTrue(button.bottom - button.top >= 56.dp, "botão de 56 dp: ${button.bottom - button.top}")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun missingCell_inGrid_atFont2_showsOnlyIconAndAccessibleDescription() {
        seedPhoto(dec18)
        val fileName = runBlocking { container.body.observePhotos().first().single().fileName }
        assertTrue(container.workoutMedia.progressFile(fileName).delete())

        showScreen()
        composeRule.waitForText("18 de dezembro")

        // A célula da grade mostra só o ícone; a mensagem não pode ficar visível nem cortar.
        composeRule.onNodeWithText("Esta foto não está neste aparelho").assertDoesNotExist()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithContentDescription(
                "Foto de 18 de dezembro, 1 de 1, Esta foto não está neste aparelho",
            ).fetchSemanticsNodes().isNotEmpty()
        }
        listOf("Fotos de progresso", "18 de dezembro", "Adicionar fotos").forEach { assertFits(it) }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun addSheet_font2_at360dp_noClipping() {
        showScreen()
        composeRule.waitForText("Adicionar fotos")
        composeRule.onNodeWithText("Adicionar fotos").performClick()
        composeRule.waitForText("Câmera")

        listOf("Adicionar fotos", "Data", "Hoje, 24 de dez", "Câmera", "Galeria").forEach { text ->
            val nodes = composeRule.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes()
            val node = if (nodes.size > 1) {
                composeRule.onAllNodes(hasText(text), useUnmergedTree = true)[1]
            } else {
                composeRule.onNodeWithText(text, useUnmergedTree = true)
            }
            node.performScrollTo().assertIsDisplayed()
            val bounds = node.getBoundsInRoot()
            assertTrue(bounds.left >= 0.dp && bounds.right <= 360.dp, "$text fora da tela: $bounds")
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertFalse(layout.didOverflowHeight, "$text cortado na altura")
            assertFalse((0 until layout.lineCount).any(layout::isLineEllipsized), "$text com reticências")
        }
    }

    private fun assertFits(text: String) {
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

    @Test
    fun add_moreThanTenPhotos_importsFirstTenAndShowsNotice() {
        showScreen()
        composeRule.waitForText("Adicionar fotos")
        composeRule.onNodeWithText("Adicionar fotos").performClick()
        composeRule.waitForText("Galeria")

        val uris = (1..12).map { idx -> provider.add("p$idx.jpg", "image/jpeg", jpegFile(name = "p$idx.jpg")) }
        composeRule.onNodeWithText("Galeria").performClick()
        registry.completeGallery(uris)

        composeRule.waitForText("Só as 10 primeiras fotos foram adicionadas")
        assertEquals(10, runBlocking { container.body.observePhotos().first() }.size)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun add_moreThanTenPhotos_withFailure_alsoTellsTheLimit() {
        showScreen()
        composeRule.waitForText("Adicionar fotos")
        composeRule.onNodeWithText("Adicionar fotos").performClick()
        composeRule.waitForText("Galeria")

        val broken = File(context.cacheDir, "quebrada.jpg").apply { writeText("isto não é uma imagem") }
        val uris = listOf(provider.add("quebrada.jpg", "image/jpeg", broken)) +
            (1..11).map { idx -> provider.add("p$idx.jpg", "image/jpeg", jpegFile(name = "p$idx.jpg")) }
        composeRule.onNodeWithText("Galeria").performClick()
        registry.completeGallery(uris)

        composeRule.waitForText("1 foto não pôde ser adicionada. Só entram 10 fotos por vez.")
        assertEquals(9, runBlocking { container.body.observePhotos().first() }.size)
    }

    @Test
    fun camera_successWithoutFile_showsPhotoError() {
        showScreen()
        composeRule.waitForText("Adicionar fotos")
        composeRule.onNodeWithText("Adicionar fotos").performClick()
        composeRule.waitForText("Câmera")
        composeRule.onNodeWithText("Câmera").performClick()

        val (_, uri) = requireNotNull(registry.lastCameraLaunch)
        val file = File(requireNotNull(uri.path))
        file.delete()
        assertFalse(file.exists())

        registry.completeCamera(success = true)
        composeRule.waitForText("1 foto não pôde ser adicionada")
        assertTrue(runBlocking { container.body.observePhotos().first().isEmpty() })
    }
}
