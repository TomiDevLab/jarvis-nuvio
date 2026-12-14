package com.nuvio.tv.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisVoiceTest {

    private val voices = listOf(
        "sk-sk-x-sfs#female_1-local" to "sk-SK",
        "sk-sk-x-sfs#male_1-network" to "sk-SK",
        "sk-sk-x-sfs#male_2-local" to "sk-SK",
        "de-de-x-dea#male_1-local" to "de-DE",
        "en-us-x-sfg#female_1-local" to "en-US"
    )

    @Test
    fun maleSlovakPrefersLocalMaleVoice() {
        assertEquals(
            "sk-sk-x-sfs#male_2-local",
            JarvisVoice.pickVoiceName(voices, "sk-SK", JarvisVoiceMode.JARVIS_MALE)
        )
    }

    @Test
    fun femaleAndDefault() {
        assertEquals(
            "sk-sk-x-sfs#female_1-local",
            JarvisVoice.pickVoiceName(voices, "sk-SK", JarvisVoiceMode.FEMALE)
        )
        assertNull(JarvisVoice.pickVoiceName(voices, "sk-SK", JarvisVoiceMode.DEVICE_DEFAULT))
    }

    @Test
    fun noMaleInLanguageFallsBackToNull() {
        assertNull(JarvisVoice.pickVoiceName(voices, "en-US", JarvisVoiceMode.JARVIS_MALE))
    }

    @Test
    fun jarvisMaleDefaultsToSlovak() {
        assertEquals(
            "sk-SK",
            JarvisVoice.effectiveLanguageTag(null, JarvisVoiceMode.JARVIS_MALE)
        )
        assertEquals(
            "cs-CZ",
            JarvisVoice.effectiveLanguageTag("cs-CZ", JarvisVoiceMode.JARVIS_MALE)
        )
        assertNull(JarvisVoice.effectiveLanguageTag(null, JarvisVoiceMode.DEVICE_DEFAULT))
        // With the Slovak default, a foreign male voice is never picked.
        assertNull(
            JarvisVoice.pickVoiceName(
                listOf("de-de-x-dea#male_1-local" to "de-DE"),
                JarvisVoice.effectiveLanguageTag(null, JarvisVoiceMode.JARVIS_MALE),
                JarvisVoiceMode.JARVIS_MALE
            )
        )
    }

    @Test
    fun googleEngineNeverSelected() {
        assertEquals(
            listOf("com.github.olga_yakovleva.rhvoice.android", "com.reecedunn.espeak"),
            JarvisVoice.orderEngines(
                listOf(
                    "com.google.android.tts",
                    "com.github.olga_yakovleva.rhvoice.android",
                    "com.reecedunn.espeak",
                    "com.google.android.tts"
                )
            )
        )
        assertEquals(emptyList<String>(), JarvisVoice.orderEngines(listOf("com.google.android.tts")))
    }

    @Test
    fun jarvisPronouncedDzervisInSpeechOnly() {
        assertEquals(
            "Dobrý deň, som Džervis. DŽERVIS, džervisovi to povedz.",
            JarvisVoice.speechText("Dobrý deň, som Jarvis. JARVIS, jarvisovi to povedz.")
        )
    }

    @Test
    fun genderNameHeuristics() {
        assertTrue(JarvisVoice.isMaleVoiceName("sk-sk-x-sfs#male_1-local"))
        assertFalse(JarvisVoice.isMaleVoiceName("sk-sk-x-sfs#female_1-local"))
        assertTrue(JarvisVoice.isFemaleVoiceName("sk-sk-x-sfs#female_1-local"))
        assertFalse(JarvisVoice.isFemaleVoiceName("sk-sk-x-sfs#male_1-local"))
    }
}
