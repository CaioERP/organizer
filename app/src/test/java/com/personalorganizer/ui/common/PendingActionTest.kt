package com.personalorganizer.ui.common

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PendingActionTest {

    @Test
    fun commitsAfterDelay() = runTest {
        val queue = PendingActionQueue(this, delayMs = 5_000)
        val committed = mutableListOf<String>()

        queue.submit("a") { committed += "a" }
        runCurrent()
        assertEquals(setOf("a"), queue.hidden.value)

        advanceTimeBy(4_999)
        assertTrue(committed.isEmpty())
        assertEquals(setOf("a"), queue.hidden.value)

        advanceTimeBy(2)
        runCurrent()
        assertEquals(listOf("a"), committed)
        assertTrue(queue.hidden.value.isEmpty())
    }

    @Test
    fun submitWithItsOwnWindow_waitsThatWindowPlusTheGrace() = runTest {
        val queue = PendingActionQueue(this, graceMs = 500)
        val committed = mutableListOf<String>()

        queue.submit("a", windowMs = 30_000) { committed += "a" }
        advanceTimeBy(30_499)
        assertTrue(committed.isEmpty())

        advanceTimeBy(2)
        assertEquals(listOf("a"), committed)
    }

    /** Sem prazo (leitor de tela em Android antigo), somar a folga não pode estourar para negativo. */
    @Test
    fun unlimitedWindow_isNeverWrittenByTheTimer() = runTest {
        val queue = PendingActionQueue(this, graceMs = 500)
        val committed = mutableListOf<String>()

        queue.submit("a", windowMs = Long.MAX_VALUE) { committed += "a" }
        advanceTimeBy(3_600_000)
        assertTrue(committed.isEmpty())

        queue.flush()
        assertEquals(listOf("a"), committed)
    }

    @Test
    fun undoCancels() = runTest {
        val queue = PendingActionQueue(this, delayMs = 5_000)
        val committed = mutableListOf<String>()

        queue.submit("a") { committed += "a" }
        assertTrue(queue.undo())
        assertTrue(queue.hidden.value.isEmpty())

        advanceTimeBy(10_000)
        runCurrent()
        assertTrue(committed.isEmpty())
        assertFalse("nada pendente para desfazer", queue.undo())
    }

    @Test
    fun secondSubmitFlushesFirst() = runTest {
        val queue = PendingActionQueue(this, delayMs = 5_000)
        val committed = mutableListOf<String>()

        queue.submit("a") { committed += "a" }
        queue.submit("b") { committed += "b" }
        // a é gravado na hora, sem esperar os 5 s.
        assertEquals(listOf("a"), committed)
        assertEquals(setOf("b"), queue.hidden.value)

        // O Desfazer vale só para o último.
        assertTrue(queue.undo())
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(listOf("a"), committed)
        assertTrue(queue.hidden.value.isEmpty())
    }

    @Test
    fun sameKeyTwice_commitsOnlyTheFirstAction() = runTest {
        val queue = PendingActionQueue(this, delayMs = 5_000)
        val committed = mutableListOf<String>()

        queue.submit("a") { committed += "primeira" }
        queue.submit("a") { committed += "segunda" }
        runCurrent()

        // A segunda chamada com a mesma chave é ignorada: nada é gravado na hora.
        assertTrue(committed.isEmpty())
        assertEquals(setOf("a"), queue.hidden.value)

        advanceTimeBy(5_001)
        runCurrent()
        assertEquals(listOf("primeira"), committed)
        assertTrue(queue.hidden.value.isEmpty())
    }

    @Test
    fun sameKeyTwice_undoCancelsEverythingEvenAfterTheDeadline() = runTest {
        val queue = PendingActionQueue(this, delayMs = 5_000)
        val committed = mutableListOf<String>()

        queue.submit("a") { committed += "primeira" }
        queue.submit("a") { committed += "segunda" }
        assertTrue(queue.undo())
        assertFalse(queue.undo())
        assertTrue(queue.hidden.value.isEmpty())

        advanceTimeBy(60_000)
        runCurrent()
        assertTrue(committed.isEmpty())
    }

    @Test
    fun sameKeyWhileTheActionIsBeingWritten_isIgnored() = runTest {
        val queue = PendingActionQueue(this, delayMs = 5_000)
        val committed = mutableListOf<String>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()

        queue.submit("a") {
            release.await()
            committed += "primeira"
        }
        // b força a gravação imediata de a, que fica suspensa em release.
        queue.submit("b") { committed += "b" }
        assertEquals(setOf("a", "b"), queue.hidden.value)

        queue.submit("a") { committed += "segunda" }
        release.complete(Unit)
        advanceTimeBy(60_000)
        runCurrent()

        assertEquals(listOf("b", "primeira"), committed.sorted())
        assertTrue(queue.hidden.value.isEmpty())
    }

    @Test
    fun keyIsAcceptedAgainAfterCommitOrUndo() = runTest {
        val queue = PendingActionQueue(this, delayMs = 5_000)
        val committed = mutableListOf<String>()

        queue.submit("a") { committed += "a1" }
        advanceTimeBy(5_001)
        runCurrent()
        queue.submit("a") { committed += "a2" }
        assertTrue(queue.undo())
        queue.submit("a") { committed += "a3" }
        queue.flush()

        assertEquals(listOf("a1", "a3"), committed)
        assertTrue(queue.hidden.value.isEmpty())
    }

    @Test
    fun flushCommitsNow() = runTest {
        val queue = PendingActionQueue(this, delayMs = 5_000)
        val committed = mutableListOf<String>()

        queue.submit("a") { committed += "a" }
        queue.flush()
        assertEquals(listOf("a"), committed)
        assertTrue(queue.hidden.value.isEmpty())

        // O temporizador antigo não grava uma segunda vez.
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(listOf("a"), committed)
    }

    @Test
    fun failingCommit_isReportedAndDoesNotBreakTheQueue() = runTest {
        val errors = mutableListOf<Throwable>()
        val queue = PendingActionQueue(this, delayMs = 5_000, onError = { errors += it })
        val committed = mutableListOf<String>()

        queue.submit("a") { error("disco cheio") }
        advanceTimeBy(5_001)
        runCurrent()

        assertEquals(listOf("disco cheio"), errors.map { it.message })
        assertTrue(queue.hidden.value.isEmpty())

        // A fila segue funcionando, também pelo flush.
        queue.submit("b") { throw java.io.IOException("falhou") }
        queue.flush()
        assertEquals(2, errors.size)
        queue.submit("c") { committed += "c" }
        queue.flush()
        assertEquals(listOf("c"), committed)
    }

    @Test
    fun cancelledCommit_isNotSwallowed() = runTest {
        val errors = mutableListOf<Throwable>()
        val queue = PendingActionQueue(this, delayMs = 5_000, onError = { errors += it })

        queue.submit("a") { throw kotlinx.coroutines.CancellationException("cancelado") }
        val failure = runCatching { queue.flush() }.exceptionOrNull()

        assertTrue(failure is kotlinx.coroutines.CancellationException)
        assertTrue(errors.isEmpty())
        assertTrue(queue.hidden.value.isEmpty())
    }
}
