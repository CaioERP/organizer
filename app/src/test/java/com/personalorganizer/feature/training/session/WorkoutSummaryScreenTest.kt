package com.personalorganizer.feature.training.session

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseBest
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.RecordKind
import com.personalorganizer.domain.workout.SessionExercise
import com.personalorganizer.domain.workout.SessionSet
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.WorkoutSession
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class WorkoutSummaryScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun summary_listsBestRecordPerExercise() {
        val session = WorkoutSession(
            id = 1L,
            workoutId = 10L,
            name = "Treino A",
            day = LocalDate.of(2026, 12, 24),
            startedAt = 1_000_000L,
            endedAt = 1_000_000L + 45 * 60_000L,
            lastActivityAt = 1_000_000L + 45 * 60_000L,
            exercises = listOf(
                SessionExercise(
                    id = 1L,
                    exerciseId = 101L,
                    name = "Supino reto",
                    muscle = MuscleGroup.CHEST,
                    type = ExerciseType.LOAD_REPS,
                    equipment = Equipment.BARBELL,
                    loadStepGrams = 2_500,
                    note = null,
                    repsMin = 8,
                    repsMax = 10,
                    targetSeconds = null,
                    restSeconds = 90,
                    supersetWithNext = false,
                    sets = listOf(
                        SessionSet(1L, warmup = false, SetValues(45_000, 10), null, 2_000_000L, 0),
                        SessionSet(2L, warmup = false, SetValues(50_000, 8), null, 2_100_000L, 1),
                    ),
                    lastTime = null,
                    best = ExerciseBest(loadGrams = 40_000, reps = 10, seconds = 0, distanceMeters = 0),
                ),
                SessionExercise(
                    id = 2L,
                    exerciseId = 102L,
                    name = "Corrida",
                    muscle = MuscleGroup.CARDIO,
                    type = ExerciseType.CARDIO,
                    equipment = null,
                    loadStepGrams = 0,
                    note = null,
                    repsMin = null,
                    repsMax = null,
                    targetSeconds = null,
                    restSeconds = 0,
                    supersetWithNext = false,
                    sets = listOf(
                        SessionSet(3L, warmup = false, SetValues(seconds = 1_200, distanceMeters = 3_500), null, 2_200_000L, 0),
                        SessionSet(4L, warmup = false, SetValues(seconds = 1_500, distanceMeters = 3_200), null, 2_300_000L, 1),
                    ),
                    lastTime = null,
                    best = ExerciseBest(loadGrams = 0, reps = 0, seconds = 1_000, distanceMeters = 3_000),
                ),
            ),
        )

        val data = summaryOf(session)

        assertEquals(45, data.durationMinutes)
        assertEquals(45_000L * 10 + 50_000L * 8, data.volumeGrams)
        assertEquals(
            listOf(
                SessionRecord("Supino reto", RecordKind.LOAD, SetValues(50_000, 8)),
                SessionRecord("Corrida", RecordKind.DISTANCE, SetValues(seconds = 1_200, distanceMeters = 3_500)),
            ),
            data.records,
        )
    }

    @Test
    fun summary_omitsZeroVolume_andShowsSkippedSets() {
        val data = WorkoutSummaryData(
            durationMinutes = 30,
            volumeGrams = 0L,
            records = emptyList(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WorkoutSummaryContent(
                    data = data,
                    workoutName = "Prancha e corrida",
                    skippedSets = 2,
                    onDone = {},
                )
            }
        }

        composeRule.onNodeWithText("Treino concluído").assertIsDisplayed()
        composeRule.onNodeWithText("30 min").assertIsDisplayed()
        composeRule.onNodeWithText("2 séries ficaram de fora por falta de carga").assertIsDisplayed()
        composeRule.onAllNodesWithText("Volume").assertCountEquals(0)
        composeRule.onAllNodesWithText("0 kg").assertCountEquals(0)
        composeRule.onAllNodesWithText("Recordes").assertCountEquals(0)
    }

    @Test
    fun summary_usesHistoryDurationAndVolumeFormatters() {
        val data = WorkoutSummaryData(
            durationMinutes = 75,
            volumeGrams = 4_250_000L,
            records = emptyList(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WorkoutSummaryContent(
                    data = data,
                    workoutName = "Treino A",
                    skippedSets = 0,
                    onDone = {},
                )
            }
        }

        composeRule.onNodeWithText("1 h 15 min").assertIsDisplayed()
        composeRule.onNodeWithText("4.250 kg").assertIsDisplayed()
    }

    @Test
    fun summary_doneDoubleTap_callsOnce() {
        var doneCount = 0
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                WorkoutSummaryContent(
                    data = WorkoutSummaryData(durationMinutes = 40, volumeGrams = 1_200_000L, records = emptyList()),
                    workoutName = "Treino A",
                    skippedSets = 0,
                    onDone = { doneCount++ },
                )
            }
        }

        composeRule.onNodeWithText("Concluir").performClick()
        composeRule.onNodeWithText("Concluir").performClick()
        assertEquals(1, doneCount)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun summary_font2_at360dp_noClipping() {
        val data = WorkoutSummaryData(
            durationMinutes = 52,
            volumeGrams = 4_850_000L,
            records = listOf(
                SessionRecord("Supino reto com barra", RecordKind.LOAD, SetValues(80_000, 8)),
            ),
        )
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    WorkoutSummaryContent(
                        data = data,
                        workoutName = "Treino A",
                        skippedSets = 2,
                        onDone = {},
                    )
                }
            }
        }

        val done = composeRule.onNodeWithText("Concluir").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(done.right <= 360.dp, "Concluir clipped: $done")
        val record = composeRule.onNodeWithText("Supino reto com barra", substring = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(record.right <= 360.dp, "Record clipped: $record")
    }
}
