package com.personalorganizer.feature.training.builder

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.data.catalog.WorkoutTemplates
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.WorkoutRepository
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class WorkoutTemplatesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant(), sp)
    private lateinit var db: AppDatabase
    private lateinit var exercises: ExerciseRepository
    private lateinit var workouts: WorkoutRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        exercises = ExerciseRepository(db, clock)
        workouts = WorkoutRepository(db, clock, exercises)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun useTemplate_doubleTap_createsOnce() = runBlocking {
        val full = WorkoutTemplates.all.single { it.key == "corpo_inteiro" }
        val vm = WorkoutTemplatesViewModel(workouts)
        var created = 0

        vm.useTemplate(full) { created++ }
        vm.useTemplate(full) { created++ }

        withTimeout(5_000) { while (created == 0) kotlinx.coroutines.yield() }
        assertEquals(1, workouts.observeSummaries().first().size)
    }

    @Test
    fun cards_listExercisesBeforeCreating() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WorkoutTemplatesContent(
                    templates = WorkoutTemplates.all,
                    busy = false,
                    onBack = {},
                    onUseTemplate = {},
                )
            }
        }
        composeRule.onNodeWithText("ABC").assertIsDisplayed()
        composeRule.onNodeWithText("Treino A: peito e tríceps").assertIsDisplayed()
        composeRule.onNodeWithText("Supino reto", substring = true).assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Corpo inteiro"))
        composeRule.onNodeWithText("Corpo inteiro").assertIsDisplayed()
        composeRule.onNodeWithText("Prancha", substring = true).assertIsDisplayed()
    }

    @Test
    fun useTemplate_tapAfterDone_doesNotCreateAgain() = runBlocking {
        val full = WorkoutTemplates.all.single { it.key == "corpo_inteiro" }
        val vm = WorkoutTemplatesViewModel(workouts)
        var created = 0

        vm.useTemplate(full) { created++ }
        withTimeout(5_000) { while (created == 0) kotlinx.coroutines.yield() }
        vm.useTemplate(full) { created++ }
        kotlinx.coroutines.delay(500)

        assertEquals(1, created)
        assertEquals(1, workouts.observeSummaries().first().size)
    }
}
