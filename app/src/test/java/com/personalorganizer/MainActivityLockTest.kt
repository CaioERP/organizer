package com.personalorganizer

import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.printToString
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.personalorganizer.core.lock.LockAuthCoordinator
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.STALE_AFTER_MS
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.ui.nav.AppDeepLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBiometricManager
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** O primeiro teste da classe paga a partida a frio do Robolectric: o prazo só pesa quando algo está errado. */
private const val WAIT_MS = 20_000L

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class MainActivityLockTest {
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    @get:Rule(order = 2)
    val tempFolder = TemporaryFolder()

    private lateinit var app: App
    private lateinit var db: AppDatabase
    private var nowInstant = Instant.parse("2026-12-24T15:00:00Z")
    private var elapsedMs = 1_000L

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        setBiometricAvailable(true)
        db = closeAfterUi.register(
            Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build(),
        )
        val dsFile = File(tempFolder.newFolder(), "main_lock.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        closeAfterUi.onClose { runBlocking { scope.coroutineContext[Job]?.cancelAndJoin() } }
        val clock = object : Clock() {
            override fun getZone(): ZoneId = ZoneOffset.UTC
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant(): Instant = nowInstant
        }
        app.container = AppContainer(
            context = app,
            clock = clock,
            zone = { ZoneId.of("America/Sao_Paulo") },
            db = db,
            dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { dsFile },
            ),
        )
        runBlocking {
            app.container.settings.completeOnboarding(LocalDate.of(2026, 12, 19))
            app.container.settings.setLastUpdateCheckAt(nowInstant.toEpochMilli())
            app.container.lockPreferences.setEnabled(true)
        }
    }

    private fun setBiometricAvailable(available: Boolean) {
        val shadow = Shadow.extract<Any>(app.getSystemService(BiometricManager::class.java)) as ShadowBiometricManager
        shadow.setCanAuthenticate(available)
    }

    private fun startActiveWorkout(withConfirmedSet: Boolean = false): Long = runBlocking {
        val bench = app.container.exercises.create(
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
        val workout = app.container.workouts.create("Treino A")
        app.container.workouts.addExercises(workout, listOf(bench))
        val id = (app.container.sessions.start(workout) as StartResult.Started).id
        val sets = app.container.sessions.observeSession(id).first()!!.exercises[0].sets
        sets.forEach { app.container.sessions.updateValues(it.id, SetValues(loadGrams = 40_000, reps = 10)) }
        if (withConfirmedSet) {
            app.container.sessions.confirm(sets[0].id)
        }
        id
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        try {
            composeRule.waitUntil(timeoutMillis = WAIT_MS) {
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (t: Throwable) {
            val tree = runCatching { composeRule.onRoot().printToString() }.getOrElse { it.message }
            throw AssertionError(
                "Timed out waiting for '$text' (ready=${app.container.appLock.ready.value}, locked=${app.container.appLock.locked.value}, pass=${app.container.workoutPass.pass.value}, tree=$tree)",
                t,
            )
        }
        composeRule.waitForIdle()
    }

    private fun lockByTimeout(scenario: ActivityScenario<MainActivity>) {
        scenario.onActivity { app.container.appLock.onStop() }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(65))
        scenario.onActivity {
            app.container.workoutPass.onStart()
            app.container.appLock.onStart()
        }
    }

    @Test
    fun locked_withActiveWorkout_showsWorkoutWithoutAppContent() {
        startActiveWorkout()
        ActivityScenario.launch<MainActivity>(AppDeepLink.toIntent(app, AppDeepLink.NewNote)).use { scenario ->
            waitForText("Supino")
            composeRule.onNodeWithText("Supino").assertIsDisplayed()
            composeRule.onNodeWithText("Nova nota").assertDoesNotExist()
            composeRule.onNodeWithText("Check-in do dia").assertDoesNotExist()
            composeRule.onNodeWithText("Dias").assertDoesNotExist()
            composeRule.onNodeWithText("Desbloquear").assertDoesNotExist()
        }
    }

    @Test
    fun locked_intentAskingForWorkout_withoutActive_staysLocked() {
        val intent = AppDeepLink.toIntent(app, AppDeepLink.Workout())
        ActivityScenario.launch<MainActivity>(intent).use {
            waitForText("Desbloquear")
            composeRule.onNodeWithText("Desbloquear").assertIsDisplayed()
            composeRule.onNodeWithText("Treino").assertDoesNotExist()
        }
    }

    @Test
    fun locked_intentWithDiscardExtra_doesNotOpenDiscard() {
        startActiveWorkout(withConfirmedSet = true)
        val intent = AppDeepLink.toIntent(app, AppDeepLink.Workout()).apply {
            putExtra("discard", true)
            putExtra("deeplink_discard", true)
        }
        ActivityScenario.launch<MainActivity>(intent).use {
            waitForText("Supino")
            composeRule.onNodeWithText("Descartar este treino?").assertDoesNotExist()
            composeRule.onNodeWithText("Descartar").assertDoesNotExist()
        }
    }

    @Test
    fun rotation_keepsWorkoutAndUnderlyingState() {
        ActivityScenario.launch<MainActivity>(AppDeepLink.toIntent(app, AppDeepLink.NewNote)).use { scenario ->
            waitForText("Desbloquear")
            scenario.onActivity { app.container.appLock.unlock() }
            waitForText("Nova nota")

            // Digita na nota aberta antes de bloquear.
            composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Rascunho secreto")
            composeRule.waitForIdle()

            // Começa um treino e trava por tempo de segundo plano.
            startActiveWorkout()
            lockByTimeout(scenario)
            waitForText("Supino")
            composeRule.onNodeWithText("Rascunho secreto").assertDoesNotExist()

            // Gira a tela com o treino aberto no host bloqueado.
            scenario.recreate()
            waitForText("Supino")
            composeRule.onNodeWithText("Rascunho secreto").assertDoesNotExist()

            // Ao destravar, a nota e o texto digitado continuam lá.
            scenario.onActivity { app.container.appLock.unlock() }
            waitForText("Nova nota")
            composeRule.onNodeWithText("Rascunho secreto").assertIsDisplayed()
        }
    }

    @Test
    fun backGesture_neverShowsAppContent() {
        startActiveWorkout()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("Supino")

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForText("Voltar ao treino")
            composeRule.onNodeWithText("Desbloquear").assertIsDisplayed()
            composeRule.onNodeWithText("Check-in do dia").assertDoesNotExist()

            // Girar na LockScreen com "Voltar ao treino" mantém a LockScreen e o botão.
            scenario.recreate()
            waitForText("Voltar ao treino")
            composeRule.onNodeWithText("Desbloquear").assertIsDisplayed()

            // Voltar na LockScreen volta para o treino.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForText("Supino")
            composeRule.onNodeWithText("Check-in do dia").assertDoesNotExist()
        }
    }

    @Test
    fun unlock_afterDiscardRequest_opensDialog() {
        startActiveWorkout(withConfirmedSet = false)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("Supino")

            composeRule.onNodeWithText("Finalizar").performClick()
            waitForText("Nada foi confirmado. Descartar este treino?")
            composeRule.onNodeWithText("Descartar").performClick()
            composeRule.waitForIdle()

            assertEquals(LockAuthCoordinator.Purpose.DiscardWorkout, app.container.lockAuth.pendingPurpose)
            assertNotNull(app.container.lockAuth.discardSessionId)

            // Cancelar mantém na sessão e limpa o pedido.
            scenario.onActivity { app.container.lockAuth.onCancel() }
            composeRule.waitForIdle()
            assertTrue(app.container.appLock.locked.value)
            composeRule.onNodeWithText("Supino").assertIsDisplayed()

            // Novo pedido de descarte, gira a tela com o prompt aberto, depois autentica.
            composeRule.onNodeWithText("Finalizar").performClick()
            waitForText("Nada foi confirmado. Descartar este treino?")
            composeRule.onNodeWithText("Descartar").performClick()
            composeRule.waitForIdle()

            scenario.recreate()
            waitForText("Supino")
            scenario.onActivity { app.container.lockAuth.onSuccess() }

            composeRule.waitUntil(WAIT_MS) { !app.container.appLock.locked.value }
            waitForText("Nada foi confirmado. Descartar este treino?")
            assertFalse(app.container.appLock.locked.value)
        }
    }

    @Test
    fun discardRequest_withPendingSharedLink_deliversSharedLinkInsteadOfDiscard() {
        val id = startActiveWorkout(withConfirmedSet = false)
        val sendIntent = Intent(app, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "https://example.com/prioritario")
        }
        ActivityScenario.launch<MainActivity>(sendIntent).use { scenario ->
            waitForText("Supino")

            composeRule.onNodeWithText("Finalizar").performClick()
            waitForText("Nada foi confirmado. Descartar este treino?")
            composeRule.onNodeWithText("Descartar").performClick()
            composeRule.waitForIdle()

            scenario.onActivity { app.container.lockAuth.onSuccess() }
            waitForText("Salvar link")
            composeRule.onAllNodesWithText("Salvar link").onFirst().assertIsDisplayed()
            composeRule.onNodeWithText("https://example.com/prioritario").assertIsDisplayed()
            composeRule.onNodeWithText("Nada foi confirmado. Descartar este treino?").assertDoesNotExist()
            composeRule.onNodeWithText("Descartar este treino?").assertDoesNotExist()

            // Fechar o editor de link volta ao app sem abrir descarte e mantendo o treino ativo.
            composeRule.onNodeWithContentDescription("Fechar").performClick()
            waitForText("Dias")
            composeRule.onNodeWithText("Nada foi confirmado. Descartar este treino?").assertDoesNotExist()
            assertTrue(runBlocking { app.container.sessions.observeSession(id).first() != null })
        }
    }

    @Test
    fun lockOff_isUnchanged() {
        runBlocking { app.container.lockPreferences.setEnabled(false) }
        startActiveWorkout()
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("Dias")
            composeRule.onNodeWithText("Dias").assertIsDisplayed()
            composeRule.onNodeWithText("Desbloquear").assertDoesNotExist()
        }
    }

    @Test
    fun staleWorkoutOnStart_neverShowsExpiredWorkout() {
        startActiveWorkout()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("Supino")

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForText("Voltar ao treino")

            // Avança 4 h e simula retorno ao app.
            nowInstant = nowInstant.plusMillis(STALE_AFTER_MS)
            scenario.onActivity {
                app.container.workoutPass.onStop()
                app.container.workoutPass.onStart()
            }
            waitForText("Desbloquear")
            composeRule.onAllNodesWithText("Voltar ao treino").fetchSemanticsNodes().let {
                assertTrue(it.isEmpty())
            }
            composeRule.onAllNodesWithText("Supino").fetchSemanticsNodes().let {
                assertTrue(it.isEmpty())
            }
        }
    }

    @Test
    fun returnFromSystemPin_keepsLockScreenWithReturnButton() {
        startActiveWorkout()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("Supino")

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForText("Voltar ao treino")
            assertEquals(LockAuthCoordinator.Purpose.Unlock, app.container.lockAuth.pendingPurpose)

            // Simula ida à tela de PIN do sistema com o pedido aberto e volta cancelada.
            scenario.onActivity {
                app.container.workoutPass.let {
                    // Em MainActivity.onStop, lockAuth.inFlight impede marcar onStop no WorkoutPass.
                    if (!app.container.lockAuth.inFlight) it.onStop()
                }
            }
            scenario.onActivity {
                app.container.workoutPass.onStart()
                app.container.lockAuth.onCancel()
            }
            waitForText("Voltar ao treino")
            composeRule.onNodeWithText("Voltar ao treino").assertIsDisplayed()
        }
    }

    @Test
    fun unlock_noDeviceLock_afterDiscardRequest_opensDialog() {
        val id = startActiveWorkout(withConfirmedSet = false)
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("Supino")
            setBiometricAvailable(false)

            composeRule.onNodeWithText("Finalizar").performClick()
            waitForText("Nada foi confirmado. Descartar este treino?")
            composeRule.onNodeWithText("Descartar").performClick()

            composeRule.waitUntil(WAIT_MS) { !app.container.appLock.locked.value }
            waitForText("Nada foi confirmado. Descartar este treino?")
            composeRule.onNodeWithText("Descartar").performClick()
            composeRule.waitUntil(WAIT_MS) {
                runBlocking { app.container.sessions.observeSession(id).first() == null }
            }
            waitForText("Treino avulso")
        }
    }

    @Test
    fun discardRequest_openedFromNotification_opensDiscardDialog() {
        val id = startActiveWorkout(withConfirmedSet = false)
        val notifIntent = AppDeepLink.toIntent(app, AppDeepLink.Workout())
        ActivityScenario.launch<MainActivity>(notifIntent).use { scenario ->
            waitForText("Supino")

            composeRule.onNodeWithText("Finalizar").performClick()
            waitForText("Nada foi confirmado. Descartar este treino?")
            composeRule.onNodeWithText("Descartar").performClick()
            composeRule.waitForIdle()

            scenario.onActivity { app.container.lockAuth.onSuccess() }
            composeRule.waitUntil(WAIT_MS) { !app.container.appLock.locked.value }
            waitForText("Nada foi confirmado. Descartar este treino?")
            composeRule.onNodeWithText("Descartar").performClick()
            composeRule.waitUntil(WAIT_MS) {
                runBlocking { app.container.sessions.observeSession(id).first() == null }
            }
            waitForText("Treino avulso")
        }
    }

    @Test
    fun discardRequest_openedFromNotification_noDeviceLock_opensDiscardDialog() {
        val id = startActiveWorkout(withConfirmedSet = false)
        val notifIntent = AppDeepLink.toIntent(app, AppDeepLink.Workout())
        ActivityScenario.launch<MainActivity>(notifIntent).use {
            waitForText("Supino")
            setBiometricAvailable(false)

            composeRule.onNodeWithText("Finalizar").performClick()
            waitForText("Nada foi confirmado. Descartar este treino?")
            composeRule.onNodeWithText("Descartar").performClick()

            composeRule.waitUntil(WAIT_MS) { !app.container.appLock.locked.value }
            waitForText("Nada foi confirmado. Descartar este treino?")
            composeRule.onNodeWithText("Descartar").performClick()
            composeRule.waitUntil(WAIT_MS) {
                runBlocking { app.container.sessions.observeSession(id).first() == null }
            }
            waitForText("Treino avulso")
        }
    }

    @Test
    fun picker_rotation_keepsSelectionAndQuery() {
        val id = startActiveWorkout(withConfirmedSet = false)
        runBlocking {
            app.container.exercises.create(
                ExerciseDraft(
                    name = "Crucifixo exclusivo",
                    muscle = MuscleGroup.CHEST,
                    type = ExerciseType.LOAD_REPS,
                    equipment = Equipment.DUMBBELL,
                    loadStepGrams = 2_000,
                    note = null,
                    defaultRestSeconds = 60,
                ),
            )
            app.container.exercises.create(
                ExerciseDraft(
                    name = "Desenvolvimento exclusivo",
                    muscle = MuscleGroup.SHOULDERS,
                    type = ExerciseType.LOAD_REPS,
                    equipment = Equipment.DUMBBELL,
                    loadStepGrams = 2_000,
                    note = null,
                    defaultRestSeconds = 60,
                ),
            )
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("Supino")

            composeRule.onNodeWithText("Adicionar exercício").performScrollTo().performClick()
            waitForText("Adicionar exercícios")
            composeRule.onNode(hasSetTextAction()).performTextInput("exclusivo")
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Crucifixo exclusivo").performClick()
            waitForText("Adicionar 1 exercício")

            scenario.recreate()
            waitForText("Adicionar 1 exercício")
            composeRule.onNodeWithText("exclusivo").assertIsDisplayed()
            composeRule.onNodeWithText("Desenvolvimento exclusivo").assertIsDisplayed()

            composeRule.onNodeWithText("Adicionar 1 exercício").performClick()
            waitForText("Supino")
            waitForText("Crucifixo exclusivo")
            val names = runBlocking { app.container.sessions.observeSession(id).first()!!.exercises.map { it.name } }
            assertEquals(listOf("Supino", "Crucifixo exclusivo"), names)
        }
    }

    @Test
    fun twoScreensSameWorkout_hostEditUpdatesUnderlying_andHostFinishClosesUnderlying() {
        val sessionId = startActiveWorkout(withConfirmedSet = true)
        ActivityScenario.launch<MainActivity>(AppDeepLink.toIntent(app, AppDeepLink.Workout())).use { scenario ->
            waitForText("Supino")
            scenario.onActivity { app.container.appLock.unlock() }
            // Sessão aberta no AppNav.
            waitForText("40")

            // Trava por cima da sessão do AppNav.
            lockByTimeout(scenario)
            waitForText("Supino")

            // Muda a carga no host bloqueado e confirma a 2ª série.
            composeRule.onAllNodes(hasSetTextAction())[0].performTextReplacement("55")
            composeRule.onNodeWithText("Confirmar série").performClick()
            composeRule.waitUntil(WAIT_MS) {
                runBlocking { app.container.sessions.observeSession(sessionId).first()?.exercises?.get(0)?.sets?.get(1)?.confirmedAt != null }
            }

            // Destrava: o SessionViewModel do AppNav mostra o valor novo (55) e não grava o antigo (40) por cima.
            scenario.onActivity { app.container.appLock.unlock() }
            waitForText("55 kg × 10", substring = true)
            composeRule.onAllNodesWithText("55 kg × 10", substring = true).onFirst().assertIsDisplayed()
            assertEquals(
                55_000,
                runBlocking { app.container.sessions.observeSession(sessionId).first()?.exercises?.get(0)?.sets?.get(1)?.values?.loadGrams },
            )

            // Trava de novo e finaliza pelo host.
            lockByTimeout(scenario)
            waitForText("Supino")
            composeRule.onAllNodesWithText("Finalizar").let { nodes ->
                nodes[nodes.fetchSemanticsNodes().size - 1].performClick()
            }
            waitForText("1 série sem confirmar")
            composeRule.onNodeWithText("Finalizar sem elas").performClick()
            waitForText("Treino concluído")

            // Destrava: a rota da sessão no AppNav fecha sozinha, voltando para Treino.
            scenario.onActivity { app.container.appLock.unlock() }
            waitForText("Treino avulso")
            composeRule.onNodeWithText("Treino avulso").assertIsDisplayed()
            composeRule.onNodeWithText("Confirmar série").assertDoesNotExist()
        }
    }

    @Test
    fun unlockFromNotification_opensSessionInAppNav() {
        startActiveWorkout()
        val controller = Robolectric.buildActivity(MainActivity::class.java, Intent(app, MainActivity::class.java))
            .create()
            .start()
            .resume()
            .visible()
        closeAfterUi.onClose { controller.get().let { if (!it.isDestroyed) controller.destroy() } }
        waitForText("Supino")

        // Vai para LockScreen e toca na notificação do treino (novo intent).
        controller.get().onBackPressedDispatcher.onBackPressed()
        waitForText("Voltar ao treino")

        controller.newIntent(AppDeepLink.toIntent(app, AppDeepLink.Workout()))
        waitForText("Supino")

        // Destrava no meio do treino após abrir pela notificação: abre a sessão no AppNav.
        app.container.appLock.unlock()
        waitForText("Supino")
        composeRule.onNodeWithText("Confirmar série").assertIsDisplayed()
    }
}
