package com.nuvio.tv.jarvis.voice

import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import com.nuvio.tv.jarvis.extras.ExtrasPrefs
import java.util.Locale

/** Assistant speaking voice choice (Settings → Jarvis extras). */
enum class JarvisVoiceMode { JARVIS_MALE, FEMALE, DEVICE_DEFAULT }

/**
 * Male "Jarvis" voice for the assistant, like Jarvis HUD: pick a male
 * voice for the app language from the device TTS engine when one exists,
 * tuned slightly deeper and calmer (pitch/rate). When the device has no
 * male voice for the language, the default voice is used with the same
 * pitch/rate tuning so it still sounds closer to Jarvis; Settings shows
 * that fallback note. Nothing leaves the device.
 */
object JarvisVoice {

    const val KEY_MODE = "assistant_voice_mode"
    const val KEY_PITCH = "assistant_voice_pitch_x100"
    const val KEY_RATE = "assistant_voice_rate_x100"

    // Jarvis tuning: a bit deeper and calmer than the engine default.
    const val DEFAULT_PITCH_X100 = 85
    const val DEFAULT_RATE_X100 = 95

    fun mode(context: Context): JarvisVoiceMode =
        runCatching {
            JarvisVoiceMode.valueOf(
                ExtrasPrefs.getString(context, KEY_MODE, JarvisVoiceMode.JARVIS_MALE.name)
            )
        }.getOrDefault(JarvisVoiceMode.JARVIS_MALE)

    fun setMode(context: Context, mode: JarvisVoiceMode) =
        ExtrasPrefs.setString(context, KEY_MODE, mode.name)

    fun pitch(context: Context): Float =
        ExtrasPrefs.getInt(context, KEY_PITCH, DEFAULT_PITCH_X100).coerceIn(50, 150) / 100f

    fun rate(context: Context): Float =
        ExtrasPrefs.getInt(context, KEY_RATE, DEFAULT_RATE_X100).coerceIn(50, 150) / 100f

    fun setPitch(context: Context, pitch: Float) =
        ExtrasPrefs.setInt(context, KEY_PITCH, (pitch * 100).toInt().coerceIn(50, 150))

    fun setRate(context: Context, rate: Float) =
        ExtrasPrefs.setInt(context, KEY_RATE, (rate * 100).toInt().coerceIn(50, 150))

    /** Gender guess from a TTS voice name; engines encode it in the name. */
    fun isMaleVoiceName(name: String): Boolean {
        val n = name.lowercase()
        if (n.contains("female")) return false
        return n.contains("male") || n.contains("#m-") || n.contains("#m_") ||
            n.contains("-male") || n.contains("_male") || n.contains(" man") ||
            n.contains("+m") || n.endsWith("-m") || n.endsWith("_m")
    }

    /**
     * Language the assistant actually speaks. Jarvis male is Slovak by
     * definition here: when the app language has no voice mapping, fall
     * back to sk-SK instead of letting any-language male voice read Slovak
     * text with foreign pronunciation.
     */
    fun effectiveLanguageTag(languageTag: String?, mode: JarvisVoiceMode): String? =
        languageTag ?: if (mode == JarvisVoiceMode.JARVIS_MALE) "sk-SK" else null

    fun isFemaleVoiceName(name: String): Boolean {
        val n = name.lowercase()
        return n.contains("female") || n.contains("#f-") || n.contains("-female") ||
            n.contains("_female") || n.endsWith("-f")
    }

    /**
     * Best voice for [languageTag] and [mode], or null to keep the engine
     * default. Pure name/locale logic over (name, language) pairs so it is
     * unit-testable without a TTS engine.
     */
    fun pickVoiceName(
        voices: List<Pair<String, String>>,
        languageTag: String?,
        mode: JarvisVoiceMode
    ): String? {
        if (mode == JarvisVoiceMode.DEVICE_DEFAULT) return null
        val lang = languageTag?.lowercase()?.take(2)
        val inLanguage = voices.filter { (_, voiceLang) ->
            lang == null || voiceLang.lowercase().take(2) == lang
        }
        val wanted = if (mode == JarvisVoiceMode.JARVIS_MALE) ::isMaleVoiceName
        else ::isFemaleVoiceName
        // Prefer an offline (local) voice so replies work without internet.
        return inLanguage.filter { wanted(it.first) }
            .sortedByDescending { it.first.lowercase().contains("local") }
            .firstOrNull()?.first
    }

    data class Applied(
        val voiceName: String?,
        val maleFound: Boolean,
        val enginePackage: String? = null
    )

    /** Google TTS is never used for the assistant voice. */
    const val GOOGLE_TTS_PACKAGE = "com.google.android.tts"

    /**
     * Engine candidates in try-order: every installed non-Google TTS engine.
     * Google is excluded outright, never a silent fallback. Pure/testable.
     */
    fun orderEngines(packages: List<String>): List<String> =
        packages.filter { it.isNotBlank() && it != GOOGLE_TTS_PACKAGE }.distinct()

    fun installedEnginePackages(context: Context): List<String> =
        runCatching {
            context.packageManager.queryIntentServices(
                Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0
            ).mapNotNull { it.serviceInfo?.packageName }
        }.getOrDefault(emptyList())

    /**
     * Speech-only phonetic form: written "Jarvis" is pronounced Slovak
     * "Džervis". UI text always stays "Jarvis"; only TTS input changes.
     */
    fun speechText(text: String): String =
        Regex("(?i)jarvis").replace(text) { match ->
            when {
                match.value.all { it.isUpperCase() } -> "DŽERVIS"
                match.value.first().isUpperCase() -> "Džervis"
                else -> "džervis"
            }
        }

    /**
     * Create a TTS engine from a non-Google engine that can actually speak
     * the assistant language (male voice preferred in Jarvis mode).
     * [onUnavailable] reason: "google_only" when the only engine is Google,
     * "no_slovak_voice" when non-Google engines lack the language,
     * "no_engine" otherwise. Honest limit: no bundled Slovak male TTS model
     * exists in the app (Sherpa here is speech recognition; Piper's Slovak
     * voice is female), so an on-device engine such as RHVoice or eSpeak NG
     * with Slovak data is needed instead of Google.
     */
    fun create(
        context: Context,
        languageTag: String?,
        onReady: (TextToSpeech, Applied) -> Unit,
        onUnavailable: (String) -> Unit
    ) {
        val installed = installedEnginePackages(context)
        val candidates = orderEngines(installed)
        if (candidates.isEmpty()) {
            onUnavailable(if (GOOGLE_TTS_PACKAGE in installed) "google_only" else "no_engine")
            return
        }
        fun tryNext(index: Int) {
            if (index >= candidates.size) {
                onUnavailable("no_slovak_voice")
                return
            }
            val pkg = candidates[index]
            var engine: TextToSpeech? = null
            engine = TextToSpeech(context.applicationContext, { status ->
                val e = engine
                if (status != TextToSpeech.SUCCESS || e == null) {
                    runCatching { e?.shutdown() }
                    tryNext(index + 1)
                    return@TextToSpeech
                }
                val applied = apply(context, e, languageTag)
                val lang = effectiveLanguageTag(languageTag, mode(context))?.take(2)
                val hasLanguageVoice = runCatching { e.voices }.getOrNull().orEmpty()
                    .any { lang == null || it.locale?.language == lang }
                if (hasLanguageVoice) {
                    onReady(e, applied.copy(enginePackage = pkg))
                } else {
                    runCatching { e.shutdown() }
                    tryNext(index + 1)
                }
            }, pkg)
        }
        tryNext(0)
    }

    /**
     * Apply language, voice choice and pitch/rate to [engine].
     * Returns what was applied; [Applied.maleFound] is false when Jarvis
     * male was requested but the device has no male voice for the language
     * (default voice + deeper tuning is used instead).
     */
    fun apply(
        context: Context,
        engine: TextToSpeech,
        languageTag: String?
    ): Applied {
        val mode = mode(context)
        val effectiveTag = effectiveLanguageTag(languageTag, mode)
        if (effectiveTag != null) {
            runCatching { engine.language = Locale.forLanguageTag(effectiveTag) }
        }
        val voices: List<Voice> = runCatching { engine.voices?.toList() }.getOrNull().orEmpty()
        val pickedName = pickVoiceName(
            voices.map { it.name to (it.locale?.toLanguageTag() ?: "") },
            effectiveTag,
            mode
        )
        val picked = voices.firstOrNull { it.name == pickedName }
        if (picked != null) {
            runCatching { engine.voice = picked }
        }
        runCatching { engine.setPitch(pitch(context)) }
        runCatching { engine.setSpeechRate(rate(context)) }
        return Applied(
            voiceName = picked?.name,
            maleFound = mode != JarvisVoiceMode.JARVIS_MALE || picked != null
        )
    }

    /**
     * Speak a short sample with the current settings (Settings test row).
     * [onResult] reports (spoken, applied, unavailableReason) so Settings
     * can show the real voice or the honest Google-only/no-Slovak limit.
     */
    fun speakSample(
        context: Context,
        text: String,
        languageTag: String?,
        onResult: (Boolean, Applied?, String?) -> Unit = { _, _, _ -> }
    ) {
        create(
            context, languageTag,
            onReady = { engine, applied ->
                val result = engine.speak(
                    speechText(text), TextToSpeech.QUEUE_FLUSH, null, "jarvis-voice-sample"
                )
                onResult(result != TextToSpeech.ERROR, applied, null)
                android.os.Handler(android.os.Looper.getMainLooper())
                    .postDelayed({ runCatching { engine.shutdown() } }, 15_000)
            },
            onUnavailable = { reason -> onResult(false, null, reason) }
        )
    }

    /** Probe available non-Google engines without speaking (Settings status). */
    fun probe(
        context: Context,
        languageTag: String?,
        onResult: (Applied?, String?) -> Unit
    ) {
        create(
            context, languageTag,
            onReady = { engine, applied ->
                onResult(applied, null)
                runCatching { engine.shutdown() }
            },
            onUnavailable = { reason -> onResult(null, reason) }
        )
    }
}
