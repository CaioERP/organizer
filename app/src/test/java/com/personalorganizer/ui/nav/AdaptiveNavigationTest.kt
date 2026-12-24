package com.personalorganizer.ui.nav

import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.common.CONTENT_MAX_WIDTH
import com.personalorganizer.ui.common.WIDE_LAYOUT_MIN_DP
import com.personalorganizer.ui.common.usesNavigationRail
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Em telas largas a navegação vira trilho à esquerda e o conteúdo para de esticar. */
@RunWith(RobolectricTestRunner::class)
class AdaptiveNavigationTest {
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

    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun launch(hostWidth: androidx.compose.runtime.State<androidx.compose.ui.unit.Dp>? = null) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { File(tempFolder.newFolder(), "adaptive_nav_test.preferences_pb") },
        )
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        container = AppContainer(context = context, clock = clock, zone = { sp }, db = db, dataStore = dataStore)
        runBlocking {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
            container.categories.activateFromCatalog(setOf("humor"))
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                if (hostWidth == null) {
                    AppNav(container = container)
                } else {
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.width(hostWidth.value),
                    ) { AppNav(container = container) }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun railStartsExactlyAt600dp() {
        assertEquals(600, WIDE_LAYOUT_MIN_DP)
        assertFalse(usesNavigationRail(599.dp))
        assertTrue(usesNavigationRail(600.dp))
        assertEquals(640.dp, CONTENT_MAX_WIDTH)
    }

    @Test
    fun keyboardNeverHidesTheRailButHidesTheBottomBar() {
        assertTrue(shouldShowRail(wide = true, topLevelRoute = true))
        assertFalse(shouldShowRail(wide = true, topLevelRoute = false))
        assertFalse(shouldShowRail(wide = false, topLevelRoute = true))
        assertTrue(shouldShowBottomBar(wide = false, topLevelRoute = true, imeVisible = false))
        assertFalse(shouldShowBottomBar(wide = false, topLevelRoute = true, imeVisible = true))
        assertFalse(shouldShowBottomBar(wide = true, topLevelRoute = true, imeVisible = false))
    }

    @Test
    @Config(qualifiers = "w840dp-h1200dp")
    fun tablet_fiveTabsInLeftRail_noBottomBar_contentCappedAndCentered() {
        launch()
        val tabs = composeRule.onAllNodes(isTab)
        assertEquals(5, tabs.fetchSemanticsNodes().size)

        val rail = composeRule.onNodeWithTag("nav_rail").getBoundsInRoot()
        assertEquals(0.dp, rail.left)
        assertEquals(88.dp, rail.right)
        (0 until 5).forEach { i ->
            val b = tabs[i].getBoundsInRoot()
            assertTrue(b.left >= rail.left && b.right <= rail.right, "Tab $i outside rail: $b")
            assertTrue(b.bottom <= 1200.dp / 2 + 300.dp, "Tab $i should sit in the rail, not a bottom bar: $b")
        }
        // Empilhadas na vertical: nenhuma aba divide a linha com outra.
        assertTrue(tabs[1].getBoundsInRoot().top >= tabs[0].getBoundsInRoot().bottom - 1.dp)
        composeRule.onNode(isTab and hasText("Hoje")).assertIsSelected()

        val content = composeRule.onNodeWithTag("nav_content").getBoundsInRoot()
        assertEquals(640.dp, content.right - content.left)
        // Centralizado no espaço que sobra à direita do trilho: (840 - 88 - 640) / 2 = 56.
        assertEquals(88.dp + 56.dp, content.left)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun landscapePhone_railScrollsSoEveryTabIsReachable() {
        launch()
        composeRule.onNodeWithTag("nav_rail").assertIsDisplayed()
        listOf("Hoje", "Dias", "Cérebro", "Progresso", "Ajustes").forEach { label ->
            composeRule.onNode(isTab and hasText(label)).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "w840dp-h1200dp")
    fun crossingTheBreakpoint_keepsTheBackStack() {
        val width = androidx.compose.runtime.mutableStateOf(700.dp)
        launch(width)
        composeRule.onNode(isTab and hasText("Progresso")).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(isTab and hasText("Progresso")).assertIsSelected()
        composeRule.onNodeWithTag("nav_rail").assertExists()

        width.value = 599.dp
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_rail").assertDoesNotExist()
        // Se o NavHost fosse recriado, a pilha voltaria para "Hoje".
        composeRule.onNode(isTab and hasText("Progresso")).assertIsSelected()

        width.value = 700.dp
        composeRule.waitForIdle()
        composeRule.onNode(isTab and hasText("Progresso")).assertIsSelected()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun phone_keepsTheBottomBarAndNoRail() {
        launch()
        composeRule.onNodeWithTag("nav_rail").assertDoesNotExist()
        val tabs = composeRule.onAllNodes(isTab)
        assertEquals(5, tabs.fetchSemanticsNodes().size)
        (0 until 5).forEach { i ->
            assertTrue(tabs[i].getBoundsInRoot().top > 740.dp / 2, "Tab $i should be at the bottom")
        }
    }
}
