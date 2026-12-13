package com.nuvio.tv.jarvis.translate

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.nuvio.tv.LocaleCache
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Result of an on-device translation attempt. */
data class OnDeviceTranslation(
    val text: String,
    val sourceLanguage: String,
    val targetLanguage: String,
    /** True when this call had to download the ML Kit language model first. */
    val modelWasDownloaded: Boolean = false
)

/** UI state for [rememberOnDeviceTranslation]. */
data class TranslationState(
    val translation: OnDeviceTranslation? = null,
    val isTranslating: Boolean = false,
    /** A language model download is (or may be) needed before translating. */
    val modelDownloadNeeded: Boolean = false,
    val sourceLanguage: String? = null
)

/**
 * Jarvis Nuvio: auto-translate text (synopses, descriptions, Trakt
 * comments/reviews) into the selected app language with on-device ML Kit
 * (free, no account/key; the language model downloads on first use, then it
 * works offline). The text itself never leaves the device. Translations are
 * cached in memory and in SharedPreferences (bounded), so a title is only
 * translated once. Falls back to the original text on any failure.
 */
object CommentTranslator {
    private const val PREFS = "jarvis_translate"
    private const val KEY_ENABLED = "auto_translate_comments"
    private const val KEY_CACHE_INDEX = "translation_cache_index"
    private const val CACHE_PREFIX = "tr_"
    private const val MAX_CACHED_TRANSLATIONS = 200
    private val cache = ConcurrentHashMap<String, String>()

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun targetLanguage(): String {
        val tag = LocaleCache.localeTag.lowercase().take(2)
        return if (tag in listOf("sk", "cs", "de", "en")) tag
        else Locale.getDefault().language.lowercase().take(2)
    }

    /** Identify the language of [text] on-device; null/“und” when unknown. */
    suspend fun identifyLanguage(text: String): String? =
        suspendCancellableCoroutine { cont ->
            LanguageIdentification.getClient().identifyLanguage(text)
                .addOnSuccessListener { cont.resume(it?.takeIf { code -> code != "und" }) }
                .addOnFailureListener { cont.resume(null) }
        }

    /** Whether the ML Kit model for [language] still has to be downloaded. */
    suspend fun isModelDownloadNeeded(language: String): Boolean {
        val mlLanguage = TranslateLanguage.fromLanguageTag(language) ?: return false
        val model = TranslateRemoteModel.Builder(mlLanguage).build()
        return suspendCancellableCoroutine { cont ->
            RemoteModelManager.getInstance().isModelDownloaded(model)
                .addOnSuccessListener { cont.resume(!it) }
                .addOnFailureListener { cont.resume(false) }
        }
    }

    suspend fun translate(text: String): String? =
        translateDetailed(null, text, sourceLanguageHint = null)?.text

    /**
     * Translate [text] into the app language. [sourceLanguageHint] (ISO code,
     * e.g. the TMDB translation language of a synopsis) skips language
     * identification when given. Returns null when the text is already in the
     * target language or translation is unavailable.
     */
    suspend fun translateDetailed(
        context: Context?,
        text: String,
        sourceLanguageHint: String?
    ): OnDeviceTranslation? {
        if (text.isBlank()) return null
        val target = targetLanguage()
        val targetMl = TranslateLanguage.fromLanguageTag(target) ?: return null
        val source = sourceLanguageHint?.lowercase()?.take(2)?.takeIf { it.isNotBlank() }
            ?: identifyLanguage(text)
            ?: return null
        if (source == target) return null
        val sourceMl = TranslateLanguage.fromLanguageTag(source) ?: return null

        val key = cacheKey(source, target, text)
        cache[key]?.let { return OnDeviceTranslation(it, source, target) }
        context?.let { readPersistentCache(it, key) }?.let {
            cache[key] = it
            return OnDeviceTranslation(it, source, target)
        }

        val modelNeeded = isModelDownloadNeeded(source) || isModelDownloadNeeded(target)
        val translator = Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(sourceMl)
                .setTargetLanguage(targetMl)
                .build()
        )
        return try {
            val downloaded = suspendCancellableCoroutine<Boolean> { cont ->
                translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
                    .addOnSuccessListener { cont.resume(true) }
                    .addOnFailureListener { cont.resume(false) }
            }
            if (!downloaded) return null
            val result = suspendCancellableCoroutine<String?> { cont ->
                translator.translate(text)
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resume(null) }
            }
            result?.takeIf { it.isNotBlank() && it != text }?.let { translated ->
                cache[key] = translated
                context?.let { writePersistentCache(it, key, translated) }
                OnDeviceTranslation(translated, source, target, modelWasDownloaded = modelNeeded)
            }
        } catch (_: Exception) {
            null
        } finally {
            translator.close()
        }
    }

    private fun cacheKey(source: String, target: String, text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "$source>$target|$digest"
    }

    private fun readPersistentCache(context: Context, key: String): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(CACHE_PREFIX + key, null)?.takeIf { it.isNotBlank() }

    private fun writePersistentCache(context: Context, key: String, value: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val index = prefs.getString(KEY_CACHE_INDEX, "").orEmpty()
            .split('\n').filter { it.isNotBlank() }.toMutableList()
        index.remove(key)
        index.add(key)
        val editor = prefs.edit().putString(CACHE_PREFIX + key, value)
        while (index.size > MAX_CACHED_TRANSLATIONS) {
            val evicted = index.removeAt(0)
            editor.remove(CACHE_PREFIX + evicted)
            cache.remove(evicted)
        }
        editor.putString(KEY_CACHE_INDEX, index.joinToString("\n")).apply()
    }
}

/**
 * Translate [original] on-device into the app language when it is not already
 * in it. [sourceLanguageHint] is the known language of the text, when the
 * caller has one (e.g. a TMDB synopsis variant).
 */
@Composable
fun rememberOnDeviceTranslation(
    original: String,
    sourceLanguageHint: String? = null
): TranslationState {
    val context = LocalContext.current
    var state by remember(original, sourceLanguageHint) { mutableStateOf(TranslationState()) }
    LaunchedEffect(original, sourceLanguageHint) {
        if (original.isBlank() || !CommentTranslator.isEnabled(context)) return@LaunchedEffect
        val target = CommentTranslator.targetLanguage()
        val source = sourceLanguageHint?.lowercase()?.take(2)?.takeIf { it.isNotBlank() }
            ?: CommentTranslator.identifyLanguage(original)
        if (source == null || source == target) {
            state = TranslationState(sourceLanguage = source)
            return@LaunchedEffect
        }
        val modelNeeded = CommentTranslator.isModelDownloadNeeded(source) ||
            CommentTranslator.isModelDownloadNeeded(target)
        state = TranslationState(
            isTranslating = true,
            modelDownloadNeeded = modelNeeded,
            sourceLanguage = source
        )
        val result = runCatching {
            CommentTranslator.translateDetailed(context, original, source)
        }.getOrNull()
        state = TranslationState(
            translation = result,
            isTranslating = false,
            modelDownloadNeeded = modelNeeded && result == null,
            sourceLanguage = source
        )
    }
    return state
}

/** Translated comment text, or null while loading / when already in target language. */
@Composable
fun rememberTranslatedComment(original: String): String? =
    rememberOnDeviceTranslation(original).translation?.text
