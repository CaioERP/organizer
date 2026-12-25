package com.personalorganizer.feature.training.history

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelStore
import org.robolectric.shadows.ShadowToast
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.repo.SaveDraftResult
import com.personalorganizer.data.repo.SessionDraft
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
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class SessionEditorScreenTest {
    @get:Rule(order = 0)
    val cleanup = CloseAfterUiRule()

    @get:Rule(order = 1)
    val tempFolder = TemporaryFolder()

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private var now: Instant = LocalDateTime.of(2026, 12, 24, 21, 0).atZone(sp).toInstant()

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
        val file = File(tempFolder.newFolder(), "editor_test.preferences_pb")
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

    private suspend fun createFinishedSession(
        loadGrams: Int = 40_000,
        reps: Int = 10,
        start: Instant = LocalDateTime.of(2026, 12, 24, 19, 10).atZone(sp).toInstant(),
        end: Instant = LocalDateTime.of(2026, 12, 24, 20, 2).atZone(sp).toInstant(),
        exerciseCount: Int = 1,
    ): Long {
        val exerciseIds = (1..exerciseCount).map { n ->
            container.exercises.create(
                ExerciseDraft(
                    name = if (n == 1) "Supino reto" else "Exercício $n",
                    muscle = MuscleGroup.CHEST,
                    type = ExerciseType.LOAD_REPS,
                    equipment = Equipment.BARBELL,
                    loadStepGrams = 2_500,
                    note = null,
                    defaultRestSeconds = 90,
                ),
            )
        }
        now = start
        val workoutId = container.workouts.create("Treino A")
        container.workouts.addExercises(workoutId, exerciseIds)
        val sessionId = (container.sessions.start(workoutId) as StartResult.Started).id
        container.sessions.observeSession(sessionId).first()!!.exercises.forEach { exercise ->
            val firstSetId = exercise.sets.first().id
            container.sessions.updateValues(firstSetId, SetValues(loadGrams = loadGrams, reps = reps))
            container.sessions.confirm(firstSetId)
        }
        now = end
        assertTrue(container.sessions.finish(sessionId, endedAt = end.toEpochMilli()))
        now = LocalDateTime.of(2026, 12, 24, 21, 0).atZone(sp).toInstant()
        return sessionId
    }

    @Test
    fun editor_saveOnce_onDoubleTap() {
        val id = runBlocking { createFinishedSession() }
        val gate = CompletableDeferred<Unit>()
        var saveCalls = 0
        var closed = 0

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(
                    sessionId = id,
                    container = container,
                    onClose = { closed++ },
                    saveDraft = { draft ->
                        saveCalls++
                        gate.await()
                        container.history.save(draft)
                    },
                )
            }
        }
        composeRule.waitForText("Supino reto")

        composeRule.onNodeWithTag("editor-load-0-0").performScrollTo().performTextReplacement("45")
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.onNodeWithText("Salvar").performClick()
        assertEquals(1, saveCalls)

        gate.complete(Unit)
        composeRule.waitUntilIdle { closed == 1 }
        assertEquals(1, saveCalls)
        assertEquals(1, closed)
    }

    @Test
    fun editor_missingLoad_showsErrorKeepingText() {
        val id = runBlocking { createFinishedSession() }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(sessionId = id, container = container, onClose = {})
            }
        }
        composeRule.waitForText("Supino reto")

        composeRule.onNodeWithTag("editor-load-0-0").performScrollTo().performTextReplacement("")
        composeRule.onNodeWithTag("editor-reps-0-0").performScrollTo().performTextReplacement("12")
        composeRule.onNodeWithText("Salvar").performClick()

        composeRule.onNodeWithText("Informe a carga").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("editor-reps-0-0").performScrollTo().assert(hasText("12"))
        composeRule.onNodeWithTag("editor-load-0-0").performScrollTo().assert(hasText(""))
    }

    @Test
    fun editor_backWithChanges_asks() {
        val id = runBlocking { createFinishedSession() }
        var closed = 0

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(sessionId = id, container = container, onClose = { closed++ })
            }
        }
        composeRule.waitForText("Supino reto")

        composeRule.onNodeWithTag("editor-load-0-0").performScrollTo().performTextReplacement("45")
        composeRule.onNodeWithContentDescription("Voltar").performClick()

        composeRule.onNodeWithText("Descartar as mudanças?").assertIsDisplayed()
        composeRule.onNodeWithText("Continuar editando").performClick()
        composeRule.onNodeWithText("Descartar as mudanças?").assertDoesNotExist()
        assertEquals(0, closed)

        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.onNodeWithText("Descartar").performClick()
        assertEquals(1, closed)
        val saved = runBlocking { container.sessions.observeSession(id).first()!! }
        assertEquals(40_000, saved.exercises.first().sets.first().values.loadGrams)
    }

    @Test
    fun editor_backWithoutChanges_leaves() {
        val id = runBlocking { createFinishedSession() }
        var closed = 0

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(sessionId = id, container = container, onClose = { closed++ })
            }
        }
        composeRule.waitForText("Supino reto")

        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.onNodeWithText("Descartar as mudanças?").assertDoesNotExist()
        assertEquals(1, closed)
    }

    @Test
    fun editor_rotation_keepsDraft() {
        val id = runBlocking { createFinishedSession() }
        val restoration = StateRestorationTester(composeRule)
        val gate = CompletableDeferred<Unit>()
        var gateLoad = false
        var store: ViewModelStore? = null

        restoration.setContent {
            store = LocalViewModelStoreOwner.current!!.viewModelStore
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(
                    sessionId = id,
                    container = container,
                    onClose = {},
                    loadDraft = { sessionId ->
                        if (gateLoad) gate.await()
                        container.history.draftOf(sessionId)
                    },
                )
            }
        }
        composeRule.waitForText("Supino reto")

        composeRule.onNodeWithTag("editor-load-0-0").performScrollTo().performTextReplacement("")
        composeRule.onNodeWithTag("editor-reps-0-0").performScrollTo().performTextReplacement("15")
        composeRule.waitForIdle()
        composeRule.waitUntilIdle { composeRule.onNodeWithTag("editor-reps-0-0").fetchSemanticsNode().config.contains(SemanticsProperties.EditableText) && composeRule.onNodeWithTag("editor-reps-0-0").fetchSemanticsNode().config[SemanticsProperties.EditableText].text == "15" }
        Thread.sleep(300)
        composeRule.waitForIdle()

        // Um giro de verdade destrói a ViewModel junto com a tela. O banco ainda não respondeu quando a tela
        // volta: o que aparece só pode vir do que a tela guardou.
        gateLoad = true
        composeRule.runOnUiThread { store!!.clear() }
        restoration.emulateSavedInstanceStateRestore()

        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithTag("editor-load-0-0").assert(hasText(""))
        composeRule.onNodeWithTag("editor-reps-0-0").assert(hasText("15"))
        gate.complete(Unit)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-reps-0-0").assert(hasText("15"))
    }

    @Test
    fun editor_systemBack_duringSave_isIgnored() {
        val id = runBlocking { createFinishedSession() }
        val gate = CompletableDeferred<Unit>()
        var saveCalls = 0
        var closed = 0

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(
                    sessionId = id,
                    container = container,
                    onClose = { closed++ },
                    saveDraft = { draft ->
                        saveCalls++
                        gate.await()
                        container.history.save(draft)
                    },
                )
            }
        }
        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithTag("editor-load-0-0").performScrollTo().performTextReplacement("45")
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitUntilIdle { saveCalls == 1 }

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        assertEquals(0, closed)
        assertFalse(composeRule.activity.isFinishing)
        composeRule.onNodeWithText("Descartar as mudanças?").assertDoesNotExist()

        gate.complete(Unit)
        composeRule.waitUntilIdle { closed == 1 }
        val saved = runBlocking { container.sessions.observeSession(id).first()!! }
        assertEquals(45_000, saved.exercises.first().sets.first().values.loadGrams)
    }

    @Test
    fun editor_invalidSetOffscreen_savePressed_focusesField() {
        val id = runBlocking { createFinishedSession(exerciseCount = 25) }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(sessionId = id, container = container, onClose = {})
            }
        }
        composeRule.waitForText("Supino reto")
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("editor-load-24-0"))
        composeRule.onNodeWithTag("editor-load-24-0").performTextReplacement("")
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("editor-load-0-0"))
        composeRule.waitForIdle()
        // O campo continua compondo enquanto tem o foco: tira o foco e confirma que ele saiu da tela.
        composeRule.runOnUiThread { composeRule.activity.currentFocus?.clearFocus() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-load-24-0").assertIsNotDisplayed()

        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitUntilIdle { composeRule.onAllNodesWithText("Informe a carga").fetchSemanticsNodes().isNotEmpty() }

        composeRule.onNodeWithTag("editor-load-24-0").assertIsDisplayed().assertIsFocused()

        // O mesmo erro, tocando em Salvar de novo: o foco volta ao campo.
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-load-24-0").assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun editor_loadFailure_showsRetry() {
        val id = runBlocking { createFinishedSession() }
        var fail = true

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(
                    sessionId = id,
                    container = container,
                    onClose = {},
                    loadDraft = { sessionId ->
                        if (fail) throw IllegalStateException("disk error")
                        container.history.draftOf(sessionId)
                    },
                )
            }
        }
        composeRule.waitForText("Não foi possível abrir este treino.")

        fail = false
        composeRule.onNodeWithText("Tentar de novo").performClick()
        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithText("Não foi possível abrir este treino.").assertDoesNotExist()
    }

    @Test
    fun editor_whileSaving_fieldsAndButtonsDisabled() {
        val id = runBlocking { createFinishedSession() }
        val gate = CompletableDeferred<Unit>()
        var saveCalls = 0
        var closed = 0

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(
                    sessionId = id,
                    container = container,
                    onClose = { closed++ },
                    saveDraft = { draft ->
                        saveCalls++
                        gate.await()
                        container.history.save(draft)
                    },
                )
            }
        }
        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithTag("editor-load-0-0").performScrollTo().performTextReplacement("45")
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitUntilIdle { saveCalls == 1 }

        composeRule.onNodeWithTag("editor-load-0-0").assertIsNotEnabled()
        composeRule.onNodeWithTag("editor-reps-0-0").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Aumentar carga de Supino reto, Série 1 de 1").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Remover Série 1 de 1, Supino reto").assertIsNotEnabled()
        composeRule.onNodeWithText("Adicionar série").performScrollTo().assertIsNotEnabled()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Adicionar exercício"))
        composeRule.onNodeWithText("Adicionar exercício").assertIsNotEnabled()

        gate.complete(Unit)
        composeRule.waitUntilIdle { closed == 1 }
    }

    @Test
    fun editor_labels_includeExerciseAndSet() {
        val id = runBlocking { createFinishedSession() }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(sessionId = id, container = container, onClose = {})
            }
        }
        composeRule.waitForText("Supino reto")

        composeRule.onNodeWithContentDescription("Remover Série 1 de 1, Supino reto").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Diminuir carga de Supino reto, Série 1 de 1").assertExists()
        composeRule.onNodeWithContentDescription("Aumentar repetições de Supino reto, Série 1 de 1").assertExists()
        composeRule.onNodeWithText("Série 1 de 1")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun editor_pickerRowWithError_exposesErrorSemantics() {
        val id = runBlocking { createFinishedSession() }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(sessionId = id, container = container, onClose = {})
            }
        }
        composeRule.waitForText("Supino reto")
        setTimeThroughDialog(clockText = "19:10", hour = "22", minute = "30")

        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.onNodeWithText("O horário ainda não chegou").assertIsDisplayed()

        composeRule.onNode(hasClickAction() and hasText("Início"))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        composeRule.onNode(hasClickAction() and hasText("Início")).assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun editor_todayFutureEnd_showsErrorOnEndControl() {
        val id = runBlocking { createFinishedSession() }
        var saveCalls = 0

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(
                    sessionId = id,
                    container = container,
                    onClose = {},
                    saveDraft = { draft ->
                        saveCalls++
                        container.history.save(draft)
                    },
                )
            }
        }
        composeRule.waitForText("Supino reto")
        setTimeThroughDialog(clockText = "20:02", hour = "22", minute = "30")

        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("O horário ainda não chegou").assertIsDisplayed()
        composeRule.onNode(hasClickAction() and hasText("Fim"))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        assertEquals(0, saveCalls)
    }

    @Test
    fun editor_gone_closesWithNotice() {
        val id = runBlocking { createFinishedSession() }
        var closed = 0

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(
                    sessionId = id,
                    container = container,
                    onClose = { closed++ },
                    saveDraft = { SaveDraftResult.Gone },
                )
            }
        }
        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithTag("editor-load-0-0").performScrollTo().performTextReplacement("45")

        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitUntilIdle { closed == 1 }

        assertEquals("Este treino não existe mais", ShadowToast.getTextOfLatestToast())
        assertEquals(1, closed)
    }

    @Test
    fun editor_goneAtOpen_closesWithNotice() {
        val id = runBlocking { createFinishedSession() }
        runBlocking { container.history.delete(id) }
        var closed = 0

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(sessionId = id, container = container, onClose = { closed++ })
            }
        }
        composeRule.waitUntilIdle { closed == 1 }

        assertEquals("Este treino não existe mais", ShadowToast.getTextOfLatestToast())
        assertEquals(1, closed)
    }

    private fun setTimeThroughDialog(clockText: String, hour: String, minute: String) {
        composeRule.onNodeWithText(clockText).performClick()
        composeRule.onNode(hasAnyAncestor(isDialog()) and hasSetTextAction() and hasText("Hora"))
            .performTextReplacement(hour)
        composeRule.onNode(hasAnyAncestor(isDialog()) and hasSetTextAction() and hasText("Minuto"))
            .performTextReplacement(minute)
        composeRule.onNode(hasAnyAncestor(isDialog()) and hasText("Salvar")).performClick()
        composeRule.waitForIdle()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun editor_font2_at360dp_noClipping() {
        val id = runBlocking { createFinishedSession() }

        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    SessionEditorScreen(sessionId = id, container = container, onClose = {})
                }
            }
        }
        composeRule.waitForText("Supino reto")

        val saveBounds = composeRule.onNodeWithText("Salvar").assertIsDisplayed().getBoundsInRoot()
        assertTrue(saveBounds.right <= 360.dp, "Salvar clipped: $saveBounds")
        composeRule.onNodeWithText("Adicionar exercício").performScrollTo().assertIsDisplayed()
        val addExBounds = composeRule.onNodeWithText("Adicionar exercício").getBoundsInRoot()
        assertTrue(addExBounds.right <= 360.dp, "Adicionar exercício clipped: $addExBounds")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun editor_endBeforeStart_showsNextDayHint() {
        val id = runBlocking {
            createFinishedSession(
                start = LocalDateTime.of(2026, 12, 23, 23, 15).atZone(sp).toInstant(),
                end = LocalDateTime.of(2026, 12, 24, 0, 20).atZone(sp).toInstant(),
            )
        }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(sessionId = id, container = container, onClose = {})
            }
        }
        composeRule.waitForText("Supino reto")

        composeRule.onNodeWithText("termina no dia seguinte").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun editor_todayFutureStart_showsError() {
        val id = runBlocking { createFinishedSession() }

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(sessionId = id, container = container, onClose = {})
            }
        }
        composeRule.waitForText("Supino reto")

        composeRule.onNodeWithText("19:10").performClick()
        composeRule.onNode(hasAnyAncestor(isDialog()) and hasSetTextAction() and hasText("Hora"))
            .performTextReplacement("22")
        composeRule.onNode(hasAnyAncestor(isDialog()) and hasSetTextAction() and hasText("Minuto"))
            .performTextReplacement("30")
        composeRule.onNode(hasAnyAncestor(isDialog()) and hasText("Salvar")).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.onNodeWithText("O horário ainda não chegou").assertIsDisplayed()
    }

    @Test
    fun editor_doubleTapBackAndDiscard_exitOnce() {
        val id = runBlocking { createFinishedSession() }
        var closed = 0

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(sessionId = id, container = container, onClose = { closed++ })
            }
        }
        composeRule.waitForText("Supino reto")

        composeRule.onNodeWithTag("editor-load-0-0").performScrollTo().performTextReplacement("45")
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.onNodeWithText("Descartar as mudanças?").assertIsDisplayed()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Descartar").performClick()
        composeRule.onNodeWithText("Descartar").performClick()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(1, closed)
    }

    @Test
    fun editor_doubleTapBackWithoutChanges_exitsOnce() {
        val id = runBlocking { createFinishedSession() }
        var closed = 0

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(sessionId = id, container = container, onClose = { closed++ })
            }
        }
        composeRule.waitForText("Supino reto")

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(1, closed)
    }

    private fun enterTouchMode(inputModeManager: InputModeManager) {
        composeRule.runOnUiThread {
            val view = composeRule.activity.window.decorView
            // No Robolectric a janela já nasce em modo não-toque; atualiza o AttachInfo e notifica o Compose.
            val attachInfo = android.view.View::class.java.getDeclaredField("mAttachInfo").run {
                isAccessible = true
                get(view)
            }
            if (attachInfo != null) {
                attachInfo.javaClass.getDeclaredField("mInTouchMode").apply {
                    isAccessible = true
                    setBoolean(attachInfo, true)
                }
            }
            android.view.ViewTreeObserver::class.java
                .getDeclaredMethod("dispatchOnTouchModeChanged", Boolean::class.javaPrimitiveType)
                .apply { isAccessible = true }
                .invoke(view.viewTreeObserver, true)
            inputModeManager.requestInputMode(InputMode.Touch)
        }
        composeRule.waitForIdle()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun editor_invalidTimeOffscreen_listScrolledToBottom_scrollsAndFocusesInTouchMode() {
        val id = runBlocking { createFinishedSession(exerciseCount = 20) }
        lateinit var inputModeManager: InputModeManager

        composeRule.setContent {
            inputModeManager = LocalInputModeManager.current
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(sessionId = id, container = container, onClose = {})
            }
        }
        composeRule.waitForText("Supino reto")
        enterTouchMode(inputModeManager)
        assertTrue(composeRule.activity.window.decorView.isInTouchMode)
        assertEquals(InputMode.Touch, inputModeManager.inputMode)
        setTimeThroughDialog(clockText = "20:02", hour = "22", minute = "30")

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Adicionar exercício"))
        composeRule.waitForIdle()
        composeRule.onNode(hasClickAction() and hasText("Fim")).assertIsNotDisplayed()

        enterTouchMode(inputModeManager)
        assertEquals(InputMode.Touch, inputModeManager.inputMode)
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitForText("O horário ainda não chegou")

        val endRow = composeRule.onNode(hasClickAction() and hasText("Fim"))
        endRow.assertIsDisplayed().assertIsFocused()
        val bounds = endRow.getBoundsInRoot()
        assertTrue(bounds.top >= 0.dp && bounds.bottom <= 740.dp, "Fim fora da tela: $bounds")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun editor_invalidTime_dateTimeCardPartiallyVisible_scrollsToErrorRow() {
        val id = runBlocking { createFinishedSession(exerciseCount = 12) }
        lateinit var inputModeManager: InputModeManager

        composeRule.setContent {
            inputModeManager = LocalInputModeManager.current
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(sessionId = id, container = container, onClose = {})
            }
        }
        composeRule.waitForText("Supino reto")
        setTimeThroughDialog(clockText = "19:10", hour = "22", minute = "30")

        // Rola apenas o suficiente para "Início" sair por cima enquanto a linha "Fim" (item 0) continua visível.
        val listBounds = composeRule.onNode(hasScrollAction()).getBoundsInRoot()
        val startBounds = composeRule.onNode(hasClickAction() and hasText("Início")).getBoundsInRoot()
        composeRule.onNode(hasScrollAction()).performTouchInput {
            val dragPx = ((startBounds.bottom - listBounds.top) + 28.dp).toPx() + viewConfiguration.touchSlop
            down(center)
            moveBy(Offset(0f, -dragPx))
            advanceEventTime(200)
            up()
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasClickAction() and hasText("Início")).assertIsNotDisplayed()
        composeRule.onNode(hasClickAction() and hasText("Fim")).assertIsDisplayed()

        enterTouchMode(inputModeManager)
        assertEquals(InputMode.Touch, inputModeManager.inputMode)
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitForText("O horário ainda não chegou")

        val startRow = composeRule.onNode(hasClickAction() and hasText("Início"))
        startRow.assertIsDisplayed().assertIsFocused()
        val restoredBounds = startRow.getBoundsInRoot()
        assertTrue(restoredBounds.top >= listBounds.top, "Início ainda cortado no topo: $restoredBounds vs $listBounds")
    }

    @Test
    fun editor_backAfterSaveFailure_asksToDiscard() {
        val id = runBlocking { createFinishedSession() }
        var closed = 0

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(
                    sessionId = id,
                    container = container,
                    onClose = { closed++ },
                    saveDraft = { throw IllegalStateException("disk full") },
                )
            }
        }
        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithTag("editor-load-0-0").performScrollTo().performTextReplacement("45")
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitForText("Não foi possível salvar")

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.onNodeWithText("Descartar as mudanças?").assertIsDisplayed()
        composeRule.onNodeWithText("Descartar").performClick()
        assertEquals(1, closed)
    }

    @Test
    fun editor_backAfterSaveFailureWithoutChanges_leavesDirectly() {
        val id = runBlocking { createFinishedSession() }
        var closed = 0

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(
                    sessionId = id,
                    container = container,
                    onClose = { closed++ },
                    saveDraft = { throw IllegalStateException("disk full") },
                )
            }
        }
        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitForText("Não foi possível salvar")

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitUntilIdle { closed == 1 }
        composeRule.onNodeWithText("Descartar as mudanças?").assertDoesNotExist()
    }

    @Test
    fun editor_rotationDuringAddExercise_doesNotDuplicate() {
        val id = runBlocking { createFinishedSession() }
        val squat = runBlocking {
            container.exercises.create(
                ExerciseDraft("Agachamento", MuscleGroup.QUADS, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null, 90),
            )
        }
        val gate = CompletableDeferred<Unit>()
        var loadCalls = 0
        var consumed = 0
        val restoration = StateRestorationTester(composeRule)

        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(
                    sessionId = id,
                    container = container,
                    onClose = {},
                    pickedExerciseIds = listOf(squat),
                    onConsumePickedExercises = { consumed++ },
                    loadExercise = { exerciseId ->
                        if (exerciseId == squat) {
                            loadCalls++
                            gate.await()
                        }
                        container.exercises.get(exerciseId)
                    },
                )
            }
        }
        composeRule.waitForText("Supino reto")
        composeRule.waitUntilIdle { loadCalls == 1 }

        // Gira a tela enquanto a leitura do exercício acrescentado ainda está em curso.
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForText("Supino reto")

        gate.complete(Unit)
        composeRule.waitUntilIdle { consumed == 1 }
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Agachamento"))

        composeRule.onAllNodesWithText("Agachamento").assertCountEquals(1)
        assertEquals(1, loadCalls)
    }

    @Test
    fun editor_saveDuringAddExercise_disabledUntilLoadedAndKeepsExercise() {
        val id = runBlocking { createFinishedSession() }
        val plank = runBlocking {
            container.exercises.create(
                ExerciseDraft("Prancha", MuscleGroup.ABS, ExerciseType.TIME, null, 2_500, null, 60),
            )
        }
        val gate = CompletableDeferred<Unit>()
        var picked by mutableStateOf(listOf(plank))
        var closed = 0

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(
                    sessionId = id,
                    container = container,
                    onClose = { closed++ },
                    pickedExerciseIds = picked,
                    onConsumePickedExercises = { picked = emptyList() },
                    loadExercise = { exerciseId ->
                        if (exerciseId == plank) gate.await()
                        container.exercises.get(exerciseId)
                    },
                )
            }
        }
        composeRule.waitForText("Supino reto")
        composeRule.onNodeWithText("Salvar").assertIsNotEnabled()

        gate.complete(Unit)
        composeRule.waitUntilIdle { picked.isEmpty() }
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Prancha"))
        composeRule.onNodeWithText("Salvar").assertIsEnabled().performClick()
        composeRule.waitUntilIdle { closed == 1 }

        val saved = runBlocking { container.history.draftOf(id)!! }
        assertEquals(listOf("Supino reto", "Prancha"), saved.exercises.map { it.name })
    }

    @Test
    fun editor_addExerciseFailure_consumesIdsOnlyAfterRetrySuccess() {
        val id = runBlocking { createFinishedSession() }
        val squat = runBlocking {
            container.exercises.create(
                ExerciseDraft("Agachamento", MuscleGroup.QUADS, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null, 90),
            )
        }
        var fail = true
        var consumed = 0
        var picked by mutableStateOf(listOf(squat))

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(
                    sessionId = id,
                    container = container,
                    onClose = {},
                    pickedExerciseIds = picked,
                    onConsumePickedExercises = {
                        consumed++
                        picked = emptyList()
                    },
                    loadExercise = { exerciseId ->
                        if (fail && exerciseId == squat) throw IllegalStateException("disk error")
                        container.exercises.get(exerciseId)
                    },
                )
            }
        }
        composeRule.waitForText("Não foi possível adicionar o exercício")
        assertEquals(0, consumed)
        composeRule.onNodeWithText("Agachamento").assertDoesNotExist()

        fail = false
        composeRule.onNodeWithText("Tentar de novo").performClick()
        composeRule.waitUntilIdle { consumed == 1 }
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Agachamento"))
        composeRule.onNodeWithText("Agachamento").assertIsDisplayed()
        composeRule.onNodeWithText("Não foi possível adicionar o exercício").assertDoesNotExist()
    }

    @Test
    fun editor_addExerciseFailure_doesNotRetryOnRotationOrPickerBack() {
        val id = runBlocking { createFinishedSession() }
        val squat = runBlocking {
            container.exercises.create(
                ExerciseDraft("Agachamento", MuscleGroup.QUADS, ExerciseType.LOAD_REPS, Equipment.BARBELL, 2_500, null, 90),
            )
        }
        var fail = true
        var consumed = 0
        var picked by mutableStateOf(listOf(squat))
        val restoration = StateRestorationTester(composeRule)

        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(
                    sessionId = id,
                    container = container,
                    onClose = {},
                    pickedExerciseIds = picked,
                    onConsumePickedExercises = {
                        consumed++
                        picked = emptyList()
                    },
                    loadExercise = { exerciseId ->
                        if (fail && exerciseId == squat) throw IllegalStateException("disk error")
                        container.exercises.get(exerciseId)
                    },
                )
            }
        }
        composeRule.waitForText("Não foi possível adicionar o exercício")
        assertEquals(0, consumed)

        fail = false
        // Girar a tela não entra com os ids sozinho.
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForText("Não foi possível adicionar o exercício")
        composeRule.onNodeWithText("Agachamento").assertDoesNotExist()
        assertEquals(0, consumed)

        // Abrir o seletor e voltar sem escolher descarta os ids que falharam.
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Adicionar exercício"))
        composeRule.onNodeWithText("Adicionar exercício").performClick()
        composeRule.waitForIdle()
        assertEquals(1, consumed)
        composeRule.onNodeWithText("Agachamento").assertDoesNotExist()
        composeRule.onNodeWithText("Não foi possível adicionar o exercício").assertDoesNotExist()
    }

    @Test
    fun editor_pickerRows_haveSingleFocusTargetEach() {
        val id = runBlocking { createFinishedSession() }
        lateinit var focusManager: FocusManager

        composeRule.setContent {
            focusManager = LocalFocusManager.current
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionEditorScreen(sessionId = id, container = container, onClose = {})
            }
        }
        composeRule.waitForText("Supino reto")

        val dataRow = composeRule.onNode(hasClickAction() and hasText("Data"))
        val startRow = composeRule.onNode(hasClickAction() and hasText("Início"))
        val endRow = composeRule.onNode(hasClickAction() and hasText("Fim"))

        dataRow.performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        dataRow.assertIsFocused()

        composeRule.runOnUiThread { focusManager.moveFocus(FocusDirection.Next) }
        composeRule.waitForIdle()
        startRow.assertIsFocused()
        dataRow.assertIsNotFocused()

        composeRule.runOnUiThread { focusManager.moveFocus(FocusDirection.Next) }
        composeRule.waitForIdle()
        endRow.assertIsFocused()
        startRow.assertIsNotFocused()
    }
}
