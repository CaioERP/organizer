package com.personalorganizer.core.lock

import org.junit.Test
import kotlin.test.assertEquals

class LockGateTest {
    @Test
    fun lockOffOpens() {
        assertEquals(LockGate.Open, lockGate(enabled = false, availability = LockAvailability.Available))
    }

    @Test
    fun lockOnWithDeviceLockAsksForAuthentication() {
        assertEquals(LockGate.Authenticate, lockGate(enabled = true, availability = LockAvailability.Available))
    }

    @Test
    fun lockOnWithoutDeviceLockOpensLikeMainActivity() {
        assertEquals(LockGate.Open, lockGate(enabled = true, availability = LockAvailability.NoDeviceLock))
        assertEquals(LockGate.Open, lockGate(enabled = true, availability = LockAvailability.Unsupported))
    }
}
