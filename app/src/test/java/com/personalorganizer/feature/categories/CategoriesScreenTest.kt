package com.personalorganizer.feature.categories

import com.personalorganizer.testing.CloseAfterUiRule
import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class CategoriesScreenTest {
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private lateinit var db: AppDatabase
    private lateinit var repo: CategoryRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        closeAfterUi.register(db)
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        repo = CategoryRepository(db, LogicalDay(clock) { sp })
    }

    @Test
    fun catalogSection_listsInactiveTemplates() {
        runBlocking { repo.activateFromCatalog(listOf("agua")) }
        val vm = CategoriesViewModel(repo)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CategoriesScreen(
                    viewModel = vm,
                    onBack = {},
                    onCreateNew = {},
                    onEdit = {},
                )
            }
        }
        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            vm.state.value.active.size == 1
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ativas").assertIsDisplayed()
        composeRule.onNodeWithText("Do catálogo").assertIsDisplayed()
        composeRule.onNodeWithText("💧 Água").assertIsDisplayed()
        composeRule.onNodeWithText("🏃 Exercício").assertIsDisplayed()
    }

    @Test
    fun archive_movesToArchivedSection() {
        runBlocking { repo.activateFromCatalog(listOf("agua")) }
        val vm = CategoriesViewModel(repo)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CategoriesScreen(
                    viewModel = vm,
                    onBack = {},
                    onCreateNew = {},
                    onEdit = {},
                )
            }
        }
        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            vm.state.value.active.size == 1
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Arquivar").performClick()

        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            vm.state.value.archived.size == 1 && vm.state.value.active.isEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Arquivadas"))
        composeRule.onNodeWithText("Arquivadas").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Restaurar"))
        composeRule.onNodeWithText("Restaurar").assertIsDisplayed()
    }

    @Test
    fun activeRow_controlsHave48dpTouchTargetsAndDescriptions() {
        runBlocking { repo.activateFromCatalog(listOf("agua", "humor")) }
        val vm = CategoriesViewModel(repo)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CategoriesScreen(viewModel = vm, onBack = {}, onCreateNew = {}, onEdit = {})
            }
        }
        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            vm.state.value.active.size == 2
        }
        composeRule.waitForIdle()

        // Com duas ativas, a primeira só desce e a segunda só sobe.
        composeRule.onNodeWithContentDescription("Descer").assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        composeRule.onNodeWithContentDescription("Subir").assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        composeRule.onAllNodesWithContentDescription("Arrastar para reordenar").assertCountEquals(2)
        composeRule.onAllNodesWithContentDescription("Arrastar para reordenar")[0]
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
    }
}
