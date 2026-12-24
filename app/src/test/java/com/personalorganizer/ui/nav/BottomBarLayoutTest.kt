package com.personalorganizer.ui.nav

import com.personalorganizer.testing.waitForText
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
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
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp")
class BottomBarLayoutTest {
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
    private var fontScale by mutableStateOf(1f)

    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { File(tempFolder.newFolder(), "bottom_bar_test.preferences_pb") },
        )
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        container = AppContainer(
            context = context,
            clock = clock,
            zone = { sp },
            db = db,
            dataStore = dataStore,
        )
        runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
            container.categories.activateFromCatalog(setOf("humor"))
        }
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    AppNav(container = container)
                }
            }
        }
        composeRule.waitForText("Dias")
    }

    @Test
    fun everyTab_isAtLeast64dpSquare() {
        val tabs = composeRule.onAllNodes(isTab)
        assertEquals(5, tabs.fetchSemanticsNodes().size)
        (0 until 5).forEach { index ->
            val bounds = tabs[index].getBoundsInRoot()
            assertTrue((bounds.right - bounds.left) >= 64.dp, "Tab $index width was ${(bounds.right - bounds.left)}")
            assertTrue((bounds.bottom - bounds.top) >= 64.dp, "Tab $index height was ${(bounds.bottom - bounds.top)}")
        }
    }

    @Test
    fun progressLabel_fitsInsideItsTab() {
        // O Robolectric mede texto com métricas simuladas (1px por caractere), então
        // didOverflowWidth não é confiável aqui: validamos a geometria da aba e do rótulo.
        val label = composeRule.onNodeWithText("Progresso", useUnmergedTree = true)
        label.assertIsDisplayed()
        val tabBounds = composeRule.onNode(isTab and hasText("Progresso")).getBoundsInRoot()
        val labelBounds = label.getBoundsInRoot()
        assertTrue(labelBounds.left >= tabBounds.left && labelBounds.right <= tabBounds.right, "Label  outside tab ")
        assertTrue(tabBounds.right <= 360.dp, "Tab  exceeds screen width")
    }

/** Com a fonte em 200%, os cinco rótulos ficam inteiros, do mesmo tamanho e dentro da aba. */
    private fun assertNavigationLabelsFitAtFontScaleTwo() {
        fontScale = 2f
        composeRule.waitForIdle()
        val scales = listOf("Hoje", "Dias", "Cérebro", "Progresso", "Ajustes").map { name ->
            // O TalkBack lê o nome inteiro, mesmo que o desenho precise cortar.
            val tab = composeRule.onNode(isTab and hasText(name)).getBoundsInRoot()
            val label = composeRule.onNode(hasText(name) and hasAnyAncestor(isTab), useUnmergedTree = true)
            val layouts = mutableListOf<TextLayoutResult>()
            label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals(name.length, layout.getLineEnd(0, visibleEnd = true), "$name cortado")
            // `didOverflowWidth` não serve aqui: compara a caixa justa com a largura máxima do parágrafo.
            val lineWidth = layout.getLineRight(0) - layout.getLineLeft(0)
            assertTrue(!layout.isLineEllipsized(0) && lineWidth <= layout.size.width, "$name não cabe")
            val bounds = label.getBoundsInRoot()
            assertTrue(bounds.left >= tab.left && bounds.right <= tab.right, "$name fora da aba")
            layout.layoutInput.density.fontScale
        }
        assertEquals(listOf(1.2f), scales.distinct())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun bottomBarLabels_stayWholeWithLargeFont() = assertNavigationLabelsFitAtFontScaleTwo()

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w840dp-h1200dp")
    fun railLabels_stayWholeWithLargeFont() = assertNavigationLabelsFitAtFontScaleTwo()

    @Test
    fun todayScreen_iconOnlyButtonsHaveContentDescription() {
        val buttons = composeRule.onAllNodes(isButton).fetchSemanticsNodes()
        buttons.forEach { node ->
            val hasText = node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.isNotBlank() } == true
            if (!hasText) {
                val cd = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                assertTrue(cd.any { it.isNotBlank() }, "Icon-only button without contentDescription: ${node.config}")
            }
        }
        // sanity: o rótulo da aba de ajustes existe nos recursos
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(context.getString(R.string.tab_settings).isNotBlank())
    }
}
