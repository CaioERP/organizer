package com.personalorganizer.core.lock

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LockPreferencesTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaultsToDisabled() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.newFolder(), "settings.preferences_pb") },
        )
        assertFalse(LockPreferences(dataStore).enabled.first())
    }

    @Test
    fun setEnabledPersists() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.newFolder(), "settings.preferences_pb") },
        )
        val prefs = LockPreferences(dataStore)
        prefs.setEnabled(true)
        assertTrue(prefs.enabled.first())
        assertTrue(LockPreferences(dataStore).enabled.first())
    }
}
