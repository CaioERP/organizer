package com.personalorganizer.feature.training.session

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.personalorganizer.core.workout.TimerState
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.RecordKind
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.testing.waitForText
import com.personalorganizer.testing.waitUntilIdle
import com.personalorganizer.ui.theme.OrganizerTheme
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
class SessionScreenTest {
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val fixture by lazy { SessionFixture().also { closeAfterUi.onClose(it::close) } }
    private var visible by mutableStateOf(true)

    private fun show(sessionId: Long, fontScale: Float = 1f, waitFor: String = "Supino") {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    if (visible) {
                        SessionScreen(
                            sessionId = sessionId,
                            container = fixture.container,
                            onBack = {},
                            onFinished = { _, _ -> },
                            onDiscard = {},
                            onAddExercise = {},
                            onSwapExercise = {},
                        )
                    }
                }
            }
        }
        composeRule.waitForText(waitFor)
    }

    /** Três séries já preenchidas pela última vez: 40 kg × 10. */
    private fun prefilled(name: String = "Supino"): Long = runBlocking {
        val bench = fixture.own(name)
        fixture.past(bench, SetValues(loadGrams = 40_000, reps = 10))
        fixture.start(bench)
    }

    private fun empty(name: String = "Supino", type: ExerciseType = ExerciseType.LOAD_REPS): Long = runBlocking {
        fixture.start(fixture.own(name, type))
    }

    private fun saved(sessionId: Long) = runBlocking { fixture.session(sessionId).exercises[0].sets }

    private fun row(description: String) = composeRule.onNodeWithContentDescription(description)

    private fun tapConfirm() = composeRule.onNodeWithText("Confirmar série").performScrollTo().performClick()

    @Test
    fun activeSet_onlyOneAtATime() {
        show(empty())

        composeRule.onAllNodesWithText("Confirmar série").assertCountEquals(1)
        composeRule.onNodeWithText("Série 1 de 3").assertIsDisplayed()

        row("Série 2, sem carga, 8 repetições, não confirmada").performScrollTo().performClick()
        composeRule.waitForText("Série 2 de 3")

        composeRule.onAllNodesWithText("Confirmar série").assertCountEquals(1)
        composeRule.onAllNodesWithText("Série 1 de 3").assertCountEquals(0)
    }

    @Test
    fun checkbox_undoesConfirmation() {
        val id = prefilled()
        show(id)
        tapConfirm()
        composeRule.waitForText("Série 2 de 3")

        // Logo depois da confirmação um toque ainda é o resto do toque duplo.
        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))
        composeRule.onNode(hasContentDescription("Série 1") and isToggleable()).performScrollTo().performClick()

        composeRule.waitUntilIdle { saved(id)[0].confirmedAt == null }
    }

    @Test
    fun row_hasRemoveAction() {
        val id = empty()
        show(id)

        val node = row("Série 2, sem carga, 8 repetições, não confirmada").fetchSemanticsNode()
        val action = node.config[SemanticsActions.CustomActions].single { it.label == "Remover série" }
        composeRule.runOnIdle { action.action() }

        composeRule.waitForText("Desfazer")
        row("Série 3, sem carga, 8 repetições, não confirmada").assertDoesNotExist()
        visible = false
        composeRule.waitForIdle()
        composeRule.waitUntilIdle(1_000) { saved(id).size == 2 }
    }

    @Test
    fun record_isShownAndAnnounced() {
        val id = prefilled()
        runBlocking { fixture.container.sessions.updateValues(saved(id)[0].id, SetValues(loadGrams = 45_000, reps = 10)) }
        show(id)
        composeRule.onAllNodesWithText("Recorde", useUnmergedTree = true).assertCountEquals(0)

        tapConfirm()
        composeRule.waitForText("Série 2 de 3")

        row("Série 1, 45 quilos, 10 repetições, confirmada, recorde de carga").assertExists()
        composeRule.onNodeWithText("Recorde", useUnmergedTree = true).assertExists()
        composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and
                hasContentDescription("Série 1, recorde de carga"),
        ).assertExists()
    }

    @Test
    fun missingLoad_focusesFieldAndTypedValueConfirms() {
        val id = empty()
        show(id)

        tapConfirm()
        composeRule.waitForText("Informe a carga")
        composeRule.onNodeWithTag("session-load").assertIsFocused().performTextInput("40,5")
        tapConfirm()

        composeRule.waitUntilIdle { saved(id)[0].confirmedAt != null }
        assertEquals(40_500, saved(id)[0].values.loadGrams)
    }

    @Test
    fun bodyweight_asksOnlyRepsAndOffersLoad() {
        show(empty("Barra fixa", ExerciseType.BODYWEIGHT), waitFor = "Barra fixa")

        composeRule.onNodeWithTag("session-reps").assertExists()
        composeRule.onNodeWithTag("session-load").assertDoesNotExist()

        composeRule.onNodeWithText("Adicionar carga").performScrollTo().performClick()

        composeRule.onNodeWithTag("session-load").assertExists()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun font2_at360dp_confirmStaysReachable() {
        val id = prefilled()
        show(id, fontScale = 2f)
        tapConfirm()
        composeRule.waitForText("Pular")

        val confirm = composeRule.onNodeWithText("Confirmar série").performScrollTo()
        confirm.assertIsDisplayed()
        val bounds = confirm.getUnclippedBoundsInRoot()
        val bar = composeRule.onNodeWithText("Pular").getUnclippedBoundsInRoot()
        assertTrue(bounds.height >= 56.dp, "altura ${bounds.height}")
        assertTrue(bounds.bottom <= bar.top, "o botão $bounds fica sob a barra $bar")
    }

    @Test
    // Sem o modo nativo cada letra mede 1 px e nada quebra de linha.
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun longNames_wrap() {
        val name = "Supino inclinado com halteres no banco articulado e pegada neutra"
        show(prefilled(name), waitFor = name)

        val bounds = composeRule.onNodeWithText(name).getUnclippedBoundsInRoot()
        assertTrue(bounds.height > 40.dp, "uma linha só: $bounds")
        assertTrue(bounds.right <= composeRule.onRoot().getUnclippedBoundsInRoot().right)
    }

    @Test
    fun keepScreenOn_onlyWhenEnabled() {
        fun keepsOn() = composeRule.activity.window.attributes.flags and
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
        show(empty())
        assertFalse(keepsOn())

        runBlocking { fixture.container.settings.setWorkoutKeepScreenOn(true) }
        composeRule.waitUntilIdle { keepsOn() }

        visible = false
        composeRule.waitForIdle()
        assertFalse(keepsOn())
    }

    @Test
    fun loading_showsNoEmptyState() {
        var state by mutableStateOf(SessionUiState())
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionContent(state = state, today = fixture.container.logicalDay.today(), elapsedMinutes = 0)
            }
        }

        composeRule.onAllNodesWithText(EMPTY_MESSAGE).assertCountEquals(0)

        state = SessionUiState(loaded = true, session = runBlocking { emptySession() })
        composeRule.onNodeWithText(EMPTY_MESSAGE).assertIsDisplayed()
    }

    private suspend fun emptySession() = fixture.session(
        (fixture.container.sessions.start(null) as StartResult.Started).id,
    )

    @Test
    fun readOnlyRow_hasNoActionsAndKeepsTheBadge() {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SetRow(
                    label = "1",
                    spokenLabel = "Série 1",
                    type = ExerciseType.LOAD_REPS,
                    values = SetValues(loadGrams = 40_000, reps = 10),
                    confirmed = true,
                    record = RecordKind.LOAD,
                )
            }
        }

        val row = row("Série 1, 40 quilos, 10 repetições, confirmada, recorde de carga")
        row.assertHasNoClickAction()
        assertNull(row.fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions))
        composeRule.onAllNodesWithContentDescription("Série 1").assertCountEquals(0)
        composeRule.onNode(isToggleable()).assertDoesNotExist()
        composeRule.onNodeWithText("40 kg × 10", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Recorde", useUnmergedTree = true).assertExists()
    }

    private fun field(tag: String) = composeRule.onNodeWithTag(tag)

    private fun fieldText(tag: String) = field(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun description(tag: String) =
        field(tag).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()

    private fun isAnnounced(tag: String) =
        field(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion) != null

    /** Uma tecla por vez, como no teclado. */
    private fun type(tag: String, text: String) {
        field(tag).performScrollTo().performClick()
        composeRule.waitForIdle()
        text.forEach { field(tag).performTextInput(it.toString()) }
        composeRule.waitForIdle()
    }

    @Test
    fun typedValue_isWhatGetsSaved() {
        val id = empty()
        show(id)

        type("session-reps", "1012")
        type("session-load", "100,1234")

        val reps = fieldText("session-reps")
        val load = fieldText("session-load")
        assertEquals("101", reps)
        assertEquals("100,123", load)

        tapConfirm()
        composeRule.waitUntilIdle { saved(id)[0].confirmedAt != null }
        assertEquals(reps.toInt(), saved(id)[0].values.reps)
        assertEquals(100_123, saved(id)[0].values.loadGrams)
    }

    @Test
    fun editorFields_sayValueAndUnit() {
        show(empty())

        assertEquals("carga, vazia", description("session-load"))
        assertEquals("repetições, 8", description("session-reps"))
    }

    @Test
    fun editorFields_announceOnlyButtonChanges() {
        show(prefilled())
        assertEquals("carga, 40 quilos", description("session-load"))
        assertFalse(isAnnounced("session-load"))
        assertFalse(isAnnounced("session-reps"))

        composeRule.onNodeWithContentDescription("Aumentar carga").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals("carga, 42,5 quilos", description("session-load"))
        assertTrue(isAnnounced("session-load"))
        assertFalse(isAnnounced("session-reps"))

        type("session-load", "50")

        assertEquals("carga, 50 quilos", description("session-load"))
        assertFalse(isAnnounced("session-load"))
    }

    @Test
    fun editorError_belongsToTheField() {
        show(empty())

        tapConfirm()
        composeRule.waitForText("Informe a carga")

        assertEquals("Informe a carga", field("session-load").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Error))
        assertNull(field("session-reps").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Error))
        composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and hasText("Informe a carga"),
        ).assertExists()
    }

    /**
     * Dois toques no mesmo ponto de "Confirmar série", o segundo já com a série seguinte desenhada.
     * [horizontal] é a posição no botão, de 0 (esquerda) a 1 (direita). Devolve o ponto.
     */
    private fun doubleTapConfirm(id: Long, horizontal: Float, waitFor: String = "Supino"): Offset {
        show(id, waitFor = waitFor)
        val bounds = composeRule.onNodeWithText("Confirmar série").fetchSemanticsNode().boundsInRoot
        val point = Offset(bounds.left + bounds.width * horizontal, bounds.center.y)
        tapAt(point)
        composeRule.waitForText("Série 2 de 3")
        composeRule.waitUntilIdle { saved(id)[0].confirmedAt != null }
        tapAt(point)
        return point
    }

    private fun tapAt(point: Offset) {
        composeRule.onRoot().performTouchInput { click(point) }
        composeRule.waitForIdle()
    }

    /** O que o segundo toque poderia ter mudado na série que abriu. */
    private fun openSet(): String {
        val focused = listOf("session-load", "session-reps").filter {
            field(it).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) == true
        }
        return "carga=${fieldText("session-load")} reps=${fieldText("session-reps")} foco=$focused"
    }

    private fun assertDoubleTapChangesNothing(horizontal: Float) {
        val id = prefilled()
        doubleTapConfirm(id, horizontal)

        assertEquals("carga=40 reps=10 foco=[]", openSet())
        assertEquals(1, saved(id).count { it.confirmedAt != null })
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun doubleTap_leftOfConfirm_changesNothing() = assertDoubleTapChangesNothing(0.27f)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun doubleTap_centreOfConfirm_changesNothing() = assertDoubleTapChangesNothing(0.5f)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun doubleTap_rightOfConfirm_changesNothing() = assertDoubleTapChangesNothing(0.92f)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun doubleTap_bodyweight_doesNotAddTheLoadField() {
        val id = empty("Barra fixa", ExerciseType.BODYWEIGHT)
        doubleTapConfirm(id, 0.1f, waitFor = "Barra fixa")

        composeRule.onNodeWithTag("session-load").assertDoesNotExist()
        composeRule.onNodeWithTag("session-reps").assertIsNotFocused()
        assertEquals("8", fieldText("session-reps"))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun afterTheDoubleTapWindow_stepButtonsWork() {
        val id = prefilled()
        doubleTapConfirm(id, 0.92f)

        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))
        composeRule.onNodeWithContentDescription("Aumentar repetições").performClick()
        composeRule.waitForIdle()

        assertEquals("11", fieldText("session-reps"))
        composeRule.waitUntilIdle { saved(id)[1].values.reps == 11 }
    }

    /** No bi-set a tela anda para o parceiro, e sob o dedo sobra outra coisa da lista ("Adicionar série"). */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun doubleTap_biSet_changesNothingElsewhere() {
        val id = runBlocking {
            val bench = fixture.own("Supino")
            val rowing = fixture.own("Remada")
            fixture.past(bench, SetValues(loadGrams = 40_000, reps = 10))
            fixture.past(rowing, SetValues(loadGrams = 30_000, reps = 10))
            val workout = fixture.container.workouts.create("Bi-set")
            fixture.container.workouts.addExercises(workout, listOf(bench, rowing))
            val first = fixture.container.workouts.observeWorkout(workout).first()!!.items.first()
            check(fixture.container.workouts.joinWithNext(first.id))
            (fixture.container.sessions.start(workout) as StartResult.Started).id
        }
        show(id)
        val bounds = composeRule.onNodeWithText("Confirmar série").fetchSemanticsNode().boundsInRoot
        val point = Offset(bounds.left + bounds.width * 0.27f, bounds.center.y)

        tapAt(point)
        composeRule.waitUntilIdle { saved(id)[0].confirmedAt != null }
        tapAt(point)
        // A gravação roda em outra thread: dá tempo a ela antes de dizer que não houve.
        Thread.sleep(200)
        composeRule.waitForIdle()

        val exercises = runBlocking { fixture.session(id).exercises }
        assertEquals(listOf(3, 3), exercises.map { it.sets.size })
        assertEquals(1, exercises.sumOf { exercise -> exercise.sets.count { it.confirmedAt != null } })
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun rightAfterConfirm_theListStillScrolls() {
        show(prefilled(), fontScale = 2f)
        tapConfirm()
        composeRule.waitForText("Pular")
        val list = composeRule.onNode(hasScrollToIndexAction())
        fun scrolled() = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        composeRule.waitForIdle()
        val before = scrolled()

        list.performTouchInput { swipeUp() }
        composeRule.waitForIdle()

        assertTrue(scrolled() > before, "a lista devia ter rolado: $before -> ${scrolled()}")
    }

    @Test
    fun checkbox_hasA56dpTarget() {
        show(empty())

        composeRule.onNode(hasContentDescription("Série 2") and isToggleable())
            .assertWidthIsAtLeast(56.dp)
            .assertHeightIsAtLeast(56.dp)
    }

    @Test
    fun remove_withConfirmed_asksFirst() {
        val id = prefilled()
        show(id)
        tapConfirm()
        composeRule.waitForText("Série 2 de 3")
        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("Mais opções para Supino"))
        composeRule.onNodeWithContentDescription("Mais opções para Supino").performClick()
        composeRule.waitForText("Tirar de hoje")
        composeRule.onNodeWithText("Tirar de hoje").performClick()

        composeRule.onNodeWithText("As séries confirmadas deste exercício serão apagadas.").assertIsDisplayed()
        composeRule.onNodeWithText("Tirar").performClick()

        composeRule.waitUntilIdle { runBlocking { fixture.session(id).exercises.isEmpty() } }
    }

    @Test
    fun remove_withoutConfirmed_removesImmediately() {
        val id = empty()
        show(id)

        composeRule.onNodeWithContentDescription("Mais opções para Supino").performClick()
        composeRule.onNodeWithText("Tirar de hoje").performClick()

        composeRule.onNodeWithText("As séries confirmadas deste exercício serão apagadas.").assertDoesNotExist()
        composeRule.waitUntilIdle { runBlocking { fixture.session(id).exercises.isEmpty() } }
    }

    @Test
    fun plates_onlyForBarbell() {
        val id = runBlocking {
            val barbell = fixture.own("Supino barra")
            val dumbbell = fixture.container.exercises.create(
                ExerciseDraft("Supino halter", MuscleGroup.CHEST, ExerciseType.LOAD_REPS, Equipment.DUMBBELL, 2_000, null),
            )
            fixture.start(barbell, dumbbell)
        }
        show(id, waitFor = "Supino barra")

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("Mais opções para Supino halter"))
        composeRule.onNodeWithContentDescription("Mais opções para Supino halter").performClick()
        composeRule.onNodeWithText("Anilhas").assertDoesNotExist()
        composeRule.onNodeWithText("Anotação").performClick()
        composeRule.onNodeWithText("Cancelar").performClick()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("Mais opções para Supino barra"))
        composeRule.onNodeWithContentDescription("Mais opções para Supino barra").performClick()
        composeRule.onNodeWithText("Anilhas").assertIsDisplayed()
    }

    @Test
    fun plates_emptyLoad_usesLastSetWithLoad() {
        val id = prefilled()
        runBlocking {
            fixture.container.sessions.updateValues(saved(id)[1].id, SetValues(loadGrams = 50_000, reps = 10))
            fixture.container.sessions.updateValues(saved(id)[2].id, SetValues(loadGrams = null, reps = 10))
        }
        show(id)
        // Abre a terceira série (vazia); deve usar os 50 kg da segunda.
        row("Série 3, sem carga, 10 repetições, não confirmada").performScrollTo().performClick()
        composeRule.waitForText("Série 3 de 3")

        composeRule.onNodeWithContentDescription("Mais opções para Supino").performScrollTo().performClick()
        composeRule.onNodeWithText("Anilhas").performClick()

        composeRule.waitForText("Cada lado: 15 kg")
    }

    @Test
    fun suggestion_apply_andDisappears() {
        val id = runBlocking {
            val bench = fixture.own("Supino")
            fixture.past(bench, SetValues(40_000, 12), SetValues(40_000, 12), SetValues(40_000, 12))
            fixture.start(bench)
        }
        show(id)

        composeRule.onNodeWithText("Você chegou ao topo da faixa. Subir para 42,5 kg?").assertIsDisplayed()
        composeRule.onNodeWithText("Aplicar").performClick()

        composeRule.waitUntilIdle {
            saved(id).all { it.values.loadGrams == 42_500 } &&
                composeRule.onAllNodesWithText("Aplicar").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onAllNodesWithText("Aplicar").assertCountEquals(0)
    }

    @Test
    fun note_dialogSavesAndAppearsOnCard() {
        val id = empty()
        show(id)

        composeRule.onNodeWithContentDescription("Mais opções para Supino").performClick()
        composeRule.onNodeWithText("Anotação").performClick()
        composeRule.onAllNodesWithText("Anotação").assertCountEquals(2)
        composeRule.onNode(hasText("Anotação") and SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
            .performTextInput("Pegada fechada")
        composeRule.onNodeWithText("Salvar").performClick()

        composeRule.waitForText("Pegada fechada")
    }

    @Test
    fun openSet_canBeRemoved() {
        val id = runBlocking {
            val bench = fixture.own("Supino")
            val workout = fixture.container.workouts.create("Um")
            fixture.container.workouts.addExercises(workout, listOf(bench))
            val item = fixture.container.workouts.observeWorkout(workout).first()!!.items.single()
            fixture.container.workouts.updateTarget(item.id, item.target.copy(sets = 1))
            (fixture.container.sessions.start(workout) as StartResult.Started).id
        }
        show(id)

        composeRule.onNodeWithContentDescription("Remover série").performClick()
        composeRule.waitForText("Desfazer")
        composeRule.onAllNodesWithText("Confirmar série").assertCountEquals(0)

        visible = false
        composeRule.waitForIdle()
        composeRule.waitUntilIdle(1_000) { saved(id).isEmpty() }
    }

    @Test
    fun finish_flushesTypedDraftFirst() {
        var finished = 0
        val id = prefilled()
        runBlocking {
            val sets = saved(id)
            fixture.container.sessions.confirm(sets[0].id)
            fixture.container.sessions.updateValues(sets[1].id, SetValues(loadGrams = null, reps = 10))
            fixture.container.sessions.confirm(sets[2].id)
        }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionScreen(
                    sessionId = id,
                    container = fixture.container,
                    onBack = {},
                    onFinished = { _, _ -> finished++ },
                    onDiscard = {},
                    onAddExercise = {},
                    onSwapExercise = {},
                )
            }
        }
        composeRule.waitForText("Supino")
        type("session-load", "47,5")
        composeRule.onNodeWithText("Finalizar").performClick()
        composeRule.waitForText("1 série sem confirmar")
        composeRule.onNodeWithText("Confirmar todas").performClick()

        composeRule.waitUntilIdle { finished == 1 && saved(id)[1].values.loadGrams == 47_500 }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun rightAfterConfirm_topBarButtonsStillWork() {
        var backed = 0
        val id = prefilled()
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionScreen(
                    sessionId = id,
                    container = fixture.container,
                    onBack = { backed++ },
                    onFinished = { _, _ -> },
                    onDiscard = {},
                    onAddExercise = {},
                    onSwapExercise = {},
                )
            }
        }
        composeRule.waitForText("Supino")
        tapConfirm()
        composeRule.waitForText("Série 2 de 3")

        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitForIdle()

        assertEquals(1, backed)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun doneEditing_doubleTap_ignoresSecondTap() {
        val id = prefilled()
        show(id)
        tapConfirm()
        composeRule.waitForText("Série 2 de 3")
        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))

        row("Série 1, 40 quilos, 10 repetições, confirmada").performScrollTo().performClick()
        composeRule.waitForText("Concluir edição")
        val bounds = composeRule.onNodeWithText("Concluir edição").fetchSemanticsNode().boundsInRoot
        val point = Offset(bounds.center.x, bounds.center.y)

        tapAt(point)
        composeRule.waitForText("Série 2 de 3")
        tapAt(point)

        assertEquals("carga=40 reps=10 foco=[]", openSet())
        assertEquals(1, saved(id).count { it.confirmedAt != null })
    }

    @Test
    fun removeSet_undo_restores() {
        val id = prefilled()
        show(id)

        composeRule.onNodeWithContentDescription("Remover série").performClick()
        composeRule.waitForText("Desfazer")
        composeRule.onNodeWithText("Série 1 de 2").assertIsDisplayed()

        composeRule.onNodeWithText("Desfazer").performClick()
        composeRule.waitForText("Série 1 de 3")
        assertEquals(3, saved(id).size)
    }

    @Test
    fun removeSet_onStop_commitsImmediately() {
        val id = prefilled()
        show(id)

        composeRule.onNodeWithContentDescription("Remover série").performClick()
        composeRule.waitForText("Desfazer")
        composeRule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)

        composeRule.waitUntilIdle(1_000) { saved(id).size == 2 }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun removeSet_snackbarDoesNotCoverRestTimerBar() {
        val id = prefilled()
        show(id)
        tapConfirm()
        composeRule.waitForText("Pular")
        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))

        composeRule.onNodeWithContentDescription("Remover série").performClick()
        composeRule.waitForText("Desfazer")

        val snackbar = composeRule.onNodeWithText("Desfazer").getUnclippedBoundsInRoot()
        val bar = composeRule.onNodeWithText("Pular").getUnclippedBoundsInRoot()
        assertTrue(snackbar.bottom <= bar.top, "snackbar $snackbar cobre a barra $bar")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun removeOpenSet_doubleTap_removesOnlyOneAndUndoRestores() {
        val id = prefilled()
        show(id)
        val trashBounds = composeRule.onNodeWithContentDescription("Remover série").fetchSemanticsNode().boundsInRoot
        val point = trashBounds.center

        tapAt(point)
        composeRule.waitForText("Série 1 de 2")
        composeRule.waitForText("Desfazer")
        // Segundo toque no mesmo ponto acerta a lixeira da série seguinte; precisa ser ignorado.
        tapAt(point)

        composeRule.onNodeWithText("Série 1 de 2").assertIsDisplayed()
        composeRule.onAllNodesWithText("Série 1 de 1").assertCountEquals(0)
        // A janela não impede o Desfazer.
        composeRule.onNodeWithText("Desfazer").performClick()
        composeRule.waitForText("Série 1 de 3")
        assertEquals(3, saved(id).size)

        // Depois da janela, remover duas vezes seguidas (com intervalo) remove normalmente.
        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))
        tapAt(point)
        composeRule.waitForText("Série 1 de 2")
        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))
        tapAt(point)
        composeRule.waitForText("Série 1 de 1")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun removeOpenSet_topBarStillWorksInDoubleTapWindow() {
        var backed = 0
        val id = prefilled()
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                SessionScreen(
                    sessionId = id,
                    container = fixture.container,
                    onBack = { backed++ },
                    onFinished = { _, _ -> },
                    onDiscard = {},
                    onAddExercise = {},
                    onSwapExercise = {},
                )
            }
        }
        composeRule.waitForText("Supino")
        composeRule.onNodeWithContentDescription("Remover série").performClick()
        composeRule.waitForText("Série 1 de 2")

        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitForIdle()

        assertEquals(1, backed)
        composeRule.waitUntilIdle(1_000) { saved(id).size == 2 }
    }

    @Test
    fun superset_removePartnerSet_thenConfirm_startsRestAndDismissesUndoSnackbar() {
        val id = runBlocking {
            val a = fixture.own("Supino")
            val b = fixture.own("Remada")
            fixture.past(a, SetValues(40_000, 10))
            fixture.past(b, SetValues(30_000, 10))
            val workout = fixture.container.workouts.create("Bi-set")
            fixture.container.workouts.addExercises(workout, listOf(a, b))
            val items = fixture.container.workouts.observeWorkout(workout).first()!!.items
            check(fixture.container.workouts.joinWithNext(items[0].id))
            val sessionId = (fixture.container.sessions.start(workout) as StartResult.Started).id
            val setsA = fixture.session(sessionId).exercises[0].sets
            val setsB = fixture.session(sessionId).exercises[1].sets
            for (i in 0..1) {
                fixture.container.sessions.confirm(setsA[i].id)
                fixture.container.sessions.confirm(setsB[i].id)
            }
            sessionId
        }
        show(id)
        // Abre A3 (última de Supino) e remove B3 (última de Remada, via menu da linha).
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("Série 3, 30 quilos, 10 repetições, não confirmada"))
        val nodeB3 = row("Série 3, 30 quilos, 10 repetições, não confirmada").fetchSemanticsNode()
        val removeB3 = nodeB3.config[SemanticsActions.CustomActions].single { it.label == "Remover série" }
        composeRule.runOnIdle { removeB3.action() }
        composeRule.waitForText("Desfazer")

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Confirmar série"))
        tapConfirm()

        composeRule.waitForText("Pular")
        composeRule.waitUntilIdle(1_000) {
            runBlocking { fixture.session(id).exercises[1].sets.size == 2 } &&
                composeRule.onAllNodesWithText("Desfazer").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText("Desfazer").assertDoesNotExist()
    }

    @Test
    fun sameExerciseWrite_dismissesUndoSnackbarImmediately() {
        val id = prefilled()
        show(id)

        composeRule.onNodeWithContentDescription("Remover série").performClick()
        composeRule.waitForText("Desfazer")
        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Adicionar exercício"))
        composeRule.onNodeWithText("Adicionar série").performClick()

        composeRule.waitUntilIdle(1_000) {
            saved(id).size == 3 &&
                composeRule.onAllNodesWithText("Desfazer").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText("Desfazer").assertDoesNotExist()
    }

    @Test
    fun elapsedMinutes_doesNotShowZeroForOneFrameOnOpen() {
        val start = fixture.now
        val id = prefilled()
        fixture.now = start.plusSeconds(25 * 60)

        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.setContent {
                OrganizerTheme(ThemeMode.LIGHT) {
                    SessionScreen(
                        sessionId = id,
                        container = fixture.container,
                        onBack = {},
                        onFinished = { _, _ -> },
                        onDiscard = {},
                        onAddExercise = {},
                        onSwapExercise = {},
                    )
                }
            }
            val deadline = System.currentTimeMillis() + 5_000
            while (composeRule.onAllNodesWithText("Supino").fetchSemanticsNodes().isEmpty()) {
                check(System.currentTimeMillis() < deadline) { "Timed out waiting for Supino" }
                composeRule.mainClock.advanceTimeByFrame()
                Thread.sleep(10)
            }
            // No primeiro quadro em que o treino aparece, não pode mostrar "0 min".
            composeRule.onAllNodesWithText("0 min").assertCountEquals(0)
            composeRule.onNodeWithText("25 min").assertIsDisplayed()
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    private companion object {
        const val EMPTY_MESSAGE = "Nenhum exercício ainda. Toque em Adicionar exercício."
    }
}
