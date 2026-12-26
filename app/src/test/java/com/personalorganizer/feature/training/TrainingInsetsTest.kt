package com.personalorganizer.feature.training

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.personalorganizer.data.catalog.WorkoutTemplates
import com.personalorganizer.data.repo.Exercise
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.WorkoutItem
import com.personalorganizer.domain.workout.WorkoutTarget
import com.personalorganizer.feature.training.builder.WorkoutBuilderContent
import com.personalorganizer.feature.training.builder.WorkoutBuilderUiState
import com.personalorganizer.feature.training.builder.WorkoutTemplatesContent
import com.personalorganizer.feature.training.exercises.ExerciseListContent
import com.personalorganizer.feature.training.exercises.ExerciseListUiState
import com.personalorganizer.feature.training.exercises.ExercisePick
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/** As barras do sistema recuam o conteúdo uma vez só, em cima e embaixo. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp")
class TrainingInsetsTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val exercise = Exercise(
        id = 1,
        catalogKey = null,
        name = "Supino reto",
        muscle = MuscleGroup.CHEST,
        type = ExerciseType.LOAD_REPS,
        equipment = Equipment.BARBELL,
        loadStepGrams = 2_500,
        note = null,
        defaultRestSeconds = 90,
        mediaKind = null,
        mediaValue = null,
        archived = false,
    )

    private fun dispatchInsets(topDp: Int, bottomDp: Int) {
        val density = composeRule.density.density
        composeRule.runOnUiThread {
            val content = composeRule.activity.findViewById<ViewGroup>(android.R.id.content)
            val insets = WindowInsetsCompat.Builder()
                .setInsets(
                    WindowInsetsCompat.Type.systemBars(),
                    Insets.of(0, (topDp * density).toInt(), 0, (bottomDp * density).toInt()),
                )
                .setVisible(WindowInsetsCompat.Type.systemBars(), true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(content.getChildAt(0), insets)
        }
        composeRule.waitForIdle()
    }

    private fun titleTop(title: String): Dp = composeRule.onNodeWithText(title).getUnclippedBoundsInRoot().top

    private fun assertAppliedOnce(title: String, bottom: () -> Dp, screen: @Composable () -> Unit) {
        composeRule.setContent { OrganizerTheme(ThemeMode.LIGHT) { screen() } }
        composeRule.waitForIdle()
        val topBefore = titleTop(title)
        val bottomBefore = bottom()
        dispatchInsets(topDp = 32, bottomDp = 48)
        assertEquals(32.dp, titleTop(title) - topBefore, "top inset")
        assertEquals(48.dp, bottomBefore - bottom(), "bottom inset")
    }

    private fun listBottom(): Dp = composeRule.onNode(hasScrollToNodeAction()).getUnclippedBoundsInRoot().bottom

    @Composable
    private fun List(state: ExerciseListUiState) = ExerciseListContent(
        state = state,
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

    @Test
    fun library() = assertAppliedOnce("Exercícios", ::listBottom) {
        List(ExerciseListUiState(loaded = true, exercises = listOf(exercise)))
    }

    @Test
    fun picker() = assertAppliedOnce(
        "Adicionar exercícios",
        { composeRule.onNodeWithText("Adicionar").getUnclippedBoundsInRoot().bottom },
    ) {
        List(ExerciseListUiState(loaded = true, pick = ExercisePick.ForWorkout(1L), exercises = listOf(exercise)))
    }

    @Test
    fun templates() = assertAppliedOnce("Modelos de treino", ::listBottom) {
        WorkoutTemplatesContent(templates = WorkoutTemplates.all, busy = false, onBack = {}, onUseTemplate = {})
    }

    @Test
    fun builder() = assertAppliedOnce("Treino A", ::listBottom) {
        val target = WorkoutTarget(3, 0, 8, 10, null, 90)
        WorkoutBuilderContent(
            state = WorkoutBuilderUiState(
                loaded = true,
                name = "Treino A",
                blocks = listOf(listOf(WorkoutItem(1, exercise, target, false))),
            ),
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
