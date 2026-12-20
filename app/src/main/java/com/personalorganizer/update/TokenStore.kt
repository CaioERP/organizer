package com.personalorganizer.update

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

val Context.secureDataStore: DataStore<Preferences> by preferencesDataStore(name = "secure")

interface TokenCipher {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(ciphertext: ByteArray): ByteArray
}

class AndroidKeyStoreCipher(
    private val alias: String = KEY_ALIAS,
) : TokenCipher {
    override fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext)
        return byteArrayOf(iv.size.toByte()) + iv + encrypted
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        require(ciphertext.size > 1) { "Invalid ciphertext" }
        val ivLen = ciphertext[0].toInt() and 0xFF
        require(ivLen in 1 until ciphertext.size) { "Invalid IV length" }
        val iv = ciphertext.copyOfRange(1, 1 + ivLen)
        val encrypted = ciphertext.copyOfRange(1 + ivLen, ciphertext.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(encrypted)
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(alias)) {
            val existing = keyStore.getKey(alias, null) as? SecretKey
            if (existing != null) return existing
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        const val KEY_ALIAS = "organizer_update_token"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
    }
}

class TokenStore(
    private val dataStore: DataStore<Preferences>,
    private val cipher: TokenCipher = AndroidKeyStoreCipher(),
) {
    constructor(context: Context) : this(
        dataStore = context.applicationContext.secureDataStore,
        cipher = AndroidKeyStoreCipher(),
    )

    private object Keys {
        val TOKEN_ENC = stringPreferencesKey("github_token_enc")
    }

    suspend fun get(): String? {
        val encoded = dataStore.data.first()[Keys.TOKEN_ENC] ?: return null
        if (encoded.isBlank()) return null
        return try {
            val bytes = Base64.getDecoder().decode(encoded)
            val decrypted = cipher.decrypt(bytes)
            decrypted.toString(Charsets.UTF_8).takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun set(token: String?) {
        dataStore.edit { prefs ->
            val trimmed = token?.trim()
            if (trimmed.isNullOrEmpty()) {
                prefs.remove(Keys.TOKEN_ENC)
            } else {
                val encrypted = cipher.encrypt(trimmed.toByteArray(Charsets.UTF_8))
                prefs[Keys.TOKEN_ENC] = Base64.getEncoder().encodeToString(encrypted)
            }
        }
    }
}
