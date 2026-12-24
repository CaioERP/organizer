package com.personalorganizer.feature.update

import com.personalorganizer.data.backup.BackupTooLargeException
import com.personalorganizer.data.backup.SafetyBackup
import com.personalorganizer.data.reset.DataResetter
import com.personalorganizer.data.reset.ResetMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ResetControllerTest {
    private val job = Job()
    private val scope = CoroutineScope(job + UnconfinedTestDispatcher())

    @After
    fun tearDown() {
        job.cancel()
    }

    private fun controller(
        events: MutableList<String>,
        backupOk: Boolean = true,
        reset: suspend (ResetMode) -> Unit = { events += "reset:$it" },
    ) = ResetController(
        scope = scope,
        safetyBackup = SafetyBackup {
            events += "backup"
            backupOk
        },
        dataReset = DataResetter { reset(it) },
        restart = { events += "restart" },
    )

    @Test
    fun success_runsBackupThenResetThenRestart_andStaysRunning() {
        val events = mutableListOf<String>()
        val c = controller(events)

        assertTrue(c.start(ResetMode.EVERYTHING))

        assertEquals(listOf("backup", "reset:EVERYTHING", "restart"), events)
        assertTrue(c.state.value.running)
        assertNull(c.state.value.failure)
    }

    @Test
    fun twoCallsInARow_triggerASingleReset() {
        val events = mutableListOf<String>()
        val gate = CompletableDeferred<Unit>()
        val c = controller(events, reset = {
            events += "reset:$it"
            gate.await()
        })

        assertTrue(c.start(ResetMode.RECORDS))
        assertFalse(c.start(ResetMode.EVERYTHING))
        gate.complete(Unit)

        assertEquals(listOf("backup", "reset:RECORDS", "restart"), events)
    }

    @Test
    fun backupFailure_doesNotResetNorRestart_andReleasesRunning() {
        val events = mutableListOf<String>()
        val c = controller(events, backupOk = false)

        c.start(ResetMode.EVERYTHING)

        assertEquals(listOf("backup"), events)
        assertFalse(c.state.value.running)
        assertEquals(ResetFailure.BACKUP, c.state.value.failure)
    }

    @Test
    fun backupTooLarge_reportsTheReason_withoutResetting() {
        val events = mutableListOf<String>()
        val c = ResetController(
            scope = scope,
            safetyBackup = SafetyBackup { throw BackupTooLargeException(10) },
            dataReset = DataResetter { events += "reset" },
            restart = { events += "restart" },
        )

        c.start(ResetMode.RECORDS)

        assertEquals(emptyList<String>(), events)
        assertFalse(c.state.value.running)
        assertEquals(ResetFailure.BACKUP_TOO_LARGE, c.state.value.failure)
    }

    @Test
    fun resetFailure_doesNotRestart_andAllowsRetryClearingTheError() {
        val events = mutableListOf<String>()
        var fail = true
        val c = controller(events, reset = {
            events += "reset:$it"
            if (fail) throw IllegalStateException("boom")
        })

        c.start(ResetMode.RECORDS)
        assertFalse(c.state.value.running)
        assertEquals(ResetFailure.RESET, c.state.value.failure)
        assertFalse(events.contains("restart"))

        fail = false
        assertTrue(c.start(ResetMode.RECORDS))
        assertNull(c.state.value.failure)
        assertTrue(events.contains("restart"))
    }

    @Test
    fun runsOnTheGivenScope_notOnTheCaller() {
        // Cancelar o escopo de quem chamou (a composição) não afeta: o escopo é o do controlador.
        val callerJob = Job()
        val events = mutableListOf<String>()
        val c = controller(events)
        callerJob.cancel()
        c.start(ResetMode.RECORDS)
        assertEquals(listOf("backup", "reset:RECORDS", "restart"), events)
    }
}
