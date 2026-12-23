package com.personalorganizer.core.lock

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Preferência do bloqueio no DataStore `settings` (mesma instância do [com.personalorganizer.data.settings.SettingsRepository]). */
class LockPreferences(private val dataStore: DataStore<Preferences>) {
    private val key = booleanPreferencesKey("app_lock_enabled")

    val enabled: Flow<Boolean> = dataStore.data.map { it[key] ?: false }

    suspend fun setEnabled(enabled: Boolean) {
        dataStore.edit { it[key] = enabled }
    }
}
