package com.nuvio.tv.jarvis.accounts

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Device-only encrypted storage for the user's own account credentials/tokens
 * (Settings → Účty and the Webshare/Kra/Torrent/Hellspy sources).
 *
 * Values are AES-256-GCM encrypted with a key that never leaves the Android
 * Keystore and stored as ciphertext in a private SharedPreferences file.
 * This is the EncryptedSharedPreferences model without the deprecated
 * androidx.security:security-crypto dependency. Nothing here is synced,
 * backed up to the Nuvio account, logged, or written to the repo.
 */
@Singleton
class SecureAccountStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Bumped on every write so Compose can re-read the connected state. */
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    @Synchronized
    fun get(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return runCatching { decrypt(stored) }.getOrNull()
    }

    @Synchronized
    fun put(key: String, value: String) {
        if (value.isBlank()) {
            remove(key)
            return
        }
        prefs.edit().putString(key, encrypt(value)).apply()
        _version.value += 1
    }

    @Synchronized
    fun remove(key: String) {
        prefs.edit().remove(key).apply()
        _version.value += 1
    }

    /** Removes every field of one service, e.g. `webshare.` (disconnect). */
    @Synchronized
    fun clearService(serviceId: String) {
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("$serviceId.") }.forEach { editor.remove(it) }
        editor.apply()
        _version.value += 1
    }

    fun has(serviceId: String, field: String): Boolean =
        !get("$serviceId.$field").isNullOrBlank()

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + ciphertext, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        require(bytes.size > GCM_IV_BYTES) { "ciphertext too short" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey(),
            GCMParameterSpec(GCM_TAG_BITS, bytes.copyOfRange(0, GCM_IV_BYTES))
        )
        return String(
            cipher.doFinal(bytes.copyOfRange(GCM_IV_BYTES, bytes.size)),
            Charsets.UTF_8
        )
    }

    private companion object {
        const val PREFS_NAME = "jarvis_secure_accounts"
        const val KEY_ALIAS = "jarvis_accounts_key"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
    }
}
