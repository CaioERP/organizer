package com.personalorganizer.feature.training.builder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.repo.Exercise
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.WorkoutItem
import com.personalorganizer.domain.workout.WorkoutTarget
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp")
class WorkoutBuilderScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun item(id: Long, name: String, supersetWithNext: Boolean = false) = WorkoutItem(
        id = id,
        exercise = Exercise(
            id = id,
            catalogKey = null,
            name = name,
            muscle = MuscleGroup.CHEST,
            type = ExerciseType.LOAD_REPS,
            equipment = Equipment.BARBELL,
            loadStepGrams = 2_500,
            note = null,
            defaultRestSeconds = 90,
            mediaKind = null,
            mediaValue = null,
            archived = false,
        ),
        target = WorkoutTarget(sets = 3, warmupSets = 0, repsMin = 8, repsMax = 10, seconds = null, restSeconds = 90),
        supersetWithNext = supersetWithNext,
    )

    @Test
    fun pair_isOneCardWithLabel() {
        val state = WorkoutBuilderUiState(
            loaded = true,
            name = "Treino A",
            blocks = listOf(listOf(item(1, "Supino reto", true), item(2, "Crucifixo", false))),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WorkoutBuilderContent(
                    state = state,
                    onBack = {},
                    onRename = {},
                    onAddExercises = {},
                    onEditExercise = {},
                    onUpdateTarget = { _, _ -> },
                    onMoveBlock = { _, _ -> },
                    onJoinWithNext = {},
                    onSplit = {},
                    onRemoveItem = {},
                )
            }
        }
        composeRule.onNodeWithText("Bi-set").assertIsDisplayed()
        composeRule.onNodeWithText("Supino reto").assertIsDisplayed()
        composeRule.onNodeWithText("Crucifixo").assertIsDisplayed()
    }

    @Test
    fun customActions_moveUpAndDown() {
        val state = WorkoutBuilderUiState(
            loaded = true,
            name = "Treino A",
            blocks = listOf(listOf(item(1, "Supino reto")), listOf(item(2, "Crucifixo"))),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WorkoutBuilderContent(
                    state = state,
                    onBack = {},
                    onRename = {},
                    onAddExercises = {},
                    onEditExercise = {},
                    onUpdateTarget = { _, _ -> },
                    onMoveBlock = { _, _ -> },
                    onJoinWithNext = {},
                    onSplit = {},
                    onRemoveItem = {},
                )
            }
        }
        val nodes = composeRule.onAllNodes(
            androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions),
        ).fetchSemanticsNodes()
        assertEquals(2, nodes.size)
        val firstActions = nodes[0].config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }
        val secondActions = nodes[1].config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }
        assertEquals(listOf("Mover para baixo"), firstActions)
        assertEquals(listOf("Mover para cima"), secondActions)
    }

    @Test
    fun longName_at360dpAndFont2_keepsMenuReachable() {
        val longName = "Desenvolvimento unilateral alternado com halteres no banco inclinado"
        val state = WorkoutBuilderUiState(
            loaded = true,
            name = "Treino de força superior completo",
            blocks = listOf(listOf(item(1, longName))),
        )
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    WorkoutBuilderContent(
                        state = state,
                        onBack = {},
                        onRename = {},
                        onAddExercises = {},
                        onEditExercise = {},
                        onUpdateTarget = { _, _ -> },
                        onMoveBlock = { _, _ -> },
                        onJoinWithNext = {},
                        onSplit = {},
                        onRemoveItem = {},
                    )
                }
            }
        }
        composeRule.onNodeWithText(longName).assertIsDisplayed()
        val menuBounds = composeRule.onNodeWithContentDescription("Mais opções para $longName")
            .assertIsDisplayed()
            .getBoundsInRoot()
        assertTrue(menuBounds.right <= 360.dp)
    }

    @Test
    fun emptyState_opensPicker() {
        var opened = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WorkoutBuilderContent(
                    state = WorkoutBuilderUiState(loaded = true, name = "Novo"),
                    onBack = {},
                    onRename = {},
                    onAddExercises = { opened = true },
                    onEditExercise = {},
                    onUpdateTarget = { _, _ -> },
                    onMoveBlock = { _, _ -> },
                    onJoinWithNext = {},
                    onSplit = {},
                    onRemoveItem = {},
                )
            }
        }
        composeRule.onNodeWithText("Adicione o primeiro exercício").assertIsDisplayed()
        composeRule.onNodeWithText("Adicionar exercícios").performClick()
        assertTrue(opened)
    }

    @Test
    fun lastItem_hasNoJoinAction() {
        val state = WorkoutBuilderUiState(
            loaded = true,
            name = "Treino A",
            blocks = listOf(listOf(item(1, "Supino reto")), listOf(item(2, "Crucifixo"))),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WorkoutBuilderContent(
                    state = state,
                    onBack = {},
                    onRename = {},
                    onAddExercises = {},
                    onEditExercise = {},
                    onUpdateTarget = { _, _ -> },
                    onMoveBlock = { _, _ -> },
                    onJoinWithNext = {},
                    onSplit = {},
                    onRemoveItem = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("Mais opções para Crucifixo").performClick()
        composeRule.onNodeWithText("Juntar com o próximo").assertDoesNotExist()
        composeRule.onNodeWithText("Tirar do treino").assertIsDisplayed()
    }

    @Test
    fun sheet_minAboveMax_showsErrorAndKeepsStored() {
        var saved = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WorkoutItemSheet(
                    item = item(1, "Supino reto"),
                    isFirstOfSuperset = false,
                    onDismiss = {},
                    onSave = { saved = true },
                )
            }
        }
        repeat(5) { composeRule.onNodeWithContentDescription("Aumentar Mínimo de repetições").performClick() }
        composeRule.onNodeWithText("O mínimo não pode passar do máximo").assertIsDisplayed()
        composeRule.onNodeWithText("Salvar").performClick()
        assertFalse(saved)
    }

    @Test
    fun sheet_firstOfSuperset_replacesRestStepperWithNote() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WorkoutItemSheet(
                    item = item(1, "Supino reto", true),
                    isFirstOfSuperset = true,
                    onDismiss = {},
                    onSave = {},
                )
            }
        }
        composeRule.onNodeWithText("No bi-set, o descanso vem depois do segundo exercício").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Diminuir Descanso").assertDoesNotExist()
    }

    @Composable
    private fun Builder(
        state: WorkoutBuilderUiState,
        onMoveBlock: (Long, Int) -> Unit = { _, _ -> },
        onAnnouncementShown: () -> Unit = {},
    ) {
        OrganizerTheme(ThemeMode.LIGHT) {
            WorkoutBuilderContent(
                state = state,
                onBack = {},
                onRename = {},
                onAddExercises = {},
                onEditExercise = {},
                onUpdateTarget = { _, _ -> },
                onMoveBlock = onMoveBlock,
                onJoinWithNext = {},
                onSplit = {},
                onRemoveItem = {},
                onAnnouncementShown = onAnnouncementShown,
            )
        }
    }

    private fun builderState(vararg blocks: List<WorkoutItem>) =
        WorkoutBuilderUiState(loaded = true, name = "Treino A", blocks = blocks.toList())

    @Test
    fun superset_showsRestOnlyOnTheSecondExercise() {
        composeRule.setContent {
            Builder(builderState(listOf(item(1, "Supino reto", true), item(2, "Crucifixo"))))
        }
        composeRule.onAllNodesWithText("3 séries de 8 a 10").assertCountEquals(1)
        composeRule.onAllNodesWithText("3 séries de 8 a 10, descanso 1min30").assertCountEquals(1)
    }

    @Test
    fun announcement_isSpokenWithoutVisibleText_andThenConsumed() {
        var shown = 0
        val message = "Supino reto, posição 2 de 2"
        composeRule.setContent {
            Builder(
                builderState(listOf(item(1, "Supino reto"))).copy(announcement = MovedBlock("Supino reto", 2, 2)),
                onAnnouncementShown = { shown++ },
            )
        }
        composeRule.onNodeWithText(message).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(message)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeRule.mainClock.advanceTimeBy(15_000)
        composeRule.waitForIdle()
        assertEquals(1, shown)
    }

    @Test
    fun handle_hasFullTouchTarget_apartFromTheName() {
        composeRule.setContent { Builder(builderState(listOf(item(1, "Supino reto")))) }
        val handle = composeRule.onNodeWithTag("drag_handle", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val name = composeRule.onNodeWithText("Supino reto", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(handle.right - handle.left >= 48.dp, "width ${handle.right - handle.left}")
        assertTrue(handle.bottom - handle.top >= 48.dp, "height ${handle.bottom - handle.top}")
        assertTrue(name.left - handle.right >= 8.dp, "gap ${name.left - handle.right}")
    }

    @Test
    fun moveActions_areOnTheFocusableRows() {
        composeRule.setContent {
            Builder(
                builderState(
                    listOf(item(1, "Supino reto", true), item(2, "Crucifixo")),
                    listOf(item(3, "Voador")),
                ),
            )
        }
        val nodes = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
            .fetchSemanticsNodes()
        assertEquals(3, nodes.size)
        assertTrue(nodes.all { SemanticsActions.OnClick in it.config })
    }

    @Test
    fun drag_movesTheCardWithTheFinger() {
        composeRule.setContent { Builder(builderState(listOf(item(1, "Supino reto")))) }
        val name = { composeRule.onNodeWithText("Supino reto", useUnmergedTree = true).getUnclippedBoundsInRoot().top }
        val before = name()
        composeRule.onNodeWithTag("drag_handle", useUnmergedTree = true).performTouchInput {
            down(center)
            moveBy(Offset(0f, viewConfiguration.touchSlop + 20.dp.toPx()))
        }
        composeRule.waitForIdle()
        assertTrue(name() > before, "card did not move: $before -> ${name()}")
    }

    @Test
    fun drag_survivesAChangeInTheAllowedDirections() {
        val moves = mutableListOf<Pair<Long, Int>>()
        var state by mutableStateOf(builderState(listOf(item(1, "Supino reto"))))
        composeRule.setContent { Builder(state, onMoveBlock = { id, delta -> moves += id to delta }) }
        val handle = composeRule.onNodeWithTag("drag_handle", useUnmergedTree = true)
        handle.performTouchInput {
            down(center)
            moveBy(Offset(0f, viewConfiguration.touchSlop + 1f))
        }
        state = builderState(listOf(item(1, "Supino reto")), listOf(item(2, "Crucifixo")))
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("drag_handle", useUnmergedTree = true)[0].performTouchInput {
            moveBy(Offset(0f, 70.dp.toPx()))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(listOf(1L to 1), moves)
    }

    @Test
    fun cardioTime_walksOnMultiplesOfTheStep() {
        val base = item(1, "Corrida")
        val cardio = base.copy(
            exercise = base.exercise.copy(type = ExerciseType.CARDIO, equipment = null),
            target = WorkoutTarget(1, 0, null, null, 60, 0),
        )
        var saved: WorkoutTarget? = null
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WorkoutItemSheet(item = cardio, isFirstOfSuperset = false, onDismiss = {}, onSave = { saved = it })
            }
        }
        composeRule.onNodeWithContentDescription("Diminuir Tempo alvo").performClick()
        composeRule.onNodeWithContentDescription("Aumentar Tempo alvo").performClick()
        composeRule.onNodeWithText("Salvar").performClick()
        assertEquals(60, saved?.seconds)
    }
}
