package com.personalorganizer.feature.training.body

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.Measurement
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.BodyMetric
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.testing.waitForText
import com.personalorganizer.testing.waitUntilIdle
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class BodyScreenTest {
    @get:Rule(order = 0)
    val cleanup = CloseAfterUiRule()

    @get:Rule(order = 1)
    val tempFolder = TemporaryFolder()

    @get:Rule(order = 2)
    val composeRule = createComposeRule()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.of(2026, 12, 24)
    private val dec18 = LocalDate.of(2026, 12, 18)

    private val container: AppContainer by lazy {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(tempFolder.newFolder(), "body_test.preferences_pb")
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant(), sp)
        cleanup.onClose { scope.cancel() }
        cleanup.register(
            AppContainer(
                context = context,
                clock = clock,
                zone = { sp },
                db = db,
                dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }),
            ),
        )
    }

    private val weight = (0..8).map { index ->
        val day = LocalDate.of(2026, 10, 23).plusDays(index * 7L)
        Measurement(day, BodyMetric.WEIGHT, 84_000 - index * 100)
    }.dropLast(1) + Measurement(dec18, BodyMetric.WEIGHT, 82_500)

    private val waist = Measurement(dec18, BodyMetric.WAIST, 910)

    private fun content(fontScale: Float = 1f, body: @Composable () -> Unit) {
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                OrganizerTheme(ThemeMode.LIGHT) { body() }
            }
        }
    }

    private fun renderBody(
        state: BodyUiState,
        fontScale: Float = 1f,
        onOpenMetric: (BodyMetric) -> Unit = {},
        onRegister: () -> Unit = {},
    ) {
        content(fontScale) {
            BodyContent(state = state, onBack = {}, onOpenMetric = onOpenMetric, onRegister = onRegister)
        }
    }

    private fun filled() = BodyUiState(
        loaded = true,
        today = today,
        latest = mapOf(BodyMetric.WEIGHT to weight.last(), BodyMetric.WAIST to waist),
        weight = weight,
        photoCount = 12,
        latestPhotoDay = dec18,
    )

    private val anyChart = SemanticsMatcher("descrição de gráfico") { node ->
        node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
            .any { it.startsWith("Peso.") || it.startsWith("Cintura.") }
    }

    @Test
    fun body_loading_isNotEmpty() {
        renderBody(BodyUiState(loaded = false, today = today))

        composeRule.onNodeWithText("Medidas").assertIsDisplayed()
        composeRule.onNodeWithText("Registre a primeira medida para acompanhar a mudança").assertDoesNotExist()
    }

    @Test
    fun body_empty_offersRegister() {
        var registered = 0
        renderBody(BodyUiState(loaded = true, today = today), onRegister = { registered++ })

        composeRule.onNodeWithText("Registre a primeira medida para acompanhar a mudança").assertIsDisplayed()
        composeRule.onNodeWithText("Registrar medidas").performClick()
        assertEquals(1, registered)
    }

    @Test
    fun body_onlyWaist_showsNoEmptyChart() {
        val opened = mutableListOf<BodyMetric>()
        renderBody(
            BodyUiState(loaded = true, today = today, latest = mapOf(BodyMetric.WAIST to waist)),
            onOpenMetric = { opened += it },
        )

        composeRule.onNodeWithText("91 cm, 18/12").assertIsDisplayed()
        composeRule.onNodeWithText("Peso").assertDoesNotExist()
        composeRule.onAllNodes(anyChart).assertCountEquals(0)
        composeRule.onNodeWithText("Cintura").performClick()
        assertEquals(listOf(BodyMetric.WAIST), opened)
    }

    @Test
    fun body_weightChart_isOneNode() {
        val opened = mutableListOf<BodyMetric>()
        renderBody(filled(), onOpenMetric = { opened += it })

        composeRule.onNodeWithText("82,5 kg, 18/12").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            "Peso. De 84 kg em outubro a 82,5 kg em dezembro, 9 medidas. Último, 82,5 kg em 18/12.",
        ).assertExists()
        composeRule.onAllNodes(anyChart).assertCountEquals(1)
        // O título do gráfico está dentro do nó único.
        composeRule.onNodeWithText("Peso (kg)").assertDoesNotExist()
        composeRule.onNodeWithText("Peso").performClick()
        assertEquals(listOf(BodyMetric.WEIGHT), opened)
    }

    @Test
    fun body_singleWeight_readsValueAndHint() {
        renderBody(
            BodyUiState(
                loaded = true,
                today = today,
                latest = mapOf(BodyMetric.WEIGHT to weight.last()),
                weight = listOf(weight.last()),
            ),
        )

        composeRule.onNodeWithContentDescription(
            "Peso. 1 medida: 82,5 kg em 18/12. Registre outra medida para ver a mudança.",
        ).assertExists()
    }

    @Test
    fun body_register_savesTheDay() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BodyScreen(container = container, onBack = {}, onOpenMetric = {}, onOpenPhotos = {})
            }
        }
        composeRule.waitForText("Registrar medidas")

        composeRule.onNodeWithText("Registrar medidas").performClick()
        composeRule.onNode(hasSetTextAction() and hasText("Peso (kg)")).performTextInput("82,5")
        composeRule.onNodeWithText("Salvar").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)

        composeRule.waitForText("82,5 kg, 24/12")
        composeRule.onNodeWithText("Salvar").assertDoesNotExist()
        assertEquals(mapOf(BodyMetric.WEIGHT to 82_500), runBlocking { container.body.ofDay(today) })
    }

    private fun showHistory(visible: () -> Boolean = { true }) {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                if (visible()) {
                    MeasurementHistoryScreen(container = container, metric = BodyMetric.WEIGHT, onBack = {})
                }
            }
        }
    }

    private fun seedHistory() = runBlocking {
        container.body.saveDay(today.minusDays(20), mapOf(BodyMetric.WEIGHT to 83_000))
        container.body.saveDay(dec18, mapOf(BodyMetric.WEIGHT to 82_500))
    }

    private fun storedOn18() = runBlocking { container.body.ofDay(dec18) }

    private fun deleteRowOf18() {
        composeRule.onNodeWithContentDescription("Mais opções para 18/12").performClick()
        composeRule.onNodeWithText("Apagar").performClick()
    }

    @Test
    fun history_listsNewestFirst() {
        seedHistory()
        showHistory()
        composeRule.waitForText("18/12")

        val newest = composeRule.onNodeWithText("18/12").getBoundsInRoot().top
        val oldest = composeRule.onNodeWithText("04/12").getBoundsInRoot().top
        assertTrue(newest < oldest, "o mais recente vem antes: $newest, $oldest")
    }

    @Test
    fun history_deleteUndo_restores() {
        seedHistory()
        showHistory()
        composeRule.waitForText("18/12")

        deleteRowOf18()
        composeRule.waitForText("Medida apagada")
        composeRule.onNodeWithText("18/12").assertDoesNotExist()

        composeRule.onNodeWithText("Desfazer").performClick()
        composeRule.waitForText("18/12")
        assertEquals(mapOf(BodyMetric.WEIGHT to 82_500), storedOn18())
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp-xhdpi")
    fun history_deleteLeaving_writes() {
        seedHistory()
        var visible by mutableStateOf(true)
        showHistory { visible }
        composeRule.waitForText("18/12")

        deleteRowOf18()
        composeRule.waitForText("Medida apagada")
        assertFalse(storedOn18().isEmpty(), "a exclusão espera o Desfazer")

        visible = false
        composeRule.waitUntilIdle(timeoutMillis = 2_000) { storedOn18().isEmpty() }
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp-xhdpi")
    fun history_openingSheet_writesThePendingDeleteFirst() {
        seedHistory()
        showHistory()
        composeRule.waitForText("18/12")

        deleteRowOf18()
        composeRule.waitForText("Medida apagada")
        composeRule.onNodeWithText("04/12").performClick()

        composeRule.waitForText("Salvar", timeoutMillis = 2_000)
        // Sem isso, a folha do dia apagado mostraria o valor e a exclusão atrasada apagaria o que fosse salvo.
        composeRule.waitUntilIdle(timeoutMillis = 2_000) { storedOn18().isEmpty() }
        composeRule.onNodeWithText("Desfazer").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp-xhdpi")
    fun history_deleteThenSaveDeletedDay_survivesUndoWindow() {
        seedHistory()
        showHistory()
        composeRule.waitForText("18/12")

        deleteRowOf18()
        composeRule.waitForText("Medida apagada")
        composeRule.onNodeWithText("04/12").performClick()
        composeRule.waitForText("Salvar", timeoutMillis = 2_000)

        composeRule.onNodeWithText("Data").performScrollTo().performClick()
        composeRule.onNodeWithText("December 18, 2026", substring = true).performClick()
        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitForIdle()

        val weightField = composeRule.onNode(hasSetTextAction() and hasText("Peso (kg)")).performScrollTo()
        weightField.performTextClearance()
        weightField.performTextInput("81,9")
        composeRule.onNodeWithText("Salvar").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntilIdle(timeoutMillis = 2_000) { storedOn18()[BodyMetric.WEIGHT] == 81_900 }

        // Espera passar a janela de 5 s do Desfazer para garantir que a exclusão não dispare depois.
        runBlocking { kotlinx.coroutines.delay(5_500) }
        composeRule.waitForIdle()
        assertEquals(mapOf(BodyMetric.WEIGHT to 81_900), storedOn18())
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-xhdpi", fontScale = 2f)
    fun history_empty_scrollsInLandscapeWithLargeFont() {
        showHistory()
        composeRule.waitForText("Registre a primeira medida para acompanhar a mudança")

        composeRule.onNodeWithText("Registrar medidas").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForText("Salvar", timeoutMillis = 2_000)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun font2_at360dp_noClipping() {
        renderBody(filled(), fontScale = 2f)

        listOf("Medidas", "Peso", "82,5 kg, 18/12", "Registrar medidas").forEach { assertFits(it) }
        composeRule.onNodeWithText("Cintura").performScrollTo()
        listOf("Cintura", "91 cm, 18/12").forEach { assertFits(it) }
        composeRule.onNodeWithText("Fotos de progresso").performScrollTo()
        listOf("Fotos de progresso", "12 fotos, última em 18/12").forEach { assertFits(it) }
        val button = composeRule.onNodeWithText("Registrar medidas").getBoundsInRoot()
        assertTrue(button.bottom - button.top >= 56.dp, "botão de 56 dp: ${button.bottom - button.top}")
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp-xhdpi")
    fun body_saveFailure_keepsSheetOpenWithTypedValueAndRetry() {
        container.db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_save BEFORE INSERT ON body_measurements BEGIN SELECT RAISE(ABORT, 'falha'); END",
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BodyScreen(container = container, onBack = {}, onOpenMetric = {}, onOpenPhotos = {})
            }
        }
        composeRule.waitForText("Registrar medidas")

        composeRule.onNodeWithText("Registrar medidas").performClick()
        composeRule.onNode(hasSetTextAction() and hasText("Peso (kg)")).performTextInput("82,5")
        composeRule.onNodeWithText("Salvar").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)

        composeRule.waitForText("Não foi possível salvar")
        composeRule.onNodeWithText("Tentar de novo").assertExists()
        composeRule.onNode(hasSetTextAction() and hasText("Peso (kg)")).assert(androidx.compose.ui.test.hasText("82,5"))

        container.db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_save")
        composeRule.onNodeWithText("Tentar de novo").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)

        composeRule.waitForText("82,5 kg, 24/12")
        assertEquals(mapOf(BodyMetric.WEIGHT to 82_500), runBlocking { container.body.ofDay(today) })
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp-xhdpi")
    fun history_editFailure_keepsSheetOpenWithTypedValueAndRetry() {
        seedHistory()
        showHistory()
        composeRule.waitForText("18/12")

        composeRule.onNodeWithText("18/12").performClick()
        composeRule.waitForText("Salvar", timeoutMillis = 2_000)

        val field = composeRule.onNode(hasSetTextAction() and hasText("Peso (kg)")).performScrollTo()
        field.performTextClearance()
        field.performTextInput("81,2")

        container.db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_edit BEFORE INSERT ON body_measurements BEGIN SELECT RAISE(ABORT, 'falha'); END",
        )
        composeRule.onNodeWithText("Salvar").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)

        composeRule.waitForText("Não foi possível salvar")
        composeRule.onNodeWithText("Tentar de novo").assertExists()
        composeRule.onNode(hasSetTextAction() and hasText("Peso (kg)")).assert(androidx.compose.ui.test.hasText("81,2"))

        container.db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_edit")
        composeRule.onNodeWithText("Tentar de novo").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)

        composeRule.waitUntilIdle(timeoutMillis = 2_000) { storedOn18()[BodyMetric.WEIGHT] == 81_200 }
    }

    private fun assertFits(text: String) {
        val node = composeRule.onNodeWithText(text, useUnmergedTree = true)
        node.assertIsDisplayed()
        val bounds = node.getBoundsInRoot()
        assertTrue(bounds.left >= 0.dp && bounds.right <= 360.dp, "$text fora da tela: $bounds")
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        // `hasVisualOverflow` não serve aqui: compara a caixa justa com a largura máxima do parágrafo.
        val layout = layouts.single()
        assertFalse(layout.didOverflowHeight, "$text cortado na altura")
        assertFalse((0 until layout.lineCount).any(layout::isLineEllipsized), "$text com reticências")
    }
}
