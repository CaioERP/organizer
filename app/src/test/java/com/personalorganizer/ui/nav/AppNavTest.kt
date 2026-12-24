package com.personalorganizer.ui.nav

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.performScrollTo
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
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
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

    /**
     * As configurações chegam do DataStore em outra thread, então `waitForIdle()` não basta: espera a tela
     * que depende delas aparecer.
     */
    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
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
        waitForText("Dias")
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
        waitForText("Vamos montar seu dia")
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
        waitForText("Dias")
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
        composeRule.waitUntil(timeoutMillis = 5_000) { consumed }
        composeRule.waitForIdle()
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
        composeRule.waitUntil(timeoutMillis = 5_000) { consumed }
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
        composeRule.waitUntil(timeoutMillis = 5_000) { consumed }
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
        composeRule.waitUntil(timeoutMillis = 5_000) { consumed }
        composeRule.waitForIdle()
        kotlin.test.assertTrue(consumed)
        composeRule.onAllNodesWithText("Hoje").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("Concluir o dia").assertDoesNotExist()
    }

    @Test
    fun bottomBar_hasFiveTabs_andSettingsTabOpensSettings() {
        runBlocking { container.settings.completeOnboarding(LocalDate.of(2026, 12, 19)) }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                AppNav(container = container)
            }
        }
        waitForText("Dias")
        listOf("Hoje", "Dias", "Cérebro", "Progresso", "Ajustes").forEach {
            composeRule.onAllNodesWithText(it).onFirst().assertIsDisplayed()
        }
        composeRule.onNodeWithContentDescription("Ajustes").assertDoesNotExist()
        composeRule.onAllNodesWithText("Ajustes").assertCountEquals(1)
        composeRule.onNodeWithText("Ajustes").performClick()
        composeRule.waitForIdle()
        // tab label + screen title
        composeRule.onAllNodesWithText("Ajustes").assertCountEquals(2)
        composeRule.onNodeWithText("Seu nome").assertIsDisplayed()
        composeRule.onNodeWithText("←").assertDoesNotExist()
    }

    @Test
    fun appNav_saveLinkBeforeOnboarding_opensAfterOnboarding() {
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
        composeRule.waitForIdle()
        kotlin.test.assertFalse(consumed)
        composeRule.onNodeWithText("Vamos montar seu dia").assertIsDisplayed()

        runBlocking { container.settings.completeOnboarding(LocalDate.of(2026, 12, 19)) }
        composeRule.waitUntil(timeoutMillis = 5_000) { consumed }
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
        waitForText("Dias")
        composeRule.onNodeWithText("Ajustes").performClick()
        waitForText("Seu nome")
        composeRule.onNodeWithText("Gerenciar categorias").performScrollTo().performClick()
        waitForText("Nova categoria")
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
        waitForText("Nova categoria")
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        waitForText("Seu nome")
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
        waitForText("Nova categoria")
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        waitForText("Seu nome")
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
        composeRule.waitUntil(timeoutMillis = 5_000) { consumed }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Salvar link").onFirst().assertIsDisplayed()

        // O link entrou por cima da pilha restaurada, não de uma nova.
        composeRule.onNodeWithContentDescription("Fechar").performClick()
        waitForText("Nova categoria")
    }
}
