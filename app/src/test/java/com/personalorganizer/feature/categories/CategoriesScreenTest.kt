package com.personalorganizer.feature.categories

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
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
import org.junit.After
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
    @get:Rule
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
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        repo = CategoryRepository(db, LogicalDay(clock) { sp })
    }

    @After
    fun tearDown() {
        db.close()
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
}
