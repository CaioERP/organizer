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
        composeRule.waitForText("Medidas")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Histórico"))
        composeRule.onNodeWithText("Histórico").performClick()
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
        composeRule.waitForText("Medidas")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Histórico"))
        composeRule.onNodeWithText("Histórico").performClick()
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
        composeRule.waitForText("Medidas")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Histórico"))
        composeRule.onNodeWithText("Histórico").performClick()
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
}
