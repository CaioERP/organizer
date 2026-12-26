package com.personalorganizer.core.workout

/** Anota o que o timer pediu ao Android. */
class FakeRestTimerPlatform : RestTimerPlatform {
    var backup: TimerRun? = null
        private set
    var shown: TimerRun? = null
        private set
    val alerts = mutableListOf<Pair<TimerRun, Boolean>>()

    override fun scheduleBackup(run: TimerRun) {
        backup = run
    }

    override fun cancelBackup() {
        backup = null
    }

    override fun showRunning(run: TimerRun) {
        shown = run
    }

    override fun hide() {
        shown = null
    }

    override fun alert(run: TimerRun, fromBackup: Boolean) {
        alerts += run to fromBackup
    }
}
