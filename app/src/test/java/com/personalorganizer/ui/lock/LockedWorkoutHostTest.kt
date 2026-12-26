package com.personalorganizer.ui.lock

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.core.lock.WorkoutPass
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.testing.waitForText
import com.personalorganizer.testing.waitUntilIdle
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import com.personalorganizer.domain.workout.STALE_AFTER_MS
import kotlinx.coroutines.launch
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
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xhdpi")
class LockedWorkoutHostTest {
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule(order = 2)
    val tempFolder = TemporaryFolder()

    private var nowInstant = Instant.parse("2026-12-24T15:00:00Z")

    private val container: AppContainer by lazy {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = closeAfterUi.register(
            Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build(),
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        closeAfterUi.onClose { runBlocking { scope.coroutineContext[Job]?.cancelAndJoin() } }
        val clock = object : Clock() {
            override fun getZone(): ZoneId = ZoneOffset.UTC
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant(): Instant = nowInstant
        }
        AppContainer(
            context = context,
            clock = clock,
            zone = { ZoneId.of("America/Sao_Paulo") },
            db = db,
            dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(tempFolder.newFolder(), "locked_host.preferences_pb") },
            ),
            appScope = scope,
        )
    }

    private fun startWorkout(prefill: Boolean = true): Long = runBlocking {
        val bench = container.exercises.create(
            ExerciseDraft(
                name = "Supino",
                muscle = MuscleGroup.CHEST,
                type = ExerciseType.LOAD_REPS,
                equipment = Equipment.BARBELL,
                loadStepGrams = 2_500,
                note = null,
                defaultRestSeconds = 90,
            ),
        )
        container.exercises.create(
            ExerciseDraft(
                name = "Crucifixo",
                muscle = MuscleGroup.CHEST,
                type = ExerciseType.LOAD_REPS,
                equipment = Equipment.DUMBBELL,
                loadStepGrams = 2_000,
                note = null,
                defaultRestSeconds = 60,
            ),
        )
        val workout = container.workouts.create("Treino A")
        container.workouts.addExercises(workout, listOf(bench))
        val id = (container.sessions.start(workout) as StartResult.Started).id
        if (prefill) {
            val sets = container.sessions.observeSession(id).first()!!.exercises[0].sets
            sets.forEach { container.sessions.updateValues(it.id, SetValues(loadGrams = 40_000, reps = 10)) }
        }
        id
    }

    @Test
    fun back_callsLeave() {
        startWorkout()
        var leaves = 0
        composeRule.setContent {
            val pass by container.workoutPass.pass.collectAsState()
            OrganizerTheme(ThemeMode.LIGHT) {
                if (pass is WorkoutPass.Pass.Session || pass is WorkoutPass.Pass.Summary) {
                    LockedWorkoutHost(
                        pass = pass,
                        container = container,
                        onLeave = {
                            leaves++
                            container.workoutPass.leave()
                        },
                        onDiscard = {},
                    )
                }
            }
        }
        composeRule.waitForText("Supino")

        composeRule.onNodeWithContentDescription("Voltar").performClick()
        assertEquals(1, leaves)
        assertEquals(WorkoutPass.Pass.None, container.workoutPass.pass.value)
    }

    /** Espera o passe ser lido do banco: o appScope roda em IO e a leitura corre contra o setContent. */
    private fun awaitSessionPass() {
        runBlocking {
            withTimeout(5_000) { container.workoutPass.pass.first { it is WorkoutPass.Pass.Session } }
        }
    }

    private fun waitForScreen(text: String) {
        try {
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (t: Throwable) {
            val tree = runCatching { composeRule.onRoot().printToString() }.getOrElse { it.message }
            throw AssertionError(
                "Timed out waiting for '$text' (pass=${container.workoutPass.pass.value}, tree=$tree)",
                t,
            )
        }
        composeRule.waitForIdle()
    }

    @Test
    fun picker_backReturnsToWorkout() {
        startWorkout()
        awaitSessionPass()
        var leaves = 0
        composeRule.setContent {
            val pass by container.workoutPass.pass.collectAsState()
            OrganizerTheme(ThemeMode.LIGHT) {
                if (pass is WorkoutPass.Pass.Session || pass is WorkoutPass.Pass.Summary) {
                    LockedWorkoutHost(
                        pass = pass,
                        container = container,
                        onLeave = { leaves++ },
                        onDiscard = {},
                    )
                }
            }
        }
        composeRule.waitForText("Supino")

        composeRule.onNodeWithText("Adicionar exercício").performScrollTo().performClick()
        composeRule.waitForText("Adicionar exercícios")
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        // "Supino" também está na lista da escolha: só "Finalizar" prova que o treino voltou.
        waitForScreen("Finalizar")

        // Também pelo botão Voltar do sistema.
        composeRule.onNodeWithText("Adicionar exercício").performScrollTo().performClick()
        waitForScreen("Adicionar exercícios")
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        waitForScreen("Finalizar")
        assertEquals(0, leaves)
    }

    @Test
    fun staleWorkout_whileThePickerIsOpen_isDroppedByTheHostTick() {
        startWorkout()
        awaitSessionPass()
        composeRule.setContent {
            val pass by container.workoutPass.pass.collectAsState()
            OrganizerTheme(ThemeMode.LIGHT) {
                if (pass is WorkoutPass.Pass.Session || pass is WorkoutPass.Pass.Summary) {
                    LockedWorkoutHost(
                        pass = pass,
                        container = container,
                        onLeave = {},
                        onDiscard = {},
                    )
                }
            }
        }
        waitForScreen("Supino")
        composeRule.onNodeWithText("Adicionar exercício").performScrollTo().performClick()
        waitForScreen("Adicionar exercícios")

        nowInstant = nowInstant.plusMillis(STALE_AFTER_MS + 1)
        composeRule.mainClock.advanceTimeBy(61_000)
        composeRule.waitForIdle()

        assertEquals(WorkoutPass.Pass.None, container.workoutPass.pass.value)
    }

    @Test
    @Config(qualifiers = "w360dp-h400dp-xhdpi")
    fun picker_backKeepsTheWorkoutScrollPosition() {
        startWorkout()
        awaitSessionPass()
        composeRule.setContent {
            val pass by container.workoutPass.pass.collectAsState()
            OrganizerTheme(ThemeMode.LIGHT) {
                if (pass is WorkoutPass.Pass.Session || pass is WorkoutPass.Pass.Summary) {
                    LockedWorkoutHost(
                        pass = pass,
                        container = container,
                        onLeave = {},
                        onDiscard = {},
                    )
                }
            }
        }
        waitForScreen("Supino")
        // Numa tela baixa o botão do fim da lista começa fora de vista.
        composeRule.onAllNodesWithText("Adicionar exercício").assertCountEquals(0)
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Adicionar exercício"))
        val before = composeRule.onNode(hasScrollToNodeAction())
            .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        composeRule.onNodeWithText("Adicionar exercício").performClick()
        waitForScreen("Adicionar exercícios")

        composeRule.onNodeWithContentDescription("Voltar").performClick()
        waitForScreen("Finalizar")

        composeRule.onNode(hasScrollToNodeAction()).assert(
            SemanticsMatcher("lista rolada de volta ao mesmo ponto ($before)") {
                val after = it.config[SemanticsProperties.VerticalScrollAxisRange].value()
                kotlin.math.abs(after - before) < 10f
            },
        )
    }

    @Test
    fun picker_hasNoCreate() {
        startWorkout()
        composeRule.setContent {
            val pass by container.workoutPass.pass.collectAsState()
            OrganizerTheme(ThemeMode.LIGHT) {
                if (pass is WorkoutPass.Pass.Session || pass is WorkoutPass.Pass.Summary) {
                    LockedWorkoutHost(
                        pass = pass,
                        container = container,
                        onLeave = {},
                        onDiscard = {},
                    )
                }
            }
        }
        composeRule.waitForText("Supino")

        composeRule.onNodeWithText("Adicionar exercício").performScrollTo().performClick()
        composeRule.waitForText("Adicionar exercícios")
        composeRule.onAllNodesWithContentDescription("Novo exercício").assertCountEquals(0)

        composeRule.onNode(hasSetTextAction()).performTextReplacement("Inexistente")
        composeRule.waitForText("Nenhum exercício com esse nome")
        composeRule.onAllNodesWithText("Criar «Inexistente»").assertCountEquals(0)
    }

    @Test
    fun finish_showsSummaryThenLeaves() {
        val id = startWorkout()
        runBlocking {
            val sets = container.sessions.observeSession(id).first()!!.exercises[0].sets
            sets.forEach { container.sessions.confirm(it.id) }
        }
        val seenPasses = mutableListOf<WorkoutPass.Pass>()
        var leaves = 0
        composeRule.setContent {
            val pass by container.workoutPass.pass.collectAsState()
            seenPasses += pass
            OrganizerTheme(ThemeMode.LIGHT) {
                if (pass is WorkoutPass.Pass.Session || pass is WorkoutPass.Pass.Summary) {
                    LockedWorkoutHost(
                        pass = pass,
                        container = container,
                        onLeave = {
                            leaves++
                            container.workoutPass.leave()
                        },
                        onDiscard = {},
                    )
                }
            }
        }
        composeRule.waitForText("Supino")
        seenPasses.clear()

        // Segura o banco para provar que fechar no DB não pisca o passe para None antes do resumo.
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val txJob = container.appScope.launch(Dispatchers.IO) {
            container.db.withTransaction {
                entered.complete(Unit)
                release.await()
            }
        }
        runBlocking { entered.await() }

        composeRule.onAllNodesWithText("Finalizar").let { nodes ->
            nodes[nodes.fetchSemanticsNodes().size - 1].performClick()
        }
        release.complete(Unit)
        runBlocking { txJob.join() }

        composeRule.waitForText("Treino concluído")
        assertTrue(seenPasses.none { it == WorkoutPass.Pass.None }, "Flashed to None before summary: $seenPasses")

        composeRule.onNodeWithText("Concluir").performClick()
        assertEquals(1, leaves)
        assertEquals(WorkoutPass.Pass.None, container.workoutPass.pass.value)
    }

    @Test
    fun discard_asksForUnlock() {
        val id = startWorkout()
        var discardRequests = 0
        composeRule.setContent {
            val pass by container.workoutPass.pass.collectAsState()
            OrganizerTheme(ThemeMode.LIGHT) {
                if (pass is WorkoutPass.Pass.Session || pass is WorkoutPass.Pass.Summary) {
                    LockedWorkoutHost(
                        pass = pass,
                        container = container,
                        onLeave = {},
                        onDiscard = { discardRequests++ },
                    )
                }
            }
        }
        composeRule.waitForText("Supino")

        composeRule.onNodeWithText("Finalizar").performClick()
        composeRule.waitForText("Nada foi confirmado. Descartar este treino?")
        composeRule.onNodeWithText("Descartar").performClick()
        assertEquals(1, discardRequests)
        // O treino continua no banco sem ter sido apagado.
        assertTrue(runBlocking { container.sessions.observeSession(id).first() != null })
    }

    @Test
    fun hostClearsViewModelStoreOnExit_andFlushesTypedDraft() {
        val id = startWorkout()
        var show by mutableStateOf(true)
        composeRule.setContent {
            val pass by container.workoutPass.pass.collectAsState()
            OrganizerTheme(ThemeMode.LIGHT) {
                if (show && (pass is WorkoutPass.Pass.Session || pass is WorkoutPass.Pass.Summary)) {
                    LockedWorkoutHost(
                        pass = pass,
                        container = container,
                        onLeave = { show = false },
                        onDiscard = {},
                    )
                }
            }
        }
        composeRule.waitForText("Supino")

        // Digita carga nova sem sair do campo e sai do host.
        composeRule.onAllNodes(hasSetTextAction())[0].performTextReplacement("55")
        composeRule.waitForIdle()
        show = false
        composeRule.waitForIdle()

        // O rascunho foi gravado no banco ao sair.
        composeRule.waitUntilIdle {
            runBlocking { container.sessions.observeSession(id).first()?.exercises?.get(0)?.sets?.get(0)?.values?.loadGrams == 55_000 }
        }

        // Atualiza direto no banco para 65 kg e reabre o host: o ViewModel novo lê 65 kg, não um estado velho.
        runBlocking {
            val setId = container.sessions.observeSession(id).first()!!.exercises[0].sets[0].id
            container.sessions.updateValues(setId, SetValues(loadGrams = 65_000, reps = 10))
        }
        show = true
        composeRule.waitForText("65")
        composeRule.onNodeWithText("65").assertIsDisplayed()
    }

    @Test
    fun picker_addTwice_addsBothExercises() {
        val id = startWorkout()
        runBlocking {
            container.exercises.create(
                ExerciseDraft(
                    name = "Crucifixo host",
                    muscle = MuscleGroup.CHEST,
                    type = ExerciseType.LOAD_REPS,
                    equipment = Equipment.DUMBBELL,
                    loadStepGrams = 2_000,
                    note = null,
                    defaultRestSeconds = 60,
                ),
            )
            container.exercises.create(
                ExerciseDraft(
                    name = "Desenvolvimento host",
                    muscle = MuscleGroup.SHOULDERS,
                    type = ExerciseType.LOAD_REPS,
                    equipment = Equipment.DUMBBELL,
                    loadStepGrams = 2_000,
                    note = null,
                    defaultRestSeconds = 60,
                ),
            )
        }
        composeRule.setContent {
            val pass by container.workoutPass.pass.collectAsState()
            OrganizerTheme(ThemeMode.LIGHT) {
                if (pass is WorkoutPass.Pass.Session || pass is WorkoutPass.Pass.Summary) {
                    LockedWorkoutHost(
                        pass = pass,
                        container = container,
                        onLeave = {},
                        onDiscard = {},
                    )
                }
            }
        }
        composeRule.waitForText("Supino")

        // Primeira abertura: adiciona Crucifixo host.
        composeRule.onNodeWithText("Adicionar exercício").performScrollTo().performClick()
        composeRule.waitForText("Adicionar exercícios")
        composeRule.onNode(hasSetTextAction()).performTextReplacement("host")
        composeRule.waitForText("Crucifixo host")
        composeRule.onNodeWithText("Crucifixo host").performClick()
        composeRule.onNodeWithText("Adicionar 1 exercício").performClick()
        composeRule.waitForText("Finalizar")
        composeRule.waitForText("Crucifixo host")

        // Segunda abertura: a escolha precisa estar limpa e destravada para adicionar Desenvolvimento host.
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Adicionar exercício"))
        composeRule.onNodeWithText("Adicionar exercício").performClick()
        composeRule.waitForText("Adicionar exercícios")
        composeRule.onAllNodesWithText("Adicionar 1 exercício").assertCountEquals(0)
        composeRule.onNode(hasSetTextAction()).performTextReplacement("host")
        composeRule.waitForText("Desenvolvimento host")
        composeRule.onNodeWithText("Desenvolvimento host").performClick()
        composeRule.onNodeWithText("Adicionar 1 exercício").performClick()
        composeRule.waitForText("Finalizar")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Desenvolvimento host"))
        composeRule.waitForText("Desenvolvimento host")

        val names = runBlocking { container.sessions.observeSession(id).first()!!.exercises.map { it.name } }
        assertEquals(listOf("Supino", "Crucifixo host", "Desenvolvimento host"), names)
    }

    @Test
    fun picker_swapTwiceWithoutConfirmedSets() {
        val id = startWorkout(prefill = false)
        runBlocking {
            container.exercises.create(
                ExerciseDraft(
                    name = "Crucifixo host",
                    muscle = MuscleGroup.CHEST,
                    type = ExerciseType.LOAD_REPS,
                    equipment = Equipment.DUMBBELL,
                    loadStepGrams = 2_000,
                    note = null,
                    defaultRestSeconds = 60,
                ),
            )
            container.exercises.create(
                ExerciseDraft(
                    name = "Supino inclinado host",
                    muscle = MuscleGroup.CHEST,
                    type = ExerciseType.LOAD_REPS,
                    equipment = Equipment.BARBELL,
                    loadStepGrams = 2_500,
                    note = null,
                    defaultRestSeconds = 90,
                ),
            )
        }
        composeRule.setContent {
            val pass by container.workoutPass.pass.collectAsState()
            OrganizerTheme(ThemeMode.LIGHT) {
                if (pass is WorkoutPass.Pass.Session || pass is WorkoutPass.Pass.Summary) {
                    LockedWorkoutHost(
                        pass = pass,
                        container = container,
                        onLeave = {},
                        onDiscard = {},
                    )
                }
            }
        }
        composeRule.waitForText("Supino")

        // Primeira troca (sem série confirmada, o sessionExerciseId continua o mesmo).
        composeRule.onNodeWithContentDescription("Mais opções para Supino").performClick()
        composeRule.onNodeWithText("Trocar exercício").performClick()
        composeRule.waitForText("Vale só para hoje")
        composeRule.onNode(hasSetTextAction()).performTextReplacement("host")
        composeRule.waitForText("Crucifixo host")
        composeRule.onNodeWithText("Crucifixo host").performClick()
        composeRule.waitForText("Finalizar")
        composeRule.waitForText("Crucifixo host")

        // Segunda troca no mesmo sessionExerciseId.
        composeRule.onNodeWithContentDescription("Mais opções para Crucifixo host").performClick()
        composeRule.onNodeWithText("Trocar exercício").performClick()
        composeRule.waitForText("Vale só para hoje")
        composeRule.onNode(hasSetTextAction()).performTextReplacement("host")
        composeRule.waitForText("Supino inclinado host")
        composeRule.onNodeWithText("Supino inclinado host").performClick()
        composeRule.waitForText("Finalizar")
        composeRule.waitForText("Supino inclinado host")

        val names = runBlocking { container.sessions.observeSession(id).first()!!.exercises.map { it.name } }
        assertEquals(listOf("Supino inclinado host"), names)
    }

    @Test
    fun unlockDuringRotation_doesNotLeaveFinishingSessionIdStuck() {
        val id = startWorkout()
        runBlocking {
            val sets = container.sessions.observeSession(id).first()!!.exercises[0].sets
            sets.forEach { container.sessions.confirm(it.id) }
        }
        awaitSessionPass()
        container.appLock.onEnabledLoaded(true)
        assertTrue(container.appLock.locked.value)

        composeRule.setContent {
            val pass by container.workoutPass.pass.collectAsState()
            val locked by container.appLock.locked.collectAsState()
            OrganizerTheme(ThemeMode.LIGHT) {
                if (locked && (pass is WorkoutPass.Pass.Session || pass is WorkoutPass.Pass.Summary)) {
                    LockedWorkoutHost(
                        pass = pass,
                        container = container,
                        onLeave = { container.workoutPass.leave() },
                        onDiscard = {},
                    )
                }
            }
        }
        waitForScreen("Supino")

        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val txJob = container.appScope.launch(Dispatchers.IO) {
            container.db.withTransaction {
                entered.complete(Unit)
                release.await()
            }
        }
        runBlocking { entered.await() }

        composeRule.onAllNodesWithText("Finalizar").let { nodes ->
            nodes[nodes.fetchSemanticsNodes().size - 1].performClick()
        }
        composeRule.waitForIdle()
        assertEquals(WorkoutPass.Pass.Session(id), container.workoutPass.pass.value)

        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val callbacks = object : android.app.Application.ActivityLifecycleCallbacks {
            override fun onActivityDestroyed(activity: android.app.Activity) {
                if (activity === composeRule.activity && activity.isChangingConfigurations) {
                    container.appLock.unlock()
                }
            }
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) {}
            override fun onActivityStarted(a: android.app.Activity) {}
            override fun onActivityResumed(a: android.app.Activity) {}
            override fun onActivityPaused(a: android.app.Activity) {}
            override fun onActivityStopped(a: android.app.Activity) {}
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) {}
        }
        app.registerActivityLifecycleCallbacks(callbacks)
        try {
            composeRule.activityRule.scenario.recreate()
        } finally {
            app.unregisterActivityLifecycleCallbacks(callbacks)
        }
        composeRule.waitForIdle()

        release.complete(Unit)
        runBlocking { txJob.join() }
        runBlocking {
            withTimeout(5_000) { container.sessions.observeSession(id).first { it?.endedAt != null } }
        }
        composeRule.waitForIdle()

        assertEquals(WorkoutPass.Pass.None, container.workoutPass.pass.value)
    }
}
