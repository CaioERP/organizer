package com.personalorganizer.data.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaults() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.newFolder(), "settings_defaults.preferences_pb") },
        )
        val repo = SettingsRepository(dataStore)
        val settings = repo.settings.first()
        assertFalse(settings.onboardingDone)
        assertNull(settings.firstDay)
        assertEquals(LocalTime.of(21, 30), settings.reminderTime)
        assertEquals(DayOfWeek.entries.toSet(), settings.reminderDays)
        assertTrue(settings.rescueEnabled)
        assertEquals(LocalTime.of(22, 30), settings.rescueTime)
        assertEquals(ThemeMode.SYSTEM, settings.theme)
    }

    @Test
    fun completeOnboarding_setsFirstDay() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.newFolder(), "settings_onboarding.preferences_pb") },
        )
        val repo = SettingsRepository(dataStore)
        val firstDay = LocalDate.of(2026, 12, 19)
        repo.completeOnboarding(firstDay)
        val settings = repo.settings.first()
        assertTrue(settings.onboardingDone)
        assertEquals(firstDay, settings.firstDay)
    }


    @Test
    fun setUserName_trims() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.newFolder(), "settings_setUserName_trims.preferences_pb") },
        )
        val repo = SettingsRepository(dataStore)
        assertNull(repo.settings.first().userName)
        repo.setUserName("  Ana  ")
        assertEquals("Ana", repo.settings.first().userName)
    }

    @Test
    fun setUserName_blankIsNull() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.newFolder(), "settings_setUserName_blankIsNull.preferences_pb") },
        )
        val repo = SettingsRepository(dataStore)
        repo.setUserName("   ")
        assertNull(repo.settings.first().userName)
    }

    @Test
    fun setUserName_capsLength() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.newFolder(), "settings_setUserName_capsLength.preferences_pb") },
        )
        val repo = SettingsRepository(dataStore)
        repo.setUserName("x".repeat(50))
        assertEquals("x".repeat(USER_NAME_MAX_CHARS), repo.settings.first().userName)
    }
}
