package com.nuvio.tv.core.player

import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Play must auto-pick; the panel is manual-only (Zdroje). Test data only. */
class StreamAutoPlayPolicyTest {

    @Test
    fun `stored manual mode still auto-picks on Play`() {
        val settings = PlayerSettings(streamAutoPlayMode = StreamAutoPlayMode.MANUAL)
        assertTrue(StreamAutoPlayPolicy.isEffectivelyEnabled(settings))
        assertEquals(
            StreamAutoPlayMode.QUALITY_RANK,
            StreamAutoPlayPolicy.effectiveMode(settings, manualSelection = false)
        )
        assertEquals(
            StreamAutoPlayMode.MANUAL,
            StreamAutoPlayPolicy.effectiveMode(settings, manualSelection = true)
        )
    }

    @Test
    fun `unconfigured regex falls back to quality rank on Play`() {
        val settings = PlayerSettings(
            streamAutoPlayMode = StreamAutoPlayMode.REGEX_MATCH,
            streamAutoPlayRegex = ""
        )
        assertEquals(
            StreamAutoPlayMode.QUALITY_RANK,
            StreamAutoPlayPolicy.effectiveMode(settings, manualSelection = false)
        )
    }

    @Test
    fun `configured modes are respected on Play`() {
        val regex = PlayerSettings(
            streamAutoPlayMode = StreamAutoPlayMode.REGEX_MATCH,
            streamAutoPlayRegex = "1080p"
        )
        assertEquals(
            StreamAutoPlayMode.REGEX_MATCH,
            StreamAutoPlayPolicy.effectiveMode(regex, manualSelection = false)
        )
        val first = PlayerSettings(streamAutoPlayMode = StreamAutoPlayMode.FIRST_STREAM)
        assertEquals(
            StreamAutoPlayMode.FIRST_STREAM,
            StreamAutoPlayPolicy.effectiveMode(first, manualSelection = false)
        )
    }
}
