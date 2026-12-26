package com.personalorganizer.feature.training.exercises

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.repo.Exercise
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp")
class ExerciseScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val longName = "Desenvolvimento unilateral alternado com halteres no banco inclinado"

    private fun exercise(id: Long, name: String, muscle: MuscleGroup = MuscleGroup.SHOULDERS) = Exercise(
        id = id,
        catalogKey = null,
        name = name,
        muscle = muscle,
        type = ExerciseType.LOAD_REPS,
        equipment = Equipment.DUMBBELL,
        loadStepGrams = 2_000,
        note = null,
        defaultRestSeconds = 90,
        mediaKind = null,
        mediaValue = null,
        archived = false,
    )

    @Test
    fun longName_wrapsAndActionsStayReachable() {
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    ExerciseListContent(
                        state = ExerciseListUiState(
                            loaded = true,
                            pick = ExercisePick.ForWorkout(1L),
                            exercises = listOf(exercise(1, longName)),
                            selectedIds = listOf(1),
                        ),
                        onBack = {},
                        onQueryChange = {},
                        onSelectMuscle = {},
                        onToggleHiddenExpanded = {},
                        onShowAgain = {},
                        onToggleSelection = {},
                        onEdit = {},
                        onCreate = {},
                        onAddSelected = {},
                    )
                }
            }
        }
        composeRule.onNodeWithText(longName).assertIsDisplayed()
        val addBounds = composeRule.onNodeWithText("Adicionar 1 exercício").assertIsDisplayed().getBoundsInRoot()
        assertTrue(addBounds.right <= 360.dp)
        assertTrue(addBounds.bottom <= 740.dp)
    }

    @Test
    fun emptySearch_offersCreateWithTypedName() {
        var createdName: String? = null
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExerciseListContent(
                    state = ExerciseListUiState(loaded = true, query = "Barra W", exercises = emptyList()),
                    onBack = {},
                    onQueryChange = {},
                    onSelectMuscle = {},
                    onToggleHiddenExpanded = {},
                    onShowAgain = {},
                    onToggleSelection = {},
                    onEdit = {},
                    onCreate = { createdName = it },
                    onAddSelected = {},
                )
            }
        }
        composeRule.onNodeWithText("Nenhum exercício com esse nome").assertIsDisplayed()
        composeRule.onNodeWithText("Criar «Barra W»").assertIsDisplayed().performClick()
        assertEquals("Barra W", createdName)
    }

    @Test
    fun muscleHeaders_areHeadings() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExerciseListContent(
                    state = ExerciseListUiState(
                        loaded = true,
                        exercises = listOf(
                            exercise(1, "Supino reto", MuscleGroup.CHEST),
                            exercise(2, "Remada baixa", MuscleGroup.BACK),
                        ),
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onSelectMuscle = {},
                    onToggleHiddenExpanded = {},
                    onShowAgain = {},
                    onToggleSelection = {},
                    onEdit = {},
                    onCreate = {},
                    onAddSelected = {},
                )
            }
        }
        val headings = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            .fetchSemanticsNodes()
            .flatMap { it.config.getOrElse(SemanticsProperties.Text) { emptyList() } }
            .map { it.text }
        assertTrue("Peito" in headings, headings.toString())
        assertTrue("Costas" in headings, headings.toString())
    }

    @Test
    fun row_isReadAsCheckboxWhenPicking() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExerciseListContent(
                    state = ExerciseListUiState(
                        loaded = true,
                        pick = ExercisePick.ForWorkout(1L),
                        exercises = listOf(exercise(1, "Supino reto", MuscleGroup.CHEST)),
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onSelectMuscle = {},
                    onToggleHiddenExpanded = {},
                    onShowAgain = {},
                    onToggleSelection = {},
                    onEdit = {},
                    onCreate = {},
                    onAddSelected = {},
                )
            }
        }
        val checkboxes = composeRule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .fetchSemanticsNodes()
        assertEquals(1, checkboxes.size)
        val text = checkboxes.single().config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString { it.text }
        assertTrue("Supino reto" in text, text)
    }

    @Test
    fun editorLongName_atFontScale2_keepsSaveReachable() {
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    ExerciseEditorContent(
                        state = ExerciseEditorUiState(loaded = true, isNew = false, name = longName),
                        onClose = {},
                        onNameChange = {},
                        onMuscleChange = {},
                        onTypeChange = {},
                        onEquipmentChange = {},
                        onStepLoad = {},
                        onNoteChange = {},
                        onStepRest = {},
                        onSave = {},
                        onToggleHidden = {},
                        onDelete = {},
                    )
                }
            }
        }
        composeRule.onNodeWithText("Salvar").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Voltar").assertIsDisplayed()
    }

    @Test
    fun muscleWithOnlyHidden_saysTheGroupIsEmpty() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExerciseListContent(
                    state = ExerciseListUiState(
                        loaded = true,
                        selectedMuscle = MuscleGroup.ABS,
                        hiddenReady = listOf(exercise(1, "Desenvolvimento")),
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onSelectMuscle = {},
                    onToggleHiddenExpanded = {},
                    onShowAgain = {},
                    onToggleSelection = {},
                    onEdit = {},
                    onCreate = {},
                    onAddSelected = {},
                )
            }
        }
        composeRule.onNodeWithText("Nenhum exercício neste grupo").assertIsDisplayed()
        composeRule.onNodeWithText("Escondidos (1)").assertIsDisplayed()
    }

    @Test
    fun editorOfMissingExercise_closes() {
        var closed = 0
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExerciseEditorContent(
                    state = ExerciseEditorUiState(loaded = true, isNew = false, notFound = true),
                    onClose = { closed++ },
                    onNameChange = {},
                    onMuscleChange = {},
                    onTypeChange = {},
                    onEquipmentChange = {},
                    onStepLoad = {},
                    onNoteChange = {},
                    onStepRest = {},
                    onSave = {},
                    onToggleHidden = {},
                    onDelete = {},
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals(1, closed)
    }

    @Test
    fun picker_withoutCreate_hidesCreate() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExerciseListContent(
                    state = ExerciseListUiState(
                        loaded = true,
                        pick = ExercisePick.ForSession(1L),
                        query = "Barra W",
                        exercises = emptyList(),
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onSelectMuscle = {},
                    onToggleHiddenExpanded = {},
                    onShowAgain = {},
                    onToggleSelection = {},
                    onEdit = {},
                    onCreate = null,
                    onAddSelected = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("Novo exercício").assertDoesNotExist()
        composeRule.onNodeWithText("Nenhum exercício com esse nome").assertIsDisplayed()
        composeRule.onNodeWithText("Criar «Barra W»").assertDoesNotExist()
    }

    @Test
    fun swap_showsOnlyForTodayHint_andCurrentExerciseIsNotSelectable() {
        val picked = mutableListOf<Long>()
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExerciseListContent(
                    state = ExerciseListUiState(
                        loaded = true,
                        pick = ExercisePick.Swap(10L),
                        selectedMuscle = MuscleGroup.CHEST,
                        currentExerciseId = 1L,
                        exercises = listOf(
                            exercise(1L, "Supino reto", MuscleGroup.CHEST),
                            exercise(2L, "Crucifixo", MuscleGroup.CHEST),
                        ),
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onSelectMuscle = {},
                    onToggleHiddenExpanded = {},
                    onShowAgain = {},
                    onToggleSelection = {},
                    onPickSingle = { picked += it },
                    onEdit = {},
                    onCreate = null,
                    onAddSelected = {},
                )
            }
        }
        composeRule.onNodeWithText("Vale só para hoje").assertIsDisplayed()
        composeRule.onNodeWithText("Supino reto").performClick()
        assertEquals(emptyList(), picked)
        composeRule.onNodeWithText("Crucifixo").performClick()
        assertEquals(listOf(2L), picked)
    }

    @Test
    fun library_showsEvolutionMenu() {
        val opened = mutableListOf<Long>()
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExerciseListContent(
                    state = ExerciseListUiState(
                        loaded = true,
                        pick = ExercisePick.Library,
                        exercises = listOf(exercise(1L, "Supino reto", MuscleGroup.CHEST)),
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onSelectMuscle = {},
                    onToggleHiddenExpanded = {},
                    onShowAgain = {},
                    onToggleSelection = {},
                    onEdit = {},
                    onCreate = {},
                    onAddSelected = {},
                    onOpenEvolution = { opened += it },
                )
            }
        }
        composeRule.onNodeWithContentDescription("Mais opções para Supino reto").performClick()
        composeRule.onNodeWithText("Ver evolução").assertIsDisplayed().performClick()
        assertEquals(listOf(1L), opened)
    }

    @Test
    fun picker_hidesEvolutionMenu() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExerciseListContent(
                    state = ExerciseListUiState(
                        loaded = true,
                        pick = ExercisePick.ForWorkout(1L),
                        exercises = listOf(exercise(1L, "Supino reto", MuscleGroup.CHEST)),
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onSelectMuscle = {},
                    onToggleHiddenExpanded = {},
                    onShowAgain = {},
                    onToggleSelection = {},
                    onEdit = {},
                    onCreate = {},
                    onAddSelected = {},
                    onOpenEvolution = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("Mais opções para Supino reto").assertDoesNotExist()
    }

    @Test
    fun hide_withUnsavedChanges_asksBeforeDiscarding() {
        var hidden = 0
        var closed = 0
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExerciseEditorContent(
                    state = ExerciseEditorUiState(
                        loaded = true,
                        isNew = false,
                        isReady = true,
                        archived = false,
                        name = "Supino alterado",
                        dirty = true,
                    ),
                    onClose = { closed++ },
                    onNameChange = {},
                    onMuscleChange = {},
                    onTypeChange = {},
                    onEquipmentChange = {},
                    onStepLoad = {},
                    onNoteChange = {},
                    onStepRest = {},
                    onSave = {},
                    onToggleHidden = { hidden++ },
                    onDelete = {},
                )
            }
        }

        composeRule.onNodeWithText("Esconder").performScrollTo().performClick()
        composeRule.onNodeWithText("Descartar alterações?").assertIsDisplayed()
        assertEquals(0, hidden)

        composeRule.onNodeWithText("Continuar editando").performClick()
        composeRule.onNodeWithText("Descartar alterações?").assertDoesNotExist()
        assertEquals(0, hidden)
        assertEquals(0, closed)

        composeRule.onNodeWithText("Esconder").performScrollTo().performClick()
        composeRule.onNodeWithText("Descartar").performClick()
        assertEquals(1, hidden)
    }

    @Test
    fun hide_withoutUnsavedChanges_hidesImmediately() {
        var hidden = 0
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                ExerciseEditorContent(
                    state = ExerciseEditorUiState(
                        loaded = true,
                        isNew = false,
                        isReady = true,
                        archived = false,
                        name = "Supino reto",
                        dirty = false,
                    ),
                    onClose = {},
                    onNameChange = {},
                    onMuscleChange = {},
                    onTypeChange = {},
                    onEquipmentChange = {},
                    onStepLoad = {},
                    onNoteChange = {},
                    onStepRest = {},
                    onSave = {},
                    onToggleHidden = { hidden++ },
                    onDelete = {},
                )
            }
        }

        composeRule.onNodeWithText("Esconder").performScrollTo().performClick()
        composeRule.onNodeWithText("Descartar alterações?").assertDoesNotExist()
        assertEquals(1, hidden)
    }
}
