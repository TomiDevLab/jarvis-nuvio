package com.nuvio.tv.jarvis.dubbing

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Experimental AI dubbing (on-device): translated subtitle/ASR text spoken
 * with device TTS over ducked original audio. Robotic voice, timing may
 * drift; best for documentaries/news/simple dialogue.
 */
class AiDubbing(context: Context) {
    private var tts: TextToSpeech? = null
    @Volatile var ready = false
        private set

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
        }
    }

    fun speak(text: String, languageTag: String, rate: Float = 1f, pitch: Float = 1f) {
        val engine = tts ?: return
        if (!ready || text.isBlank()) return
        engine.language = Locale.forLanguageTag(languageTag)
        engine.setSpeechRate(rate)
        engine.setPitch(pitch)
        engine.speak(text, TextToSpeech.QUEUE_ADD, null, text.hashCode().toString())
    }

    fun stop() { tts?.stop() }
    fun shutdown() { tts?.shutdown(); tts = null; ready = false }
}
