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
        trending = "Trendy teraz",
        newReleases = "Nové vydania",
        top10Movies = { "Top 10 filmov dnes: $it" },
        top10Series = { "Top 10 seriálov dnes: $it" },
        action = "Akčné", comedy = "Komédie", drama = "Drámy",
        horror = "Horory", romance = "Romantické", documentary = "Dokumenty",
        awardWinners = "Ocenené", criticallyAcclaimed = "Kritikmi oceňované",
        anime = "Anime", international = "Medzinárodné",
        shortEvening = "Krátke na jeden večer",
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
        runtime: String? = null,
        poster: String? = "https://img/$id.jpg",
    ) = MetaPreview(
        id = id, type = type, name = name, poster = poster,
        posterShape = PosterShape.POSTER, background = null, logo = null,
        description = description, releaseInfo = releaseInfo, imdbRating = rating,
        genres = genres, released = released, country = country, language = language,
        runtime = runtime,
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
        country: String? = null,
        tmdbItems: Map<String, List<MetaPreview>> = emptyMap(),
        rowOrder: List<String> = JarvisHomeRows.DEFAULT_ROW_ORDER,
        hiddenRows: Set<String> = emptySet(),
    ) = JarvisHomeRows.build(
        rows, watched, titles, watching, newEpisodes, services, today,
        countryCode = country,
        countryName = country?.let { JarvisHomeRows.countryDisplayName(it, java.util.Locale("sk")) },
        tmdbItems = tmdbItems, rowOrder = rowOrder, hiddenRows = hiddenRows,
    )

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
                "jarvis_watching", "jarvis_evening", "jarvis_trending", "jarvis_new_releases",
                "jarvis_because_watched", "jarvis_latest_movies",
                "jarvis_latest_series", "jarvis_czsk_dubbing",
                "jarvis_czsk_subtitles", "jarvis_4k_hdr", "jarvis_genre_drama",
                "jarvis_critically_acclaimed", "jarvis_csfd_top",
                "jarvis_kids_family", "jarvis_fairy_tales",
                "jarvis_coming_soon", "jarvis_christmas",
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

    @Test fun top10FallbackUsesPopularityAndRealPosters() {
        val movies = (1..12).map { item("m$it", released = "2026-01-01", rating = 7f) } +
            item("noposter", released = "2026-12-01", rating = 9.9f, poster = null)
        val series = (1..11).map {
            item("s$it", ContentType.SERIES, released = "2026-01-01", rating = 7f)
        }
        // m12/s11 also appear in a second row -> popularity signal wins.
        val result = build(
            listOf(
                catalog("Popular", movies + series),
                catalog("Trending", listOf(movies[11], series.last())), // m12, not noposter
            ),
            country = "CH",
        )
        val byId = result.associateBy { it.catalogId }
        val topMovies = byId.getValue(JarvisHomeRows.ROW_TOP10_MOVIES)
        assertEquals(10, topMovies.items.size)
        assertEquals("m12", topMovies.items.first().id)
        assertFalse(topMovies.items.any { it.id == "noposter" })
        assertTrue(topMovies.catalogName.contains("Švajčiarsko"))
        val topSeries = byId.getValue(JarvisHomeRows.ROW_TOP10_SERIES)
        assertEquals(10, topSeries.items.size)
        assertEquals("s11", topSeries.items.first().id)
        // No country -> no Top 10 rows at all.
        val noCountry = build(listOf(catalog("Popular", movies)))
        assertFalse(noCountry.any { JarvisHomeRows.isTop10Row(it.catalogId) })
    }

    @Test fun tmdbItemsWinOverCatalogFallback() {
        val tmdbTop = (1..10).map { item("tmdb:$it", released = "2026-12-01") }
        val result = build(
            listOf(catalog("Popular", (1..12).map { item("m$it") })),
            country = "SK",
            tmdbItems = mapOf(JarvisHomeRows.ROW_TOP10_MOVIES to tmdbTop),
        )
        val top = result.first { it.catalogId == JarvisHomeRows.ROW_TOP10_MOVIES }
        assertEquals(tmdbTop.map { it.id }, top.items.map { it.id })
    }

    @Test fun genreAnimeInternationalShortAwardRows() {
        val items = listOf(
            item("a1", genres = listOf("Action"), runtime = "1h 35m", rating = 7f),
            item("a2", genres = listOf("Akčné"), runtime = "95 min", rating = 7f),
            item("a3", genres = listOf("Action"), runtime = "2h 40m", rating = 7f),
            item("c1", genres = listOf("Comedy"), runtime = "88", rating = 7f),
            item("c2", genres = listOf("Komédie"), rating = 7f),
            item("c3", genres = listOf("Comedy"), rating = 7f),
            item("an1", ContentType.SERIES, genres = listOf("Animation"),
                country = "Japan", language = "ja", rating = 8.5f),
            item("an2", ContentType.SERIES, genres = listOf("Anime"), rating = 8f),
            item("an3", genres = listOf("Animation"), language = "ja", rating = 8f),
            item("i1", language = "fr", country = "FR", rating = 7f),
            item("i2", language = "ko", country = "KR", rating = 7f),
            item("i3", language = "es", country = "ES", rating = 7f),
            item("oscar1", description = "Oscar winner", rating = 8.8f),
        )
        val result = build(listOf(catalog("Catalog", items)), country = "CH")
        val byId = result.associateBy { it.catalogId }
        assertEquals(
            setOf("a1", "a2", "a3"),
            byId.getValue(JarvisHomeRows.ROW_ACTION).items.map { it.id }.toSet(),
        )
        assertEquals(3, byId.getValue(JarvisHomeRows.ROW_COMEDY).items.size)
        assertEquals(
            setOf("an1", "an2", "an3"),
            byId.getValue(JarvisHomeRows.ROW_ANIME).items.map { it.id }.toSet(),
        )
        assertTrue(
            byId.getValue(JarvisHomeRows.ROW_INTERNATIONAL).items
                .map { it.id }.containsAll(listOf("i1", "i2", "i3"))
        )
        // Short: a1 (95), a2 (95), c1 (88); a3 is 160 min, others unknown.
        assertEquals(
            setOf("a1", "a2", "c1"),
            byId.getValue(JarvisHomeRows.ROW_SHORT).items.map { it.id }.toSet(),
        )
        assertEquals(
            listOf("oscar1"),
            byId.getValue(JarvisHomeRows.ROW_AWARD).items.map { it.id },
        )
        // No horror/romance/documentary signal -> hidden.
        assertFalse(byId.containsKey(JarvisHomeRows.ROW_HORROR))
        assertFalse(byId.containsKey(JarvisHomeRows.ROW_ROMANCE))
        assertFalse(byId.containsKey(JarvisHomeRows.ROW_DOCUMENTARY))
    }

    @Test fun userOrderAndHiddenRows() {
        val rows = listOf(
            catalog("Popular", (1..6).map {
                item("m$it", released = "2026-11-0$it", genres = listOf("Drama"))
            }),
        )
        val result = build(
            rows,
            rowOrder = listOf(JarvisHomeRows.ROW_DRAMA, JarvisHomeRows.ROW_TRENDING),
            hiddenRows = setOf(JarvisHomeRows.ROW_TRENDING),
        )
        assertEquals(JarvisHomeRows.ROW_DRAMA, result.first().catalogId)
        assertFalse(result.any { it.catalogId == JarvisHomeRows.ROW_TRENDING })
        // Row keys are unique in the default order (merged, no duplicates).
        assertEquals(
            JarvisHomeRows.DEFAULT_ROW_ORDER.size,
            JarvisHomeRows.DEFAULT_ROW_ORDER.distinct().size,
        )
    }

    @Test fun countrySignalsAndRuntimeParsing() {
        assertEquals("CH", JarvisHomeRows.countryFromSignals("ch", "sk", "sk", "Europe/Bratislava"))
        assertEquals("SK", JarvisHomeRows.countryFromSignals(null, "SK", "de", null))
        assertEquals("CZ", JarvisHomeRows.countryFromSignals("", null, "cz", null))
        assertEquals("CH", JarvisHomeRows.countryFromSignals(null, null, null, "Europe/Zurich"))
        assertEquals(null, JarvisHomeRows.countryFromSignals("xx", null, "zz", "America/New_York"))
        assertEquals(null, JarvisHomeRows.normalizeCountryCode("CHE"))
        assertEquals(95, JarvisHomeRows.parseRuntimeMinutes("1h 35m"))
        assertEquals(95, JarvisHomeRows.parseRuntimeMinutes("1:35"))
        assertEquals(88, JarvisHomeRows.parseRuntimeMinutes("88 min"))
        assertEquals(null, JarvisHomeRows.parseRuntimeMinutes(null))
        assertEquals(null, JarvisHomeRows.parseRuntimeMinutes("unknown"))
    }

    @Test fun eveningAndBecauseWatchedOnDevice() {
        val rows = listOf(
            catalog("Filmy CZ dabing", listOf(
                item("dub", rating = 7.5f, runtime = "95 min", genres = listOf("Akčný")),
                item("dub2", rating = 7.2f, runtime = "100 min", genres = listOf("Dráma")),
                item("dub3", rating = 7.1f, runtime = "90 min", genres = listOf("Komédia")),
            )),
            catalog("Popular", listOf(
                item("long", rating = 9f, runtime = "240 min", genres = listOf("Drama")),
                item("weak", rating = 5f, runtime = "90 min", genres = listOf("Drama")),
                item("seen", rating = 9f, runtime = "90 min", genres = listOf("Drama")),
                item("sim1", rating = 8f, runtime = "110 min", genres = listOf("Dráma", "Romantický")),
                item("sim2", rating = 8.5f, runtime = "110 min", genres = listOf("Drama")),
                item("sim3", rating = 7f, runtime = "110 min", genres = listOf("Horor")),
            )),
        )
        val result = build(
            rows,
            watched = listOf(
                JarvisHomeRows.Watched("seen", "Videný film", listOf("Drama", "Romance")),
                JarvisHomeRows.Watched("seen2", "Druhý film", listOf("Horror")),
            ),
        )
        val byId = result.associateBy { it.catalogId }
        val evening = byId.getValue(JarvisHomeRows.ROW_EVENING).items.map { it.id }
        // CZ/SK-dubbed first; too-long, weak and already-watched excluded.
        assertEquals(listOf("dub", "dub2", "dub3"), evening.take(3))
        assertFalse(evening.any { it in setOf("long", "weak", "seen") })
        val because = byId.getValue(JarvisHomeRows.ROW_BECAUSE)
        assertEquals("Pretože si pozeral Videný film", because.catalogName)
        // Slovak genre names match English watched genres; two shared
        // genres with the most recent title rank first, watched excluded.
        assertEquals("sim1", because.items.first().id)
        assertFalse(because.items.any { it.id == "seen" })
        assertTrue(because.items.any { it.id == "sim3" })
    }

    @Test fun freshTvCatalogsWithoutMetadataStillShowCategories() {
        // Fresh TV install: addon items with no dates and no genres.
        // Categories must still appear (latest movies/series, trending,
        // genre rows from catalog names) instead of an empty home.
        val rows = listOf(
            catalog("Action Movies", (1..5).map { item("a$it") }),
            catalog("Komédie", (1..4).map { item("k$it") }),
            catalog("Seriály", (1..5).map { item("s$it", ContentType.SERIES) }),
        )
        val ids = build(rows).map { it.catalogId }.toSet()
        assertTrue(JarvisHomeRows.ROW_LATEST_MOVIES in ids)
        assertTrue(JarvisHomeRows.ROW_LATEST_SERIES in ids)
        assertTrue(JarvisHomeRows.ROW_TRENDING in ids)
        assertTrue(JarvisHomeRows.ROW_ACTION in ids)
        assertTrue(JarvisHomeRows.ROW_COMEDY in ids)
    }
}
