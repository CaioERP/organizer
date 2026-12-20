package com.personalorganizer.update

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class TokenStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private class JvmAesGcmCipher : TokenCipher {
        private val key: SecretKey = KeyGenerator.getInstance("AES").apply {
            init(256)
        }.generateKey()

        override fun encrypt(plaintext: ByteArray): ByteArray {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plaintext)
            return byteArrayOf(iv.size.toByte()) + iv + encrypted
        }

        override fun decrypt(ciphertext: ByteArray): ByteArray {
            val ivLen = ciphertext[0].toInt() and 0xFF
            val iv = ciphertext.copyOfRange(1, 1 + ivLen)
            val encrypted = ciphertext.copyOfRange(1 + ivLen, ciphertext.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            return cipher.doFinal(encrypted)
        }
    }

    @Test
    fun roundTrip_savesReadsAndClearsToken() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storeFile = File(tempFolder.newFolder(), "secure.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { storeFile },
        )
        val store = TokenStore(dataStore, JvmAesGcmCipher())

        assertNull(store.get())

        val fakeToken = "test_token_value_12345"
        store.set(fakeToken)
        assertEquals(fakeToken, store.get())

        // Stored bytes on disk must be encrypted, not plaintext
        val raw = storeFile.readText()
        assertFalse(raw.contains(fakeToken), "Token must not be stored in plaintext")

        // Overwrite with blank clears
        store.set("   ")
        assertNull(store.get())

        // Set and clear with null
        store.set(fakeToken)
        assertEquals(fakeToken, store.get())
        store.set(null)
        assertNull(store.get())

        // Context is available under Robolectric
        assertEquals("com.personalorganizer.app.debug", context.packageName)
    }

    @Test
    fun corruptedCiphertext_returnsNull() = runTest {
        val storeFile = File(tempFolder.newFolder(), "secure_corrupt.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { storeFile },
        )
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey("github_token_enc")] = "not-valid-encrypted-data"
        }
        val store = TokenStore(dataStore, JvmAesGcmCipher())
        assertNull(store.get())
    }
}
