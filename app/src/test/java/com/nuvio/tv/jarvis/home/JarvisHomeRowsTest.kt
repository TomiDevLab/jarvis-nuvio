package com.nuvio.tv.jarvis.home

import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisHomeRowsTest {
    private val titles = JarvisHomeRows.Titles(
        watching = "Čo pozerám",
        latestMovies = "Najnovšie filmy",
        latestSeries = "Najnovšie seriály a nové diely",
        czSkDubbing = "CZ/SK dabing",
        czSkSubtitles = "CZ/SK titulky",
        uhdHdr = "4K/HDR",
        becauseYouWatched = { "Pretože si pozeral $it" },
        comingSoon = "Čoskoro",
        csfdTop = "ČSFD top",
        kidsFamily = "Detské a rodinné",
        fairyTales = "Rozprávky",
        christmas = "Vianočné",
    )
    private val today: LocalDate = LocalDate.of(2026, 12, 13)

    private fun item(
        id: String,
        type: ContentType = ContentType.MOVIE,
        name: String = id,
        genres: List<String> = emptyList(),
        released: String? = null,
        releaseInfo: String? = null,
        rating: Float? = null,
        description: String? = null,
        country: String? = null,
        language: String? = null,
    ) = MetaPreview(
        id = id, type = type, name = name, poster = "https://img/$id.jpg",
        posterShape = PosterShape.POSTER, background = null, logo = null,
        description = description, releaseInfo = releaseInfo, imdbRating = rating,
        genres = genres, released = released, country = country, language = language,
    )

    private fun catalog(name: String, items: List<MetaPreview>, addon: String = "Addon") =
        CatalogRow(
            addonId = "addon-$name", addonName = addon, addonBaseUrl = "https://addon.example",
            catalogId = name.lowercase().replace(' ', '-'), catalogName = name,
            type = items.firstOrNull()?.type ?: ContentType.MOVIE, items = items, hasMore = true,
        )

    private fun build(
        rows: List<CatalogRow>,
        watched: List<JarvisHomeRows.Watched> = emptyList(),
        watching: List<MetaPreview> = emptyList(),
        newEpisodes: List<MetaPreview> = emptyList(),
        services: Set<JarvisHomeRows.StreamingService> =
            JarvisHomeRows.StreamingService.entries.toSet(),
    ) = JarvisHomeRows.build(rows, watched, titles, watching, newEpisodes, services, today)

    @Test fun categoryOrderAndSignals() {
        val rows = listOf(
            catalog("Popular", listOf(
                item("m1", released = "2026-11-01", rating = 8f, genres = listOf("Drama")),
                item("m2", released = "2026-10-01", rating = 7f, genres = listOf("Drama")),
                item("m3", released = "2026-09-01", rating = 9f, genres = listOf("Drama")),
                item("old", released = "1999-01-01", rating = 9.5f),
                item("future", released = "2027-02-01"),
                item("xmas", name = "Vianočná rozprávka", genres = listOf("Family", "Animation"),
                    country = "Slovakia", language = "sk", rating = 8.5f),
                item("tale2", name = "Pohádka o něčem", genres = listOf("Animation", "Family"),
                    country = "Czechia", rating = 8f),
                item("tale3", name = "Rozprávka tretia", genres = listOf("Animation", "Family"),
                    language = "cs", rating = 7.5f),
            )),
            catalog("Seriály CZ dabing", listOf(
                item("s1", ContentType.SERIES, released = "2026-12-01", rating = 8f),
                item("s2", ContentType.SERIES, released = "2026-11-15", rating = 7f),
                item("s3", ContentType.SERIES, released = "2026-11-01", rating = 7f),
            )),
            catalog("Filmy SK titulky 4K HDR", listOf(
                item("u1", released = "2026-08-01", rating = 8f),
            )),
            catalog("Netflix", listOf(item("n1", released = "2026-12-10", rating = 8f))),
            catalog("Voyo", listOf(item("v1", ContentType.SERIES, released = "2026-12-05"))),
            catalog("ČSFD najlepšie", listOf(
                item("c1", rating = 9f), item("c2", rating = 8f),
            )),
        )
        val watching = listOf(item("w1", ContentType.SERIES, name = "Pozeraný seriál"))
        val result = build(
            rows,
            watched = listOf(JarvisHomeRows.Watched("seed", "Seed film", listOf("Drama"))),
            watching = watching,
            newEpisodes = listOf(item("s1", ContentType.SERIES)),
        )
        assertEquals(
            listOf(
                "jarvis_watching", "jarvis_latest_movies", "jarvis_latest_series",
                "jarvis_czsk_dubbing", "jarvis_czsk_subtitles", "jarvis_4k_hdr",
                "jarvis_because_watched", "jarvis_coming_soon", "jarvis_csfd_top",
                "jarvis_kids_family", "jarvis_fairy_tales", "jarvis_christmas",
                "jarvis_streaming_netflix", "jarvis_streaming_voyo",
            ),
            result.map { it.catalogId },
        )
        val byId = result.associateBy { it.catalogId }
        assertEquals(listOf("w1"), byId.getValue("jarvis_watching").items.map { it.id })
        assertFalse(byId.getValue("jarvis_latest_movies").items.any { it.id == "old" })
        assertEquals("s1", byId.getValue("jarvis_latest_series").items.first().id)
        assertEquals(listOf("s1", "s2", "s3"), byId.getValue("jarvis_czsk_dubbing").items.map { it.id })
        assertEquals(listOf("u1"), byId.getValue("jarvis_czsk_subtitles").items.map { it.id })
        assertEquals(listOf("u1"), byId.getValue("jarvis_4k_hdr").items.map { it.id })
        assertEquals(listOf("future"), byId.getValue("jarvis_coming_soon").items.map { it.id })
        assertEquals(listOf("c1", "c2"), byId.getValue("jarvis_csfd_top").items.map { it.id })
        assertTrue(byId.getValue("jarvis_christmas").items.any { it.id == "xmas" })
        assertEquals(
            "jarvis-streaming://netflix",
            byId.getValue("jarvis_streaming_netflix").addonBaseUrl,
        )
        assertTrue(result.none { it.hasMore })
    }

    @Test fun hidesRowsWithoutSignalAndUnselectedServices() {
        val rows = listOf(
            catalog("Popular", listOf(
                item("m1", released = "2026-11-01"),
                item("m2", released = "2026-10-01"),
                item("m3", released = "2026-09-01"),
            )),
            catalog("Netflix", listOf(item("n1", released = "2026-12-10"))),
            catalog("Maximum action", listOf(item("a1", released = "2026-12-01"))),
        )
        val result = build(rows, services = emptySet())
        val ids = result.map { it.catalogId }
        assertTrue("jarvis_latest_movies" in ids)
        // No dabing/titulky/4K/ČSFD/kids/christmas signal -> hidden, not guessed.
        assertFalse(ids.any {
            it in setOf(
                "jarvis_czsk_dubbing", "jarvis_czsk_subtitles", "jarvis_4k_hdr",
                "jarvis_csfd_top", "jarvis_kids_family", "jarvis_christmas",
                "jarvis_watching", "jarvis_because_watched",
            )
        })
        // Unselected service hidden; "Maximum" must not match Max.
        assertFalse(ids.any { it.startsWith("jarvis_streaming_") })
    }

    @Test fun emptyCatalogsStillShowWatchingOnly() {
        val result = build(
            emptyList(),
            watching = listOf(item("w1", ContentType.SERIES)),
        )
        assertEquals(listOf("jarvis_watching"), result.map { it.catalogId })
    }

    @Test fun markerRoundTrip() {
        for (service in JarvisHomeRows.StreamingService.entries) {
            assertEquals(service, JarvisHomeRows.serviceFromMarker(service.marker))
        }
        assertEquals(null, JarvisHomeRows.serviceFromMarker("https://addon.example"))
        assertEquals(null, JarvisHomeRows.serviceFromMarker(null))
    }
}
