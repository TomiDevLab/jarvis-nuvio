package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.player.QualityRules
import com.nuvio.tv.data.local.PlayerPreference
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceFallbackTest {
    private val settings = PlayerSettings(
        streamAutoPlayFallbackOnFailure = true,
        streamAutoPlayMode = StreamAutoPlayMode.FIRST_STREAM
    )
    private val candidates = (1..5).map { index -> stream(name = "Source $index", url = "https://example.com/source-$index.mkv") }

    private fun stream(
        name: String = "4K",
        url: String? = null,
        infoHash: String? = null,
        debridResolved: Boolean = false,
        filename: String? = null
    ) = Stream(
        name = name,
        title = filename,
        description = null,
        url = url,
        ytId = null,
        infoHash = infoHash,
        fileIdx = null,
        externalUrl = null,
        behaviorHints = filename?.let {
            StreamBehaviorHints(
                notWebReady = null,
                bingeGroup = null,
                countryWhitelist = null,
                proxyHeaders = null,
                filename = it
            )
        },
        addonName = "Test",
        addonLogo = null,
        debridResolved = debridResolved
    )

    @Test
    fun resolvedDebridCopyHasTheSameKeyAsTheTorrent() {
        val torrent = stream(infoHash = "ABC")
        val resolved = stream(url = "https://cdn.example.com/dld/file?token=1", infoHash = "abc", debridResolved = true)

        assertEquals(torrent.sourceFallbackKey(), resolved.sourceFallbackKey())
    }

    @Test
    fun differentLinksHaveDifferentKeys() {
        assertNotEquals(
            stream(url = "https://example.com/a.mkv").sourceFallbackKey(),
            stream(url = "https://example.com/b.mkv").sourceFallbackKey()
        )
    }

    @Test
    fun fallbackAppliesOnlyWithAutoSelectionAndTheInternalPlayer() {
        val enabled = PlayerSettings(streamAutoPlayFallbackOnFailure = true, streamAutoPlayMode = StreamAutoPlayMode.FIRST_STREAM)

        assertTrue(enabled.streamAutoPlayFallbackActive)
        assertFalse(enabled.copy(streamAutoPlayMode = StreamAutoPlayMode.MANUAL).streamAutoPlayFallbackActive)
        assertFalse(enabled.copy(playerPreference = PlayerPreference.EXTERNAL).streamAutoPlayFallbackActive)
        assertFalse(enabled.copy(streamAutoPlayFallbackOnFailure = false).streamAutoPlayFallbackActive)
    }

    @Test
    fun nextCandidateIsTheFirstMatchNotTriedYet() {
        val next = next(candidates, triedKeys = setOf(candidates[0].sourceFallbackKey()))

        assertEquals(candidates[1], next)
    }

    @Test
    fun otherCopiesOfTheFailedTorrentAreSkipped() {
        val sameTorrent = stream(name = "Same", url = "https://example.com/same.mkv", infoHash = HASH)

        assertEquals(candidates[0], next(listOf(sameTorrent, candidates[0]), failedInfoHash = HASH))
    }

    @Test
    fun noCandidateWhenEverySourceWasTried() {
        assertNull(next(candidates, triedKeys = candidates.map { it.sourceFallbackKey() }.toSet()))
    }

    @Test
    fun bestQualityFallbackSkipsTriedSourcesAndKeepsCzSkFirst() {
        val qualitySettings = PlayerSettings(
            streamAutoPlayFallbackOnFailure = true,
            streamAutoPlayMode = StreamAutoPlayMode.QUALITY_RANK,
            streamQualityRules = QualityRules.DEFAULT.copy(
                preferredLanguages = QualityRules.preferredLanguagesForAppLanguage("sk")
            )
        )
        val sk4k = stream(
            name = "SK 4K",
            url = "https://example.com/sk-4k.mkv",
            filename = "Movie.2024.2160p.WEB-DL.SK.dabing.HDR.HEVC-FLUX.mkv"
        )
        val cz1080 = stream(
            name = "CZ 1080",
            url = "https://example.com/cz-1080.mkv",
            filename = "Movie.2024.1080p.WEB-DL.CZ.dabing.DDP5.1.H.264-FLUX.mkv"
        )
        val en4k = stream(
            name = "EN 4K",
            url = "https://example.com/en-4k.mkv",
            filename = "Movie.2024.2160p.WEB-DL.ENG.DDP5.1.HEVC-FLUX.mkv"
        )
        val all = listOf(en4k, cz1080, sk4k)

        // The auto-selected SK 4K failed: the next try is the Czech source, not the English 4K,
        // and once that was tried too only the English source is left.
        assertEquals(
            cz1080,
            next(all, settings = qualitySettings, triedKeys = setOf(sk4k.sourceFallbackKey()))
        )
        assertEquals(
            en4k,
            next(
                all,
                settings = qualitySettings,
                triedKeys = setOf(sk4k.sourceFallbackKey(), cz1080.sourceFallbackKey())
            )
        )
        assertNull(
            next(all, settings = qualitySettings, triedKeys = all.map { it.sourceFallbackKey() }.toSet())
        )
    }

    @Test
    fun fallbackDefaultsAreBestQualitySevenFurtherSourcesAndFifteenSeconds() {
        val defaults = PlayerSettings()

        assertEquals(StreamAutoPlayMode.QUALITY_RANK, defaults.streamAutoPlayMode)
        assertTrue(defaults.streamAutoPlayFallbackOnFailure)
        assertTrue(defaults.streamAutoPlayFallbackActive)
        assertEquals(7, defaults.streamAutoPlayFallbackMaxSources)
        assertEquals(15, defaults.streamAutoPlayFallbackStartupTimeoutSeconds)
    }

    @Test
    fun regexModeOnlyFallsBackToMatchingSources() {
        val regexSettings = settings.copy(streamAutoPlayMode = StreamAutoPlayMode.REGEX_MATCH, streamAutoPlayRegex = "Source 3")

        assertEquals(candidates[2], next(candidates, settings = regexSettings))
    }

    private fun next(
        streams: List<Stream>,
        settings: PlayerSettings = this.settings,
        triedKeys: Set<String> = emptySet(),
        failedInfoHash: String? = null
    ) = nextSourceFallbackCandidate(
        streams = streams,
        settings = settings,
        installedAddonNames = setOf("Test"),
        triedKeys = triedKeys,
        failedAddonName = "Test",
        failedInfoHash = failedInfoHash
    )

    private companion object {
        const val HASH = "0123456789abcdef0123456789abcdef01234567"
    }
}
