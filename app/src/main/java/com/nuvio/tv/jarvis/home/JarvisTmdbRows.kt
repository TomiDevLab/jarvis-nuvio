package com.nuvio.tv.jarvis.home

import com.nuvio.tv.BuildConfig
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbDiscoverResult
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

/**
 * TMDB source for the Netflix-style home rows (see [JarvisHomeRows]).
 *
 * Honesty: Top 10 here is TMDB discover sorted by popularity among titles
 * streamable in the user's country (watch_region + flatrate/free/ads),
 * falling back to plain TMDB popularity when the region has too little
 * provider data. It is not Netflix's own Top 10 chart — Netflix offers no
 * such API to other apps, and we do not scrape it. Trending is TMDB
 * trending this week; New releases is TMDB now_playing/on_the_air for the
 * country; genres/acclaimed/anime/international/short are TMDB discover.
 *
 * Only runs when the build carries a TMDB key (BuildConfig.TMDB_API_KEY
 * from local.properties / CI secret). Without a key, or on any failure,
 * it returns nothing and the catalog-signal fallback in [JarvisHomeRows]
 * takes over. Results are cached in memory for 6 hours per
 * country+language; a failed attempt is not retried for 30 minutes, so
 * Home never waits on or hammers TMDB.
 */
object JarvisTmdbRows {
    private const val CACHE_TTL_MS = 6L * 60 * 60 * 1000
    private const val FAILURE_TTL_MS = 30L * 60 * 1000
    private const val MAX_ITEMS = 20

    private data class Cache(
        val key: String,
        val fetchedAtMs: Long,
        val rows: Map<String, List<MetaPreview>>,
    )

    @Volatile private var cache: Cache? = null
    @Volatile private var refreshingKey: String? = null

    private val api: TmdbApi by lazy {
        val client = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
        Retrofit.Builder()
            .baseUrl("https://api.themoviedb.org/3/")
            .client(client)
            .addConverterFactory(
                MoshiConverterFactory.create(
                    Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
                )
            )
            .build()
            .create(TmdbApi::class.java)
    }

    private fun cacheKey(country: String?, language: String) = "${country.orEmpty()}|$language"

    /** Cached rows for immediate rendering; empty when nothing fetched yet. */
    fun cached(country: String?, language: String): Map<String, List<MetaPreview>> =
        cache?.takeIf { it.key == cacheKey(country, language) }?.rows.orEmpty()

    fun needsRefresh(country: String?, language: String): Boolean {
        if (BuildConfig.TMDB_API_KEY.isBlank()) return false
        val key = cacheKey(country, language)
        if (refreshingKey == key) return false
        val current = cache?.takeIf { it.key == key } ?: return true
        val ttl = if (current.rows.isEmpty()) FAILURE_TTL_MS else CACHE_TTL_MS
        return System.currentTimeMillis() - current.fetchedAtMs > ttl
    }

    /**
     * Fetches all TMDB-backed rows (hidden rows are skipped). Returns the
     * rows now cached; empty map means no key / failure / no data.
     */
    suspend fun refresh(
        country: String?,
        language: String,
        hiddenRows: Set<String> = emptySet(),
    ): Map<String, List<MetaPreview>> {
        val key = cacheKey(country, language)
        if (BuildConfig.TMDB_API_KEY.isBlank()) return emptyMap()
        if (refreshingKey == key) return cached(country, language)
        refreshingKey = key
        try {
            val rows = fetchAll(country, language, hiddenRows)
            cache = Cache(key, System.currentTimeMillis(), rows)
            return rows
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            cache = Cache(key, System.currentTimeMillis(), emptyMap())
            return emptyMap()
        } finally {
            if (refreshingKey == key) refreshingKey = null
        }
    }

    private suspend fun fetchAll(
        country: String?,
        language: String,
        hiddenRows: Set<String>,
    ): Map<String, List<MetaPreview>> = coroutineScope {
        val gate = Semaphore(6)
        suspend fun <T> gated(block: suspend () -> T): T = gate.withPermit { block() }
        fun wanted(rowKey: String) = rowKey !in hiddenRows

        val jobs = mutableMapOf<String, kotlinx.coroutines.Deferred<List<MetaPreview>>>()
        fun job(rowKey: String, block: suspend () -> List<MetaPreview>) {
            if (wanted(rowKey)) jobs[rowKey] = async { gated(block) }
        }

        job(JarvisHomeRows.ROW_TRENDING) {
            val movies = results { api.getTrending("movie", KEY, 1, language) }
                .mapNotNull { r -> r.toPreview(ContentType.MOVIE)?.let { it to (r.popularity ?: 0.0) } }
            val series = results { api.getTrending("tv", KEY, 1, language) }
                .mapNotNull { r -> r.toPreview(ContentType.SERIES)?.let { it to (r.popularity ?: 0.0) } }
            (movies + series).sortedByDescending { it.second }.map { it.first }
                .distinctBy { it.id }.take(MAX_ITEMS)
        }
        job(JarvisHomeRows.ROW_TOP10_MOVIES) { top10(country, language, movie = true) }
        job(JarvisHomeRows.ROW_TOP10_SERIES) { top10(country, language, movie = false) }
        job(JarvisHomeRows.ROW_NEW_RELEASES) {
            val movies = results {
                api.getTitleList("movie", "now_playing", KEY, 1, language, country)
            }.mapNotNull { it.toPreview(ContentType.MOVIE) }
            val series = results {
                api.getTitleList("tv", "on_the_air", KEY, 1, language, country)
            }.mapNotNull { it.toPreview(ContentType.SERIES) }
            // Interleave so neither side buries the other.
            val merged = mutableListOf<MetaPreview>()
            for (i in 0 until maxOf(movies.size, series.size)) {
                movies.getOrNull(i)?.let(merged::add)
                series.getOrNull(i)?.let(merged::add)
            }
            merged.distinctBy { it.id }.take(MAX_ITEMS)
        }
        // Genre rows: movie + series discover by TMDB genre id.
        val genreRows = listOf(
            Triple(JarvisHomeRows.ROW_ACTION, "28", "10759"),
            Triple(JarvisHomeRows.ROW_COMEDY, "35", "35"),
            Triple(JarvisHomeRows.ROW_DRAMA, "18", "18"),
            Triple(JarvisHomeRows.ROW_HORROR, "27", "9648"),
            Triple(JarvisHomeRows.ROW_ROMANCE, "10749", "10766"),
            Triple(JarvisHomeRows.ROW_DOCUMENTARY, "99", "99"),
        )
        for ((rowKey, movieGenre, tvGenre) in genreRows) {
            job(rowKey) {
                val movies = discoverMovies(language, withGenres = movieGenre)
                val series = discoverTv(language, withGenres = tvGenre)
                mergeByPopularity(movies, series)
            }
        }
        job(JarvisHomeRows.ROW_ACCLAIMED) {
            val movies = discoverMovies(
                language, sortBy = "vote_average.desc", voteCountGte = 1500,
            )
            val series = discoverTv(
                language, sortBy = "vote_average.desc", voteCountGte = 800,
            )
            mergeByRating(movies, series)
        }
        job(JarvisHomeRows.ROW_ANIME) {
            val series = discoverTv(
                language, withGenres = "16", withOriginalLanguage = "ja",
            )
            val movies = discoverMovies(
                language, withGenres = "16", withOriginalLanguage = "ja",
            )
            mergeByPopularity(movies, series)
        }
        job(JarvisHomeRows.ROW_INTERNATIONAL) {
            val movies = discoverMovies(language)
                .filter { it.first.language !in LOCAL_LANGUAGES }
            val series = discoverTv(language)
                .filter { it.first.language !in LOCAL_LANGUAGES }
            mergeByPopularity(movies, series)
        }
        job(JarvisHomeRows.ROW_SHORT) {
            discoverMovies(language, runtimeGte = 40, runtimeLte = 100)
                .map { it.first }.take(MAX_ITEMS)
        }

        jobs.mapValues { (_, deferred) -> runCatching { deferred.await() }.getOrDefault(emptyList()) }
            .filterValues { it.isNotEmpty() }
    }

    private val KEY: String get() = BuildConfig.TMDB_API_KEY
    private val LOCAL_LANGUAGES = setOf("sk", "cs", "en", null, "")

    /** Popularity in the country; plain popularity if the region is thin. */
    private suspend fun top10(
        country: String?,
        language: String,
        movie: Boolean,
    ): List<MetaPreview> {
        suspend fun discover(region: String?, monetization: String?) =
            if (movie) {
                results {
                    api.discoverMovies(
                        apiKey = KEY, language = language, sortBy = "popularity.desc",
                        watchRegion = region,
                        withWatchMonetizationTypes = monetization,
                    )
                }.mapNotNull { it.toPreview(ContentType.MOVIE) }
            } else {
                results {
                    api.discoverTv(
                        apiKey = KEY, language = language, sortBy = "popularity.desc",
                        watchRegion = region,
                        withWatchMonetizationTypes = monetization,
                    )
                }.mapNotNull { it.toPreview(ContentType.SERIES) }
            }
        val regional = if (country != null) {
            discover(country, "flatrate|free|ads")
        } else {
            emptyList()
        }
        val chosen = if (regional.size >= 10) regional else discover(null, null)
        return chosen.distinctBy { it.id }.take(10)
    }

    private suspend fun discoverMovies(
        language: String,
        sortBy: String = "popularity.desc",
        withGenres: String? = null,
        withOriginalLanguage: String? = null,
        voteCountGte: Int? = null,
        runtimeGte: Int? = null,
        runtimeLte: Int? = null,
    ): List<Pair<MetaPreview, Double>> = results {
        api.discoverMovies(
            apiKey = KEY, language = language, sortBy = sortBy,
            withGenres = withGenres, withOriginalLanguage = withOriginalLanguage,
            voteCountGte = voteCountGte, runtimeGte = runtimeGte, runtimeLte = runtimeLte,
        )
    }.mapNotNull { result ->
        result.toPreview(ContentType.MOVIE)?.let { it to (result.popularity ?: 0.0) }
    }

    private suspend fun discoverTv(
        language: String,
        sortBy: String = "popularity.desc",
        withGenres: String? = null,
        withOriginalLanguage: String? = null,
        voteCountGte: Int? = null,
    ): List<Pair<MetaPreview, Double>> = results {
        api.discoverTv(
            apiKey = KEY, language = language, sortBy = sortBy,
            withGenres = withGenres, withOriginalLanguage = withOriginalLanguage,
            voteCountGte = voteCountGte,
        )
    }.mapNotNull { result ->
        result.toPreview(ContentType.SERIES)?.let { it to (result.popularity ?: 0.0) }
    }

    private fun mergeByPopularity(
        movies: List<Pair<MetaPreview, Double>>,
        series: List<Pair<MetaPreview, Double>>,
    ): List<MetaPreview> = (movies + series)
        .sortedByDescending { it.second }
        .map { it.first }
        .distinctBy { it.id }
        .take(MAX_ITEMS)

    private fun mergeByRating(
        movies: List<Pair<MetaPreview, Double>>,
        series: List<Pair<MetaPreview, Double>>,
    ): List<MetaPreview> = (movies + series)
        .map { it.first }
        .sortedWith(
            compareByDescending<MetaPreview> { it.imdbRating ?: 0f }
                .thenByDescending { it.voteCount ?: 0 }
        )
        .distinctBy { it.id }
        .take(MAX_ITEMS)

    private suspend fun results(
        call: suspend () -> retrofit2.Response<com.nuvio.tv.data.remote.api.TmdbDiscoverResponse>,
    ): List<TmdbDiscoverResult> =
        runCatching { call().body()?.results }.getOrNull().orEmpty()

    private fun TmdbDiscoverResult.toPreview(type: ContentType): MetaPreview? {
        val title = title?.takeIf { it.isNotBlank() }
            ?: name?.takeIf { it.isNotBlank() }
            ?: originalTitle?.takeIf { it.isNotBlank() }
            ?: originalName?.takeIf { it.isNotBlank() }
            ?: return null
        val posterUrl = posterPath?.takeIf { it.isNotBlank() }
            ?.let { "https://image.tmdb.org/t/p/w500$it" }
            ?: return null // real posters only in these rows
        val date = if (type == ContentType.MOVIE) releaseDate else firstAirDate
        return MetaPreview(
            id = "tmdb:$id",
            type = type,
            rawType = if (type == ContentType.MOVIE) "movie" else "series",
            name = title,
            poster = posterUrl,
            posterShape = PosterShape.POSTER,
            background = backdropPath?.takeIf { it.isNotBlank() }
                ?.let { "https://image.tmdb.org/t/p/w1280$it" },
            logo = null,
            description = overview?.takeIf { it.isNotBlank() },
            releaseInfo = date?.take(4),
            // TMDB vote average, shown where the UI shows a rating.
            imdbRating = voteAverage?.toFloat(),
            genres = genreIds.orEmpty().mapNotNull { GENRE_NAMES[it] },
            released = date?.takeIf { it.isNotBlank() },
            country = originCountry?.firstOrNull(),
            language = originalLanguage,
            voteCount = voteCount,
        )
    }

    // TMDB genre ids (movie + tv) -> English names the row builder matches.
    private val GENRE_NAMES = mapOf(
        28 to "Action", 10759 to "Action", 12 to "Adventure", 16 to "Animation",
        35 to "Comedy", 80 to "Crime", 99 to "Documentary", 18 to "Drama",
        10751 to "Family", 10762 to "Kids", 14 to "Fantasy", 36 to "History",
        27 to "Horror", 10402 to "Music", 9648 to "Mystery", 10749 to "Romance",
        10766 to "Romance", 878 to "Science Fiction", 10765 to "Science Fiction",
        53 to "Thriller", 10752 to "War", 37 to "Western",
    )
}
