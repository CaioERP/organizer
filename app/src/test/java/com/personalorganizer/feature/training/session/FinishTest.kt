package com.personalorganizer.feature.training.session

import android.Manifest
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.domain.workout.isStale
import com.personalorganizer.testing.CloseAfterUiRule
import com.personalorganizer.testing.waitForText
import com.personalorganizer.testing.waitUntilIdle
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class FinishTest {
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val fixture by lazy { SessionFixture().also { closeAfterUi.onClose(it::close) } }

    private fun prefilled(name: String = "Supino"): Long = runBlocking {
        val bench = fixture.own(name)
        fixture.past(bench, SetValues(loadGrams = 40_000, reps = 10))
        fixture.start(bench)
    }

    private fun empty(name: String = "Supino"): Long = runBlocking {
        fixture.start(fixture.own(name))
    }

    private fun showSession(
        sessionId: Long,
        openDiscard: Boolean = false,
        onBack: () -> Unit = {},
        onFinished: (Long, Int) -> Unit = { _, _ -> },
        onDiscard: () -> Unit = {},
        registryOwner: ActivityResultRegistryOwner? = null,
    ) {
        composeRule.setContent {
            val content: @androidx.compose.runtime.Composable () -> Unit = {
                OrganizerTheme(ThemeMode.LIGHT) {
                    SessionScreen(
                        sessionId = sessionId,
                        container = fixture.container,
                        openDiscard = openDiscard,
                        onBack = onBack,
                        onFinished = { id -> onFinished(id, 0) },
                        onFinishedWithSkipped = onFinished,
                        onDiscard = onDiscard,
                        onAddExercise = {},
                        onSwapExercise = {},
                    )
                }
            }
            if (registryOwner != null) {
                CompositionLocalProvider(
                    androidx.activity.compose.LocalActivityResultRegistryOwner provides registryOwner,
                ) {
                    content()
                }
            } else {
                content()
            }
        }
        composeRule.waitForText("Supino")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun finish_withPending_showsCount() {
        val id = prefilled()
        runBlocking {
            val sets = fixture.session(id).exercises[0].sets
            fixture.container.sessions.confirm(sets[0].id)
        }
        var finishedId: Long? = null
        showSession(id, onFinished = { sid, _ -> finishedId = sid })

        composeRule.onNodeWithText("Finalizar").performClick()
        composeRule.waitForText("2 séries sem confirmar")
        composeRule.onNodeWithText("Finalizar sem elas").assertIsDisplayed()
        composeRule.onNodeWithText("Confirmar todas").assertIsDisplayed()
        composeRule.onNodeWithText("Voltar").assertIsDisplayed()

        composeRule.onNodeWithText("Finalizar sem elas").performClick()
        composeRule.waitUntilIdle { finishedId == id }
        val ended = runBlocking { fixture.session(id) }
        assertNotNull(ended.endedAt)
        assertEquals(1, ended.exercises[0].sets.size)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun finish_confirmAll_reportsSkipped() {
        val id = empty()
        runBlocking {
            val sets = fixture.session(id).exercises[0].sets
            // Confirm only the last set so sets[0] and sets[1] still have no load.
            fixture.container.sessions.updateValues(sets[2].id, SetValues(loadGrams = 40_000, reps = 10))
            fixture.container.sessions.confirm(sets[2].id)
        }
        var result: Pair<Long, Int>? = null
        showSession(id, onFinished = { sid, skipped -> result = sid to skipped })

        composeRule.onNodeWithText("Finalizar").performClick()
        composeRule.waitForText("2 séries sem confirmar")
        composeRule.onNodeWithText("Confirmar todas").performClick()

        composeRule.waitUntilIdle { result != null }
        assertEquals(id to 2, result)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun finish_nothingConfirmed_offersDiscard() {
        val id = prefilled()
        var discarded = false
        showSession(id, onDiscard = { discarded = true })

        composeRule.onNodeWithText("Finalizar").performClick()
        composeRule.waitForText("Nada foi confirmado. Descartar este treino?")
        composeRule.onNodeWithText("Descartar").assertIsDisplayed()
        composeRule.onNodeWithText("Voltar").assertIsDisplayed()

        composeRule.onNodeWithText("Descartar").performClick()
        composeRule.waitUntilIdle { discarded && runBlocking { fixture.container.sessions.observeSession(id).first() == null } }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun finish_failure_keepsScreen() {
        val id = prefilled()
        runBlocking {
            val sets = fixture.session(id).exercises[0].sets
            sets.forEach { fixture.container.sessions.confirm(it.id) }
        }
        var finished = 0
        showSession(id, onFinished = { _, _ -> finished++ })

        val sql = fixture.db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER fail_session_finish BEFORE UPDATE ON workout_sessions BEGIN SELECT RAISE(ABORT, 'err'); END")

        composeRule.onAllNodesWithText("Finalizar")[0].performClick()
        composeRule.waitForText("Não foi possível salvar")
        composeRule.onNodeWithText("Tentar de novo").assertIsDisplayed()
        assertEquals(0, finished)
        assertNull(runBlocking { fixture.session(id).endedAt })

        sql.execSQL("DROP TRIGGER fail_session_finish")
        composeRule.onNodeWithText("Tentar de novo").performClick()
        composeRule.waitUntilIdle { finished == 1 && runBlocking { fixture.session(id).endedAt != null } }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun finish_waitsForHeldWrite_andPendingRemoval() {
        val id = runBlocking {
            val bench = fixture.own("Supino")
            val squat = fixture.own("Agachamento")
            fixture.past(bench, SetValues(loadGrams = 40_000, reps = 10))
            fixture.past(squat, SetValues(loadGrams = 60_000, reps = 8))
            fixture.start(bench, squat)
        }
        runBlocking {
            val sets0 = fixture.session(id).exercises[0].sets
            val sets1 = fixture.session(id).exercises[1].sets
            sets0.forEach { fixture.container.sessions.confirm(it.id) }
            sets1.take(2).forEach { fixture.container.sessions.confirm(it.id) }
        }
        var finished: Pair<Long, Int>? = null
        showSession(id, onFinished = { sid, skipped -> finished = sid to skipped })

        // Hold DB transaction in background, enqueue removal of set 3 of exercise 1 + finish
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val txJob = fixture.container.appScope.launch(Dispatchers.IO) {
            fixture.db.withTransaction {
                entered.complete(Unit)
                release.await()
            }
        }
        runBlocking { entered.await() }

        // Remove the open 3rd set of Agachamento (pending undo window) and immediately tap Finalizar
        composeRule.onNodeWithContentDescription("Remover série").performScrollTo().performClick()
        composeRule.waitForText("Desfazer")

        // A remoção acabou de mexer na série aberta: um toque na lista logo depois seria ignorado de propósito.
        // Usa o "Finalizar" da barra superior, que fica fora da lista.
        ShadowSystemClock.advanceBy(Duration.ofMillis(DOUBLE_TAP_MS))
        composeRule.onAllNodesWithText("Finalizar")[1].performClick()
        // Must NOT have finished while DB lock is held
        assertNull(finished)

        release.complete(Unit)
        runBlocking { txJob.join() }

        // Once lock releases, pending removal completes and ALL remaining sets are confirmed -> finishes immediately!
        composeRule.waitUntilIdle { finished != null }
        assertEquals(id to 0, finished)
        val saved = runBlocking { fixture.session(id) }
        assertEquals(2, saved.exercises[1].sets.size)
        assertNotNull(saved.endedAt)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun openDiscard_opensDiscardDialog() {
        val id = prefilled()
        runBlocking { fixture.container.sessions.confirm(fixture.session(id).exercises[0].sets[0].id) }
        var discarded = false
        showSession(id, openDiscard = true, onDiscard = { discarded = true })

        composeRule.waitForText("Descartar este treino?")
        composeRule.onNodeWithText("Descartar").performClick()
        composeRule.waitUntilIdle { discarded && runBlocking { fixture.container.sessions.observeSession(id).first() == null } }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun stale_finish_usesLastSetTime() {
        val start = Instant.parse("2026-12-24T19:00:00-03:00")
        fixture.now = start
        val id = prefilled()
        fixture.now = Instant.parse("2026-12-24T19:40:00-03:00")
        val expectedEndedAt = fixture.now.toEpochMilli()
        runBlocking {
            fixture.container.sessions.confirm(fixture.session(id).exercises[0].sets[0].id)
        }
        // Advance > 4h
        fixture.now = Instant.parse("2026-12-25T00:10:00-03:00")

        var finished: Pair<Long, Int>? = null
        showSession(id, onFinished = { sid, skipped -> finished = sid to skipped })

        composeRule.waitForText("Este treino está parado desde as 19:40")
        composeRule.onNodeWithText("Finalizar com esse horário").performClick()

        composeRule.waitUntilIdle { finished != null }
        val ended = runBlocking { fixture.session(id) }
        assertEquals(expectedEndedAt, ended.endedAt)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun stale_continue_doesNotAskAgain() {
        fixture.now = Instant.parse("2026-12-24T19:40:00-03:00")
        val id = prefilled()
        fixture.now = Instant.parse("2026-12-25T00:10:00-03:00")

        showSession(id)

        composeRule.waitForText("Este treino está parado desde as 19:40")
        composeRule.onNodeWithText("Finalizar com esse horário").assertDoesNotExist()
        composeRule.onNodeWithText("Descartar").assertIsDisplayed()
        composeRule.onNodeWithText("Continuar").performClick()

        composeRule.waitUntilIdle {
            composeRule.onAllNodesWithText("Este treino está parado desde as 19:40").fetchSemanticsNodes().isEmpty() &&
                !isStale(runBlocking { fixture.session(id) }, fixture.now.toEpochMilli())
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
    fun permission_askedOnce_andDenialDoesNotBlock() {
        val id = prefilled()
        var askCount = 0
        val registryOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    if (input == Manifest.permission.POST_NOTIFICATIONS) {
                        askCount++
                        @Suppress("UNCHECKED_CAST")
                        dispatchResult(requestCode, false as O)
                    }
                }
            }
        }

        var visible by mutableStateOf(true)
        composeRule.setContent {
            CompositionLocalProvider(
                androidx.activity.compose.LocalActivityResultRegistryOwner provides registryOwner,
            ) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    if (visible) {
                        SessionScreen(
                            sessionId = id,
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

        // First workout: did not block opening, asked once, denial shows banner
        composeRule.waitForText("Supino")
        composeRule.waitForText("O alarme toca, mas sem o tempo na notificação")
        composeRule.onNodeWithText("Abrir configurações").assertIsDisplayed()
        assertEquals(1, askCount)

        composeRule.onNodeWithText("Fechar").performClick()
        composeRule.waitUntilIdle {
            composeRule.onAllNodesWithText("O alarme toca, mas sem o tempo na notificação").fetchSemanticsNodes().isEmpty()
        }

        // Reopen / second workout: does not ask again and does not show banner
        visible = false
        composeRule.waitForIdle()
        visible = true
        composeRule.waitForText("Supino")
        composeRule.waitForIdle()
        assertEquals(1, askCount)
        composeRule.onAllNodesWithText("O alarme toca, mas sem o tempo na notificação").assertCountEquals(0)
    }
}
