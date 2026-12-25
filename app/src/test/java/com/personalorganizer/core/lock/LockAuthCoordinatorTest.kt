package com.personalorganizer.core.lock

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LockAuthCoordinatorTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private class Fixture(
        val prefs: LockPreferences,
        val appLock: AppLockController,
        val coordinator: LockAuthCoordinator,
    ) {
        val launched = mutableListOf<LockAuthCoordinator.Purpose>()

        fun attach(): (LockAuthCoordinator.Purpose) -> Unit {
            val launcher: (LockAuthCoordinator.Purpose) -> Unit = { launched += it }
            coordinator.attach(launcher)
            return launcher
        }
    }

    /** Espera (em tempo real) a gravação do DataStore, que roda fora do relógio virtual do teste. */
    private suspend fun LockPreferences.awaitEnabled(): Boolean = withContext(Dispatchers.Default) {
        withTimeoutOrNull(2_000) { enabled.first { it } } ?: false
    }

    private fun kotlinx.coroutines.test.TestScope.fixture(): Fixture {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.newFolder(), "settings.preferences_pb") },
        )
        val prefs = LockPreferences(dataStore)
        val appLock = AppLockController(elapsedRealtime = { 0L })
        return Fixture(prefs, appLock, LockAuthCoordinator(appLock, prefs, backgroundScope))
    }

    @Test
    fun enableSurvivesActivityRecreation() = runTest {
        val f = fixture()
        val first = f.attach()
        assertTrue(f.coordinator.request(LockAuthCoordinator.Purpose.Enable))
        assertEquals(listOf(LockAuthCoordinator.Purpose.Enable), f.launched)

        // A Activity gira: sai a antiga, entra a nova; o prompt ainda está aberto.
        f.coordinator.detach(first)
        f.attach()
        // O resultado chega pela Activity nova, que registrou o prompt no onCreate.
        f.coordinator.onSuccess()
        advanceUntilIdle()

        assertTrue(f.prefs.awaitEnabled())
    }

    @Test
    fun enablePersistsEvenWithoutAnyActivityAttached() = runTest {
        val f = fixture()
        val launcher = f.attach()
        f.coordinator.request(LockAuthCoordinator.Purpose.Enable)
        f.coordinator.detach(launcher)

        f.coordinator.onSuccess()
        advanceUntilIdle()

        assertTrue(f.prefs.awaitEnabled())
    }

    @Test
    fun cancelDoesNotEnable() = runTest {
        val f = fixture()
        f.attach()
        f.coordinator.request(LockAuthCoordinator.Purpose.Enable)
        f.coordinator.onCancel()
        advanceUntilIdle()

        assertFalse(f.prefs.enabled.first())
        assertFalse(f.coordinator.inFlight)
    }

    @Test
    fun unlockSuccessUnlocksTheApp() = runTest {
        val f = fixture()
        f.attach()
        f.appLock.onEnabledLoaded(true)
        assertTrue(f.appLock.locked.value)

        f.coordinator.request(LockAuthCoordinator.Purpose.Unlock)
        f.coordinator.onSuccess()

        assertFalse(f.appLock.locked.value)
        assertFalse(f.prefs.enabled.first())
    }

    @Test
    fun secondRequestWhilePromptIsOpenIsIgnored() = runTest {
        val f = fixture()
        f.attach()
        assertTrue(f.coordinator.request(LockAuthCoordinator.Purpose.Unlock))
        assertFalse(f.coordinator.request(LockAuthCoordinator.Purpose.Unlock))
        assertEquals(1, f.launched.size)
    }

    @Test
    fun requestWithoutAttachedActivityDoesNothing() = runTest {
        val f = fixture()
        assertFalse(f.coordinator.request(LockAuthCoordinator.Purpose.Enable))
        assertFalse(f.coordinator.inFlight)
    }

    @Test
    fun staleDetachDoesNotRemoveTheNewLauncher() = runTest {
        val f = fixture()
        val old = f.attach()
        f.attach()
        f.coordinator.detach(old)

        assertTrue(f.coordinator.request(LockAuthCoordinator.Purpose.Enable))
    }

    @Test
    fun resultWithNothingPendingIsIgnored() = runTest {
        val f = fixture()
        f.attach()
        f.appLock.onEnabledLoaded(true)

        f.coordinator.onSuccess()
        advanceUntilIdle()

        assertTrue(f.appLock.locked.value)
        assertFalse(f.prefs.enabled.first())
        assertNull(f.coordinator.pendingPurpose)
    }

    @Test
    fun discardWorkoutSuccessUnlocksAndSetsPendingDiscardAcrossRecreation() = runTest {
        val f = fixture()
        val first = f.attach()
        f.appLock.onEnabledLoaded(true)
        assertTrue(f.appLock.locked.value)

        assertTrue(f.coordinator.request(LockAuthCoordinator.Purpose.DiscardWorkout))
        f.coordinator.detach(first)
        f.attach()
        f.coordinator.onSuccess()

        assertFalse(f.appLock.locked.value)
        assertTrue(f.coordinator.pendingDiscardWorkout.value)
        f.coordinator.consumeDiscardWorkout()
        assertFalse(f.coordinator.pendingDiscardWorkout.value)
    }

    @Test
    fun discardWorkoutKeepsTheWorkoutIdUntilConsumed_andCancelForgetsIt() = runTest {
        val f = fixture()
        val first = f.attach()
        f.appLock.onEnabledLoaded(true)

        assertTrue(f.coordinator.request(LockAuthCoordinator.Purpose.DiscardWorkout, sessionId = 42L))
        f.coordinator.detach(first)
        f.attach()
        f.coordinator.onSuccess()
        assertEquals(42L, f.coordinator.discardSessionId)
        f.coordinator.consumeDiscardWorkout()
        assertNull(f.coordinator.discardSessionId)

        assertTrue(f.coordinator.request(LockAuthCoordinator.Purpose.DiscardWorkout, sessionId = 43L))
        f.coordinator.onCancel()
        assertNull(f.coordinator.discardSessionId)
    }

    @Test
    fun discardWorkoutCancelKeepsLockedWithoutPendingDiscard() = runTest {
        val f = fixture()
        f.attach()
        f.appLock.onEnabledLoaded(true)

        assertTrue(f.coordinator.request(LockAuthCoordinator.Purpose.DiscardWorkout))
        f.coordinator.onCancel()

        assertTrue(f.appLock.locked.value)
        assertFalse(f.coordinator.pendingDiscardWorkout.value)
        assertFalse(f.coordinator.inFlight)
    }
}
