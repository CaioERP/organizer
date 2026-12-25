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
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.core.workout.RestTimer
import com.personalorganizer.core.workout.RestTimerPlatform
import com.personalorganizer.core.workout.RestTimerStore
import com.personalorganizer.core.workout.TimerRun
import com.personalorganizer.core.workout.WorkoutRunner
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.data.repo.WorkoutRepository
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.domain.workout.WorkoutSummary
import com.personalorganizer.feature.training.builder.WorkoutNameDialog
import com.personalorganizer.testing.waitForText
import com.personalorganizer.ui.theme.OrganizerTheme
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
    private var nowInstant = LocalDateTime.of(2026, 12, 24, 12, 0).atZone(sp).toInstant()
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = sp
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant() = nowInstant
    }
    private lateinit var db: AppDatabase
    private lateinit var exercises: ExerciseRepository
    private lateinit var workouts: WorkoutRepository
    private lateinit var sessions: SessionRepository
    private lateinit var runner: WorkoutRunner
    private lateinit var runnerScope: CoroutineScope
    private lateinit var timerFolder: java.io.File
    private lateinit var logicalDay: LogicalDay

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        exercises = ExerciseRepository(db, clock)
        workouts = WorkoutRepository(db, clock, exercises)
        logicalDay = LogicalDay(clock = clock, zone = { sp })
        sessions = SessionRepository(db, logicalDay, exercises)
        runnerScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        timerFolder = java.nio.file.Files.createTempDirectory("training_test").toFile()
        val timer = RestTimer(
            store = RestTimerStore(timerFolder),
            platform = object : RestTimerPlatform {
                override fun scheduleBackup(run: TimerRun) {}
                override fun cancelBackup() {}
                override fun showRunning(run: TimerRun) {}
                override fun hide() {}
                override fun alert(run: TimerRun, fromBackup: Boolean) {}
            },
            elapsedRealtime = { 0L },
            bootCount = { 0 },
        )
        runner = WorkoutRunner(sessions, timer, runnerScope)
    }

    @After
    fun tearDown() {
        runnerScope.cancel()
        db.close()
        timerFolder.deleteRecursively()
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
                val entered = CompletableDeferred<Unit>()
                val release = CompletableDeferred<Unit>()
                val txJob = launch(Dispatchers.IO) {
                    db.withTransaction {
                        entered.complete(Unit)
                        release.await()
                    }
                }
                entered.await()
                val vm = TrainingViewModel(workouts, logicalDay)
                var done = 0
                vm.create("Treino Y") { done++ }
                vm.create("Treino Y") { done++ }
                release.complete(Unit)
                txJob.join()
                withTimeout(5_000) { while (done == 0) kotlinx.coroutines.yield() }
                assertEquals(1, workouts.observeSummaries().first().size)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun start_doubleTap_startsOne() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            runBlocking {
                val bench = exercises.create(
                    ExerciseDraft("Supino", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
                )
                val workoutId = workouts.create("Treino A")
                workouts.addExercises(workoutId, listOf(bench))

                val entered = CompletableDeferred<Unit>()
                val release = CompletableDeferred<Unit>()
                val txJob = launch(Dispatchers.IO) {
                    db.withTransaction {
                        entered.complete(Unit)
                        release.await()
                    }
                }
                entered.await()
                val vm = TrainingViewModel(workouts, logicalDay, sessions, runner)
                val startedIds = mutableListOf<Long>()
                vm.startWorkout(workoutId, exerciseCount = 1, onOpenBuilder = {}, onOpenSession = { startedIds += it })
                vm.startWorkout(workoutId, exerciseCount = 1, onOpenBuilder = {}, onOpenSession = { startedIds += it })
                release.complete(Unit)
                txJob.join()

                withTimeout(5_000) { while (startedIds.isEmpty()) kotlinx.coroutines.yield() }
                // Sem a trava, a segunda chamada termina como "já existe um treino": dá-lhe tempo de aparecer.
                kotlinx.coroutines.withTimeoutOrNull(1_000) { vm.state.first { it.alreadyRunningId != null } }
                assertEquals(1, startedIds.size)
                assertEquals(startedIds.single(), sessions.observeActiveId().first())
                assertEquals(null, vm.state.value.alreadyRunningId)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun start_whileRunning_offersContinue() {
        val bench = runBlocking {
            exercises.create(
                ExerciseDraft("Supino", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
            )
        }
        val (idA, idB, activeId) = runBlocking {
            val a = workouts.create("Treino A")
            val b = workouts.create("Treino B")
            workouts.addExercises(a, listOf(bench))
            workouts.addExercises(b, listOf(bench))
            val started = (runner.start(a) as StartResult.Started).id
            Triple(a, b, started)
        }
        var openedSession: Long? = null
        val vm = TrainingViewModel(workouts, logicalDay, sessions, runner)
        composeRule.setContent {
            val state by vm.state.collectAsState()
            OrganizerTheme(ThemeMode.LIGHT) {
                TrainingContent(
                    state = if (state.loaded) state else TrainingUiState(
                        loaded = true,
                        today = today,
                        workouts = listOf(
                            WorkoutSummary(idA, "Treino A", 1, null, true),
                            WorkoutSummary(idB, "Treino B", 1, null, false),
                        ),
                        activeWorkout = ActiveWorkoutSummary(activeId, "Treino A", nowInstant.toEpochMilli(), nowInstant.toEpochMilli(), null),
                        alreadyRunningId = state.alreadyRunningId,
                    ),
                    onOpenWorkout = {},
                    onOpenTemplates = {},
                    onOpenExercises = {},
                    onCreateWorkout = {},
                    onRenameWorkout = { _, _ -> },
                    onDuplicateWorkout = {},
                    onMoveWorkout = { _, _ -> },
                    onDeleteWorkout = {},
                    onStartWorkout = { w ->
                        vm.startWorkout(w.id, w.exerciseCount, onOpenBuilder = {}, onOpenSession = { openedSession = it })
                    },
                    onContinueActive = { openedSession = it },
                    onDismissAlreadyRunning = vm::dismissAlreadyRunning,
                )
            }
        }
        composeRule.onNodeWithContentDescription("Começar Treino B").performClick()
        composeRule.waitForText("Já existe um treino em andamento")
        composeRule.onNodeWithText("Voltar").assertIsDisplayed()
        composeRule.onNodeWithText("Continuar o atual").performClick()
        assertEquals(activeId, openedSession)
    }

    @Test
    fun start_emptyWorkout_opensBuilder() {
        val emptySummary = WorkoutSummary(id = 42L, name = "Treino Vazio", exerciseCount = 0, lastDoneDay = null, suggested = false)
        var openedBuilder: Long? = null
        var startedSession = false
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TrainingContent(
                    state = TrainingUiState(loaded = true, today = today, workouts = listOf(emptySummary)),
                    onOpenWorkout = { openedBuilder = it },
                    onOpenTemplates = {},
                    onOpenExercises = {},
                    onCreateWorkout = {},
                    onRenameWorkout = { _, _ -> },
                    onDuplicateWorkout = {},
                    onMoveWorkout = { _, _ -> },
                    onDeleteWorkout = {},
                    onStartWorkout = { summary ->
                        if (summary.exerciseCount == 0) openedBuilder = summary.id else startedSession = true
                    },
                )
            }
        }
        composeRule.onNodeWithContentDescription("Começar Treino Vazio").performClick()
        assertEquals(42L, openedBuilder)
        assertEquals(false, startedSession)
    }

    @Test
    fun suggestedWorkout_isAtTopWithoutRepeating() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            runBlocking {
                val ex = exercises.create(
                    ExerciseDraft("Supino", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
                )
                val a = workouts.create("Treino A")
                val b = workouts.create("Treino B")
                val c = workouts.create("Treino C")
                workouts.addExercises(a, listOf(ex))
                workouts.addExercises(b, listOf(ex))
                workouts.addExercises(c, listOf(ex))
                // Mark A and C as done so B is suggested (never done)
                val sA = (sessions.start(a) as StartResult.Started).id
                sessions.updateValues(sessions.observeSession(sA).first()!!.exercises[0].sets[0].id, SetValues(40_000, 10))
                sessions.confirm(sessions.observeSession(sA).first()!!.exercises[0].sets[0].id)
                sessions.finish(sA)

                val sC = (sessions.start(c) as StartResult.Started).id
                sessions.updateValues(sessions.observeSession(sC).first()!!.exercises[0].sets[0].id, SetValues(40_000, 10))
                sessions.confirm(sessions.observeSession(sC).first()!!.exercises[0].sets[0].id)
                sessions.finish(sC)

                val vm = TrainingViewModel(workouts, logicalDay, sessions, runner)
                val job = launch { vm.state.collect {} }
                val loaded = withTimeout(5_000) { vm.state.first { it.loaded && it.workouts.size == 3 } }
                assertEquals(listOf(b, a, c), loaded.workouts.map { it.id })
                assertEquals(listOf(true, false, false), loaded.workouts.map { it.suggested })
                job.cancel()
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

    private fun staleFixture(): Pair<Long, Long> = runBlocking {
        val bench = exercises.create(
            ExerciseDraft("Supino", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null),
        )
        val workoutId = workouts.create("Treino A")
        workouts.addExercises(workoutId, listOf(bench))
        nowInstant = LocalDateTime.of(2026, 12, 24, 19, 0).atZone(sp).toInstant()
        val id = (runner.start(workoutId) as StartResult.Started).id
        val setId = sessions.observeSession(id).first()!!.exercises[0].sets[0].id
        sessions.updateValues(setId, SetValues(loadGrams = 40_000, reps = 10))
        nowInstant = LocalDateTime.of(2026, 12, 24, 19, 40).atZone(sp).toInstant()
        sessions.confirm(setId)
        val lastSetAt = nowInstant.toEpochMilli()
        nowInstant = LocalDateTime.of(2026, 12, 25, 0, 10).atZone(sp).toInstant()
        id to lastSetAt
    }

    private fun showTrainingWithStale(vm: TrainingViewModel, onSummary: (Long) -> Unit = {}) {
        composeRule.setContent {
            val state by vm.state.collectAsState()
            OrganizerTheme(ThemeMode.LIGHT) {
                TrainingContent(
                    state = state,
                    nowMillis = logicalDay::nowMillis,
                    zone = sp,
                    onOpenWorkout = {},
                    onOpenTemplates = {},
                    onOpenExercises = {},
                    onCreateWorkout = {},
                    onRenameWorkout = { _, _ -> },
                    onDuplicateWorkout = {},
                    onMoveWorkout = { _, _ -> },
                    onDeleteWorkout = {},
                    onFinishStale = { id, endedAt -> vm.finishStale(id, endedAt, onSummary) },
                    onContinueStale = vm::continueStale,
                    onDiscardStale = vm::discardStale,
                    onRetryStale = vm::retryStale,
                    onDismissStale = vm::dismissStaleForVisit,
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun staleTab_finishUsesLastSetTime() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val (id, lastSetAt) = staleFixture()
            var summaryId: Long? = null
            showTrainingWithStale(TrainingViewModel(workouts, logicalDay, sessions, runner)) { summaryId = it }

            composeRule.waitForText("Este treino está parado desde as 19:40")
            composeRule.onNodeWithText("Finalizar com esse horário").performClick()

            composeRule.waitUntil(5_000) { summaryId != null }
            assertEquals(id, summaryId)
            assertEquals(lastSetAt, runBlocking { sessions.observeSession(id).first()!!.endedAt })
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun staleTab_continueRenewsActivity() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val (id, _) = staleFixture()
            showTrainingWithStale(TrainingViewModel(workouts, logicalDay, sessions, runner))

            composeRule.waitForText("Este treino está parado desde as 19:40")
            composeRule.onNode(hasText("Continuar") and hasAnyAncestor(isDialog())).performClick()

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("Este treino está parado desde as 19:40").fetchSemanticsNodes().isEmpty()
            }
            val session = runBlocking { sessions.observeSession(id).first()!! }
            assertEquals(null, session.endedAt)
            assertEquals(nowInstant.toEpochMilli(), session.lastActivityAt)
        } finally {
            Dispatchers.resetMain()
        }
    }

}
