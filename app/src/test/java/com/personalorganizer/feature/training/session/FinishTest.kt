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
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.isDialog
import androidx.lifecycle.Lifecycle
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

    private var screenKey by mutableStateOf(0)

    /** Segura uma transação do banco: toda escrita do treino fica esperando até [release]. */
    private fun holdDb(): () -> Unit {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val job = fixture.container.appScope.launch(Dispatchers.IO) {
            fixture.db.withTransaction {
                entered.complete(Unit)
                release.await()
            }
        }
        runBlocking { entered.await() }
        return {
            release.complete(Unit)
            runBlocking { job.join() }
        }
    }

    private fun sql(statement: String) = fixture.db.openHelper.writableDatabase.execSQL(statement)

    /** Conta quantas vezes o banco gravou [event] em [table]: dois toques que gravam duas vezes aparecem aqui. */
    private fun logWrites(table: String, event: String) {
        sql("CREATE TABLE IF NOT EXISTS write_log(x INTEGER)")
        sql("CREATE TRIGGER log_$event AFTER $event ON $table BEGIN INSERT INTO write_log VALUES (1); END")
    }

    private fun logged(): Int = fixture.db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM write_log").use {
        it.moveToFirst()
        it.getInt(0)
    }

    /** Dois toques antes de a tela recompor: o segundo ainda encontra o botão. */
    private fun twiceBeforeRecomposition(tap: () -> Unit) {
        composeRule.mainClock.autoAdvance = false
        try {
            tap()
            tap()
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    /** O "Finalizar" da barra superior é o último: o do fim da lista só existe quando há espaço para ele. */
    private fun clickTopFinish() {
        val nodes = composeRule.onAllNodesWithText("Finalizar")
        nodes[nodes.fetchSemanticsNodes().size - 1].performClick()
    }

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
        onFinishingChange: (Boolean) -> Unit = {},
        registryOwner: ActivityResultRegistryOwner? = null,
    ) {
        composeRule.setContent {
            val content: @androidx.compose.runtime.Composable () -> Unit = {
                OrganizerTheme(ThemeMode.LIGHT) {
                    androidx.compose.runtime.key(screenKey) {
                    SessionScreen(
                        sessionId = sessionId,
                        container = fixture.container,
                        openDiscard = openDiscard,
                        onBack = onBack,
                        onFinished = onFinished,
                        onDiscard = onDiscard,
                        onAddExercise = {},
                        onSwapExercise = {},
                        onFinishingChange = onFinishingChange,
                    )
                    }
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

        // Reabre a tela: quem escolheu continuar não é perguntado de novo.
        composeRule.runOnIdle { screenKey++ }
        composeRule.waitForText("Supino")
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("Este treino está parado desde as 19:40").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun finish_afterMissingLoadError_isNotBlocked() {
        val id = empty()
        showSession(id)
        composeRule.onAllNodesWithText("Confirmar série")[0].performClick()
        composeRule.waitForText("Informe a carga")

        clickTopFinish()

        composeRule.waitForText("Nada foi confirmado. Descartar este treino?")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun finish_afterMissingLoadError_withConfirmedSet_countsPending() {
        val id = empty()
        runBlocking {
            val sets = fixture.session(id).exercises[0].sets
            fixture.container.sessions.updateValues(sets[2].id, SetValues(loadGrams = 40_000, reps = 10))
            fixture.container.sessions.confirm(sets[2].id)
        }
        showSession(id)
        composeRule.onAllNodesWithText("Confirmar série")[0].performClick()
        composeRule.waitForText("Informe a carga")

        clickTopFinish()

        composeRule.waitForText("2 séries sem confirmar")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun discard_afterMissingLoadError_works() {
        val id = empty()
        var discarded = false
        showSession(id, onDiscard = { discarded = true })
        composeRule.onAllNodesWithText("Confirmar série")[0].performClick()
        composeRule.waitForText("Informe a carga")
        clickTopFinish()
        composeRule.waitForText("Nada foi confirmado. Descartar este treino?")

        composeRule.onNode(hasText("Descartar") and hasAnyAncestor(isDialog())).performClick()

        composeRule.waitUntilIdle { discarded && runBlocking { fixture.container.sessions.observeSession(id).first() == null } }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun finish_rotatingDuringTheWrite_doesNotReleaseTheFinishingHold() {
        val id = prefilled()
        runBlocking { fixture.session(id).exercises[0].sets.forEach { fixture.container.sessions.confirm(it.id) } }
        val calls = mutableListOf<Boolean>()
        showSession(id, onFinishingChange = { calls += it })
        val release = holdDb()
        composeRule.onAllNodesWithText("Finalizar")[1].performClick()
        composeRule.waitForIdle()
        assertEquals(true, calls.last())

        composeRule.activityRule.scenario.recreate()

        // A tela antiga saiu por rotação: o passe continua preso até o resumo.
        assertEquals(true, calls.last())
        release()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun finish_retry_tellsTheHostTheWorkoutIsFinishingBeforeAnyRecomposition() {
        val id = prefilled()
        runBlocking { fixture.session(id).exercises[0].sets.forEach { fixture.container.sessions.confirm(it.id) } }
        val calls = mutableListOf<Boolean>()
        showSession(id, onFinishingChange = { calls += it })
        val sql = fixture.db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER fail_session_finish BEFORE UPDATE ON workout_sessions BEGIN SELECT RAISE(ABORT, 'err'); END")
        composeRule.onAllNodesWithText("Finalizar")[1].performClick()
        composeRule.waitForText("Tentar de novo")
        sql.execSQL("DROP TRIGGER fail_session_finish")
        composeRule.waitForIdle()
        assertEquals(false, calls.last())

        // Sem quadros entre o toque e a leitura: só o próprio clique pode ter avisado o host.
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Tentar de novo").performClick()

        assertEquals(true, calls.last())
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun finish_retry_goesToTheSummaryOnce_andNeverGoesBack() {
        val id = prefilled()
        runBlocking { fixture.session(id).exercises[0].sets.forEach { fixture.container.sessions.confirm(it.id) } }
        var finished = 0
        var backCalls = 0
        showSession(id, onBack = { backCalls++ }, onFinished = { _, _ -> finished++ })
        val sql = fixture.db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER fail_session_finish BEFORE UPDATE ON workout_sessions BEGIN SELECT RAISE(ABORT, 'err'); END")
        composeRule.onAllNodesWithText("Finalizar")[1].performClick()
        composeRule.waitForText("Tentar de novo")
        sql.execSQL("DROP TRIGGER fail_session_finish")

        composeRule.onNodeWithText("Tentar de novo").performClick()

        composeRule.waitUntilIdle { finished == 1 }
        composeRule.waitForIdle()
        assertEquals(1, finished)
        assertEquals(0, backCalls)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun finish_doubleTap_finishesOnce() {
        val id = prefilled()
        runBlocking { fixture.session(id).exercises[0].sets.forEach { fixture.container.sessions.confirm(it.id) } }
        var finished = 0
        showSession(id, onFinished = { _, _ -> finished++ })
        logWrites("workout_sessions", "UPDATE")
        val release = holdDb()

        twiceBeforeRecomposition { composeRule.onAllNodesWithText("Finalizar")[1].performClick() }
        release()

        composeRule.waitUntilIdle { finished >= 1 }
        composeRule.waitForIdle()
        assertEquals(1, finished)
        assertEquals(1, logged())
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun discard_doubleTap_discardsOnce() {
        val id = prefilled()
        var discarded = 0
        runBlocking { fixture.container.sessions.confirm(fixture.session(id).exercises[0].sets[0].id) }
        showSession(id, openDiscard = true, onDiscard = { discarded++ })
        composeRule.waitForText("Descartar este treino?")
        logWrites("workout_sessions", "DELETE")
        val release = holdDb()

        twiceBeforeRecomposition {
            composeRule.onNode(hasText("Descartar") and hasAnyAncestor(isDialog())).performClick()
        }
        release()

        composeRule.waitUntilIdle { discarded >= 1 }
        composeRule.waitForIdle()
        assertEquals(1, discarded)
        assertEquals(1, logged())
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun confirmAll_doubleTap_finishesOnce() {
        val id = empty()
        runBlocking {
            val sets = fixture.session(id).exercises[0].sets
            fixture.container.sessions.updateValues(sets[2].id, SetValues(loadGrams = 40_000, reps = 10))
            fixture.container.sessions.confirm(sets[2].id)
        }
        var results = mutableListOf<Pair<Long, Int>>()
        showSession(id, onFinished = { sid, skipped -> results += sid to skipped })
        clickTopFinish()
        composeRule.waitForText("2 séries sem confirmar")
        logWrites("workout_sessions", "UPDATE")
        val release = holdDb()

        twiceBeforeRecomposition { composeRule.onNodeWithText("Confirmar todas").performClick() }
        release()

        composeRule.waitUntilIdle { results.isNotEmpty() }
        composeRule.waitForIdle()
        assertEquals(listOf(id to 2), results)
        assertEquals(1, logged())
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun back_afterAFailedDiscard_cancelsTheDiscard() {
        val id = prefilled()
        runBlocking { fixture.container.sessions.confirm(fixture.session(id).exercises[0].sets[0].id) }
        showSession(id, openDiscard = true)
        composeRule.waitForText("Descartar este treino?")
        sql("CREATE TRIGGER fail_discard BEFORE DELETE ON workout_sessions BEGIN SELECT RAISE(ABORT, 'x'); END")
        composeRule.onNode(hasText("Descartar") and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitForText("Tentar de novo")
        sql("DROP TRIGGER fail_discard")

        composeRule.onNodeWithContentDescription("Voltar").performClick()

        // Quem saiu da tela não vê o aviso de volta com um "Tentar de novo" que descartaria o treino.
        composeRule.waitUntilIdle { composeRule.onAllNodesWithText("Tentar de novo").fetchSemanticsNodes().isEmpty() }
        assertTrue(runBlocking { fixture.container.sessions.observeSession(id).first() != null })
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun finish_withInvalidValueOnAnOpenSetOffScreen_scrollsToItAndFocusesIt() {
        val names = listOf("Supino") + (2..8).map { "Exercício $it" }
        val id = runBlocking { fixture.start(*names.map { fixture.own(it) }.toLongArray()) }
        showSession(id)
        composeRule.waitForText(names.first())
        composeRule.onNodeWithTag("session-load").performTextInput("2000")
        composeRule.onNode(hasScrollAction()).performScrollToIndex(names.size - 1)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("session-load").assertIsNotDisplayed()

        clickTopFinish()

        composeRule.waitForText("A carga vai até 1.000 kg")
        composeRule.onNodeWithTag("session-load").assertIsDisplayed().assertIsFocused()
        assertNull(runBlocking { fixture.session(id).endedAt })
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun staleFinish_withInvalidValue_closesTheDialogAndShowsTheSetWithTheError() {
        fixture.now = Instant.parse("2026-12-24T19:00:00-03:00")
        val id = prefilled()
        fixture.now = Instant.parse("2026-12-24T19:40:00-03:00")
        runBlocking { fixture.container.sessions.confirm(fixture.session(id).exercises[0].sets[0].id) }
        showSession(id)
        composeRule.onNodeWithTag("session-load").performTextInput("2000")
        fixture.now = Instant.parse("2026-12-25T00:10:00-03:00")
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForText("Este treino está parado desde as 19:40")

        composeRule.onNodeWithText("Finalizar com esse horário").performClick()

        composeRule.waitForText("A carga vai até 1.000 kg")
        composeRule.onAllNodesWithText("Finalizar com esse horário").assertCountEquals(0)
        assertNull(runBlocking { fixture.session(id).endedAt })
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun navigation_whenTheGuardRefuses_isRetriedOnResume() {
        val id = prefilled()
        runBlocking { fixture.session(id).exercises[0].sets.forEach { fixture.container.sessions.confirm(it.id) } }
        var finished = 0
        showSession(id, onFinished = { _, _ -> finished++ })
        composeRule.onAllNodesWithText("Finalizar")[1].performClick()
        composeRule.waitUntilIdle { finished == 1 }

        // A navegação foi recusada pelo AppNav (não saiu da tela): ao voltar ao primeiro plano, tenta de novo.
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        composeRule.waitUntilIdle { finished == 2 }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun openDiscard_withStaleSession_showsOnlyTheDiscardDialog() {
        fixture.now = Instant.parse("2026-12-24T19:40:00-03:00")
        val id = prefilled()
        runBlocking { fixture.container.sessions.confirm(fixture.session(id).exercises[0].sets[0].id) }
        fixture.now = Instant.parse("2026-12-25T00:10:00-03:00")

        showSession(id, openDiscard = true)

        composeRule.waitForText("Descartar este treino?")
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("Este treino está parado desde as 19:40").fetchSemanticsNodes().size)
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
                            onFinished = { _, _ -> },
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

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun staleDiscard_failure_survivesRotation() {
        fixture.now = Instant.parse("2026-12-24T19:40:00-03:00")
        val id = prefilled()
        fixture.now = Instant.parse("2026-12-25T00:10:00-03:00")
        showSession(id)
        composeRule.waitForText("Este treino está parado desde as 19:40")
        sql("CREATE TRIGGER fail_discard BEFORE DELETE ON workout_sessions BEGIN SELECT RAISE(ABORT, 'x'); END")

        composeRule.onNodeWithText("Descartar").performClick()
        composeRule.waitForText("Tentar de novo")
        sql("DROP TRIGGER fail_discard")

        composeRule.runOnIdle { screenKey++ }
        composeRule.waitForText("Este treino está parado desde as 19:40")
        val dialogRetry = composeRule.onNode(hasText("Tentar de novo") and hasAnyAncestor(isDialog()))
        dialogRetry.assertIsDisplayed()
        dialogRetry.performClick()
        composeRule.waitUntilIdle { runBlocking { fixture.container.sessions.observeSession(id).first() == null } }
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w640dp-h360dp-xhdpi")
    fun finishDialogs_atFont2AndLandscape_everyButtonIsReachable() {
        var prompt by mutableStateOf<FinishPrompt?>(FinishPrompt.PendingSets(2))
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(base.density, 2f)) {
                OrganizerTheme(ThemeMode.LIGHT) {
                    FinishDialogs(
                        prompt = prompt,
                        busy = false,
                        onFinishWithout = {},
                        onConfirmAll = {},
                        onDiscard = {},
                        onDismiss = {},
                    )
                }
            }
        }

        for (text in listOf("Finalizar sem elas", "Confirmar todas", "Voltar")) {
            composeRule.onNode(hasText(text) and hasAnyAncestor(isDialog()))
                .performScrollTo()
                .assertIsDisplayed()
        }

        for (nothingConfirmed in listOf(false, true)) {
            prompt = FinishPrompt.Discard(nothingConfirmed)
            composeRule.waitForIdle()
            for (text in listOf("Descartar", "Voltar")) {
                composeRule.onNode(hasText(text) and hasAnyAncestor(isDialog()))
                    .performScrollTo()
                    .assertIsDisplayed()
            }
        }
    }
}
