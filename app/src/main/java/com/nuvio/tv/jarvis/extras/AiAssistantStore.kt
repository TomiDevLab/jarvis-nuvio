package com.nuvio.tv.jarvis.extras

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Providers the user can bring their own key for. No key is bundled. */
enum class AiProvider(val displayName: String, val keyHint: String) {
    OPENAI("OpenAI", "sk-…"),
    ANTHROPIC("Anthropic (Claude)", "sk-ant-…"),
    GEMINI("Google Gemini", "AIza…"),
    OPENROUTER("OpenRouter", "sk-or-…"),
    CUSTOM("Custom / other", "");

    companion object {
        fun byName(name: String?): AiProvider =
            entries.firstOrNull { it.name == name } ?: OPENAI
    }
}

/**
 * BYO-AI key storage: the key is encrypted with an AES-256-GCM key that never
 * leaves the Android Keystore, and only the ciphertext lives in a private
 * preferences file. That file is deliberately excluded from settings backups.
 * Nothing is sent anywhere by this class; a future assistant client must ask
 * for consent again before the first request (see [hasConsent]).
 */
object AiAssistantStore {
    private const val PREFS = "jarvis_ai_assistant"
    private const val KEY_ALIAS = "jarvis_ai_key"
    private const val K_PROVIDER = "provider"
    private const val K_CIPHERTEXT = "key_ciphertext"
    private const val K_IV = "key_iv"
    private const val K_CONSENT_AT = "consent_at_ms"
    private const val K_CONSENT_PROVIDER = "consent_provider"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun provider(context: Context): AiProvider =
        AiProvider.byName(prefs(context).getString(K_PROVIDER, null))

    fun setProvider(context: Context, provider: AiProvider) {
        prefs(context).edit().putString(K_PROVIDER, provider.name).apply()
    }

    fun hasKey(context: Context): Boolean =
        !prefs(context).getString(K_CIPHERTEXT, null).isNullOrBlank()

    /** Consent is per provider: switching provider asks again. */
    fun hasConsent(context: Context): Boolean =
        prefs(context).getLong(K_CONSENT_AT, 0L) > 0L &&
            prefs(context).getString(K_CONSENT_PROVIDER, null) == provider(context).name

    fun recordConsent(context: Context) {
        prefs(context).edit()
            .putLong(K_CONSENT_AT, System.currentTimeMillis())
            .putString(K_CONSENT_PROVIDER, provider(context).name)
            .apply()
    }

    fun revokeConsent(context: Context) {
        prefs(context).edit().remove(K_CONSENT_AT).remove(K_CONSENT_PROVIDER).apply()
    }

    /** Stores [apiKey] encrypted. Returns false when the Keystore is unavailable. */
    fun saveKey(context: Context, apiKey: String): Boolean {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) return false
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val ciphertext = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            prefs(context).edit()
                .putString(K_CIPHERTEXT, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
                .putString(K_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .apply()
            true
        }.getOrDefault(false)
    }

    /**
     * Decrypts the key for an actual provider request. Callers must check
     * [hasConsent] first and must never log or export the result.
     */
    fun readKey(context: Context): String? = runCatching {
        val p = prefs(context)
        val ciphertext = Base64.decode(p.getString(K_CIPHERTEXT, null), Base64.NO_WRAP)
        val iv = Base64.decode(p.getString(K_IV, null), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }.getOrNull()

    fun clearKey(context: Context) {
        prefs(context).edit().remove(K_CIPHERTEXT).remove(K_IV).apply()
        revokeConsent(context)
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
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
}
