package com.personalorganizer.core.workout

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RestTimerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var elapsed = 1_000_000L
    private var wallClock = 1_700_000_000_000L
    private var boot = 7
    private val platform = FakeRestTimerPlatform()
    private var onScreen = true

    private fun timer(platform: RestTimerPlatform = this.platform) =
        RestTimer(RestTimerStore(folder.root), platform, { elapsed }, { boot }, { onScreen })

    private fun RestTimer.run(): TimerRun = assertIs<TimerState.Running>(state.value).run

    @Test
    fun start_schedulesBackupAndShows() {
        val timer = timer()

        timer.start(TimerKind.REST, sessionId = 3, setId = 9, seconds = 90)

        val run = timer.run()
        assertEquals(TimerKind.REST, run.kind)
        assertEquals(3, run.sessionId)
        assertEquals(9, run.setId)
        assertEquals(90, run.totalSeconds)
        assertEquals(elapsed, run.startedAtElapsed)
        assertEquals(elapsed + 90_000, run.endsAtElapsed)
        assertEquals(boot, run.bootCount)
        assertEquals(run, platform.backup)
        assertEquals(run, platform.shown)
        assertEquals(90_000, timer.remainingMs(run))
    }

    @Test
    fun start_whenTheFileCannotBeWritten_theTimerStillRunsToTheEnd() {
        // Um diretório não vazio no lugar do arquivo: a troca do arquivo falha com IOException.
        val blocker = java.io.File(folder.root, "rest_timer")
        blocker.mkdirs()
        java.io.File(blocker, "x").writeText("x")
        val timer = timer()

        timer.start(TimerKind.REST, sessionId = 3, setId = 9, seconds = 90)

        val run = timer.run()
        assertEquals(run, platform.backup)
        elapsed += 90_000
        assertTrue(timer.finishIfDue(run.token, fromBackup = true))
        assertIs<TimerState.Ended>(timer.state.value)
    }

    @Test
    fun startAgain_replacesPreviousToken() {
        val timer = timer()
        timer.start(TimerKind.REST, 3, 9, 90)
        val first = timer.run()

        timer.start(TimerKind.REST, 3, 10, 60)

        val second = timer.run()
        assertNotEquals(first.token, second.token)
        assertEquals(second, platform.backup)
        elapsed += 90_000
        assertFalse(timer.finishIfDue(first.token, fromBackup = true))
        assertEquals(TimerState.Running(second), timer.state.value)
        assertTrue(platform.alerts.isEmpty())
    }

    /** Sem o app na tela o som pode não sair: o fim é tratado como o do alarme reserva. */
    @Test
    fun startedOffScreen_alertsAsBackup() {
        val timer = timer()
        onScreen = false
        timer.start(TimerKind.REST, 3, 9, 90)
        val run = timer.run()
        elapsed += 90_000

        assertTrue(timer.finishIfDue(run.token, fromBackup = false))

        assertEquals(listOf(run to true), platform.alerts)
    }

    @Test
    fun startedOffScreen_survivesExtraTimeAndRecreation() {
        onScreen = false
        timer().start(TimerKind.REST, 3, 9, 90)
        onScreen = true
        val platform = FakeRestTimerPlatform()
        val recreated = timer(platform)
        recreated.addSeconds(15)
        val run = timer(platform).run()
        elapsed += 105_000

        assertTrue(timer(platform).finishIfDue(run.token, fromBackup = false))

        assertEquals(listOf(run to true), platform.alerts)
    }

    /** O serviço morreu com o processo, ainda que a contagem tenha nascido à vista. */
    @Test
    fun restoredAfterProcessDeath_alertsAsBackup() {
        timer().start(TimerKind.REST, 3, 9, 90)
        val platform = FakeRestTimerPlatform()
        val recreated = timer(platform)
        val run = recreated.run()
        elapsed += 90_000

        assertTrue(recreated.finishIfDue(run.token, fromBackup = false))

        assertTrue(platform.alerts.single().second)
    }

    @Test
    fun startedOnScreen_isNormal_evenAfterAnOffScreenOne() {
        val timer = timer()
        onScreen = false
        timer.start(TimerKind.REST, 3, 9, 90)
        onScreen = true
        timer.start(TimerKind.REST, 3, 10, 90)
        onScreen = false
        timer.addSeconds(15)
        val run = timer.run()
        elapsed += 105_000

        assertTrue(timer.finishIfDue(run.token, fromBackup = false))

        assertEquals(listOf(run to false), platform.alerts)
    }

    @Test
    fun ensureVisible_showsOnlyARunningCount() {
        val timer = timer()
        timer.ensureVisible()
        assertNull(platform.shown)

        timer.start(TimerKind.REST, 3, 9, 90)
        val run = timer.run()
        platform.hide()
        platform.cancelBackup()
        elapsed += 10_000

        timer.ensureVisible()

        assertEquals(run, platform.shown)
        assertEquals(TimerState.Running(run), timer.state.value)
        assertNull(platform.backup)

        elapsed += 80_000
        assertTrue(timer.finishIfDue(run.token, fromBackup = false))
        platform.hide()
        timer.ensureVisible()
        assertNull(platform.shown)
    }

    @Test
    fun ensureVisible_afterRestart_bringsTheServiceBack() {
        timer().start(TimerKind.REST, 3, 9, 90)
        val saved = platform.shown
        platform.hide()

        val restored = timer()
        assertNull(platform.shown)
        restored.ensureVisible()

        assertEquals(saved!!.copy(mayBeMuted = true), platform.shown)
    }

    @Test
    fun addSeconds_movesDeadlineAndBackup() {
        val timer = timer()
        timer.start(TimerKind.REST, 3, 9, 90)
        val before = timer.run()

        timer.addSeconds(15)

        val after = timer.run()
        assertEquals(before.token, after.token)
        assertEquals(before.endsAtElapsed + 15_000, after.endsAtElapsed)
        assertEquals(105, after.totalSeconds)
        assertEquals(after, platform.backup)
        assertEquals(after, platform.shown)
        elapsed = before.endsAtElapsed
        assertFalse(timer.finishIfDue(after.token, fromBackup = false))
    }

    @Test
    fun finish_beforeDeadline_isFalse() {
        val timer = timer()
        timer.start(TimerKind.REST, 3, 9, 90)
        elapsed += 89_999

        assertFalse(timer.finishIfDue(timer.run().token, fromBackup = false))

        assertIs<TimerState.Running>(timer.state.value)
        assertTrue(platform.alerts.isEmpty())
    }

    @Test
    fun finish_serviceAndBackup_alertOnce() {
        val timer = timer()
        timer.start(TimerKind.REST, 3, 9, 90)
        val run = timer.run()
        elapsed += 90_000

        assertTrue(timer.finishIfDue(run.token, fromBackup = false))
        assertFalse(timer.finishIfDue(run.token, fromBackup = true))

        assertEquals(listOf(run to false), platform.alerts)
        assertEquals(TimerState.Ended(run), timer.state.value)
        assertNull(platform.backup)
    }

    @Test
    fun finish_oldTokenAfterRestart_isFalse() {
        val timer = timer()
        timer.start(TimerKind.REST, 3, 9, 30)
        val old = timer.run()
        timer.clear()
        timer.start(TimerKind.REST, 3, 10, 90)
        elapsed += 90_000

        assertFalse(timer.finishIfDue(old.token, fromBackup = true))

        assertIs<TimerState.Running>(timer.state.value)
        assertTrue(platform.alerts.isEmpty())
    }

    @Test
    fun clear_cancelsEverythingAndForgetsStore() {
        val timer = timer()
        timer.start(TimerKind.REST, 3, 9, 90)
        val run = timer.run()

        timer.clear()

        assertEquals(TimerState.Idle, timer.state.value)
        assertNull(platform.backup)
        assertNull(platform.shown)
        assertEquals(TimerState.Idle, timer(FakeRestTimerPlatform()).state.value)
        elapsed += 90_000
        assertFalse(timer.finishIfDue(run.token, fromBackup = true))
    }

    @Test
    fun recreated_midRest_keepsDeadline() {
        timer().start(TimerKind.REST, 3, 9, 90)
        val run = assertIs<TimerState.Running>(timer(FakeRestTimerPlatform()).state.value).run
        elapsed += 40_000
        val platform = FakeRestTimerPlatform()

        val recreated = timer(platform)

        assertEquals(TimerState.Running(run), recreated.state.value)
        assertEquals(50_000, recreated.remainingMs(run))
        assertEquals(run, platform.backup)
    }

    @Test
    fun recreated_afterReboot_isIdle() {
        timer().start(TimerKind.REST, 3, 9, 90)
        boot++
        elapsed = 5_000
        val platform = FakeRestTimerPlatform()

        assertEquals(TimerState.Idle, timer(platform).state.value)

        assertNull(platform.backup)
        boot--
        assertEquals(TimerState.Idle, timer(platform).state.value, "o arquivo é apagado")
    }

    @Test
    fun recreated_expiredTwoMinutesAgo_isEndedWithoutAlert() {
        timer().start(TimerKind.REST, 3, 9, 90)
        elapsed += 90_000 + 120_000
        val platform = FakeRestTimerPlatform()

        val recreated = timer(platform)

        assertEquals(9, assertIs<TimerState.Ended>(recreated.state.value).run.setId)
        assertTrue(platform.alerts.isEmpty())
        assertNull(platform.backup)
    }

    @Test
    fun recreated_expiredLongAgo_isIdle() {
        timer().start(TimerKind.REST, 3, 9, 90)
        elapsed += 90_000 + 30 * 60_000 + 1

        assertEquals(TimerState.Idle, timer(FakeRestTimerPlatform()).state.value)
    }

    /** O alarme reserva que sobe o processo morto encontra o prazo já vencido e ainda tem de avisar, uma vez. */
    @Test
    fun recreated_byBackupAlarm_stillAlertsOnce() {
        timer().start(TimerKind.REST, 3, 9, 90)
        elapsed += 90_010
        val platform = FakeRestTimerPlatform()
        val recreated = timer(platform)
        val run = assertIs<TimerState.Ended>(recreated.state.value).run

        assertTrue(recreated.finishIfDue(run.token, fromBackup = true))
        assertFalse(recreated.finishIfDue(run.token, fromBackup = true))
        assertFalse(timer(platform).finishIfDue(run.token, fromBackup = true))

        assertEquals(listOf(run to true), platform.alerts)
    }

    @Test
    fun wallClockChange_doesNotMoveDeadline() {
        val timer = timer()
        timer.start(TimerKind.REST, 3, 9, 90)
        val run = timer.run()

        wallClock += 3_600_000
        elapsed += 30_000

        assertEquals(60_000, timer.remainingMs(run))
        assertFalse(timer.finishIfDue(run.token, fromBackup = false))
    }
}
