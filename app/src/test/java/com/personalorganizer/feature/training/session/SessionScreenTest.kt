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
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.ExerciseType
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
                            onFinished = {},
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

        composeRule.waitUntilIdle { saved(id).size == 2 }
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

    private companion object {
        const val EMPTY_MESSAGE = "Nenhum exercício ainda. Toque em Adicionar exercício."
    }
}
