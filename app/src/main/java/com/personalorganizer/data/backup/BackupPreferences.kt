package com.personalorganizer.data.backup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * DataStore próprio do backup. Fica **fora** do ZIP e fora do Auto Backup do Android: a pasta escolhida
 * e a permissão persistida só valem neste aparelho.
 */
val Context.backupDataStore: DataStore<Preferences> by preferencesDataStore(name = "backup")

data class BackupPrefs(
    val treeUri: String? = null,
    val autoEnabled: Boolean = false,
    val lastAutoBackupAt: Long? = null,
    val lastAutoBackupError: String? = null,
    val inProgressDocUris: Set<String> = emptySet(),
)

class BackupPreferences(private val dataStore: DataStore<Preferences>) {
    private object Keys {
        val TREE_URI = stringPreferencesKey("tree_uri")
        val AUTO_ENABLED = booleanPreferencesKey("auto_enabled")
        val LAST_AUTO_AT = longPreferencesKey("last_auto_backup_at")
        val LAST_AUTO_ERROR = stringPreferencesKey("last_auto_backup_error")
        val IN_PROGRESS_DOC_URIS = stringSetPreferencesKey("in_progress_doc_uris")
    }

    val state: Flow<BackupPrefs> = dataStore.data.map { prefs ->
        BackupPrefs(
            treeUri = prefs[Keys.TREE_URI],
            autoEnabled = prefs[Keys.AUTO_ENABLED] ?: false,
            lastAutoBackupAt = prefs[Keys.LAST_AUTO_AT],
            lastAutoBackupError = prefs[Keys.LAST_AUTO_ERROR],
            inProgressDocUris = prefs[Keys.IN_PROGRESS_DOC_URIS] ?: emptySet(),
        )
    }

    suspend fun snapshot(): BackupPrefs = state.first()

    /** Guarda a pasta escolhida e limpa o erro antigo (a pasta nova pode estar boa). */
    suspend fun setFolder(treeUri: String) {
        dataStore.edit {
            it[Keys.TREE_URI] = treeUri
            it.remove(Keys.LAST_AUTO_ERROR)
        }
    }

    suspend fun setAutoEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_ENABLED] = enabled }
    }

    suspend fun recordAutoSuccess(at: Long) {
        dataStore.edit {
            it[Keys.LAST_AUTO_AT] = at
            it.remove(Keys.LAST_AUTO_ERROR)
        }
    }

    suspend fun recordAutoFailure(message: String) {
        dataStore.edit { it[Keys.LAST_AUTO_ERROR] = message }
    }

    suspend fun addInProgressDoc(uri: String) {
        dataStore.edit {
            val current = it[Keys.IN_PROGRESS_DOC_URIS] ?: emptySet()
            it[Keys.IN_PROGRESS_DOC_URIS] = current + uri
        }
    }

    suspend fun removeInProgressDoc(uri: String) {
        dataStore.edit {
            val current = it[Keys.IN_PROGRESS_DOC_URIS] ?: emptySet()
            val updated = current - uri
            if (updated.isEmpty()) it.remove(Keys.IN_PROGRESS_DOC_URIS) else it[Keys.IN_PROGRESS_DOC_URIS] = updated
        }
    }
}
