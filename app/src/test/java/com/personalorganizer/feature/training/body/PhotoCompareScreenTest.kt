package com.personalorganizer.feature.training.body

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.media.StageResult
import com.personalorganizer.data.media.WorkoutMediaStore
import com.personalorganizer.data.repo.BodyRepository
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.feature.brain.notes.PhotoViewerScreen
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.testing.FakeMediaProvider
import com.personalorganizer.testing.waitForText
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xhdpi")
class PhotoCompareScreenTest {
    @get:Rule(order = 0)
    val cleanup = CloseAfterUiRule()

    @get:Rule(order = 1)
    val tempFolder = TemporaryFolder()

    @get:Rule(order = 2)
    val composeRule = createComposeRule()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private var clockMillis = LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant().toEpochMilli()
    private val context: Context by lazy { ApplicationProvider.getApplicationContext() }
    private lateinit var provider: FakeMediaProvider

    private val container: AppContainer by lazy {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(tempFolder.newFolder(), "compare_test.preferences_pb")
        val clock = object : Clock() {
            override fun getZone(): ZoneId = sp
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant(): Instant = Instant.ofEpochMilli(clockMillis)
        }
        val mediaRoot = tempFolder.newFolder("media_files")
        val mediaCache = tempFolder.newFolder("media_cache")
        val store = WorkoutMediaStore(mediaRoot, mediaCache)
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

    @Before
    fun setUp() {
        provider = FakeMediaProvider.install()
    }

    private fun patternedImage(squareColor: Int): File {
        val file = File(tempFolder.newFolder("img_${System.nanoTime()}"), "pic.jpg")
        val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply { color = squareColor }
        canvas.drawRect(75f, 75f, 125f, 125f, paint)
        FileOutputStream(file).use { check(bmp.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
        bmp.recycle()
        return file
    }

    private fun seed(day: LocalDate, color: Int = Color.BLUE): Pair<Long, String> = runBlocking {
        clockMillis += 1_000
        val uri = provider.add("c_${System.nanoTime()}.jpg", "image/jpeg", patternedImage(color))
        val staged = (container.workoutMedia.stage(uri, context.contentResolver) as StageResult.Ready).media
        container.body.addPhoto(day, staged)
        val newest = container.body.observePhotos().first().first { it.day == day }
        newest.id to newest.fileName
    }

    @Test
    fun compare_oldestOnLeft() {
        val (octId, _) = seed(LocalDate.of(2026, 10, 5))
        val (decId, _) = seed(LocalDate.of(2026, 12, 18))

        // Passados propositalmente com o mais novo primeiro.
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                PhotoCompareScreen(firstId = decId, secondId = octId, container = container, onBack = {})
            }
        }
        composeRule.waitForText("05/10/2026")

        val octBounds = composeRule.onNodeWithText("05/10/2026").getBoundsInRoot()
        val decBounds = composeRule.onNodeWithText("18/12/2026").getBoundsInRoot()
        assertTrue(octBounds.left < decBounds.left, "mais antiga à esquerda: $octBounds vs $decBounds")
        assertTrue(octBounds.top == decBounds.top, "lado a lado na mesma linha")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compare_sameDay_firstAddedOnLeft() {
        val day1 = LocalDate.of(2026, 12, 18)
        val (firstAdded, _) = seed(day1, Color.RED)
        val (secondAdded, _) = seed(day1, Color.BLUE)

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                PhotoCompareScreen(firstId = secondAdded, secondId = firstAdded, container = container, onBack = {})
            }
        }
        composeRule.waitForText("18/12/2026")

        val nodes = composeRule.onAllNodesWithContentDescription("Foto de 18/12/2026")
        composeRule.waitUntil(5_000) {
            val leftPixels = nodes[0].captureToImage().let { img ->
                IntArray(img.width * img.height).also { img.readPixels(it) }
            }
            leftPixels.any { Color.red(it) > 180 && Color.blue(it) < 80 }
        }
        val b0 = nodes[0].getBoundsInRoot()
        val b1 = nodes[1].getBoundsInRoot()
        val (leftNode, rightNode) = if (b0.left < b1.left) nodes[0] to nodes[1] else nodes[1] to nodes[0]
        assertTrue(leftNode.getBoundsInRoot().left < rightNode.getBoundsInRoot().left)

        val leftPixels = leftNode.captureToImage().let { img ->
            IntArray(img.width * img.height).also { img.readPixels(it) }
        }
        val rightPixels = rightNode.captureToImage().let { img ->
            IntArray(img.width * img.height).also { img.readPixels(it) }
        }
        assertTrue(leftPixels.any { Color.red(it) > 180 && Color.blue(it) < 80 })
        assertTrue(rightPixels.any { Color.blue(it) > 180 && Color.red(it) < 80 })
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compare_missingFile_showsOtherAndBothDates() {
        val (olderId, olderFile) = seed(LocalDate.of(2026, 10, 5), Color.RED)
        val (newerId, _) = seed(LocalDate.of(2026, 12, 18), Color.BLUE)
        assertTrue(container.workoutMedia.progressFile(olderFile).delete())

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                PhotoCompareScreen(firstId = olderId, secondId = newerId, container = container, onBack = {})
            }
        }
        composeRule.waitForText("Esta foto não está neste aparelho")

        composeRule.onNodeWithText("05/10/2026").assertIsDisplayed()
        composeRule.onNodeWithText("18/12/2026").assertIsDisplayed()
        composeRule.onNodeWithText("Esta foto não está neste aparelho").assertIsDisplayed()

        // A outra foto continua visível com pixels azuis.
        val rightBmp = composeRule.onNodeWithContentDescription("Foto de 18/12/2026")
            .captureToImage()
            .let { img ->
                val pixels = IntArray(img.width * img.height)
                img.readPixels(pixels)
                pixels
            }
        assertTrue(rightBmp.any { px -> Color.blue(px) > 180 && Color.red(px) < 80 })
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compare_zoomIsIndependent() {
        val (leftId, _) = seed(LocalDate.of(2026, 10, 5), Color.RED)
        val (rightId, _) = seed(LocalDate.of(2026, 12, 18), Color.BLUE)

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                PhotoCompareScreen(firstId = leftId, secondId = rightId, container = container, onBack = {})
            }
        }
        composeRule.waitForText("05/10/2026")

        val leftNode = composeRule.onNodeWithContentDescription("Foto de 05/10/2026")
        val rightNode = composeRule.onNodeWithContentDescription("Foto de 18/12/2026")

        fun countColored(pixels: IntArray, predicate: (Int) -> Boolean): Int = pixels.count(predicate)
        fun readPixels(node: androidx.compose.ui.test.SemanticsNodeInteraction): IntArray {
            val img = node.captureToImage()
            return IntArray(img.width * img.height).also { img.readPixels(it) }
        }

        // Espera as duas imagens decodificarem fora da thread principal.
        composeRule.waitUntil(5_000) {
            val l = readPixels(leftNode)
            val r = readPixels(rightNode)
            countColored(l) { Color.red(it) > 180 && Color.blue(it) < 80 } > 0 &&
                countColored(r) { Color.blue(it) > 180 && Color.red(it) < 80 } > 0
        }

        val leftBefore = readPixels(leftNode)
        val rightBefore = readPixels(rightNode)
        val redBefore = countColored(leftBefore) { Color.red(it) > 180 && Color.blue(it) < 80 }

        leftNode.performTouchInput {
            val cx = centerX
            val cy = centerY
            pinch(
                start0 = Offset(cx - 20f, cy),
                end0 = Offset(cx - 120f, cy),
                start1 = Offset(cx + 20f, cy),
                end1 = Offset(cx + 120f, cy),
            )
        }
        composeRule.waitForIdle()

        val leftAfter = readPixels(leftNode)
        val rightAfter = readPixels(rightNode)
        val redAfter = countColored(leftAfter) { Color.red(it) > 180 && Color.blue(it) < 80 }

        assertTrue(redAfter > redBefore, "zoom na esquerda deve aumentar os pixels do quadrado: $redBefore -> $redAfter")
        assertTrue(rightBefore.contentEquals(rightAfter), "direita não pode mudar quando a esquerda dá zoom")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun zoom_panIsClampedToBounds() {
        val solidRedFile = File(tempFolder.newFolder("solid_red"), "red.jpg").apply {
            val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.RED)
            FileOutputStream(this).use { check(bmp.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
            bmp.recycle()
        }
        val (leftId, rightId) = runBlocking {
            clockMillis += 1_000
            val u1 = provider.add("r1.jpg", "image/jpeg", solidRedFile)
            val s1 = (container.workoutMedia.stage(u1, context.contentResolver) as StageResult.Ready).media
            container.body.addPhoto(LocalDate.of(2026, 10, 5), s1)
            clockMillis += 1_000
            val u2 = provider.add("r2.jpg", "image/jpeg", patternedImage(Color.BLUE))
            val s2 = (container.workoutMedia.stage(u2, context.contentResolver) as StageResult.Ready).media
            container.body.addPhoto(LocalDate.of(2026, 12, 18), s2)
            val all = container.body.observePhotos().first()
            all.last().id to all.first().id
        }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                PhotoCompareScreen(firstId = leftId, secondId = rightId, container = container, onBack = {})
            }
        }
        composeRule.waitForText("05/10/2026")

        val leftNode = composeRule.onNodeWithContentDescription("Foto de 05/10/2026")
        fun redCount(): Int {
            val img = leftNode.captureToImage()
            val px = IntArray(img.width * img.height).also { img.readPixels(it) }
            return px.count { Color.red(it) > 180 && Color.blue(it) < 80 }
        }
        composeRule.waitUntil(5_000) { redCount() > 0 }

        leftNode.performTouchInput {
            pinch(
                start0 = Offset(centerX - 20f, centerY),
                end0 = Offset(centerX - 80f, centerY),
                start1 = Offset(centerX + 20f, centerY),
                end1 = Offset(centerX + 80f, centerY),
            )
        }
        composeRule.waitForIdle()

        repeat(4) {
            leftNode.performTouchInput { swipeLeft(startX = right - 10f, endX = left - 300f, durationMillis = 100) }
            composeRule.waitForIdle()
        }
        assertTrue(redCount() > 0, "arraste limitado deve manter a foto visível na área")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun noteViewer_stillWorks() {
        val stored = patternedImage(Color.GREEN).inputStream().use { input ->
            container.photoStore.save(input) { null }
        }
        var closed = 0
        var fileName by mutableStateOf(stored.fileName)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                PhotoViewerScreen(fileName = fileName, container = container, onClose = { closed++ })
            }
        }

        val imageNode = composeRule.onNodeWithContentDescription("Foto da nota")
        composeRule.waitUntil(5_000) {
            val img = imageNode.captureToImage()
            val px = IntArray(img.width * img.height).also { img.readPixels(it) }
            px.any { Color.green(it) > 180 && Color.red(it) < 80 }
        }

        composeRule.onNodeWithContentDescription("Fechar foto").performClick()
        assertEquals(1, closed)

        // Foto ausente continua avisando.
        fileName = "missing.jpg"
        composeRule.waitForText("Foto não encontrada.")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun font2_at360dp_noClipping() {
        val (olderId, olderFile) = seed(LocalDate.of(2026, 10, 5))
        val (newerId, _) = seed(LocalDate.of(2026, 12, 18))
        assertTrue(container.workoutMedia.progressFile(olderFile).delete())

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                PhotoCompareScreen(firstId = olderId, secondId = newerId, container = container, onBack = {})
            }
        }
        composeRule.waitForText("Esta foto não está neste aparelho")

        listOf("Comparar", "05/10/2026", "18/12/2026", "Esta foto não está neste aparelho").forEach { text ->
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
        val backBounds = composeRule.onNodeWithContentDescription("Voltar").getBoundsInRoot()
        assertTrue(backBounds.right - backBounds.left >= 48.dp)
        assertTrue(backBounds.bottom - backBounds.top >= 48.dp)
    }
}
