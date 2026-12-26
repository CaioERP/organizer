package com.personalorganizer.feature.training.session

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.personalorganizer.core.workout.TimerKind
import com.personalorganizer.core.workout.TimerState
import com.personalorganizer.core.workout.currentRun
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.testing.waitForText
import com.personalorganizer.testing.waitUntilIdle
import com.personalorganizer.ui.theme.OrganizerTheme
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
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
class TimedSetTest {
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val fixture by lazy { SessionFixture().also { closeAfterUi.onClose(it::close) } }
    private var visible by mutableStateOf(true)
    private var storeOwner by mutableStateOf<ViewModelStoreOwner?>(null)

    private fun startPlank(targetSeconds: Int = 30, sets: Int = 3, restSeconds: Int = 45): Long = runBlocking {
        val plank = fixture.own("Prancha", ExerciseType.TIME, rest = restSeconds)
        val workout = fixture.container.workouts.create("Treino Tempo")
        fixture.container.workouts.addExercises(workout, listOf(plank))
        val item = fixture.container.workouts.observeWorkout(workout).first()!!.items.single()
        fixture.container.workouts.updateTarget(item.id, item.target.copy(sets = sets, seconds = targetSeconds))
        (fixture.container.sessions.start(workout) as StartResult.Started).id
    }

    private fun show(sessionId: Long, waitFor: String = "Prancha") {
        val owner = storeOwner ?: newOwner().also { storeOwner = it }
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                if (visible) {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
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

    private fun newOwner(): ViewModelStoreOwner {
        val store = ViewModelStore()
        closeAfterUi.onClose(store::clear)
        return object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = store
        }
    }

    private fun saved(sessionId: Long) = runBlocking { fixture.session(sessionId).exercises[0].sets }

    @Test
    fun timed_startUsesTimer() {
        val id = startPlank(targetSeconds = 45)
        show(id)

        composeRule.onNodeWithText("Começar 45 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")

        val run = assertIs<TimerState.Running>(fixture.container.restTimer.state.value).run
        assertEquals(TimerKind.SET, run.kind)
        assertEquals(45, run.totalSeconds)
        assertEquals(saved(id)[0].id, run.setId)
        composeRule.onNodeWithText("0:45").assertIsDisplayed()
        composeRule.onAllNodesWithText("Pular").assertCountEquals(0)
    }

    @Test
    fun timed_stopEarly_recordsElapsed() {
        val id = startPlank(targetSeconds = 45, restSeconds = 60)
        show(id)

        composeRule.onNodeWithText("Começar 45 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")
        ShadowSystemClock.advanceBy(Duration.ofMillis(12_400))

        composeRule.onNodeWithText("Parar").performClick()

        composeRule.waitUntilIdle { saved(id)[0].confirmedAt != null }
        assertEquals(12, saved(id)[0].values.seconds)
        val rest = assertIs<TimerState.Running>(fixture.container.restTimer.state.value).run
        assertEquals(TimerKind.REST, rest.kind)
        assertEquals(60, rest.totalSeconds)
        composeRule.waitForText("Pular")
    }

    @Test
    fun timed_finishedInBackground_showsConfirmedAndRest() {
        val id = startPlank(targetSeconds = 30, restSeconds = 45)
        show(id)

        composeRule.onNodeWithText("Começar 30 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")
        val run = fixture.container.restTimer.state.value.currentRun!!

        ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
        runBlocking { fixture.container.workoutRunner.onDeadline(run.token, fromBackup = false) }

        composeRule.waitForText("Série 2 de 3")
        composeRule.waitForText("Pular")
        composeRule.onNodeWithContentDescription("Série 1, 30 segundos, confirmada").assertExists()
        assertEquals(30, saved(id)[0].values.seconds)
        assertNotNull(saved(id)[0].confirmedAt)
    }

    @Test
    fun timed_leaveAndReturn_keepsCounting() {
        val id = startPlank(targetSeconds = 30)
        show(id)

        composeRule.onNodeWithText("Começar 30 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")

        visible = false
        composeRule.waitForIdle()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))

        storeOwner = newOwner()
        visible = true
        composeRule.waitForText("Parar")
        composeRule.onNodeWithText("0:20").assertIsDisplayed()
        assertEquals(TimerKind.SET, fixture.container.restTimer.state.value.currentRun?.kind)
    }

    @Test
    fun timed_startDuringRest_replacesRest() {
        val id = startPlank(targetSeconds = 30, restSeconds = 90)
        show(id)

        composeRule.onNodeWithText("Já fiz").performScrollTo().performClick()
        composeRule.waitForText("Pular")
        assertEquals(TimerKind.REST, fixture.container.restTimer.state.value.currentRun?.kind)

        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))
        composeRule.onNodeWithText("Começar 30 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")

        val run = assertIs<TimerState.Running>(fixture.container.restTimer.state.value).run
        assertEquals(TimerKind.SET, run.kind)
        assertEquals(saved(id)[1].id, run.setId)
        composeRule.onAllNodesWithText("Pular").assertCountEquals(0)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp", fontScale = 2f)
    fun font2_at360dp_controlsReachable() {
        val id = startPlank(targetSeconds = 45)
        show(id)

        val start = composeRule.onNodeWithText("Começar 45 s").performScrollTo()
        start.assertIsDisplayed()
        assertTrue(start.getUnclippedBoundsInRoot().height >= 56.dp)

        val alreadyDone = composeRule.onNodeWithText("Já fiz").performScrollTo()
        alreadyDone.assertIsDisplayed()
        assertTrue(alreadyDone.getUnclippedBoundsInRoot().height >= 48.dp)

        start.performClick()
        composeRule.waitForText("Parar")

        val stop = composeRule.onNodeWithText("Parar").performScrollTo()
        stop.assertIsDisplayed()
        assertTrue(stop.getUnclippedBoundsInRoot().height >= 56.dp)
        composeRule.onNodeWithText("0:45").performScrollTo().assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun timed_startDoubleTap_doesNotStop() {
        val id = startPlank(targetSeconds = 30)
        show(id)
        val point = composeRule.onNodeWithText("Começar 30 s").fetchSemanticsNode().boundsInRoot.center

        composeRule.onRoot().performTouchInput { click(point) }
        composeRule.waitForText("Parar")
        composeRule.onRoot().performTouchInput { click(point) }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Parar").assertIsDisplayed()
        assertNull(saved(id)[0].confirmedAt)
        assertEquals(TimerKind.SET, fixture.container.restTimer.state.value.currentRun?.kind)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun timed_stopDoubleTap_confirmsOnce() {
        val id = startPlank(targetSeconds = 30)
        show(id)

        composeRule.onNodeWithText("Começar 30 s").performClick()
        composeRule.waitForText("Parar")
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        val point = composeRule.onNodeWithText("Parar").fetchSemanticsNode().boundsInRoot.center

        composeRule.onRoot().performTouchInput { click(point) }
        composeRule.waitForText("Série 2 de 3")
        composeRule.onRoot().performTouchInput { click(point) }
        composeRule.waitForIdle()

        assertEquals(1, saved(id).count { it.confirmedAt != null })
        assertEquals(TimerKind.REST, fixture.container.restTimer.state.value.currentRun?.kind)
    }

    @Test
    fun timed_changeTargetThenStartImmediately_usesNewTarget() {
        val id = startPlank(targetSeconds = 30)
        show(id)

        val plus = composeRule.onNodeWithContentDescription("Aumentar tempo")
        plus.performScrollTo().performClick()
        plus.performClick()
        plus.performClick()
        composeRule.onNodeWithText("Começar 45 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")

        val run = assertIs<TimerState.Running>(fixture.container.restTimer.state.value).run
        assertEquals(45, run.totalSeconds)
        assertEquals(45, saved(id)[0].values.seconds)
    }

    @Test
    fun timed_alreadyDone_confirmsWithoutCounting() {
        val id = startPlank(targetSeconds = 45, restSeconds = 60)
        show(id)

        composeRule.onNodeWithText("Já fiz").performScrollTo().performClick()

        composeRule.waitUntilIdle { saved(id)[0].confirmedAt != null }
        assertEquals(45, saved(id)[0].values.seconds)
        val rest = assertIs<TimerState.Running>(fixture.container.restTimer.state.value).run
        assertEquals(TimerKind.REST, rest.kind)
        composeRule.waitForText("Série 2 de 3")
    }

    @Test
    fun timed_countdown_isNotLiveRegion_andStartEndAnnounced() {
        val id = startPlank(targetSeconds = 30, restSeconds = 45)
        show(id)

        composeRule.onNodeWithText("Começar 30 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")

        var node = composeRule.onNodeWithText("0:30", useUnmergedTree = true).fetchSemanticsNode()
        while (true) {
            assertNull(node.config.getOrNull(SemanticsProperties.LiveRegion))
            node = node.parent ?: break
        }
        composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and
                hasContentDescription("Contagem de 30 segundos"),
        ).assertExists()

        val run = fixture.container.restTimer.state.value.currentRun!!
        ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
        runBlocking { fixture.container.workoutRunner.onDeadline(run.token, fromBackup = false) }
        composeRule.waitForText("Série 2 de 3")

        composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and
                hasContentDescription("Contagem concluída, 30 segundos"),
        ).assertExists()
    }

    @Test
    fun timed_removeSetWhileCounting_clearsTimer() {
        val id = startPlank(targetSeconds = 30)
        show(id)

        composeRule.onNodeWithText("Começar 30 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")
        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))

        composeRule.onNodeWithContentDescription("Remover série").performClick()
        composeRule.waitForIdle()

        assertEquals(TimerState.Idle, fixture.container.restTimer.state.value)
    }

    @Test
    fun timed_removeExerciseWhileCounting_clearsTimer() {
        val id = startPlank(targetSeconds = 30)
        show(id)

        composeRule.onNodeWithText("Começar 30 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")
        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))

        composeRule.onNodeWithContentDescription("Mais opções para Prancha").performClick()
        composeRule.onNodeWithText("Tirar de hoje").performClick()

        composeRule.waitUntilIdle { runBlocking { fixture.session(id).exercises.isEmpty() } }
        assertEquals(TimerState.Idle, fixture.container.restTimer.state.value)
    }

    @Test
    fun timed_below5s_pending_showsCountsConfirmsAndStepsTo5() {
        val id = startPlank(targetSeconds = 30, sets = 3, restSeconds = 45)
        runBlocking {
            saved(id).forEach { fixture.container.sessions.updateValues(it.id, SetValues(seconds = 3)) }
        }
        show(id)

        composeRule.onAllNodesWithText("3 s").apply {
            assertCountEquals(3)
            get(0).assertIsDisplayed()
        }
        composeRule.onNodeWithContentDescription("Diminuir tempo").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Aumentar tempo").assertIsEnabled()

        composeRule.onNodeWithText("Começar 3 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")
        assertEquals(3, assertIs<TimerState.Running>(fixture.container.restTimer.state.value).run.totalSeconds)

        ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
        runBlocking {
            fixture.container.workoutRunner.onDeadline(
                fixture.container.restTimer.state.value.currentRun!!.token,
                fromBackup = false,
            )
        }
        composeRule.waitForText("Série 2 de 3")
        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))

        composeRule.onNodeWithText("Começar 3 s").assertIsDisplayed()
        composeRule.onNodeWithText("Já fiz").performScrollTo().performClick()
        composeRule.waitForText("Série 3 de 3")
        assertEquals(3, saved(id)[1].values.seconds)
        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))

        composeRule.onNodeWithContentDescription("Aumentar tempo").performScrollTo().performClick()
        composeRule.waitForText("5 s")
        composeRule.onNodeWithText("Começar 5 s").assertIsDisplayed()
    }

    @Test
    fun timed_below5s_confirmedReopened_shows3AndStepsTo5() {
        val id = startPlank(targetSeconds = 30, sets = 2, restSeconds = 45)
        runBlocking {
            val s1 = saved(id)[0].id
            fixture.container.sessions.updateValues(s1, SetValues(seconds = 3))
            fixture.container.sessions.confirm(s1)
        }
        show(id)

        composeRule.onNodeWithContentDescription("Série 1, 3 segundos, confirmada").performScrollTo().performClick()
        composeRule.waitForText("Concluir edição")

        composeRule.onNodeWithText("3 s").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Diminuir tempo").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Aumentar tempo").performScrollTo().performClick()
        composeRule.waitForText("5 s")
        composeRule.onNodeWithText("Concluir edição").performScrollTo().performClick()

        composeRule.waitUntilIdle { saved(id)[0].values.seconds == 5 }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    fun timed_naturalEnd_doubleTapOnNextSetIgnoredWithinWindow_thenWorksAfter() {
        val id = startPlank(targetSeconds = 30, sets = 2, restSeconds = 45)
        show(id)

        composeRule.onNodeWithText("Começar 30 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")
        val run = fixture.container.restTimer.state.value.currentRun!!

        ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
        runBlocking { fixture.container.workoutRunner.onDeadline(run.token, fromBackup = false) }
        composeRule.waitForText("Série 2 de 2")
        composeRule.waitForText("Pular")

        val nextStart = composeRule.onNodeWithText("Começar 30 s").performScrollTo()
        val point = nextStart.fetchSemanticsNode().boundsInRoot.center
        composeRule.onRoot().performTouchInput { click(point) }
        composeRule.waitForIdle()
        // Também pelo caminho direto do clique (TalkBack / ação semântica) dentro da janela.
        nextStart.performClick()
        composeRule.waitForIdle()

        val stillRest = assertIs<TimerState.Running>(fixture.container.restTimer.state.value).run
        assertEquals(TimerKind.REST, stillRest.kind)
        assertEquals(saved(id)[0].id, stillRest.setId)
        composeRule.onNodeWithText("Pular").assertIsDisplayed()
        composeRule.onAllNodesWithText("Parar").assertCountEquals(0)

        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))
        composeRule.onNodeWithText("Começar 30 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")

        val startedNext = assertIs<TimerState.Running>(fixture.container.restTimer.state.value).run
        assertEquals(TimerKind.SET, startedNext.kind)
        assertEquals(saved(id)[1].id, startedNext.setId)
    }

    @Test
    fun timed_endedPendingSave_doesNotShowStartOrRestartTimer() {
        val id = startPlank(targetSeconds = 30, sets = 2, restSeconds = 45)
        show(id)

        composeRule.onNodeWithText("Começar 30 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")
        val run = fixture.container.restTimer.state.value.currentRun!!

        ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
        fixture.container.restTimer.finishIfDue(run.token, fromBackup = false)
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText("Começar 30 s").assertCountEquals(0)
        assertIs<TimerState.Ended>(fixture.container.restTimer.state.value)
    }

    private fun failUpdates() = fixture.db.openHelper.writableDatabase
        .execSQL("CREATE TRIGGER fail_sets BEFORE UPDATE ON workout_sets BEGIN SELECT RAISE(ABORT, 'x'); END")

    private fun stopFailingUpdates() = fixture.db.openHelper.writableDatabase
        .execSQL("DROP TRIGGER fail_sets")

    @Test
    fun timed_naturalEndFails_stopAfterWindowRecordsTotalAndStartsRest() {
        val id = startPlank(targetSeconds = 30, sets = 2, restSeconds = 45)
        show(id)

        composeRule.onNodeWithText("Começar 30 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")
        val run = fixture.container.restTimer.state.value.currentRun!!

        failUpdates()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
        try {
            runBlocking { fixture.container.workoutRunner.onDeadline(run.token, fromBackup = false) }
        } catch (_: Exception) {
        }
        composeRule.waitForIdle()
        assertIs<TimerState.Ended>(fixture.container.restTimer.state.value)
        assertNull(saved(id)[0].confirmedAt)

        stopFailingUpdates()
        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))
        composeRule.onNodeWithText("Parar").performScrollTo().performClick()

        composeRule.waitForText("Série 2 de 2")
        composeRule.waitForText("Pular")
        assertEquals(30, saved(id)[0].values.seconds)
        assertNotNull(saved(id)[0].confirmedAt)
        val rest = assertIs<TimerState.Running>(fixture.container.restTimer.state.value).run
        assertEquals(TimerKind.REST, rest.kind)
        assertEquals(45, rest.totalSeconds)
    }

    @Test
    fun timed_naturalEndFails_stopFailsThenRetrySaves() {
        val id = startPlank(targetSeconds = 30, sets = 2, restSeconds = 45)
        show(id)

        composeRule.onNodeWithText("Começar 30 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")
        val run = fixture.container.restTimer.state.value.currentRun!!

        failUpdates()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
        try {
            runBlocking { fixture.container.workoutRunner.onDeadline(run.token, fromBackup = false) }
        } catch (_: Exception) {
        }
        composeRule.waitForIdle()

        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))
        composeRule.onNodeWithText("Parar").performScrollTo().performClick()
        composeRule.waitForText("Não foi possível salvar")
        composeRule.onNodeWithText("Tentar de novo").assertIsDisplayed()

        stopFailingUpdates()
        composeRule.onNodeWithText("Tentar de novo").performClick()

        composeRule.waitForText("Série 2 de 2")
        composeRule.waitForText("Pular")
        assertEquals(30, saved(id)[0].values.seconds)
        assertNotNull(saved(id)[0].confirmedAt)
        val rest = assertIs<TimerState.Running>(fixture.container.restTimer.state.value).run
        assertEquals(TimerKind.REST, rest.kind)
    }

    @Test
    fun timed_stopAfterNaturalEndAlreadyRecorded_keepsSetAndRest() {
        val id = startPlank(targetSeconds = 30, sets = 2, restSeconds = 45)
        show(id)

        composeRule.onNodeWithText("Começar 30 s").performScrollTo().performClick()
        composeRule.waitForText("Parar")
        val run = fixture.container.restTimer.state.value.currentRun!!

        ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
        runBlocking { fixture.container.workoutRunner.onDeadline(run.token, fromBackup = false) }
        composeRule.waitForText("Série 2 de 2")
        val recordedSet = saved(id)[0]
        val recordedRest = assertIs<TimerState.Running>(fixture.container.restTimer.state.value).run

        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        runBlocking { fixture.container.workoutRunner.stopTimedSet(recordedSet.id) }
        composeRule.waitForIdle()

        assertEquals(recordedSet, saved(id)[0])
        assertEquals(recordedRest, assertIs<TimerState.Running>(fixture.container.restTimer.state.value).run)
    }
}
