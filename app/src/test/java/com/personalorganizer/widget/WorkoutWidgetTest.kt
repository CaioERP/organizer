package com.personalorganizer.widget

import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasClickAction
import androidx.glance.testing.unit.hasText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.appJson
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class WorkoutWidgetTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val today = LocalDate.of(2026, 12, 20)
    private val largeSize = DpSize(320.dp, 84.dp)
    private val smallSize = DpSize(250.dp, 64.dp)

    @Test
    fun running_showsStartTimeAndContinue() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(largeSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.Running("Treino A", startedAt = 1L),
                today = today,
                startTime = LocalTime.of(18, 40),
            )
        }

        onNode(hasText("Treino em andamento, desde 18:40")).assertExists()
        onNode(hasText("Treino A")).assertExists()
        onNode(hasText("Continuar")).assertExists()
    }

    @Test
    fun suggested_showsDaysAgo() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(largeSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.Suggested("Treino B", exerciseCount = 6, lastDoneDay = today.minusDays(6)),
                today = today,
                startTime = null,
            )
        }

        onNode(hasText("Próximo treino, último há 6 dias")).assertExists()
        onNode(hasText("Treino B")).assertExists()
        onNode(hasText("Começar")).assertExists()
    }

    @Test
    fun suggested_today_saysToday() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(largeSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.Suggested("Treino B", exerciseCount = 6, lastDoneDay = today),
                today = today,
                startTime = null,
            )
        }

        onNode(hasText("Próximo treino, último hoje")).assertExists()
        onNode(hasText("Treino B")).assertExists()
        onNode(hasText("Começar")).assertExists()
    }

    @Test
    fun suggested_neverDone_saysNeverDone() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(largeSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.Suggested("Treino A", exerciseCount = 5, lastDoneDay = null),
                today = today,
                startTime = null,
            )
        }

        onNode(hasText("Próximo treino, ainda não feito")).assertExists()
        onNode(hasText("Treino A")).assertExists()
        onNode(hasText("Começar")).assertExists()
    }

    @Test
    fun empty_invitesToBuild() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(largeSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.Empty,
                today = today,
                startTime = null,
            )
        }

        onNode(hasText("Treino")).assertExists()
        onNode(hasText("Monte seu treino")).assertExists()
        onNode(hasText("Abrir")).assertExists()
    }

    @Test
    fun tap_opensWorkoutDeepLink() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(largeSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.Suggested("Treino B", exerciseCount = 6, lastDoneDay = today.minusDays(6)),
                today = today,
                startTime = null,
            )
        }

        onNode(hasClickAction()).assertExists()
    }

    @Test
    fun small_dropsSecondPart() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(smallSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.Suggested("Treino B", exerciseCount = 6, lastDoneDay = today.minusDays(6)),
                today = today,
                startTime = null,
            )
        }

        onNode(hasText("Próximo treino")).assertExists()
        onNode(hasText("Próximo treino, último há 6 dias")).assertDoesNotExist()
        onNode(hasText("Treino B")).assertExists()
        onNode(hasText("Começar")).assertExists()
    }

    @Test
    fun small_running_dropsStartTime() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(smallSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.Running("Treino A", startedAt = 1L),
                today = today,
                startTime = LocalTime.of(18, 40),
            )
        }

        onNode(hasText("Treino em andamento")).assertExists()
        onNode(hasText("Treino em andamento, desde 18:40")).assertDoesNotExist()
    }

    @Test
    fun needsOnboarding_showsOnboardingText() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(largeSize)
        provideComposable {
            WorkoutWidgetContent(
                model = WorkoutWidgetModel.NeedsOnboarding,
                today = today,
                startTime = null,
            )
        }

        onNode(hasText("Abra o app para começar")).assertExists()
    }

    @Test
    fun endToEnd_finishWorkout_marksHabitCalendarDayAndUpdatesSuggestedWidget() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sp = ZoneId.of("America/Sao_Paulo")
        var now = ZonedDateTime.of(2026, 12, 20, 18, 0, 0, 0, sp).toInstant()
        val clock = object : Clock() {
            override fun getZone(): ZoneId = sp
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant() = now
        }
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val container = AppContainer(
            context = context,
            clock = clock,
            zone = { sp },
            db = db,
            dataStore = PreferenceDataStoreFactory.create(scope = scope) {
                File(tempFolder.newFolder(), "e2e.preferences_pb")
            },
            appScope = scope,
        )
        try {
            container.settings.completeOnboarding(LocalDate.of(2026, 12, 1))
            container.categories.activateFromCatalog(listOf("exercicio"))
            for (cat in db.categories().getAll()) {
                db.categories().update(cat.copy(createdEpochDay = LocalDate.of(2026, 12, 1).toEpochDay()))
            }
            val ex = container.exercises.create(
                ExerciseDraft("Supino", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null, 90),
            )
            val wA = container.workouts.create("Treino A")
            val wB = container.workouts.create("Treino B")
            container.workouts.addExercises(wA, listOf(ex))
            container.workouts.addExercises(wB, listOf(ex))

            val sessionId = assertIs<StartResult.Started>(container.workoutRunner.start(wA)).id
            val setId = container.sessions.observeSession(sessionId).first()!!.exercises.first().sets.first().id
            container.sessions.updateValues(setId, SetValues(loadGrams = 40_000, reps = 10))
            container.workoutRunner.confirm(setId)
            now = now.plusSeconds(51 * 60 + 40)
            assertTrue(container.workoutRunner.finish(sessionId))

            val habitId = db.categories().getByKey("exercicio")!!.id
            val answer = appJson.decodeFromString<AnswerValue>(db.entries().get(today.toEpochDay(), habitId)!!.valueJson!!)
            assertEquals(AnswerValue.YesDetail(yes = true, option = "Academia", number = 52), answer)

            val calDay = container.dayOverview.observeMonth(YearMonth.of(2026, 12)).first().first { it.date == today }
            assertTrue(calDay.hasWorkout)

            assertEquals(listOf("Treino A"), container.history.observeOn(today).first().map { it.name })

            val model = workoutWidgetModel(
                onboardingDone = true,
                running = null,
                summaries = container.workouts.observeSummaries().first(),
            )
            assertEquals(WorkoutWidgetModel.Suggested("Treino B", 1, null), model)
        } finally {
            scope.cancel()
            db.close()
        }
    }
}
