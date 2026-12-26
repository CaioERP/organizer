package com.personalorganizer.feature.training.evolution

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseHistoryRow
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.testing.waitForText
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Rule
import org.junit.Test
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
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp-xhdpi")
class EvolutionScreenTest {
    @get:Rule(order = 0)
    val cleanup = CloseAfterUiRule()

    @get:Rule(order = 1)
    val tempFolder = TemporaryFolder()

    @get:Rule(order = 2)
    val composeRule = createComposeRule()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.of(2026, 12, 24)

    private fun render(state: EvolutionUiState, fontScale: Float = 1f, onOpenExercise: (Long) -> Unit = {}) {
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    EvolutionContent(state = state, onBack = {}, onOpenExercise = onOpenExercise)
                }
            }
        }
    }

    @Test
    fun week_loading_showsNeitherEmptyNorBars() {
        render(EvolutionUiState(loaded = false, today = today))

        composeRule.onNodeWithText("Evolução").assertIsDisplayed()
        composeRule.onNodeWithText("Nenhuma série nesta semana ainda").assertDoesNotExist()
    }

    @Test
    fun week_barsHaveNameAndNumber() {
        render(
            EvolutionUiState(
                loaded = true,
                today = today,
                weekSets = listOf(
                    MuscleWeekSetsUi(MuscleGroup.CHEST, 12),
                    MuscleWeekSetsUi(MuscleGroup.BACK, 6),
                ),
                maxWeekSets = 12,
                exercises = emptyList(),
            ),
        )

        composeRule.onNodeWithText("Séries por músculo nesta semana").assertIsDisplayed()
        val chestNode = composeRule.onNodeWithContentDescription("Peito, 12 séries")
        chestNode.assertIsDisplayed()
        assertEquals(0, chestNode.fetchSemanticsNode().children.size)

        val backNode = composeRule.onNodeWithContentDescription("Costas, 6 séries")
        backNode.assertIsDisplayed()
        assertTrue(chestNode.getBoundsInRoot().top < backNode.getBoundsInRoot().top)

        composeRule.onNodeWithText("12").assertIsDisplayed()
        composeRule.onNodeWithText("6").assertIsDisplayed()
        composeRule.onNodeWithText("Ombros").assertDoesNotExist()
        composeRule.onNodeWithText("Nenhuma série nesta semana ainda").assertDoesNotExist()
    }

    @Test
    fun week_unsortedAndWithZero_sortsBySetsThenOrdinal_andOmitsZero() {
        assertEquals(
            listOf(
                MuscleWeekSetsUi(MuscleGroup.SHOULDERS, 4),
                MuscleWeekSetsUi(MuscleGroup.CHEST, 2),
                MuscleWeekSetsUi(MuscleGroup.BACK, 2),
            ),
            weekMuscleRows(
                linkedMapOf(
                    MuscleGroup.ABS to 0,
                    MuscleGroup.BACK to 2,
                    MuscleGroup.SHOULDERS to 4,
                    MuscleGroup.CHEST to 2,
                ),
            ),
        )

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(tempFolder.newFolder(), "evo_order_test.preferences_pb")
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant(), sp)
        cleanup.onClose { scope.cancel() }
        val container = cleanup.register(
            AppContainer(
                context = context,
                clock = clock,
                zone = { sp },
                db = db,
                dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }),
                appScope = scope,
            ),
        )
        runBlocking {
            val back = container.exercises.create(
                ExerciseDraft("Remada", MuscleGroup.BACK, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
            )
            val chest = container.exercises.create(
                ExerciseDraft("Supino", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
            )
            val shoulders = container.exercises.create(
                ExerciseDraft("Desenvolvimento", MuscleGroup.SHOULDERS, ExerciseType.LOAD_REPS, Equipment.DUMBBELL, 2_000, null),
            )
            val abs = container.exercises.create(
                ExerciseDraft("Abdominal", MuscleGroup.ABS, ExerciseType.BODYWEIGHT, null, 0, null),
            )
            val s = (container.sessions.start(null) as StartResult.Started).id
            container.sessions.addExercises(s, listOf(back, chest, shoulders, abs))
            val session = container.sessions.observeSession(s).first()!!
            suspend fun confirmWorkSets(exIndex: Int, count: Int, values: SetValues) {
                val ex = session.exercises[exIndex]
                while (container.sessions.observeSession(s).first()!!.exercises[exIndex].sets.size < count) {
                    container.sessions.addSet(ex.id, warmup = false)
                }
                container.sessions.observeSession(s).first()!!.exercises[exIndex].sets.take(count).forEach { set ->
                    container.sessions.updateValues(set.id, values)
                    container.sessions.confirm(set.id)
                }
            }
            confirmWorkSets(0, 2, SetValues(loadGrams = 50_000, reps = 8))
            confirmWorkSets(1, 2, SetValues(loadGrams = 40_000, reps = 10))
            confirmWorkSets(2, 4, SetValues(loadGrams = 20_000, reps = 12))
            // Abdômen só com aquecimento: zero séries de trabalho, deve ser omitido.
            val absEx = session.exercises[3]
            container.sessions.addSet(absEx.id, warmup = true)
            val warmupId = container.sessions.observeSession(s).first()!!
                .exercises[3].sets.first { it.warmup }.id
            container.sessions.updateValues(warmupId, SetValues(reps = 15))
            container.sessions.confirm(warmupId)
            container.sessions.finish(s)
        }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                EvolutionScreen(container = container, onBack = {}, onOpenExercise = {})
            }
        }
        composeRule.waitForText("Ombros")

        val shouldersNode = composeRule.onNodeWithContentDescription("Ombros, 4 séries").assertIsDisplayed()
        val chestNode = composeRule.onNodeWithContentDescription("Peito, 2 séries").assertIsDisplayed()
        val backNode = composeRule.onNodeWithContentDescription("Costas, 2 séries").assertIsDisplayed()
        assertTrue(shouldersNode.getBoundsInRoot().top < chestNode.getBoundsInRoot().top)
        assertTrue(chestNode.getBoundsInRoot().top < backNode.getBoundsInRoot().top)
        composeRule.onNodeWithText("Abdômen").assertDoesNotExist()
    }

    @Test
    fun week_empty() {
        render(
            EvolutionUiState(
                loaded = true,
                today = today,
                weekSets = emptyList(),
                maxWeekSets = 0,
                exercises = emptyList(),
            ),
        )

        composeRule.onNodeWithText("Séries por músculo nesta semana").assertIsDisplayed()
        composeRule.onNodeWithText("Nenhuma série nesta semana ainda").assertIsDisplayed()
    }

    @Test
    fun exercises_showsNameRecordAndLastDate_andOpens() {
        val opened = mutableListOf<Long>()
        render(
            EvolutionUiState(
                loaded = true,
                today = today,
                weekSets = listOf(MuscleWeekSetsUi(MuscleGroup.CHEST, 3)),
                maxWeekSets = 3,
                exercises = listOf(
                    ExerciseHistoryRow(
                        exerciseId = 7L,
                        name = "Supino reto",
                        type = ExerciseType.LOAD_REPS,
                        lastDay = LocalDate.of(2026, 12, 18),
                        record = SetValues(loadGrams = 45_000, reps = 6),
                    ),
                    ExerciseHistoryRow(
                        exerciseId = 8L,
                        name = "Remada curvada",
                        type = ExerciseType.LOAD_REPS,
                        lastDay = LocalDate.of(2025, 11, 5),
                        record = SetValues(loadGrams = 50_000, reps = 8),
                    ),
                ),
            ),
            onOpenExercise = { opened += it },
        )

        composeRule.onNodeWithText("Exercícios").assertIsDisplayed()
        composeRule.onNodeWithText("Recorde 45 kg × 6, última vez 18/12").assertIsDisplayed()
        composeRule.onNodeWithText("Recorde 50 kg × 8, última vez 05/11/2025").assertIsDisplayed()
        composeRule.onNodeWithText("Supino reto").performClick()
        assertEquals(listOf(7L), opened)
    }

    @Test
    fun exercises_supportingFormatsAllExerciseTypes_andOmitsRecordWhenMissing() {
        render(
            EvolutionUiState(
                loaded = true,
                today = today,
                exercises = listOf(
                    ExerciseHistoryRow(
                        exerciseId = 1L,
                        name = "Prancha",
                        type = ExerciseType.TIME,
                        lastDay = LocalDate.of(2026, 12, 18),
                        record = SetValues(seconds = 90),
                    ),
                    ExerciseHistoryRow(
                        exerciseId = 2L,
                        name = "Corrida",
                        type = ExerciseType.CARDIO,
                        lastDay = LocalDate.of(2026, 12, 19),
                        record = SetValues(seconds = 1_800, distanceMeters = 5_000),
                    ),
                    ExerciseHistoryRow(
                        exerciseId = 3L,
                        name = "Barra fixa",
                        type = ExerciseType.BODYWEIGHT,
                        lastDay = LocalDate.of(2026, 12, 20),
                        record = SetValues(reps = 12),
                    ),
                    ExerciseHistoryRow(
                        exerciseId = 4L,
                        name = "Aquecimento",
                        type = ExerciseType.LOAD_REPS,
                        lastDay = LocalDate.of(2026, 12, 21),
                        record = null,
                    ),
                ),
            ),
        )

        composeRule.onNodeWithText("Recorde 1min30, última vez 18/12").assertIsDisplayed()
        composeRule.onNodeWithText("Recorde 30min, 5 km, última vez 19/12").assertIsDisplayed()
        composeRule.onNodeWithText("Recorde 12 reps, última vez 20/12").assertIsDisplayed()
        composeRule.onNodeWithText("última vez 21/12").assertIsDisplayed()
    }

    @Test
    fun week_observesRepositoryWithVirtualTime() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(tempFolder.newFolder(), "evo_vm_test.preferences_pb")
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant(), sp)
        cleanup.onClose { scope.cancel() }
        val container = cleanup.register(
            AppContainer(
                context = context,
                clock = clock,
                zone = { sp },
                db = db,
                dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }),
                appScope = scope,
            ),
        )
        runBlocking {
            val ex = container.exercises.create(
                ExerciseDraft("Supino", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
            )
            val s = (container.sessions.start(null) as StartResult.Started).id
            container.sessions.addExercises(s, listOf(ex))
            val setId = container.sessions.observeSession(s).first()!!.exercises.single().sets.first().id
            container.sessions.updateValues(setId, SetValues(loadGrams = 40_000, reps = 8))
            container.sessions.confirm(setId)
            container.sessions.finish(s)
        }

        val dispatcher = StandardTestDispatcher()
        val testScope = TestScope(dispatcher)
        val vm = EvolutionViewModel(container.history, container.logicalDay)
        val collected = mutableListOf<EvolutionUiState>()
        val job = testScope.launch { vm.state.collect { collected += it } }
        testScope.runCurrent()
        testScope.advanceTimeBy(100)
        testScope.runCurrent()
        job.cancel()

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                EvolutionScreen(container = container, onBack = {}, onOpenExercise = {})
            }
        }
        composeRule.waitForText("Peito")
        composeRule.onNode(hasContentDescription("Peito, 1 série") or hasText("Peito")).assertIsDisplayed()
        assertTrue(collected.isNotEmpty())
    }

    @Test
    fun font2_at360dp_noClipping() {
        render(
            EvolutionUiState(
                loaded = true,
                today = today,
                weekSets = listOf(
                    MuscleWeekSetsUi(MuscleGroup.QUADS, 12),
                    MuscleWeekSetsUi(MuscleGroup.CHEST, 6),
                ),
                maxWeekSets = 12,
                exercises = listOf(
                    ExerciseHistoryRow(
                        exerciseId = 1L,
                        name = "Desenvolvimento unilateral alternado com halteres",
                        type = ExerciseType.LOAD_REPS,
                        lastDay = LocalDate.of(2026, 12, 18),
                        record = SetValues(loadGrams = 45_000, reps = 8),
                    ),
                ),
            ),
            fontScale = 2f,
        )

        val muscleBounds = composeRule.onNodeWithContentDescription("Quadríceps, 12 séries").getBoundsInRoot()
        assertTrue(muscleBounds.right <= 360.dp, "músculo cortado: $muscleBounds")
        val rowBounds = composeRule.onNodeWithText("Desenvolvimento unilateral alternado com halteres").getBoundsInRoot()
        assertTrue(rowBounds.right <= 360.dp, "exercício cortado: $rowBounds")
        val supportingBounds = composeRule.onNodeWithText("Recorde 45 kg × 8, última vez 18/12").getBoundsInRoot()
        assertTrue(supportingBounds.right <= 360.dp, "subtítulo cortado: $supportingBounds")
    }
}
