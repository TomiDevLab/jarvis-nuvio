package com.nuvio.tv.jarvis.voice

import android.content.Context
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

    data class Applied(val voiceName: String?, val maleFound: Boolean)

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
     * [onResult] reports (spoken, applied) so Settings can show whether a
     * real male Slovak voice was found or the tuned fallback is in use.
     */
    fun speakSample(
        context: Context,
        text: String,
        languageTag: String?,
        onResult: (Boolean, Applied?) -> Unit = { _, _ -> }
    ) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            val e = engine ?: return@TextToSpeech
            if (status == TextToSpeech.SUCCESS) {
                val applied = apply(context, e, languageTag)
                val result = e.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-voice-sample")
                onResult(result != TextToSpeech.ERROR, applied)
                // Shut down after the sample had time to play.
                android.os.Handler(android.os.Looper.getMainLooper())
                    .postDelayed({ runCatching { e.shutdown() } }, 15_000)
            } else {
                onResult(false, null)
                runCatching { e.shutdown() }
            }
        }
    }

    /** Probe the device engine without speaking (Settings status line). */
    fun probe(
        context: Context,
        languageTag: String?,
        onResult: (Applied?) -> Unit
    ) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            val e = engine ?: return@TextToSpeech
            if (status == TextToSpeech.SUCCESS) {
                onResult(runCatching { apply(context, e, languageTag) }.getOrNull())
            } else {
                onResult(null)
            }
            runCatching { e.shutdown() }
        }
    }
}
