package com.personalorganizer.feature.training

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.WorkoutRepository
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.WorkoutSummary
import com.personalorganizer.feature.training.builder.WorkoutNameDialog
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TrainingScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.of(2026, 12, 24)
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant(), sp)
    private lateinit var db: AppDatabase
    private lateinit var workouts: WorkoutRepository
    private lateinit var logicalDay: LogicalDay

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val exercises = ExerciseRepository(db, clock)
        workouts = WorkoutRepository(db, clock, exercises)
        logicalDay = LogicalDay(clock = clock, zone = { sp })
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun renderContent(state: TrainingUiState, fontScale: Float = 1f) {
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    TrainingContent(
                        state = state,
                        onOpenWorkout = {},
                        onOpenTemplates = {},
                        onOpenExercises = {},
                        onCreateWorkout = {},
                        onRenameWorkout = { _, _ -> },
                        onDuplicateWorkout = {},
                        onMoveWorkout = { _, _ -> },
                        onDeleteWorkout = {},
                    )
                }
            }
        }
    }

    @Test
    fun firstUse_offersTemplateAndScratch() {
        renderContent(TrainingUiState(loaded = true, today = today, workouts = emptyList()))

        composeRule.onNodeWithText("Monte seu primeiro treino ou comece por um modelo").assertIsDisplayed()
        composeRule.onNodeWithText("Usar um modelo").assertIsDisplayed()
        composeRule.onNodeWithText("Montar do zero").assertIsDisplayed()
        composeRule.onNodeWithText("Exercícios").assertIsDisplayed()
    }

    @Test
    fun loading_showsNeitherEmptyNorList() {
        renderContent(TrainingUiState(loaded = false, today = today, workouts = emptyList()))

        composeRule.onNodeWithText("Treino").assertIsDisplayed()
        composeRule.onNodeWithText("Monte seu primeiro treino ou comece por um modelo").assertDoesNotExist()
        composeRule.onNodeWithText("Montar treino").assertDoesNotExist()
        composeRule.onNodeWithText("Exercícios").assertDoesNotExist()
    }

    @Test
    fun suggestedCard_isReadAsOneNode() {
        val summary = WorkoutSummary(
            id = 2L,
            name = "Treino B",
            exerciseCount = 6,
            lastDoneDay = today.minusDays(6),
            suggested = true,
        )
        renderContent(TrainingUiState(loaded = true, today = today, workouts = listOf(summary)))

        composeRule.onNodeWithContentDescription("Treino B, sugerido, 6 exercícios, último há 6 dias")
            .assertIsDisplayed()
    }

    @Test
    fun metadata_allShapes() {
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals(
            "6 exercícios, último há 6 dias",
            workoutMetadata(resources, WorkoutSummary(1, "A", 6, today.minusDays(6), false), today),
        )
        assertEquals(
            "3 exercícios, último hoje",
            workoutMetadata(resources, WorkoutSummary(1, "A", 3, today, false), today),
        )
        assertEquals(
            "3 exercícios, último ontem",
            workoutMetadata(resources, WorkoutSummary(1, "A", 3, today.minusDays(1), false), today),
        )
        assertEquals(
            "4 exercícios, ainda não feito",
            workoutMetadata(resources, WorkoutSummary(1, "A", 4, null, false), today),
        )
        assertEquals(
            "1 exercício, ainda não feito",
            workoutMetadata(resources, WorkoutSummary(1, "A", 1, null, false), today),
        )
        assertEquals(
            "sem exercícios",
            workoutMetadata(resources, WorkoutSummary(1, "A", 0, null, false), today),
        )
    }

    @Test
    fun delete_undo_keepsWorkout() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            runBlocking {
                val id = workouts.create("Treino A")
                val vm = TrainingViewModel(workouts, logicalDay)
                val job = launch { vm.state.collect {} }
                withTimeout(5_000) { vm.state.first { it.loaded && it.workouts.size == 1 } }

                vm.deleteWorkout(id, windowMs = Long.MAX_VALUE)
                withTimeout(5_000) { vm.state.first { it.workouts.isEmpty() } }

                vm.undoDelete()
                val restored = withTimeout(5_000) { vm.state.first { it.workouts.size == 1 } }
                assertEquals(listOf(id), restored.workouts.map { it.id })
                job.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun delete_leavingScreen_writes() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            runBlocking {
                val id = workouts.create("Treino A")
                val vm = TrainingViewModel(workouts, logicalDay)
                val job = launch { vm.state.collect {} }
                withTimeout(5_000) { vm.state.first { it.loaded && it.workouts.size == 1 } }

                vm.deleteWorkout(id, windowMs = Long.MAX_VALUE)
                vm.flushPending()

                withTimeout(5_000) { while (workouts.observeSummaries().first().isNotEmpty()) kotlinx.coroutines.yield() }
                assertTrue(workouts.observeSummaries().first().isEmpty())
                job.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun createDialog_doubleTap_createsOne() {
        val created = mutableListOf<String>()
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                var showDialog by remember { mutableStateOf(false) }
                Box(modifier = Modifier.fillMaxSize()) {
                    Button(onClick = { showDialog = true }) { Text("Abrir") }
                    if (showDialog) {
                        WorkoutNameDialog(
                            initial = null,
                            onDismiss = {},
                            onConfirm = { created += it },
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithText("Abrir").performClick()
        composeRule.onNodeWithText("Criar").performClick()
        composeRule.onNodeWithText("Dê um nome ao treino").assertIsDisplayed()
        assertTrue(created.isEmpty())

        composeRule.onNodeWithText("Nome do treino").performTextInput("Treino X")
        composeRule.onNodeWithText("Criar").performClick()
        composeRule.onNodeWithText("Criar").performClick()
        assertEquals(listOf("Treino X"), created)

        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            runBlocking {
                val vm = TrainingViewModel(workouts, logicalDay)
                var done = 0
                vm.create("Treino Y") { done++ }
                vm.create("Treino Y") { done++ }
                withTimeout(5_000) { while (done == 0) kotlinx.coroutines.yield() }
                assertEquals(1, workouts.observeSummaries().first().size)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun font2_at360dp_noClipping() {
        val state = TrainingUiState(
            loaded = true,
            today = today,
            workouts = listOf(
                WorkoutSummary(1, "Treino A: peito, ombro anterior e tríceps pesado", 6, today.minusDays(6), true),
                WorkoutSummary(2, "Treino B", 5, today.minusDays(2), false),
            ),
        )
        renderContent(state, fontScale = 2f)

        val badge = composeRule.onNodeWithText("Sugerido").assertIsDisplayed().getBoundsInRoot()
        assertTrue(badge.right <= 360.dp, "badge clipped: $badge")
        val menu = composeRule.onNodeWithContentDescription("Mais opções para Treino A: peito, ombro anterior e tríceps pesado")
            .assertIsDisplayed()
            .getBoundsInRoot()
        assertTrue(menu.right <= 360.dp, "menu clipped: $menu")
    }
}
