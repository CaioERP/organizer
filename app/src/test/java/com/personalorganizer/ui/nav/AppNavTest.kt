package com.personalorganizer.ui.nav

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.Role
import com.personalorganizer.testing.waitForText
import com.personalorganizer.testing.waitUntilIdle
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assert
import com.personalorganizer.ui.lock.LockGate
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.BodyMetric
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Repõe as configurações com atraso real (outra thread). O DataStore real também responde fora da thread de
 * UI, então `waitForIdle()` não espera por ele: o app só desenha e consome o link depois da leitura.
 */
private class SlowSettingsDataStore(
    private val delegate: DataStore<Preferences>,
    private val delayMs: () -> Long,
) : DataStore<Preferences> {
    override val data: Flow<Preferences> = delegate.data.onEach {
        withContext(Dispatchers.IO) { Thread.sleep(delayMs()) }
    }

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        delegate.updateData(transform)
}

@RunWith(RobolectricTestRunner::class)
class AppNavTest {
    private var settingsDelayMs = 0L
    private val composeRule = createComposeRule()
    private val tempFolder = TemporaryFolder()

    private val dbCleanupRule = object : ExternalResource() {
        override fun after() {
            if (::db.isInitialized) db.close()
            if (::dsScope.isInitialized) dsScope.cancel()
        }
    }

    @get:Rule
    val ruleChain: RuleChain = RuleChain
        .outerRule(tempFolder)
        .around(dbCleanupRule)
        .around(composeRule)

    private val sp = ZoneId.of("America/Sao_Paulo")
    private lateinit var db: AppDatabase
    private lateinit var dsScope: CoroutineScope
    private lateinit var container: AppContainer

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { File(tempFolder.newFolder(), "nav_test.preferences_pb") },
        )
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        container = AppContainer(
            context = context,
            clock = clock,
            zone = { sp },
            db = db,
            dataStore = SlowSettingsDataStore(dataStore) { settingsDelayMs },
        )
    }

    @After
    fun tearDown() {
        // db and dsScope are closed by dbCleanupRule after composeRule disposes ViewModels.
    }

    @Test
    fun bottomBar_showsFourTabs() {
        runBlocking { container.settings.completeOnboarding(LocalDate.of(2026, 12, 19)) }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Dias")
        composeRule.onAllNodesWithText("Hoje").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("Dias").assertIsDisplayed()
        composeRule.onNodeWithText("Cérebro").assertIsDisplayed()
        composeRule.onNodeWithText("Progresso").assertIsDisplayed()
    }

    @Test
    fun startsAtOnboarding_whenNotDone() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Vamos montar seu dia")
        composeRule.onNodeWithText("Dias").assertDoesNotExist()
        composeRule.onNodeWithText("Vamos montar seu dia").assertIsDisplayed()
    }

    @Test
    fun startsAtToday_whenDone() {
        runBlocking { container.settings.completeOnboarding(LocalDate.of(2026, 12, 19)) }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Dias")
        composeRule.onAllNodesWithText("Hoje").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("Vamos montar seu dia").assertDoesNotExist()
    }

    @Test
    fun appNav_checkInLink_opensCheckIn() {
        val today = LocalDate.of(2026, 12, 19)
        runBlocking {
            container.settings.completeOnboarding(today)
            container.categories.activateFromCatalog(setOf("humor"))
        }
        var consumed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(
                    container = container,
                    pendingDeepLink = AppDeepLink.CheckIn(today.toEpochDay()),
                    onConsumeDeepLink = { consumed = true },
                )
            }
        }
        composeRule.waitUntilIdle { consumed }
        composeRule.waitForText("Concluir o dia")
        kotlin.test.assertTrue(consumed)
        composeRule.onNodeWithText("Concluir o dia").assertIsDisplayed()
    }

    @Test
    fun appNav_linkBeforeOnboarding_isIgnored() {
        val today = LocalDate.of(2026, 12, 19)
        var consumed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(
                    container = container,
                    pendingDeepLink = AppDeepLink.CheckIn(today.toEpochDay()),
                    onConsumeDeepLink = { consumed = true },
                )
            }
        }
        composeRule.waitUntilIdle { consumed }
        composeRule.waitForIdle()
        kotlin.test.assertTrue(consumed)
        composeRule.onNodeWithText("Vamos montar seu dia").assertIsDisplayed()
        composeRule.onNodeWithText("Concluir o dia").assertDoesNotExist()
    }

    @Test
    fun appNav_linkBeforeOnboarding_isIgnored_whenSettingsLoadSlowly() {
        settingsDelayMs = 400
        val today = LocalDate.of(2026, 12, 19)
        var consumed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(
                    container = container,
                    pendingDeepLink = AppDeepLink.CheckIn(today.toEpochDay()),
                    onConsumeDeepLink = { consumed = true },
                )
            }
        }
        composeRule.waitUntilIdle { consumed }
        composeRule.waitForIdle()
        kotlin.test.assertTrue(consumed)
        composeRule.onNodeWithText("Vamos montar seu dia").assertIsDisplayed()
        composeRule.onNodeWithText("Concluir o dia").assertDoesNotExist()
    }

    @Test
    fun appNav_linkOutsideWindow_opensToday() {
        val today = LocalDate.of(2026, 12, 19)
        val oldDay = today.minusDays(5)
        runBlocking {
            container.settings.completeOnboarding(oldDay)
            container.categories.activateFromCatalog(setOf("humor"))
        }
        var consumed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(
                    container = container,
                    pendingDeepLink = AppDeepLink.CheckIn(oldDay.toEpochDay()),
                    onConsumeDeepLink = { consumed = true },
                )
            }
        }
        composeRule.waitUntilIdle { consumed }
        composeRule.waitForIdle()
        kotlin.test.assertTrue(consumed)
        composeRule.onAllNodesWithText("Hoje").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("Concluir o dia").assertDoesNotExist()
    }

    @Test
    fun bottomBar_showsTrainingInsteadOfSettings() {
        runBlocking { container.settings.completeOnboarding(LocalDate.of(2026, 12, 19)) }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Dias")
        listOf("Hoje", "Dias", "Treino", "Cérebro", "Progresso").forEach {
            composeRule.onAllNodesWithText(it).onFirst().assertIsDisplayed()
        }
        composeRule.onNodeWithText("Ajustes").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Ajustes").assertIsDisplayed()
    }

    @Test
    fun settings_opensFromTodayAndGoesBack() {
        runBlocking { container.settings.completeOnboarding(LocalDate.of(2026, 12, 19)) }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Dias")
        composeRule.onNodeWithContentDescription("Ajustes").performClick()
        composeRule.waitForText("Seu nome")
        composeRule.onNodeWithContentDescription("Voltar").assertIsDisplayed().performClick()
        composeRule.waitForText("Dias")
    }

    @Test
    fun settings_hidesBottomBar() {
        runBlocking { container.settings.completeOnboarding(LocalDate.of(2026, 12, 19)) }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Dias")
        composeRule.onNodeWithContentDescription("Ajustes").performClick()
        composeRule.waitForText("Seu nome")
        composeRule.onNodeWithText("Dias").assertDoesNotExist()
        // Ajustes tem a seção "Treino": o que não pode existir é a aba.
        val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        composeRule.onNode(hasText("Treino") and tab).assertDoesNotExist()
    }

    @Test
    fun training_buildFlow_pickedExercisesAppearInWorkout() {
        runBlocking { container.settings.completeOnboarding(LocalDate.of(2026, 12, 19)) }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Montar do zero")
        composeRule.onNodeWithText("Montar do zero").performClick()
        composeRule.waitForText("Novo treino")
        composeRule.onNodeWithText("Nome do treino").performTextInput("Push")
        composeRule.onNodeWithText("Criar").performClick()
        composeRule.waitForText("Adicionar exercícios")
        composeRule.onNodeWithText("Adicionar exercícios").performClick()
        composeRule.waitForText("Crossover")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Supino reto"))
        composeRule.onNodeWithText("Supino reto").performClick()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Crucifixo"))
        composeRule.onNodeWithText("Crucifixo").performClick()
        composeRule.onNodeWithText("Adicionar 2 exercícios").performClick()
        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithText("Supino reto").assertIsDisplayed()
        composeRule.onNodeWithText("Crucifixo").assertIsDisplayed()
    }

    @Test
    fun picker_createExercise_returnsToPickerWithSelectionKept() {
        runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
            container.workouts.create("Push")
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Push")
        composeRule.onNodeWithText("Push").performClick()
        composeRule.waitForText("Adicionar exercícios")
        composeRule.onNodeWithText("Adicionar exercícios").performClick()
        composeRule.waitForText("Crossover")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Supino reto"))
        composeRule.onNodeWithText("Supino reto").performClick()
        composeRule.onNodeWithText("Adicionar 1 exercício").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Novo exercício").performClick()
        composeRule.waitForText("Salvar")
        composeRule.onNodeWithText("Nome").performTextInput("Supino com pausa")
        composeRule.onNodeWithText("Salvar").performClick()

        composeRule.waitForText("Adicionar 1 exercício")
        composeRule.onNodeWithText("Adicionar 1 exercício").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Supino com pausa"))
        composeRule.onNodeWithText("Supino com pausa").assertIsDisplayed()
    }

    @Test
    fun training_opensBodyAndMetricHistory() {
        runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
            container.body.saveDay(LocalDate.of(2026, 12, 18), mapOf(BodyMetric.WAIST to 910))
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Medidas")
        composeRule.onNodeWithText("Medidas").performScrollTo().performClick()
        composeRule.waitForText("91 cm, 18/12")
        // Sub-telas não têm a barra de abas.
        composeRule.onNodeWithText("Dias").assertDoesNotExist()

        composeRule.onNodeWithText("Cintura").performClick()
        composeRule.waitForText("91 cm")
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitForText("91 cm, 18/12")
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        // De volta à aba: a barra reaparece e a linha continua lá.
        composeRule.waitForText("Dias")
        composeRule.onNodeWithText("Medidas").assertIsDisplayed()
    }

    @Test
    fun tabSwitch_keepsTrainingStack() {
        runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
            container.workouts.create("Push")
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Push")
        composeRule.onNodeWithText("Push").performClick()
        composeRule.waitForText("Adicionar exercícios")

        // A montagem não tem barra de abas: não há como trocar de aba com ela na pilha.
        composeRule.onNodeWithText("Dias").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitForText("Push")
        composeRule.onNodeWithText("Dias").performClick()
        composeRule.waitForText("Dias")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Push")
        composeRule.onNodeWithText("Push").assertIsDisplayed()
    }

    @Test
    fun appNav_saveLinkBeforeOnboarding_opensAfterOnboarding() {
        // Leitura lenta de propósito: fixa o pior caso, em que o app ainda não desenhou nada no primeiro quadro.
        settingsDelayMs = 400
        var consumed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(
                    container = container,
                    pendingDeepLink = AppDeepLink.SaveLink("https://example.com/artigo"),
                    onConsumeDeepLink = { consumed = true },
                )
            }
        }
        composeRule.waitForText("Vamos montar seu dia")
        kotlin.test.assertFalse(consumed)
        composeRule.onNodeWithText("Vamos montar seu dia").assertIsDisplayed()

        runBlocking { container.settings.completeOnboarding(LocalDate.of(2026, 12, 19)) }
        composeRule.waitUntilIdle { consumed }
        composeRule.waitForIdle()

        kotlin.test.assertTrue(consumed)
        composeRule.onAllNodesWithText("Salvar link").onFirst().assertIsDisplayed()
    }

    /** Mesmo arranjo da MainActivity: o link só existe para o AppNav enquanto ele está descoberto. */
    @Composable
    private fun GatedNav(covered: Boolean, link: AppDeepLink?, onConsume: () -> Unit) {
        OrganizerTheme(ThemeMode.LIGHT) {
            LockGate(covered = covered) {
                AppNav(container = container, pendingDeepLink = link, onConsumeDeepLink = onConsume)
            }
        }
    }

    private fun openSettingsThenCategories() {
        composeRule.waitForText("Dias")
        composeRule.onNodeWithContentDescription("Ajustes").performClick()
        composeRule.waitForText("Seu nome")
        composeRule.onNodeWithText("Gerenciar categorias").performScrollTo().performClick()
        composeRule.waitForText("Nova categoria")
    }

    @Test
    fun lockGate_keepsCurrentScreenAndBackStack() {
        runBlocking { container.settings.completeOnboarding(LocalDate.of(2026, 12, 19)) }
        var covered by mutableStateOf(false)
        composeRule.setContent { GatedNav(covered, link = null, onConsume = {}) }
        openSettingsThenCategories()

        covered = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Nova categoria").assertDoesNotExist()

        covered = false
        composeRule.waitForText("Nova categoria")
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitForText("Seu nome")
    }

    @Test
    fun lockGate_keepsNavigationWhenStateIsRestoredWhileCovered() {
        runBlocking { container.settings.completeOnboarding(LocalDate.of(2026, 12, 19)) }
        val restoration = StateRestorationTester(composeRule)
        var startCovered = false
        lateinit var covered: MutableState<Boolean>
        restoration.setContent {
            covered = remember { mutableStateOf(startCovered) }
            GatedNav(covered.value, link = null, onConsume = {})
        }
        openSettingsThenCategories()

        startCovered = true
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("Nova categoria").assertDoesNotExist()

        covered.value = false
        composeRule.waitForText("Nova categoria")
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitForText("Seu nome")
    }

    @Test
    fun lockGate_deliversLinkOnlyAfterUncovering() {
        runBlocking { container.settings.completeOnboarding(LocalDate.of(2026, 12, 19)) }
        var covered by mutableStateOf(false)
        var link by mutableStateOf<AppDeepLink?>(null)
        var consumed = false
        composeRule.setContent {
            GatedNav(covered, link) {
                consumed = true
                link = null
            }
        }
        openSettingsThenCategories()

        covered = true
        composeRule.waitForIdle()
        link = AppDeepLink.SaveLink("https://example.com/artigo")
        composeRule.waitForIdle()
        kotlin.test.assertFalse(consumed)
        composeRule.onNodeWithText("Salvar link").assertDoesNotExist()

        covered = false
        composeRule.waitForIdle()
        composeRule.waitUntilIdle { consumed }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Salvar link").onFirst().assertIsDisplayed()

        // O link entrou por cima da pilha restaurada, não de uma nova.
        composeRule.onNodeWithContentDescription("Fechar").performClick()
        composeRule.waitForText("Nova categoria")
    }

    @Test
    fun body_opensProgressPhotos_andDeleteFromOpenedPhotoReturnsToGrid() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val provider = com.personalorganizer.testing.FakeMediaProvider.install()
        val shot = File(tempFolder.newFolder("nav_photo"), "shot.jpg")
        val bmp = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.RGB_565)
        bmp.eraseColor(android.graphics.Color.BLUE)
        shot.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        bmp.recycle()
        val dec18 = LocalDate.of(2026, 12, 18)
        runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
            val uri = provider.add("p.jpg", "image/jpeg", shot)
            val staged = (container.workoutMedia.stage(uri, context.contentResolver) as com.personalorganizer.data.media.StageResult.Ready).media
            container.body.addPhoto(dec18, staged)
        }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Medidas")
        composeRule.onNodeWithText("Medidas").performScrollTo().performClick()
        composeRule.waitForText("1 foto, última em 18/12")

        composeRule.onNodeWithText("Fotos de progresso").performClick()
        composeRule.waitForText("18 de dezembro")
        composeRule.onNodeWithContentDescription("Foto de 18 de dezembro, 1 de 1").performClick()
        composeRule.waitForText("18 de dezembro")

        // Apagar na foto aberta volta para a grade, some na hora e oferece Desfazer.
        composeRule.onNodeWithContentDescription("Mais opções").performClick()
        composeRule.onNodeWithText("Apagar").performClick()

        composeRule.waitForText("Foto apagada")
        composeRule.onNodeWithContentDescription("Foto de 18 de dezembro, 1 de 1").assertDoesNotExist()
        composeRule.onNodeWithText("Desfazer").performClick()
        composeRule.waitForText("18 de dezembro")
        composeRule.onNodeWithContentDescription("Foto de 18 de dezembro, 1 de 1").assertExists()
    }

    @Test
    fun progressPhoto_removedFromDb_returnsToGrid() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val provider = com.personalorganizer.testing.FakeMediaProvider.install()
        val shot = File(tempFolder.newFolder("nav_photo_gone"), "shot.jpg")
        val bmp = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.RGB_565)
        bmp.eraseColor(android.graphics.Color.RED)
        shot.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        bmp.recycle()
        val dec18 = LocalDate.of(2026, 12, 18)
        val photoId = runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
            val uri = provider.add("p2.jpg", "image/jpeg", shot)
            val staged = (container.workoutMedia.stage(uri, context.contentResolver) as com.personalorganizer.data.media.StageResult.Ready).media
            container.body.addPhoto(dec18, staged)
            container.db.body().observePhotos().first { it.isNotEmpty() }.first().id
        }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Medidas")
        composeRule.onNodeWithText("Medidas").performScrollTo().performClick()
        composeRule.waitForText("Fotos de progresso")
        composeRule.onNodeWithText("Fotos de progresso").performClick()
        composeRule.waitForText("18 de dezembro")
        composeRule.onNodeWithContentDescription("Foto de 18 de dezembro, 1 de 1").performClick()
        composeRule.waitForText("18 de dezembro")

        // Some do banco enquanto está aberta: volta para a grade sem tela vazia.
        runBlocking { container.body.deletePhoto(photoId) }
        composeRule.waitForText("Tire uma foto de vez em quando, na mesma luz e posição, para comparar depois.")

        // Um toque de Voltar sai da grade para Medidas (a grade não foi removida da pilha).
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitForText("Medidas")
    }

    private suspend fun createFinishedWorkout(): Long {
        container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
        container.exercises.ensureCatalog()
        val bench = container.exercises.observeVisible().first().first { it.catalogKey == "supino_reto" }
        val workoutId = container.workouts.create("Treino A")
        container.workouts.addExercises(workoutId, listOf(bench.id))
        val sessionId = (container.sessions.start(workoutId) as com.personalorganizer.domain.workout.StartResult.Started).id
        val setId = container.sessions.observeSession(sessionId).first()!!.exercises.first().sets.first().id
        container.sessions.updateValues(setId, com.personalorganizer.domain.workout.SetValues(loadGrams = 40_000, reps = 10))
        container.sessions.confirm(setId)
        container.sessions.finish(sessionId)
        return sessionId
    }

    @Test
    fun history_deleteFromDetail_showsUndoOnHistoryAndLeavingWrites() {
        runBlocking { createFinishedWorkout() }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Começar")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Histórico"))
        composeRule.onNodeWithText("Histórico").performClick()
        composeRule.waitUntilIdle { composeRule.onAllNodesWithText("Montar treino").fetchSemanticsNodes().isEmpty() && composeRule.onAllNodesWithText("Exercícios").fetchSemanticsNodes().isEmpty() }
        composeRule.waitForText("Treino A")
        composeRule.onNodeWithText("Treino A").performClick()
        composeRule.waitForText("Editar")

        composeRule.onNodeWithContentDescription("Mais opções").performClick()
        composeRule.onNodeWithText("Apagar").performClick()

        composeRule.waitForText("Treino apagado")
        composeRule.onNodeWithText("Treino A").assertDoesNotExist()
        composeRule.onNodeWithText("Desfazer").performClick()
        composeRule.waitForText("Treino A")

        composeRule.onNodeWithText("Treino A").performClick()
        composeRule.waitForText("Editar")
        composeRule.onNodeWithContentDescription("Mais opções").performClick()
        composeRule.onNodeWithText("Apagar").performClick()
        composeRule.waitForText("Treino apagado")

        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitForText("Treino")
        composeRule.waitUntilIdle(timeoutMillis = 2_000) { runBlocking { container.history.observeEntries().first().isEmpty() } }
    }

    @Test
    fun editor_addExercise_appearsInDraftOnly() {
        val sessionId = runBlocking { createFinishedWorkout() }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Começar")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Histórico"))
        composeRule.onNodeWithText("Histórico").performClick()
        composeRule.waitUntilIdle { composeRule.onAllNodesWithText("Montar treino").fetchSemanticsNodes().isEmpty() && composeRule.onAllNodesWithText("Exercícios").fetchSemanticsNodes().isEmpty() }
        composeRule.waitForText("Treino A")
        composeRule.onNodeWithText("Treino A").performClick()
        composeRule.waitForText("Editar")
        composeRule.onNodeWithText("Editar").performClick()
        composeRule.waitForText("Supino reto")

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Adicionar exercício"))
        composeRule.onNodeWithText("Adicionar exercício").performClick()
        composeRule.waitForText("Crucifixo")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Crucifixo"))
        composeRule.onNodeWithText("Crucifixo").performClick()
        composeRule.onNodeWithText("Adicionar 1 exercício").performClick()

        composeRule.waitForText("Crucifixo")
        composeRule.onNodeWithText("Crucifixo").assertIsDisplayed()
        val beforeSave = runBlocking { container.sessions.observeSession(sessionId).first()!! }
        kotlin.test.assertEquals(listOf("Supino reto"), beforeSave.exercises.map { it.name })

        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.onNodeWithText("Descartar").performClick()
        composeRule.waitForText("Editar")
        val afterDiscard = runBlocking { container.sessions.observeSession(sessionId).first()!! }
        kotlin.test.assertEquals(listOf("Supino reto"), afterDiscard.exercises.map { it.name })
    }

    @Test
    fun lockGate_keepsSessionEditorDraft() {
        runBlocking { createFinishedWorkout() }
        val restoration = StateRestorationTester(composeRule)
        var startCovered = false
        lateinit var covered: MutableState<Boolean>
        restoration.setContent {
            covered = remember { mutableStateOf(startCovered) }
            GatedNav(covered.value, link = null, onConsume = {})
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Começar")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Histórico"))
        composeRule.onNodeWithText("Histórico").performClick()
        composeRule.waitUntilIdle { composeRule.onAllNodesWithText("Montar treino").fetchSemanticsNodes().isEmpty() && composeRule.onAllNodesWithText("Exercícios").fetchSemanticsNodes().isEmpty() }
        composeRule.waitForText("Treino A")
        composeRule.onNodeWithText("Treino A").performClick()
        composeRule.waitForText("Editar")
        composeRule.onNodeWithText("Editar").performClick()
        composeRule.waitForText("Supino reto")

        composeRule.onNodeWithTag("editor-load-0-0").performScrollTo().performTextReplacement("")
        composeRule.onNodeWithTag("editor-reps-0-0").performScrollTo().performTextReplacement("14")

        startCovered = true
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("Supino reto").assertDoesNotExist()

        covered.value = false
        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithTag("editor-load-0-0").assert(hasText(""))
        composeRule.onNodeWithTag("editor-reps-0-0").assert(hasText("14"))
    }

    @Test
    fun deepLink_withoutActive_opensTraining() {
        runBlocking { container.settings.completeOnboarding(LocalDate.of(2026, 12, 19)) }
        var consumed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(
                    container = container,
                    pendingDeepLink = AppDeepLink.Workout(),
                    onConsumeDeepLink = { consumed = true },
                )
            }
        }
        composeRule.waitUntilIdle { consumed }
        composeRule.waitForText("Monte seu primeiro treino ou comece por um modelo")
        composeRule.onAllNodesWithText("Treino").onFirst().assertIsDisplayed()
    }

    @Test
    fun sessionRoute_hidesBottomBar() {
        val sessionId = runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
            val bench = container.exercises.create(
                com.personalorganizer.data.repo.ExerciseDraft(
                    "Supino reto",
                    com.personalorganizer.domain.workout.MuscleGroup.CHEST,
                    com.personalorganizer.domain.workout.ExerciseType.LOAD_REPS,
                    com.personalorganizer.domain.workout.Equipment.BARBELL,
                    2_500,
                    null,
                ),
            )
            val workoutId = container.workouts.create("Push")
            container.workouts.addExercises(workoutId, listOf(bench))
            (container.workoutRunner.start(workoutId) as com.personalorganizer.domain.workout.StartResult.Started).id
        }
        var consumed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(
                    container = container,
                    pendingDeepLink = AppDeepLink.Workout(),
                    onConsumeDeepLink = { consumed = true },
                )
            }
        }
        composeRule.waitUntilIdle { consumed }
        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithText("Dias").assertDoesNotExist()
        val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        composeRule.onNode(hasText("Treino") and tab).assertDoesNotExist()
        kotlin.test.assertTrue(sessionId > 0)
    }

    @Test
    fun sessionRoute_ofFinishedWorkout_closes() {
        val finishedId = runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
            val bench = container.exercises.create(
                com.personalorganizer.data.repo.ExerciseDraft(
                    "Supino reto",
                    com.personalorganizer.domain.workout.MuscleGroup.CHEST,
                    com.personalorganizer.domain.workout.ExerciseType.LOAD_REPS,
                    com.personalorganizer.domain.workout.Equipment.BARBELL,
                    2_500,
                    null,
                ),
            )
            val workoutId = container.workouts.create("Push")
            container.workouts.addExercises(workoutId, listOf(bench))
            val sid = (container.sessions.start(workoutId) as com.personalorganizer.domain.workout.StartResult.Started).id
            val setId = container.sessions.observeSession(sid).first()!!.exercises[0].sets[0].id
            container.sessions.updateValues(setId, com.personalorganizer.domain.workout.SetValues(40_000, 10))
            container.sessions.confirm(setId)
            container.sessions.finish(sid)
            sid
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container, initialRoute = WorkoutSessionRoute(finishedId))
            }
        }
        composeRule.waitForText("Dias")
        composeRule.onNodeWithText("Supino reto").assertDoesNotExist()
    }

    @Test
    fun summary_back_neverReturnsToSession() {
        runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
            val bench = container.exercises.create(
                com.personalorganizer.data.repo.ExerciseDraft(
                    "Supino reto",
                    com.personalorganizer.domain.workout.MuscleGroup.CHEST,
                    com.personalorganizer.domain.workout.ExerciseType.LOAD_REPS,
                    com.personalorganizer.domain.workout.Equipment.BARBELL,
                    2_500,
                    null,
                ),
            )
            val workoutId = container.workouts.create("Push")
            container.workouts.addExercises(workoutId, listOf(bench))
        }
        var systemBack: androidx.activity.OnBackPressedDispatcher? = null
        composeRule.setContent {
            systemBack = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Push")
        composeRule.onNodeWithContentDescription("Começar Push").performClick()
        composeRule.waitForText("Supino reto")

        composeRule.onNodeWithText("Carga", substring = true).performScrollTo()
        composeRule.onNodeWithText("Finalizar").performClick()
        // Wait for nothing confirmed or confirm set 1 first:
        composeRule.waitForText("Nada foi confirmado. Descartar este treino?")
        composeRule.onNodeWithText("Voltar").performClick()

        // Confirm set 1 with load 40, then finish without pending
        composeRule.onNode(androidx.compose.ui.test.hasTestTag("session-load")).performScrollTo().performClick()
        composeRule.onNode(androidx.compose.ui.test.hasTestTag("session-load")).performTextInput("40")
        composeRule.onNodeWithText("Confirmar série").performScrollTo().performClick()
        composeRule.waitForText("Série 2 de 3")

        composeRule.onNodeWithText("Finalizar").performClick()
        composeRule.waitForText("2 séries sem confirmar")
        composeRule.onNodeWithText("Finalizar sem elas").performClick()

        composeRule.waitForText("Treino concluído")
        // Verify bottom bar is hidden on Summary and we are not popped past Summary
        composeRule.onNodeWithText("Dias").assertDoesNotExist()
        composeRule.onNodeWithText("Treino concluído").assertIsDisplayed()

        // O Voltar do sistema, não o botão "Concluir": ele nunca devolve à sessão já encerrada.
        composeRule.runOnUiThread { systemBack!!.onBackPressed() }
        composeRule.waitForText("Push")
        composeRule.onNodeWithText("Treino concluído").assertDoesNotExist()
        composeRule.onNodeWithText("Supino reto").assertDoesNotExist()
    }

    @Test
    fun deepLink_discardForAnotherWorkout_doesNotOpenTheDiscardDialog() {
        val activeId = runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
            val bench = container.exercises.create(
                com.personalorganizer.data.repo.ExerciseDraft(
                    "Supino reto",
                    com.personalorganizer.domain.workout.MuscleGroup.CHEST,
                    com.personalorganizer.domain.workout.ExerciseType.LOAD_REPS,
                    com.personalorganizer.domain.workout.Equipment.BARBELL,
                    2_500,
                    null,
                ),
            )
            val workoutId = container.workouts.create("Push")
            container.workouts.addExercises(workoutId, listOf(bench))
            (container.workoutRunner.start(workoutId) as com.personalorganizer.domain.workout.StartResult.Started).id
        }
        var consumed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(
                    container = container,
                    // O pedido nasceu num treino que já acabou: o ativo agora é outro.
                    pendingDeepLink = AppDeepLink.Workout(discard = true, sessionId = activeId + 100),
                    onConsumeDeepLink = { consumed = true },
                )
            }
        }
        composeRule.waitUntilIdle { consumed }
        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithText("Nada foi confirmado. Descartar este treino?").assertDoesNotExist()
        composeRule.onNodeWithText("Descartar este treino?").assertDoesNotExist()
    }

    @Test
    fun deepLink_discard_opensTheDiscardDialogOfTheActiveWorkout() {
        runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
            val bench = container.exercises.create(
                com.personalorganizer.data.repo.ExerciseDraft(
                    "Supino reto",
                    com.personalorganizer.domain.workout.MuscleGroup.CHEST,
                    com.personalorganizer.domain.workout.ExerciseType.LOAD_REPS,
                    com.personalorganizer.domain.workout.Equipment.BARBELL,
                    2_500,
                    null,
                ),
            )
            val workoutId = container.workouts.create("Push")
            container.workouts.addExercises(workoutId, listOf(bench))
            val sid = (container.workoutRunner.start(workoutId) as com.personalorganizer.domain.workout.StartResult.Started).id
            val setId = container.sessions.observeSession(sid).first()!!.exercises[0].sets[0].id
            container.sessions.updateValues(setId, com.personalorganizer.domain.workout.SetValues(40_000, 10))
            container.sessions.confirm(setId)
        }
        var consumed = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(
                    container = container,
                    pendingDeepLink = AppDeepLink.Workout(discard = true),
                    onConsumeDeepLink = { consumed = true },
                )
            }
        }
        composeRule.waitUntilIdle { consumed }
        composeRule.waitForText("Descartar este treino?")
        composeRule.onNodeWithText("Dias").assertDoesNotExist()
    }

    @Test
    fun training_opensEvolution_andNavigatesBidirectionallyWithSessionDetail() {
        runBlocking { createFinishedWorkout() }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Começar")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Evolução"))
        composeRule.onNodeWithText("Evolução").performClick()

        composeRule.waitForText("Séries por músculo nesta semana")
        composeRule.onNodeWithText("Peito").assertIsDisplayed()
        composeRule.onNodeWithText("Supino reto").performClick()

        composeRule.waitForText("Recorde")
        composeRule.onAllNodesWithText("40 kg × 10").onFirst().assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Força máxima estimada"))
        composeRule.onNodeWithText("Força máxima estimada").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("19/12"))
        composeRule.onNodeWithText("19/12").performClick()

        // Abriu o detalhe do treino a partir da evolução do exercício.
        composeRule.waitForText("Editar")
        composeRule.onNodeWithText("Supino reto").performClick()

        // Abriu a evolução do exercício a partir do detalhe do treino.
        composeRule.waitForText("Recorde")
        composeRule.onNodeWithContentDescription("Voltar").performClick()

        composeRule.waitForText("Editar")
        composeRule.onNodeWithContentDescription("Voltar").performClick()

        composeRule.waitForText("Treinos")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Recorde"))
        composeRule.onNodeWithContentDescription("Voltar").performClick()

        composeRule.waitForText("Séries por músculo nesta semana")
        composeRule.onNodeWithContentDescription("Voltar").performClick()

        composeRule.waitForText("Dias")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Evolução"))
        composeRule.onNodeWithText("Evolução").assertIsDisplayed()
    }

    @Test
    fun exercisesLibrary_opensEvolutionFromMenu() {
        runBlocking { container.settings.completeOnboarding(LocalDate.of(2026, 12, 19)) }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Usar um modelo")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Exercícios"))
        composeRule.onNodeWithText("Exercícios").performClick()

        composeRule.waitForText("Crossover")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Supino reto"))
        composeRule.onNodeWithContentDescription("Mais opções para Supino reto").performClick()
        composeRule.onNodeWithText("Ver evolução").performClick()

        composeRule.waitForText("Os números aparecem depois do primeiro treino com este exercício.")
        composeRule.onNodeWithText("Supino reto").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitForText("Supino reto")
    }

    @Test
    fun exerciseEvolution_doubleTapBack_popsOnce() {
        runBlocking { createFinishedWorkout() }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Começar")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Evolução"))
        composeRule.onNodeWithText("Evolução").performClick()
        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithText("Supino reto").performClick()
        composeRule.waitForText("Recorde")

        composeRule.mainClock.autoAdvance = false
        val exerciseBack = composeRule.onNode(
            hasContentDescription("Voltar") and hasAnySibling(hasText("Supino reto")),
        )
        exerciseBack.performClick()
        composeRule.mainClock.advanceTimeBy(40)
        // Segundo toque durante a animação de saída não pode fechar também a tela de Evolução.
        exerciseBack.performClick()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForText("Séries por músculo nesta semana")
        composeRule.onNodeWithText("Séries por músculo nesta semana").assertIsDisplayed()
    }

    @Test
    fun daySection_tapOpensDetail_andBackReturnsToDay() {
        runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 1))
            container.exercises.ensureCatalog()
            val bench = container.exercises.observeVisible().first().first { it.catalogKey == "supino_reto" }
            val workoutId = container.workouts.create("Treino A")
            container.workouts.addExercises(workoutId, listOf(bench.id))
            val sessionId = (container.sessions.start(workoutId) as com.personalorganizer.domain.workout.StartResult.Started).id
            val setId = container.sessions.observeSession(sessionId).first()!!.exercises.first().sets.first().id
            container.sessions.updateValues(setId, com.personalorganizer.domain.workout.SetValues(loadGrams = 40_000, reps = 10))
            container.sessions.confirm(setId)
            container.sessions.finish(sessionId)
            val pastDay = LocalDate.of(2026, 12, 17)
            container.history.save(
                container.history.draftOf(sessionId)!!.copy(
                    day = pastDay,
                    start = java.time.LocalTime.of(18, 40),
                    end = java.time.LocalTime.of(19, 32),
                ),
            )
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Dias")
        composeRule.onNodeWithText("Dias").performClick()
        composeRule.waitForText("Treino feito")

        // Dia passado sem check-in e só com treino: seleciona no 1º toque, abre no 2º.
        composeRule.onNodeWithContentDescription("17 de dezembro, treino feito").performClick()
        composeRule.waitForText("Abrir o dia")
        composeRule.onNodeWithText("Treino A").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("17 de dezembro, treino feito").performScrollTo().performClick()

        composeRule.waitForText("Quinta, 17 de dezembro")
        composeRule.onNodeWithText("Treinos").assertIsDisplayed()
        composeRule.onNodeWithText("18:40, 52 min").assertIsDisplayed()

        // Toque duplo abre uma tela só.
        composeRule.onNodeWithText("Treino A").performClick()
        composeRule.onNodeWithText("Treino A").performClick()
        composeRule.waitForText("18:40 às 19:32")
        composeRule.onNodeWithText("52 min").assertIsDisplayed()

        // Um único Voltar volta para o mesmo dia.
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitForText("Quinta, 17 de dezembro")
        composeRule.onNodeWithText("Treinos").assertIsDisplayed()
    }

    @Test
    fun evolution_deleteSessionFromDetail_asksConfirmation_andDeletesImmediately() {
        val sessionId = runBlocking { createFinishedWorkout() }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Começar")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Evolução"))
        composeRule.onNodeWithText("Evolução").performClick()
        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithText("Supino reto").performClick()
        composeRule.waitForText("Recorde")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Treinos"))
        composeRule.onAllNodesWithText("19/12").onLast().performScrollTo().performClick()
        composeRule.waitForText("Editar")

        composeRule.onNodeWithContentDescription("Mais opções").performClick()
        composeRule.onNodeWithText("Apagar").performClick()

        // Deve abrir confirmação em vez de apagar direto.
        composeRule.waitForText("Apagar treino?")
        composeRule.onNodeWithText("Ele sai do histórico e da evolução. Não dá para desfazer.").assertIsDisplayed()
        composeRule.onNodeWithText("Cancelar").performClick()
        composeRule.onNodeWithText("Apagar treino?").assertDoesNotExist()
        kotlin.test.assertEquals(1, runBlocking { container.history.observeEntries().first().size })

        composeRule.onNodeWithContentDescription("Mais opções").performClick()
        composeRule.onNodeWithText("Apagar").performClick()
        composeRule.waitForText("Apagar treino?")
        composeRule.onNodeWithText("Apagar").performClick()

        // Volta para a evolução e apaga do banco na hora, sem snackbar de Desfazer.
        composeRule.waitForText("Os números aparecem depois do primeiro treino com este exercício.")
        composeRule.onNodeWithText("Desfazer").assertDoesNotExist()
        composeRule.waitUntilIdle(timeoutMillis = 2_000) {
            runBlocking { container.history.observeEntries().first().none { it.id == sessionId } }
        }
    }

    @Test
    fun historyThenEvolution_deleteOtherSession_asksConfirmation_andLeavesFirstIntact() {
        val (firstId, secondId) = runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
            container.exercises.ensureCatalog()
            val bench = container.exercises.observeVisible().first().first { it.catalogKey == "supino_reto" }
            val workoutId = container.workouts.create("Treino A")
            container.workouts.addExercises(workoutId, listOf(bench.id))

            suspend fun finish(day: LocalDate): Long {
                val sId = (container.sessions.start(workoutId) as com.personalorganizer.domain.workout.StartResult.Started).id
                val setId = container.sessions.observeSession(sId).first()!!.exercises.first().sets.first().id
                container.sessions.updateValues(setId, com.personalorganizer.domain.workout.SetValues(loadGrams = 40_000, reps = 10))
                container.sessions.confirm(setId)
                val startMs = day.atTime(10, 0).atZone(sp).toInstant().toEpochMilli()
                val endMs = day.atTime(10, 30).atZone(sp).toInstant().toEpochMilli()
                container.sessions.finish(sId, endedAt = endMs)
                val wdb = container.db.openHelper.writableDatabase
                wdb.execSQL("UPDATE workout_sessions SET epochDay = ${day.toEpochDay()}, startedAt = $startMs, endedAt = $endMs WHERE id = $sId")
                return sId
            }

            finish(LocalDate.of(2026, 12, 18)) to finish(LocalDate.of(2026, 12, 19))
        }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Começar")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Histórico"))
        composeRule.onNodeWithText("Histórico").performClick()
        composeRule.waitForText("sex., 18/12, 30 min")

        // Histórico -> treino mais recente (19/12) -> evolução (Supino reto) -> treino anterior (18/12).
        composeRule.onAllNodesWithText("Treino A").onFirst().performClick()
        composeRule.waitForText("Editar")
        composeRule.onNodeWithText("Supino reto").performClick()
        composeRule.waitForText("Recorde")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Treinos"))
        composeRule.onAllNodesWithText("18/12").onLast().performScrollTo().performClick()
        composeRule.waitForText("Editar")

        composeRule.onNodeWithContentDescription("Mais opções").performClick()
        composeRule.onNodeWithText("Apagar").performClick()

        // Mesmo com Histórico mais fundo na pilha, quem está logo abaixo é a evolução: pede confirmação.
        composeRule.waitForText("Apagar treino?")
        composeRule.onNodeWithText("Apagar").performClick()

        composeRule.waitForText("19/12")
        composeRule.waitUntilIdle(timeoutMillis = 2_000) {
            runBlocking { container.history.observeEntries().first().map { it.id } == listOf(secondId) }
        }
        kotlin.test.assertTrue(firstId != secondId)
    }

    @Test
    fun history_deleteFromDetail_afterReturningFromSubscreenRestore_stillUsesUndo() {
        runBlocking { createFinishedWorkout() }
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Começar")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Histórico"))
        composeRule.onNodeWithText("Histórico").performClick()
        composeRule.waitUntilIdle { composeRule.onAllNodesWithText("Montar treino").fetchSemanticsNodes().isEmpty() && composeRule.onAllNodesWithText("Exercícios").fetchSemanticsNodes().isEmpty() }
        composeRule.waitForText("Treino A")
        composeRule.onNodeWithText("Treino A").performClick()
        composeRule.waitForText("Editar")

        composeRule.onNodeWithText("Editar").performClick()
        composeRule.waitForText("Salvar")
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForText("Salvar")
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitForText("Editar")

        composeRule.onNodeWithContentDescription("Mais opções").performClick()
        composeRule.onNodeWithText("Apagar").performClick()

        composeRule.waitForText("Treino apagado")
        composeRule.onNodeWithText("Apagar treino?").assertDoesNotExist()
        composeRule.onNodeWithText("Desfazer").performClick()
        composeRule.waitForText("Treino A")
    }

    @Test
    fun days_deleteSessionFromDetail_asksConfirmation_andDeletesImmediately() {
        val sessionId = runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 1))
            container.exercises.ensureCatalog()
            val bench = container.exercises.observeVisible().first().first { it.catalogKey == "supino_reto" }
            val workoutId = container.workouts.create("Treino A")
            container.workouts.addExercises(workoutId, listOf(bench.id))
            val sId = (container.sessions.start(workoutId) as com.personalorganizer.domain.workout.StartResult.Started).id
            val setId = container.sessions.observeSession(sId).first()!!.exercises.first().sets.first().id
            container.sessions.updateValues(setId, com.personalorganizer.domain.workout.SetValues(loadGrams = 40_000, reps = 10))
            container.sessions.confirm(setId)
            container.sessions.finish(sId)
            val pastDay = LocalDate.of(2026, 12, 17)
            container.history.save(
                container.history.draftOf(sId)!!.copy(
                    day = pastDay,
                    start = java.time.LocalTime.of(18, 40),
                    end = java.time.LocalTime.of(19, 32),
                ),
            )
            sId
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Dias")
        composeRule.onNodeWithText("Dias").performClick()
        composeRule.waitForText("Treino feito")

        composeRule.onNodeWithContentDescription("17 de dezembro, treino feito").performClick()
        composeRule.waitForText("Abrir o dia")
        composeRule.onNodeWithContentDescription("17 de dezembro, treino feito").performScrollTo().performClick()
        composeRule.waitForText("Quinta, 17 de dezembro")

        composeRule.onNodeWithText("Treino A").performClick()
        composeRule.waitForText("18:40 às 19:32")

        composeRule.onNodeWithContentDescription("Mais opções").performClick()
        composeRule.onNodeWithText("Apagar").performClick()

        composeRule.waitForText("Apagar treino?")
        composeRule.onNodeWithText("Ele sai do histórico e da evolução. Não dá para desfazer.").assertIsDisplayed()
        composeRule.onNodeWithText("Cancelar").performClick()
        composeRule.onNodeWithText("Apagar treino?").assertDoesNotExist()
        kotlin.test.assertEquals(1, runBlocking { container.history.observeEntries().first().size })

        composeRule.onNodeWithContentDescription("Mais opções").performClick()
        composeRule.onNodeWithText("Apagar").performClick()
        composeRule.waitForText("Apagar treino?")
        composeRule.onNodeWithText("Apagar").performClick()

        composeRule.waitForText("Quinta, 17 de dezembro")
        composeRule.onNodeWithText("Desfazer").assertDoesNotExist()
        composeRule.waitUntilIdle(timeoutMillis = 2_000) {
            runBlocking { container.history.observeEntries().first().none { it.id == sessionId } }
        }
        composeRule.onNodeWithText("Treino A").assertDoesNotExist()
    }

    @Test
    fun evolution_deleteSessionFailure_doesNotCrash() {
        val sessionId = runBlocking { createFinishedWorkout() }
        container.db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_delete BEFORE DELETE ON workout_sessions BEGIN SELECT RAISE(ABORT, 'falha'); END",
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Treino")
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Começar")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Evolução"))
        composeRule.onNodeWithText("Evolução").performClick()
        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithText("Supino reto").performClick()
        composeRule.waitForText("Recorde")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Treinos"))
        composeRule.onAllNodesWithText("19/12").onLast().performScrollTo().performClick()
        composeRule.waitForText("Editar")

        composeRule.onNodeWithContentDescription("Mais opções").performClick()
        composeRule.onNodeWithText("Apagar").performClick()
        composeRule.waitForText("Apagar treino?")
        composeRule.onNodeWithText("Apagar").performClick()

        composeRule.waitForIdle()
        kotlin.test.assertEquals(listOf(sessionId), runBlocking { container.history.observeEntries().first().map { it.id } })
        composeRule.onNodeWithText("Não foi possível apagar").assertIsDisplayed()
        composeRule.onNodeWithText("Editar").assertIsDisplayed()
    }

    private fun doubleTapBackDuringTransition() {
        composeRule.mainClock.autoAdvance = false
        composeRule.onAllNodes(hasContentDescription("Voltar")).onFirst().performClick()
        composeRule.mainClock.advanceTimeBy(40)
        composeRule.onAllNodes(hasContentDescription("Voltar")).onFirst().performClick()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
    }

    @Test
    fun doubleTapBackDuringTransition_popsOnlyCurrentScreen_onFourRoutes() {
        runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 1))
            container.categories.activateFromCatalog(setOf("humor"))
            container.workouts.create("Treino A")
            container.body.saveDay(LocalDate.of(2026, 12, 18), mapOf(BodyMetric.WEIGHT to 82_000))
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        composeRule.waitForText("Dias")

        // 1. Fotos (Treino -> Medidas -> Fotos de progresso -> voltar duas vezes -> fica em Medidas)
        composeRule.onNodeWithText("Treino").performClick()
        composeRule.waitForText("Começar")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Medidas"))
        composeRule.onNodeWithText("Medidas").performClick()
        composeRule.waitForText("Fotos de progresso")
        composeRule.onNodeWithText("Fotos de progresso").performScrollTo().performClick()
        composeRule.waitForText("Adicionar fotos")

        doubleTapBackDuringTransition()
        composeRule.onNodeWithText("Registrar medidas").assertIsDisplayed()

        // 2. Histórico de medida (Medidas -> Peso -> voltar duas vezes -> fica em Medidas)
        composeRule.onNodeWithText("Peso").performScrollTo().performClick()
        composeRule.waitForText("18/12")

        doubleTapBackDuringTransition()
        composeRule.onNodeWithText("Registrar medidas").assertIsDisplayed()

        // Volta para Treino normalmente.
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitForText("Medidas")

        // 3. Editor de exercício (Treino -> Exercícios -> Novo exercício -> voltar duas vezes -> fica em Exercícios)
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Exercícios"))
        composeRule.onNodeWithText("Exercícios").performClick()
        composeRule.waitUntilIdle {
            composeRule.onAllNodes(hasContentDescription("Novo exercício")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Novo exercício").performClick()
        composeRule.waitForText("Salvar")

        doubleTapBackDuringTransition()
        composeRule.onNodeWithText("Exercícios").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Novo exercício").assertIsDisplayed()

        // Volta para Treino -> Hoje -> Ajustes -> Categorias.
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitForText("Exercícios")
        composeRule.onAllNodesWithText("Hoje").onFirst().performClick()
        composeRule.waitForText("Check-in do dia")

        // 4. Categorias (Hoje -> Ajustes -> Gerenciar categorias -> voltar duas vezes -> fica em Ajustes)
        composeRule.onNodeWithContentDescription("Ajustes").performClick()
        composeRule.waitForText("Gerenciar categorias")
        composeRule.onNodeWithText("Gerenciar categorias").performScrollTo().performClick()
        composeRule.waitForText("Categorias")

        doubleTapBackDuringTransition()
        composeRule.onNodeWithText("Gerenciar categorias").assertIsDisplayed()
    }
}
