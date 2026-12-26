package com.personalorganizer.feature.training.session

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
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
class CardioSetTest {
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val fixture by lazy { SessionFixture().also { closeAfterUi.onClose(it::close) } }
    private var visible by mutableStateOf(true)
    private var storeOwner by mutableStateOf<ViewModelStoreOwner?>(null)

    private fun startCardio(initialSeconds: Int? = null, sets: Int = 1): Long = runBlocking {
        val cardio = fixture.own("Corrida", ExerciseType.CARDIO, rest = 0)
        val workout = fixture.container.workouts.create("Treino Cardio")
        fixture.container.workouts.addExercises(workout, listOf(cardio))
        val item = fixture.container.workouts.observeWorkout(workout).first()!!.items.single()
        fixture.container.workouts.updateTarget(item.id, item.target.copy(sets = sets, seconds = initialSeconds))
        val id = (fixture.container.sessions.start(workout) as StartResult.Started).id
        if (initialSeconds == null) {
            fixture.session(id).exercises[0].sets.forEach {
                fixture.container.sessions.updateValues(it.id, SetValues())
            }
        }
        id
    }

    private fun show(sessionId: Long, waitFor: String = "Corrida") {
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

    private fun field(tag: String) = composeRule.onNodeWithTag(tag)

    private fun fieldText(tag: String) = field(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    @Test
    fun cardio_distanceOnly_confirms() {
        val id = startCardio(initialSeconds = null)
        show(id)

        field("session-cardio-distance").performScrollTo().performTextReplacement("3,2")
        composeRule.onNodeWithText("Confirmar").performScrollTo().performClick()

        composeRule.waitUntilIdle { saved(id)[0].confirmedAt != null }
        assertEquals(SetValues(distanceMeters = 3_200), saved(id)[0].values)
    }

    @Test
    fun cardio_stopwatch_survivesRecreation() {
        val id = startCardio(initialSeconds = null)
        show(id)

        composeRule.onNodeWithText("Usar cronômetro").performScrollTo().performClick()
        composeRule.waitForText("Parar")

        visible = false
        composeRule.waitForIdle()
        fixture.now = fixture.now.plusSeconds(75)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(75))

        storeOwner = newOwner()
        visible = true
        composeRule.waitForText("Parar")
        composeRule.onNodeWithText("1:15").assertIsDisplayed()
        assertNotNull(saved(id)[0].stopwatchStartedAt)
    }

    @Test
    fun cardio_stopwatch_isCappedAt24h() {
        val id = startCardio(initialSeconds = null)
        show(id)

        composeRule.onNodeWithText("Usar cronômetro").performScrollTo().performClick()
        composeRule.waitForText("Parar")

        fixture.now = fixture.now.plusSeconds(25L * 3600)
        ShadowSystemClock.advanceBy(Duration.ofHours(25))
        composeRule.mainClock.advanceTimeBy(1_100)
        composeRule.onNodeWithText("24:00:00").assertIsDisplayed()

        composeRule.onNodeWithText("Confirmar").performScrollTo().performClick()

        composeRule.waitUntilIdle { saved(id)[0].confirmedAt != null }
        assertEquals(86_400, saved(id)[0].values.seconds)
    }

    @Test
    fun cardio_commaDecimal_isAccepted() {
        val id = startCardio(initialSeconds = null, sets = 2)
        show(id)

        field("session-cardio-distance").performScrollTo().performTextReplacement("5,75")
        composeRule.onNodeWithText("Confirmar").performScrollTo().performClick()
        composeRule.waitUntilIdle { saved(id)[0].confirmedAt != null }
        assertEquals(5_750, saved(id)[0].values.distanceMeters)

        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))
        field("session-cardio-distance").performScrollTo().performTextReplacement("1.25")
        composeRule.onNodeWithText("Confirmar").performScrollTo().performClick()
        composeRule.waitUntilIdle { saved(id)[1].confirmedAt != null }
        assertEquals(1_250, saved(id)[1].values.distanceMeters)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp", fontScale = 2f)
    fun font2_at360dp_controlsReachable() {
        val id = startCardio(initialSeconds = 1_200)
        show(id)

        field("session-cardio-minutes").performScrollTo().assertIsDisplayed()
        field("session-cardio-seconds").performScrollTo().assertIsDisplayed()
        field("session-cardio-distance").performScrollTo().assertIsDisplayed()

        val stopwatch = composeRule.onNodeWithText("Usar cronômetro").performScrollTo()
        stopwatch.assertIsDisplayed()
        assertTrue(stopwatch.getUnclippedBoundsInRoot().height >= 56.dp)

        val confirm = composeRule.onNodeWithText("Confirmar").performScrollTo()
        confirm.assertIsDisplayed()
        assertTrue(confirm.getUnclippedBoundsInRoot().height >= 56.dp)
    }

    @Test
    fun cardio_emptyConfirm_explainsWhatIsMissing() {
        val id = startCardio(initialSeconds = null)
        show(id)

        composeRule.onNodeWithText("Confirmar").performScrollTo().performClick()
        composeRule.waitForText("Informe o tempo ou a distância")

        field("session-cardio-minutes").assertIsFocused()
        composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and
                hasText("Informe o tempo ou a distância"),
        ).assertExists()
        assertNull(saved(id)[0].confirmedAt)
    }

    @Test
    fun cardio_rotation_preservesTypedTimeAndDistance() {
        val id = startCardio(initialSeconds = null)
        val restoration = StateRestorationTester(composeRule)
        val owner = newOwner()
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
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
        }
        composeRule.waitForText("Corrida")

        field("session-cardio-minutes").performScrollTo().performTextInput("15")
        field("session-cardio-seconds").performScrollTo().performTextInput("30")
        field("session-cardio-distance").performScrollTo().performTextInput("4,5")

        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForText("Corrida")

        assertEquals("15", fieldText("session-cardio-minutes"))
        assertEquals("30", fieldText("session-cardio-seconds"))
        assertEquals("4,5", fieldText("session-cardio-distance"))
    }

    @Test
    fun cardio_stopwatch_stopFillsTimeWithoutConfirming() {
        val id = startCardio(initialSeconds = null)
        show(id)

        composeRule.onNodeWithText("Usar cronômetro").performScrollTo().performClick()
        composeRule.waitForText("Parar")

        fixture.now = fixture.now.plusSeconds(95)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(95))
        composeRule.onNodeWithText("Parar").performClick()
        composeRule.waitForText("Usar cronômetro")

        assertNull(saved(id)[0].confirmedAt)
        assertEquals(95, saved(id)[0].values.seconds)
        assertEquals("1", fieldText("session-cardio-minutes"))
        assertEquals("35", fieldText("session-cardio-seconds"))

        composeRule.onNodeWithText("Confirmar").performScrollTo().performClick()
        composeRule.waitUntilIdle { saved(id)[0].confirmedAt != null }
    }

    @Test
    fun cardio_secondsOutOfRange_showsErrorAndKeepsInput() {
        val id = startCardio(initialSeconds = null)
        show(id)

        field("session-cardio-seconds").performScrollTo().performTextReplacement("65")
        composeRule.onNodeWithText("Confirmar").performScrollTo().performClick()
        composeRule.waitForText("Os segundos vão de 0 a 59")

        assertEquals("65", fieldText("session-cardio-seconds"))
        assertNull(saved(id)[0].confirmedAt)
        assertNull(saved(id)[0].values.seconds)
    }

    @Test
    fun cardio_typedValues_flushedOnFinishAndAddSet() {
        var finished = 0
        val id = startCardio(initialSeconds = null)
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
        composeRule.waitForText("Corrida")

        field("session-cardio-minutes").performScrollTo().performTextInput("12")
        field("session-cardio-distance").performScrollTo().performTextInput("2,5")
        composeRule.onNodeWithText("Adicionar série").performScrollTo().performClick()

        composeRule.waitUntilIdle { saved(id).size == 2 && saved(id)[0].values == SetValues(seconds = 720, distanceMeters = 2_500) }

        field("session-cardio-distance").performScrollTo().performTextReplacement("3,1")
        composeRule.onNodeWithText("Finalizar").performClick()

        // Nada foi confirmado: o treino pergunta se descarta, mas o valor digitado já foi gravado antes disso.
        composeRule.waitForText("Nada foi confirmado. Descartar este treino?")
        assertEquals(3_100, saved(id)[0].values.distanceMeters)
        assertEquals(0, finished)
    }

    @Test
    fun cardio_distance1000_isAccepted() {
        val id = startCardio(initialSeconds = null)
        show(id)

        field("session-cardio-distance").performScrollTo().performTextReplacement("1000")
        composeRule.onNodeWithText("Confirmar").performScrollTo().performClick()

        composeRule.waitUntilIdle { saved(id)[0].confirmedAt != null }
        assertEquals(1_000_000, saved(id)[0].values.distanceMeters)
    }

    @Test
    fun cardio_distanceAbove1000_showsErrorKeepsTextAndDoesNotSave() {
        val id = startCardio(initialSeconds = null)
        show(id)
        for (input in listOf("1000,01", "3000000", "9999999")) {
            field("session-cardio-distance").performScrollTo().performTextReplacement(input)
            composeRule.onNodeWithText("Confirmar").performScrollTo().performClick()
            composeRule.waitForText("A distância vai até 1.000 km")

            assertEquals(input, fieldText("session-cardio-distance"))
            assertNull(saved(id)[0].confirmedAt)
            assertNull(saved(id)[0].values.distanceMeters)
        }
    }
}
