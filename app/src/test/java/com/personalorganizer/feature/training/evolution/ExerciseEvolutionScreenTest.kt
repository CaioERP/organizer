package com.personalorganizer.feature.training.evolution

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.DraftSet
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.feature.training.session.SessionScreen
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.testing.waitForText
import com.personalorganizer.ui.common.ChartLabel
import com.personalorganizer.ui.common.LineChartDateLabels
import com.personalorganizer.ui.common.LineChartPoints
import com.personalorganizer.ui.common.LineChartRecordIndex
import com.personalorganizer.ui.common.LineChartRecordLabel
import com.personalorganizer.ui.common.LineChartTickLabels
import com.personalorganizer.ui.common.LinePoint
import com.personalorganizer.ui.theme.OrganizerTheme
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
import org.robolectric.annotation.Config
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp-xhdpi")
class ExerciseEvolutionScreenTest {
    @get:Rule(order = 0)
    val cleanup = CloseAfterUiRule()

    @get:Rule(order = 1)
    val tempFolder = TemporaryFolder()

    @get:Rule(order = 2)
    val composeRule = createComposeRule()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private var now: Instant = LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant()
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = now
    }

    private val container: AppContainer by lazy {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(tempFolder.newFolder(), "exercise_evo_test.preferences_pb")
        cleanup.onClose { scope.cancel() }
        cleanup.register(
            AppContainer(
                context = context,
                clock = clock,
                zone = { sp },
                db = db,
                dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }),
                appScope = scope,
            ),
        )
    }

    private fun at(year: Int, month: Int, day: Int, hour: Int) {
        now = LocalDateTime.of(year, month, day, hour, 0).atZone(sp).toInstant()
    }

    private suspend fun createExercise(
        name: String,
        type: ExerciseType = ExerciseType.LOAD_REPS,
        muscle: MuscleGroup = MuscleGroup.CHEST,
    ): Long = container.exercises.create(
        ExerciseDraft(
            name = name,
            muscle = muscle,
            type = type,
            equipment = if (type == ExerciseType.LOAD_REPS) Equipment.BARBELL else null,
            loadStepGrams = 2_500,
            note = null,
        ),
    )

    private suspend fun finishWorkout(
        exerciseId: Long,
        sets: List<Pair<Boolean, SetValues>>,
    ): Long {
        val sessionId = (container.sessions.start(null) as StartResult.Started).id
        container.sessions.addExercises(sessionId, listOf(exerciseId))
        val sessionExerciseId = container.sessions.observeSession(sessionId).first()!!.exercises.single().id
        val warmups = sets.count { it.first }
        val work = sets.count { !it.first }
        repeat(warmups) { container.sessions.addSet(sessionExerciseId, warmup = true) }
        while (container.sessions.observeSession(sessionId).first()!!.exercises.single().sets.count { !it.warmup } < work) {
            container.sessions.addSet(sessionExerciseId, warmup = false)
        }
        val stored = container.sessions.observeSession(sessionId).first()!!.exercises.single().sets
        val warmupIds = stored.filter { it.warmup }.map { it.id }
        val workIds = stored.filterNot { it.warmup }.map { it.id }
        var wIdx = 0
        var sIdx = 0
        for ((isWarmup, values) in sets) {
            val id = if (isWarmup) warmupIds[wIdx++] else workIds[sIdx++]
            container.sessions.updateValues(id, values)
            container.sessions.confirm(id)
        }
        assertTrue(container.sessions.finish(sessionId, endedAt = clock.millis() + 30 * 60_000L))
        return sessionId
    }

    private fun openExercise(
        exerciseId: Long,
        fontScale: Float = 1f,
        theme: ThemeMode = ThemeMode.LIGHT,
        onOpenSession: ((Long) -> Unit)? = null,
    ) {
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                OrganizerTheme(theme) {
                    ExerciseEvolutionScreen(
                        exerciseId = exerciseId,
                        container = container,
                        onBack = {},
                        onOpenSession = onOpenSession,
                    )
                }
            }
        }
    }

    @Test
    fun exercise_recordAndDate() {
        val exId = runBlocking {
            val id = createExercise("Supino reto")
            at(2026, 12, 10, 10)
            finishWorkout(id, listOf(false to SetValues(loadGrams = 40_000, reps = 10)))
            at(2026, 12, 15, 9)
            finishWorkout(id, listOf(false to SetValues(loadGrams = 45_000, reps = 8)))
            at(2026, 12, 15, 18)
            finishWorkout(id, listOf(false to SetValues(loadGrams = 42_500, reps = 8)))
            at(2026, 12, 20, 10)
            finishWorkout(id, listOf(false to SetValues(loadGrams = 41_000, reps = 10)))
            id
        }

        openExercise(exId)
        composeRule.waitForText("Supino reto")

        composeRule.onAllNodesWithText("45 kg × 8").onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("15/12").onFirst().assertIsDisplayed()

        val chartCanvas = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(LineChartPoints),
            useUnmergedTree = true,
        )
        val semantics = chartCanvas.fetchSemanticsNode().config
        assertEquals(
            listOf(
                LinePoint(LocalDate.of(2026, 12, 10), 40f),
                LinePoint(LocalDate.of(2026, 12, 15), 45f),
                LinePoint(LocalDate.of(2026, 12, 20), 41f),
            ),
            semantics[LineChartPoints],
        )
        assertEquals(1, semantics[LineChartRecordIndex])
        assertEquals("45 kg", semantics[LineChartRecordLabel]?.text)

        val chartCard = composeRule.onNode(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ContentDescription,
                semantics.let {
                    listOf(
                        "Maior carga por treino. De 40 kg em 10/12 a 41 kg em 20/12, 4 treinos. Recorde 45 kg em 15/12. Último, 41 kg.",
                    )
                },
            ),
        )
        chartCard.performTouchInput { click(Offset(width * 0.55f, height * 0.6f)) }
        composeRule.onNodeWithText("45 kg, 15/12/2026", useUnmergedTree = true).assertExists()
    }

    @Test
    fun exercise_estimate_isLabelledAsEstimate() {
        val exId = runBlocking {
            val id = createExercise("Supino reto")
            at(2026, 12, 18, 10)
            finishWorkout(id, listOf(false to SetValues(loadGrams = 40_000, reps = 10)))
            id
        }

        openExercise(exId)
        composeRule.waitForText("Força máxima estimada")

        composeRule.onNodeWithText("Força máxima estimada").assertIsDisplayed()
        composeRule.onNodeWithText("53,33 kg").assertIsDisplayed()
        composeRule.onNodeWithText("estimativa pela fórmula de Epley").assertIsDisplayed()
    }

    @Test
    fun exercise_bodyweight_hasNoEstimate() {
        val exId = runBlocking {
            val id = createExercise("Barra fixa", ExerciseType.BODYWEIGHT, MuscleGroup.BACK)
            at(2026, 12, 18, 10)
            finishWorkout(id, listOf(false to SetValues(reps = 10)))
            id
        }

        openExercise(exId)
        composeRule.waitForText("Barra fixa")

        composeRule.onAllNodesWithText("10 reps").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("Força máxima estimada").assertDoesNotExist()
        composeRule.onNodeWithText("estimativa pela fórmula de Epley").assertDoesNotExist()
    }

    @Test
    fun exercise_cardio_hasTwoCharts() {
        val exId = runBlocking {
            val id = createExercise("Corrida", ExerciseType.CARDIO, MuscleGroup.CARDIO)
            at(2026, 12, 10, 10)
            finishWorkout(id, listOf(false to SetValues(seconds = 900, distanceMeters = 3_000)))
            at(2026, 12, 18, 10)
            finishWorkout(id, listOf(false to SetValues(seconds = 1_200, distanceMeters = 5_000)))
            id
        }

        openExercise(exId)
        composeRule.waitForText("Maior distância")

        composeRule.onNodeWithText("Maior distância").assertIsDisplayed()
        composeRule.onNodeWithText("5 km").assertIsDisplayed()
        composeRule.onNodeWithText("Maior tempo").assertIsDisplayed()
        composeRule.onNodeWithText("20min").assertIsDisplayed()
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(LineChartDateLabels), useUnmergedTree = true)
            .assertCountEquals(2)
    }

    @Test
    fun exercise_cardioWithoutDistance_showsOnlyTime() {
        val exId = runBlocking {
            val id = createExercise("Bicicleta", ExerciseType.CARDIO, MuscleGroup.CARDIO)
            at(2026, 12, 10, 10)
            finishWorkout(id, listOf(false to SetValues(seconds = 900)))
            at(2026, 12, 18, 10)
            finishWorkout(id, listOf(false to SetValues(seconds = 1_200)))
            id
        }

        openExercise(exId)
        composeRule.waitForText("Maior tempo")

        composeRule.onNodeWithText("Maior distância").assertDoesNotExist()
        composeRule.onNodeWithText("Maior tempo").assertIsDisplayed()
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(LineChartDateLabels), useUnmergedTree = true)
            .assertCountEquals(1)
    }

    @Test
    fun exercise_neverDone_showsEmpty() {
        val exId = runBlocking { createExercise("Crucifixo") }

        openExercise(exId)
        composeRule.waitForText("Os números aparecem depois do primeiro treino com este exercício.")

        composeRule.onNodeWithText("Crucifixo").assertIsDisplayed()
        composeRule.onNodeWithText("Os números aparecem depois do primeiro treino com este exercício.").assertIsDisplayed()
    }

    @Test
    fun exercise_archived_stillOpens() {
        val exId = runBlocking {
            val id = createExercise("Rosca direta", ExerciseType.LOAD_REPS, MuscleGroup.BICEPS)
            at(2026, 12, 18, 10)
            finishWorkout(id, listOf(false to SetValues(loadGrams = 30_000, reps = 10)))
            container.exercises.delete(id)
            id
        }

        openExercise(exId)
        composeRule.waitForText("Rosca direta")

        composeRule.onAllNodesWithText("30 kg × 10").onFirst().assertIsDisplayed()
    }

    @Test
    fun exercise_sessions_warmupLabelled_andNullableOnOpenSession() {
        val sessionIds = runBlocking {
            val id = createExercise("Supino reto")
            at(2026, 12, 10, 10)
            val s1 = finishWorkout(
                id,
                listOf(
                    true to SetValues(loadGrams = 20_000, reps = 12),
                    false to SetValues(loadGrams = 40_000, reps = 10),
                ),
            )
            at(2026, 12, 18, 10)
            val s2 = finishWorkout(id, listOf(false to SetValues(loadGrams = 45_000, reps = 8)))
            Triple(id, s1, s2)
        }

        // Sem onOpenSession: texto comum, sem ação de clique.
        openExercise(sessionIds.first, onOpenSession = null)
        composeRule.waitForText("Treinos")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("10/12"))
        composeRule.onNodeWithText("Aquec. 1").assertIsDisplayed()
        composeRule.onNodeWithText("20 kg × 12").assertIsDisplayed()
        composeRule.onNodeWithText("10/12").assertHasNoClickAction()
        val dec18Top = composeRule.onAllNodesWithText("18/12").onLast().getBoundsInRoot().top
        val dec10Top = composeRule.onNodeWithText("10/12").getBoundsInRoot().top
        assertTrue(dec18Top < dec10Top)
        composeRule.onAllNodesWithText("18/12").onLast().assertHasNoClickAction()
    }

    @Test
    fun exercise_sessions_withOnOpenSession_opensDetail() {
        val (exId, s1) = runBlocking {
            val id = createExercise("Supino reto")
            at(2026, 12, 10, 10)
            val s1 = finishWorkout(id, listOf(false to SetValues(loadGrams = 40_000, reps = 10)))
            at(2026, 12, 18, 10)
            finishWorkout(id, listOf(false to SetValues(loadGrams = 45_000, reps = 8)))
            id to s1
        }
        val opened = mutableListOf<Long>()
        openExercise(exId, onOpenSession = { opened += it })
        composeRule.waitForText("Treinos")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("10/12"))
        composeRule.onNodeWithText("10/12").performClick()
        assertEquals(listOf(s1), opened)
    }

    @Test
    fun correctingWorkout_updatesOpenScreen() {
        val (exId, sessionId) = runBlocking {
            val id = createExercise("Supino reto")
            at(2026, 12, 18, 10)
            val sId = finishWorkout(id, listOf(false to SetValues(loadGrams = 400_000, reps = 8)))
            id to sId
        }

        openExercise(exId)
        composeRule.waitForText("400 kg × 8")
        composeRule.onNodeWithText("506,67 kg").assertIsDisplayed()
        composeRule.onNodeWithText("400 kg, 18/12/2026", useUnmergedTree = true).assertExists()
        assertEquals(
            listOf(LinePoint(LocalDate.of(2026, 12, 18), 400f)),
            composeRule.onNode(SemanticsMatcher.keyIsDefined(LineChartPoints), useUnmergedTree = true)
                .fetchSemanticsNode().config[LineChartPoints],
        )

        runBlocking {
            val draft = container.history.draftOf(sessionId)!!
            val fixed = draft.copy(
                exercises = listOf(
                    draft.exercises.single().copy(
                        sets = listOf(DraftSet(draft.exercises.single().sets.single().id, false, SetValues(loadGrams = 40_000, reps = 8))),
                    ),
                ),
            )
            container.history.save(fixed)
        }

        composeRule.waitForText("40 kg × 8")
        composeRule.onNodeWithText("400 kg × 8").assertDoesNotExist()
        composeRule.onNodeWithText("50,67 kg").assertIsDisplayed()
        composeRule.onNodeWithText("506,67 kg").assertDoesNotExist()
        composeRule.onNodeWithText("40 kg, 18/12/2026", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("400 kg, 18/12/2026", useUnmergedTree = true).assertDoesNotExist()
        assertEquals(
            listOf(LinePoint(LocalDate.of(2026, 12, 18), 40f)),
            composeRule.onNode(SemanticsMatcher.keyIsDefined(LineChartPoints), useUnmergedTree = true)
                .fetchSemanticsNode().config[LineChartPoints],
        )
    }

    @Test
    fun sessionScreen_hasNoEvolutionShortcut() {
        val sessionId = runBlocking {
            val exId = createExercise("Supino reto")
            (container.sessions.start(null) as StartResult.Started).id.also { sId ->
                container.sessions.addExercises(sId, listOf(exId))
            }
        }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionScreen(
                    sessionId = sessionId,
                    container = container,
                    onBack = {},
                    onFinished = { _, _ -> },
                    onDiscard = {},
                    onAddExercise = {},
                    onSwapExercise = {},
                )
            }
        }
        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithText("Ver evolução").assertDoesNotExist()
        composeRule.onNodeWithText("Evolução").assertDoesNotExist()

        composeRule.onNodeWithContentDescription("Mais opções para Supino reto").performClick()
        composeRule.onNodeWithText("Trocar exercício").assertIsDisplayed()
        composeRule.onNodeWithText("Ver evolução").assertDoesNotExist()
        composeRule.onNodeWithText("Evolução").assertDoesNotExist()
    }

    @Test
    fun font2_at360dp_noClipping() {
        val exId = runBlocking {
            val id = createExercise("Supino reto inclinado com halteres")
            at(2026, 12, 10, 10)
            finishWorkout(id, listOf(false to SetValues(loadGrams = 35_000, reps = 10)))
            at(2026, 12, 18, 10)
            finishWorkout(id, listOf(false to SetValues(loadGrams = 45_000, reps = 6)))
            id
        }

        openExercise(exId, fontScale = 2f, theme = ThemeMode.DARK)
        composeRule.waitForText("Supino reto inclinado com halteres")

        val recordBounds = composeRule.onAllNodesWithText("45 kg × 6").onFirst().getBoundsInRoot()
        assertTrue(recordBounds.right <= 360.dp, "recorde cortado: $recordBounds")

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Força máxima estimada"))
        val estimateBounds = composeRule.onNodeWithText("Força máxima estimada").getBoundsInRoot()
        assertTrue(estimateBounds.right <= 360.dp, "estimativa cortada: $estimateBounds")

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("10/12"))
        val sessionBounds = composeRule.onNodeWithText("10/12").getBoundsInRoot()
        assertTrue(sessionBounds.right <= 360.dp, "sessão cortada: $sessionBounds")
        assertChartLabelsFitAndNoOverlap()
    }

    @Test
    fun font13_at360dp_chartLabelsFitAndNoOverlap() {
        val exId = runBlocking {
            val id = createExercise("Supino reto inclinado com halteres")
            at(2026, 10, 2, 10)
            finishWorkout(id, listOf(false to SetValues(loadGrams = 35_000, reps = 10)))
            at(2026, 11, 5, 10)
            finishWorkout(id, listOf(false to SetValues(loadGrams = 42_500, reps = 8)))
            at(2026, 11, 25, 10)
            finishWorkout(id, listOf(false to SetValues(loadGrams = 47_500, reps = 6)))
            at(2026, 12, 18, 10)
            finishWorkout(id, listOf(false to SetValues(loadGrams = 45_000, reps = 8)))
            id
        }

        openExercise(exId, fontScale = 1.3f, theme = ThemeMode.LIGHT)
        composeRule.waitForText("Supino reto inclinado com halteres")
        assertChartLabelsFitAndNoOverlap()
    }

    private fun assertChartLabelsFitAndNoOverlap() {
        val canvas = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(LineChartDateLabels),
            useUnmergedTree = true,
        ).fetchSemanticsNode()
        val width = canvas.size.width.toFloat()
        val config = canvas.config

        val dates: List<ChartLabel> = config[LineChartDateLabels]
        assertEquals(2, dates.size, "fonte grande deve manter só primeira e última data: $dates")
        dates.forEach { label ->
            assertTrue(label.left >= 0f && label.right <= width, "data cortada: $label em largura $width")
        }
        for (i in 0 until dates.lastIndex) {
            assertTrue(dates[i].right < dates[i + 1].left, "datas sobrepostas: $dates")
        }

        val ticks: List<ChartLabel> = config[LineChartTickLabels]
        assertTrue(ticks.isNotEmpty())
        val maxTickRight = ticks.maxOf { it.right }
        ticks.forEach { label ->
            assertTrue(label.left >= 0f && label.right <= width, "rótulo Y cortado: $label em largura $width")
        }

        val recordLabel: ChartLabel? = config[LineChartRecordLabel]
        if (recordLabel != null) {
            assertTrue(
                recordLabel.left >= maxTickRight && recordLabel.right <= width,
                "rótulo do recorde fora ou sobreposto ao eixo Y ($maxTickRight): $recordLabel em largura $width",
            )
        }
    }
}
