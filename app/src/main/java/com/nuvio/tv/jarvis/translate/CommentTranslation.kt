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
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.nuvio.tv.LocaleCache
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Jarvis Nuvio: auto-translate Trakt comments into the selected app language
 * with on-device ML Kit (free, no account/key; model downloads on first use,
 * then works offline). Falls back to the original text on any failure.
 */
object CommentTranslator {
    private const val PREFS = "jarvis_translate"
    private const val KEY_ENABLED = "auto_translate_comments"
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

    suspend fun translate(text: String): String? {
        val target = targetLanguage()
        val targetMl = TranslateLanguage.fromLanguageTag(target) ?: return null
        val key = "$target|${text.hashCode()}"
        cache[key]?.let { return it }
        val source = identify(text) ?: return null
        if (source == target || source == "und") return null
        val sourceMl = TranslateLanguage.fromLanguageTag(source) ?: return null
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
            result?.takeIf { it.isNotBlank() && it != text }?.also { cache[key] = it }
        } catch (_: Exception) {
            null
        } finally {
            translator.close()
        }
    }

    private suspend fun identify(text: String): String? =
        suspendCancellableCoroutine { cont ->
            LanguageIdentification.getClient().identifyLanguage(text)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resume(null) }
        }
}

/** Translated comment text, or null while loading / when already in target language. */
@Composable
fun rememberTranslatedComment(original: String): String? {
    val context = LocalContext.current
    var translated by remember(original) { mutableStateOf<String?>(null) }
    LaunchedEffect(original) {
        if (CommentTranslator.isEnabled(context) && original.isNotBlank()) {
            translated = runCatching { CommentTranslator.translate(original) }.getOrNull()
        }
    }
    return translated
}
