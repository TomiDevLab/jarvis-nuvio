package com.nuvio.tv.jarvis.car

import com.nuvio.tv.domain.model.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Test data only: invented titles/URLs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CarExternalProviderTest {

    private fun stream(
        title: String,
        url: String? = null,
        ytId: String? = null,
        infoHash: String? = null,
        externalUrl: String? = null,
    ) = Stream(
        name = "TestAddon",
        title = title,
        description = null,
        url = url,
        ytId = ytId,
        infoHash = infoHash,
        fileIdx = null,
        externalUrl = externalUrl,
        behaviorHints = null,
        addonName = "TestAddon",
        addonLogo = null,
    )

    @Test
    fun filmRefRoundTripsThroughCarItemId() {
        val ref = CarFilmRef(
            type = "series",
            videoId = "tt0000000:2:3",
            season = 2,
            episode = 3,
            positionMs = 123_456L,
            title = "Testovací seriál",
            subtitle = "S2E3 · Pokračovať v pozeraní",
            poster = "https://example.invalid/poster.jpg",
            contentId = "tt0000000",
        )
        assertEquals(ref, CarFilmRef.decode(ref.encode()))
        assertNull(CarFilmRef.decode("not-base64!!"))
        assertNull(CarFilmRef.decode(""))
    }

    @Test
    fun carPlayableFiltering() {
        assertTrue(
            CarFilmCandidates.isCarPlayable(
                stream("direct", url = "https://example.invalid/film.mkv"),
            ),
        )
        assertTrue(CarFilmCandidates.isCarPlayable(stream("yt", ytId = "testvideo01")))
        // Torrent-only needs the torrent engine: not car-playable.
        assertFalse(
            CarFilmCandidates.isCarPlayable(
                stream("torrent", infoHash = "0123456789abcdef0123456789abcdef01234567"),
            ),
        )
        // External/web links are not streams.
        assertFalse(
            CarFilmCandidates.isCarPlayable(
                stream("web", externalUrl = "https://example.invalid/watch"),
            ),
        )
        assertFalse(CarFilmCandidates.isCarPlayable(stream("empty")))
    }

    @Test
    fun rankingPutsCzechSlovakAudioFirst() {
        val english4k = stream(
            "Test.Movie.2024.2160p.WEB-DL.EN",
            url = "https://example.invalid/en.mkv",
        )
        val czech1080 = stream(
            "Test.Movie.2024.1080p.WEB-DL.CZ.Dabing",
            url = "https://example.invalid/cz.mkv",
        )
        val ranked = CarFilmCandidates.rank(listOf(english4k, czech1080))
        assertEquals(czech1080, ranked.first())
    }

    @Test
    fun mimeDetection() {
        assertEquals(
            "application/x-mpegURL",
            CarFilmCandidates.mimeFor("https://example.invalid/live.m3u8?token=test"),
        )
        assertEquals(
            "application/dash+xml",
            CarFilmCandidates.mimeFor("https://example.invalid/manifest.mpd"),
        )
        assertNull(CarFilmCandidates.mimeFor("https://example.invalid/film.mkv"))
    }
}
