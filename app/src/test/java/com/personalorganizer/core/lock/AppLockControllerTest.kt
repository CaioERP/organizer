package com.personalorganizer.core.lock

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppLockControllerTest {
    private var now = 0L
    private val controller = AppLockController(elapsedRealtime = { now })

    @Test
    fun startsUnlockedUntilPreferenceLoads() {
        assertFalse(controller.locked.value)
    }

    @Test
    fun loadingEnabledLocks() {
        controller.onEnabledLoaded(true)
        assertTrue(controller.locked.value)
    }

    @Test
    fun unlockOpens() {
        controller.onEnabledLoaded(true)
        controller.unlock()
        assertFalse(controller.locked.value)
    }

    @Test
    fun enabledReloadedWhileUnlockedDoesNotRelock() {
        controller.onEnabledLoaded(true)
        controller.unlock()
        controller.onEnabledLoaded(true)
        assertFalse(controller.locked.value)
    }

    @Test
    fun stayingAwayLessThanTimeoutKeepsUnlocked() {
        controller.onEnabledLoaded(true)
        controller.unlock()
        now = 0
        controller.onStop()
        now = 59_999
        controller.onStart()
        assertFalse(controller.locked.value)
    }

    @Test
    fun stayingAwayForTimeoutLocks() {
        controller.onEnabledLoaded(true)
        controller.unlock()
        now = 0
        controller.onStop()
        now = 60_000
        controller.onStart()
        assertTrue(controller.locked.value)
    }

    @Test
    fun unlockForgetsEarlierStop() {
        controller.onEnabledLoaded(true)
        now = 0
        controller.onStop()
        controller.unlock()
        now = 120_000
        controller.onStart()
        assertFalse(controller.locked.value)
    }

    @Test
    fun readyOnlyAfterPreferenceLoaded() {
        assertFalse(controller.ready.value)
        controller.onEnabledLoaded(false)
        assertTrue(controller.ready.value)
    }

    @Test
    fun disablingUnlocks() {
        controller.onEnabledLoaded(true)
        controller.onEnabledLoaded(false)
        assertFalse(controller.locked.value)
    }

    @Test
    fun disabledNeverLocks() {
        controller.onEnabledLoaded(false)
        now = 0
        controller.onStop()
        now = 600_000
        controller.onStart()
        assertFalse(controller.locked.value)
    }

    @Test
    fun startWithoutStopDoesNotLock() {
        controller.onEnabledLoaded(true)
        controller.unlock()
        now = 600_000
        controller.onStart()
        assertFalse(controller.locked.value)
    }
}
