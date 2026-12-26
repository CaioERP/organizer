package com.personalorganizer.feature.training.session

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.personalorganizer.core.workout.FakeRestTimerPlatform
import com.personalorganizer.core.workout.RestTimer
import com.personalorganizer.core.workout.RestTimerStore
import com.personalorganizer.core.workout.TimerKind
import com.personalorganizer.core.workout.TimerState
import com.personalorganizer.core.workout.currentRun
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp")
class RestTimerBarTest {
    @get:Rule(order = 0)
    val folder = TemporaryFolder()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private var elapsed = 1_000_000L
    private var fontScale by mutableFloatStateOf(1f)
    private var imeVisible by mutableStateOf(false)
    private val timer by lazy {
        RestTimer(RestTimerStore(folder.root), FakeRestTimerPlatform(), { elapsed }, { 1 })
    }

    private fun show(seconds: Int = 90, session: Long = 1) {
        timer.start(TimerKind.REST, session, 2, seconds)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    RestTimerBar(timer = timer, sessionId = 1, imeVisible = imeVisible)
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun announcer() = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))

    private fun end() {
        elapsed += 200_000
        composeRule.runOnIdle { timer.finishIfDue(timer.state.value.currentRun!!.token, fromBackup = false) }
        composeRule.waitForIdle()
    }

    @Test
    fun countdown_isNotLiveRegion() {
        show()

        var node = composeRule.onNodeWithText("1:30", useUnmergedTree = true).fetchSemanticsNode()
        while (true) {
            assertNull(node.config.getOrNull(SemanticsProperties.LiveRegion))
            node = node.parent ?: break
        }

        elapsed += 30_000
        composeRule.mainClock.advanceTimeBy(1_100)
        composeRule.onNodeWithText("1:00", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun startAndEnd_areAnnounced() {
        show()
        announcer().assertContentDescriptionEquals("Descanso de 1 minuto e 30")

        composeRule.onNodeWithText("+15 s").performClick()
        announcer().assertContentDescriptionEquals("Descanso de 1 minuto e 30")

        end()
        announcer().assertContentDescriptionEquals("Hora da próxima série")
    }

    @Test
    fun ended_showsNextSetAndClose() {
        show()
        end()

        composeRule.onNodeWithText("Hora da próxima série").assertIsDisplayed()
        composeRule.onAllNodesWithText("Pular").assertCountEquals(0)
        composeRule.onNodeWithText("Fechar").performClick()

        assertEquals(TimerState.Idle, timer.state.value)
        composeRule.onAllNodesWithText("Hora da próxima série").assertCountEquals(0)
    }

    @Test
    fun font13_buttonsGoToSecondLine() {
        show()

        fun time() = composeRule.onNodeWithText("1:30", useUnmergedTree = true).getUnclippedBoundsInRoot()
        fun skip() = composeRule.onNodeWithText("Pular").getUnclippedBoundsInRoot()
        assertTrue(skip().top < time().bottom)

        fontScale = 1.3f
        composeRule.waitForIdle()

        assertTrue(skip().top >= time().bottom)
    }

    @Test
    fun imeOpen_isOneLine() {
        imeVisible = true
        show()

        composeRule.onAllNodesWithText("Descanso", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("+15 s").assertCountEquals(0)
        val time = composeRule.onNodeWithText("1:30", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val skip = composeRule.onNodeWithText("Pular").getUnclippedBoundsInRoot()
        assertTrue(skip.top < time.bottom && time.top < skip.bottom)
    }

    @Test
    fun addAndSkip_callTimer() {
        show()

        composeRule.onNodeWithText("+15 s").performClick()
        composeRule.waitForIdle()
        assertEquals(105, timer.state.value.currentRun?.totalSeconds)

        composeRule.onNodeWithText("Pular").performClick()
        composeRule.waitForIdle()
        assertEquals(TimerState.Idle, timer.state.value)
    }

    @Test
    fun otherSessionTimer_isNotShown() {
        show(session = 7)

        composeRule.onAllNodesWithText("Pular").assertCountEquals(0)
        announcer().assertContentDescriptionEquals("")
    }

    @Test
    fun ended_autoDismissesAfterStaleTimeout() {
        show()
        end()
        composeRule.onNodeWithText("Hora da próxima série").assertIsDisplayed()

        elapsed += 30 * 60_000L
        composeRule.mainClock.advanceTimeBy(30 * 60_000L + 100L)
        composeRule.waitForIdle()

        assertEquals(TimerState.Idle, timer.state.value)
        composeRule.onAllNodesWithText("Hora da próxima série").assertCountEquals(0)
    }
}
