package com.personalorganizer.ui.nav

import com.personalorganizer.testing.waitForText
import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.activity.ComponentActivity
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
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
    private val composeRule = createAndroidComposeRule<ComponentActivity>()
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
        composeRule.waitForText("Dias")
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
        listOf("Hoje", "Dias", "Treino", "Cérebro", "Progresso").forEach { label ->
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

    /** Entrega insets de janela à raiz do Compose, como o sistema faria com barras e recorte de câmera. */
    private fun dispatchInsets(startDp: Int = 0, endDp: Int = 0, bottomDp: Int = 0, imeDp: Int = 0, cutoutStartDp: Int = 0, cutoutEndDp: Int = 0, topDp: Int = 0) {
        val density = composeRule.density.density
        fun px(dp: Int) = (dp * density).toInt()
        composeRule.runOnUiThread {
            val content = composeRule.activity.findViewById<ViewGroup>(android.R.id.content)
            val builder = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(px(startDp), px(topDp), px(endDp), px(bottomDp)))
                .setVisible(WindowInsetsCompat.Type.systemBars(), true)
            if (cutoutStartDp > 0 || cutoutEndDp > 0) {
                builder.setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(px(cutoutStartDp), 0, px(cutoutEndDp), 0))
            }
            if (imeDp > 0) {
                builder.setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px(imeDp)))
                    .setVisible(WindowInsetsCompat.Type.ime(), true)
            }
            ViewCompat.dispatchApplyWindowInsets(content.getChildAt(0), builder.build())
        }
        composeRule.waitForIdle()
    }

    @Test
    @Config(qualifiers = "w840dp-h1200dp")
    fun rail_isRailWidthPlusTheStartInset_andTabsStayInsideIt() {
        launch()
        dispatchInsets(startDp = 48)

        val rail = composeRule.onNodeWithTag("nav_rail").getBoundsInRoot()
        assertEquals(0.dp, rail.left)
        assertEquals(88.dp + 48.dp, rail.right)
        val tabs = composeRule.onAllNodes(isTab)
        (0 until 5).forEach { i ->
            val b = tabs[i].getBoundsInRoot()
            assertTrue(b.left >= 48.dp && b.right <= rail.right, "Tab $i should clear the start inset: $b")
        }
    }

    @Test
    @Config(qualifiers = "w700dp-h400dp")
    fun content_staysBetweenTheRailAndTheEndInset() {
        launch()
        dispatchInsets(startDp = 30, endDp = 40)

        val rail = composeRule.onNodeWithTag("nav_rail").getBoundsInRoot()
        assertEquals(88.dp + 30.dp, rail.right)
        val content = composeRule.onNodeWithTag("nav_content").getBoundsInRoot()
        assertEquals(rail.right, content.left)
        assertEquals(700.dp - 40.dp, content.right)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun bottomBar_keepsItsTabsOutOfTheSideInsets() {
        launch()
        // Recorte de câmera nas laterais (paisagem): só o displayCutout, sem barra de navegação lateral.
        dispatchInsets(cutoutStartDp = 20, cutoutEndDp = 20)

        val tabs = composeRule.onAllNodes(isTab)
        assertTrue(tabs[0].getBoundsInRoot().left >= 20.dp, "first tab under the start inset")
        assertTrue(tabs[4].getBoundsInRoot().right <= 340.dp, "last tab under the end inset")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun rail_withTheKeyboardUp_scrollsAboveIt() {
        launch()
        dispatchInsets(imeDp = 150)

        composeRule.onNode(isTab and hasText("Progresso")).performScrollTo()
        val b = composeRule.onNode(isTab and hasText("Progresso")).getBoundsInRoot()
        assertTrue(b.bottom <= 360.dp - 150.dp, "last tab hidden behind the keyboard: $b")
    }

    @Test
    @Config(qualifiers = "w1000dp-h600dp")
    fun routeFrame_capsOrdinaryRoutesAndInsetsThem_butThePhotoKeepsTheWholeScreen() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                Column {
                    Box(Modifier.height(100.dp)) { RouteFrame(fullWidth = false) { Box(Modifier.fillMaxSize().testTag("capped")) } }
                    Box(Modifier.height(100.dp)) { RouteFrame(fullWidth = true) { Box(Modifier.fillMaxSize().testTag("full")) } }
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(640.dp, composeRule.onNodeWithTag("capped").getBoundsInRoot().let { it.right - it.left })
        assertEquals(1000.dp, composeRule.onNodeWithTag("full").getBoundsInRoot().let { it.right - it.left })

        // Recuos grandes: a rota comum cede espaço a eles; a foto ignora e segue de ponta a ponta.
        dispatchInsets(startDp = 400, endDp = 400)
        val capped = composeRule.onNodeWithTag("capped").getBoundsInRoot()
        assertEquals(400.dp, capped.left)
        assertEquals(600.dp, capped.right)
        val full = composeRule.onNodeWithTag("full").getBoundsInRoot()
        assertEquals(0.dp, full.left)
        assertEquals(1000.dp, full.right)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun trainingTitle_sitsAtTheSameHeightAsToday() {
        launch()
        dispatchInsets(topDp = 32, bottomDp = 48)
        // O cabeçalho de Hoje começa pela data; é essa margem que o título de Treino repete.
        val today = composeRule.onNode(hasText("dezembro", substring = true)).getUnclippedBoundsInRoot().top

        composeRule.onNode(isTab and hasText("Treino")).performClick()
        composeRule.waitForText("Montar do zero")

        val training = composeRule.onNode(hasText("Treino") and !isTab).getUnclippedBoundsInRoot().top
        assertEquals(today, training)
    }
}
