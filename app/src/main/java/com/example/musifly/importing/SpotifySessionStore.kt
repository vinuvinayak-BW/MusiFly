package com.example.musifly.importing

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.spotifySessionDataStore by preferencesDataStore(name = "spotify_web_session")

/** Stores Spotify session values encrypted with an Android Keystore AES-GCM key. */
class SpotifySessionStore(context: Context) {
    private val appContext = context.applicationContext

    suspend fun save(session: SpotifyWebSession) {
        val encrypted = encrypt("${session.accessToken}\u0000${session.userAgent}")
        appContext.spotifySessionDataStore.edit { it[SESSION] = encrypted }
    }

    suspend fun read(): SpotifyWebSession? {
        val encrypted = appContext.spotifySessionDataStore.data.first()[SESSION] ?: return null
        val decoded = runCatching { decrypt(encrypted) }.getOrNull() ?: return null
        val separator = decoded.indexOf('\u0000')
        if (separator <= 0 || separator == decoded.lastIndex) return null
        return SpotifyWebSession(decoded.substring(0, separator), decoded.substring(separator + 1))
    }

    suspend fun clear() {
        appContext.spotifySessionDataStore.edit { it.remove(SESSION) }
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        return Base64.getEncoder().encodeToString(cipher.iv + encrypted)
    }

    private fun decrypt(value: String): String {
        val packed = Base64.getDecoder().decode(value)
        require(packed.size > IV_SIZE)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, packed.copyOfRange(0, IV_SIZE)))
        return String(cipher.doFinal(packed.copyOfRange(IV_SIZE, packed.size)), StandardCharsets.UTF_8)
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        val SESSION = stringPreferencesKey("encrypted_session")
        const val KEY_ALIAS = "musifly.spotify.web.session"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}
