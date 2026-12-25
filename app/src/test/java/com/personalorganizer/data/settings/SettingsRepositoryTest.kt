package com.personalorganizer.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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

    @Test
    fun workoutDefaults() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.newFolder(), "settings_workoutDefaults.preferences_pb") },
        )
        val settings = SettingsRepository(dataStore).settings.first()
        assertEquals(WorkoutAlert.BOTH, settings.workoutAlert)
        assertEquals(20_000, settings.barGrams)
        assertFalse(settings.workoutKeepScreenOn)
    }

    @Test
    fun workoutSettings_roundTrip() = runTest {
        val repo = SettingsRepository(InMemoryPreferencesDataStore())
        repo.setWorkoutAlert(WorkoutAlert.VIBRATION)
        repo.setBarGrams(15_000)
        repo.setWorkoutKeepScreenOn(true)
        val settings = repo.settings.first()
        assertEquals(WorkoutAlert.VIBRATION, settings.workoutAlert)
        assertEquals(15_000, settings.barGrams)
        assertTrue(settings.workoutKeepScreenOn)
    }

    @Test
    fun barGrams_staysBetween0And50kg() = runTest {
        val repo = SettingsRepository(InMemoryPreferencesDataStore())
        repo.setBarGrams(-1)
        assertEquals(0, repo.settings.first().barGrams)
        repo.setBarGrams(60_000)
        assertEquals(50_000, repo.settings.first().barGrams)
    }

    @Test
    fun unknownAlert_fallsBackToBoth() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.newFolder(), "settings_unknownAlert.preferences_pb") },
        )
        dataStore.edit { it[stringPreferencesKey("workout_alert")] = "SIREN" }
        assertEquals(WorkoutAlert.BOTH, SettingsRepository(dataStore).settings.first().workoutAlert)
    }
    /** Em memória: no Windows, o DataStore de arquivo falha ao regravar em teste JVM puro. */
    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }
}
