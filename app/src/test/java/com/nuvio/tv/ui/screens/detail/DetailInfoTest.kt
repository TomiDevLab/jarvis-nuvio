package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.domain.model.SynopsisVariant
import com.nuvio.tv.domain.model.parseStreamAudioLanguages
import com.nuvio.tv.domain.model.selectSynopsis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DetailInfoTest {

    @Test
    fun `synopsis prefers app language then Slovak Czech English`() {
        val variants = listOf(
            SynopsisVariant("en", "English"),
            SynopsisVariant("cs", "Česky"),
            SynopsisVariant("sk", "Slovensky")
        )
        assertEquals("sk", selectSynopsis(variants, "sk")?.language)
        assertEquals("sk", selectSynopsis(variants, "de")?.language)
        assertEquals(
            "cs",
            selectSynopsis(variants.filter { it.language != "sk" }, "de")?.language
        )
        assertEquals(
            "en",
            selectSynopsis(listOf(SynopsisVariant("en", "English")), "sk")?.language
        )
        assertNull(selectSynopsis(emptyList(), "sk"))
        assertNull(selectSynopsis(listOf(SynopsisVariant("sk", "  ")), "sk"))
    }

    @Test
    fun `stream audio languages are explicit only, Slovak and Czech first`() {
        assertEquals(
            listOf("sk", "cs", "en"),
            parseStreamAudioLanguages(listOf("Movie 2024 1080p Slovak dabing", "CZ dabing ENG"))
        )
        assertEquals(
            emptyList<String>(),
            parseStreamAudioLanguages(listOf("Movie.2024.1080p.WEB-DL.x264"))
        )
    }
}
