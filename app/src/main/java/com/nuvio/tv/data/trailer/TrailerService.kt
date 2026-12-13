package com.nuvio.tv.data.trailer

import android.util.Log
import com.nuvio.tv.LocaleCache
import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.core.player.TrailerVideoPolicy
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.local.TmdbSettingsDataStore
import com.nuvio.tv.data.local.TrailerSettingsDataStore
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbRecommendationResult
import com.nuvio.tv.data.remote.api.TmdbVideoResult
import com.nuvio.tv.data.remote.api.TrailerApi
import java.time.Clock
import java.net.URI
import java.time.Instant
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private const val TAG = "TrailerService"
private const val TMDB_TRAILER_FALLBACK_LANGUAGE = "en-US"
private val YOUTUBE_SOURCE_CACHE_TTL: Duration = Duration.ofHours(3)
private val YOUTUBE_VIDEO_ID_REGEX = Regex("^[a-zA-Z0-9_-]{11}$")
private const val MAX_YOUTUBE_CANDIDATES = 3

// Top level so the lambda doesn't capture the TrailerService instance from its constructor call.
private fun trailerHeightCap(trailerSettingsDataStore: TrailerSettingsDataStore): suspend () -> Int = {
    val allow4k = runCatching { trailerSettingsDataStore.settings.first().allow4k }.getOrDefault(true)
    TrailerVideoPolicy.maxTrailerVideoHeight(allow4k)
}

@Singleton
class TrailerService(
    private val trailerApi: TrailerApi,
    private val tmdbApi: TmdbApi,
    private val inAppYouTubeExtractor: InAppYouTubeExtractor,
    private val tmdbSettingsDataStore: TmdbSettingsDataStore,
    private val tmdbService: TmdbService,
    private val clock: Clock = Clock.systemUTC(),
    private val maxTrailerVideoHeight: suspend () -> Int = { Int.MAX_VALUE }
) {
    @Inject
    constructor(
        trailerApi: TrailerApi,
        tmdbApi: TmdbApi,
        inAppYouTubeExtractor: InAppYouTubeExtractor,
        tmdbSettingsDataStore: TmdbSettingsDataStore,
        tmdbService: TmdbService,
        trailerSettingsDataStore: TrailerSettingsDataStore
    ) : this(
        trailerApi = trailerApi,
        tmdbApi = tmdbApi,
        inAppYouTubeExtractor = inAppYouTubeExtractor,
        tmdbSettingsDataStore = tmdbSettingsDataStore,
        tmdbService = tmdbService,
        clock = Clock.systemUTC(),
        maxTrailerVideoHeight = trailerHeightCap(trailerSettingsDataStore)
    )

    // Cache: "title|year|tmdbId|type|maxHeight" -> trailer playback source (NEGATIVE_CACHE sentinel for misses).
    // The height is part of the key so toggling 4K trailers takes effect without a restart.
    private val cache = ConcurrentHashMap<String, TrailerPlaybackSource>()
    private val NEGATIVE_CACHE = TrailerPlaybackSource(videoUrl = "")
    // Time-bound cache: youtubeVideoId -> resolved playback source (success-only)
    private val youtubeSourceCache = ConcurrentHashMap<String, CachedTrailerPlaybackSource>()
    // Extractions running right now, by the same key as youtubeSourceCache
    private val inFlightYoutubeSources = ConcurrentHashMap<String, CompletableDeferred<TrailerPlaybackSource?>>()

    /**
     * True while YouTube is refusing requests. A missing trailer then says nothing about the
     * title, so callers should not remember it as "no trailer".
     */
    fun isRateLimited(): Boolean = inAppYouTubeExtractor.isRateLimited()

    /**
     * Search for a trailer by title, year, tmdbId, and type.
     * Returns the trailer playback source (video URL + optional separate audio URL) or null.
     */
    suspend fun getTrailerPlaybackSource(
        title: String,
        year: String? = null,
        tmdbId: String? = null,
        type: String? = null,
        ignoreUseTrailersGate: Boolean = false,
        bypassCache: Boolean = false
    ): TrailerPlaybackSource? = withContext(Dispatchers.IO) {
        if (!AppFeaturePolicy.youTubeTrailerPlaybackEnabled) return@withContext null
        // Read the TMDB settings once and reuse for both the "Disable Trailers"
        // gate and the trailer language lookup below. The gate respects the
        // user's "Disable Trailers in TMDB Enrichment" toggle: the TMDB path
        // below is the only trailer source surfaced through this function,
        // so when the toggle is off we return no trailer at all rather than
        // silently falling through to TMDB's /videos endpoint. See #1647.
        // Post-play recommendations bypass this gate because they have no
        // meta-addon trailer to fall back on.
        val tmdbSettings = runCatching { tmdbSettingsDataStore.settings.first() }.getOrNull()
        if (!ignoreUseTrailersGate && tmdbSettings?.useTrailers != true) {
            Log.d(TAG, "Trailers disabled in TMDB enrichment settings; skipping lookup")
            return@withContext null
        }
        val tmdbLanguage = effectiveTrailerLanguage(normalizeTmdbTrailerLanguage(tmdbSettings?.language))

        val cacheKey = "$title|$year|$tmdbId|$type|$tmdbLanguage|${maxTrailerVideoHeight()}"

        if (!bypassCache) cache[cacheKey]?.let { cached ->
            val hit = cached !== NEGATIVE_CACHE
            Log.d(TAG, "Cache hit for $cacheKey: $hit")
            return@withContext if (hit) cached else null
        }

        try {
            Log.d(TAG, "Searching trailer: title=$title, year=$year, tmdbId=$tmdbId, type=$type")

            // TMDB-first path. Gated on `useTrailers` above so the
            // user's toggle in TMDB enrichment settings is honored.
            val tmdbSource = getTrailerPlaybackSourceFromTmdbId(
                tmdbId = tmdbId,
                type = type,
                title = title,
                year = year,
                languageOverride = tmdbLanguage
            )
            if (tmdbSource != null) {
                cache[cacheKey] = tmdbSource
                return@withContext tmdbSource
            }
            // Fallback: many addon ids are neither IMDb nor TMDB ids, so
            // ensureTmdbId returns null and the lookup above never runs —
            // the poster then simply never got a trailer. Search TMDB by
            // title (+year) and resolve that title's videos instead.
            val searchedSource = searchTmdbIdByTitle(title, year, type)?.let { foundId ->
                if (foundId.toString() == tmdbId) {
                    null
                } else {
                    getTrailerPlaybackSourceFromTmdbId(
                        tmdbId = foundId.toString(),
                        type = type,
                        title = title,
                        year = year,
                        languageOverride = tmdbLanguage
                    )
                }
            }
            if (searchedSource != null) {
                cache[cacheKey] = searchedSource
                return@withContext searchedSource
            }
            Log.w(TAG, "TMDB path exhausted; no YouTube trailer key resolved for backend /trailer fallback")
            // A miss while YouTube is rate limiting says nothing about the
            // title, so it isn't cached; other misses are, keyed by
            // title/year/id so a later enrichment with a real TMDB id retries.
            if (!inAppYouTubeExtractor.isRateLimited()) {
                cache[cacheKey] = NEGATIVE_CACHE
            }
            null
        } catch (e: kotlinx.coroutines.CancellationException) {
            // The detail screen cancels the previous trailer job every time it starts a new
            // one, so this is routine. Swallowing it returned null, which the caller cannot
            // tell apart from "this title has no trailer" -- it wrote that null over a URL a
            // later job had already resolved, and the NEGATIVE_CACHE line above pinned the
            // miss for the rest of the process, so the trailer button stayed gone.
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching trailer for $title: ${e.message}", e)
            null
        }
    }

    /**
     * Search for a trailer and return its primary video URL for existing call sites.
     */
    suspend fun getTrailerUrl(
        title: String,
        year: String? = null,
        tmdbId: String? = null,
        type: String? = null
    ): String? {
        return getTrailerPlaybackSource(
            title = title,
            year = year,
            tmdbId = tmdbId,
            type = type
        )?.videoUrl
    }

    suspend fun getExternalTrailerUrl(
        tmdbId: String?,
        type: String?
    ): String? = withContext(Dispatchers.IO) {
        // Parse the id first so an invalid/null tmdbId short-circuits without
        // touching the settings DataStore at all.
        val numericTmdbId = tmdbId?.toIntOrNull() ?: return@withContext null
        // Read settings once and use for both the "Disable Trailers" gate and
        // the trailer language. See #1647 for the gate rationale.
        val tmdbSettings = runCatching { tmdbSettingsDataStore.settings.first() }.getOrNull()
        if (tmdbSettings?.useTrailers != true) {
            return@withContext null
        }
        val mediaType = normalizeTmdbMediaType(type)
        val tmdbLanguage = effectiveTrailerLanguage(normalizeTmdbTrailerLanguage(tmdbSettings.language))
        val tmdbResults = when (mediaType) {
            "movie" -> fetchTmdbMovieVideos(numericTmdbId, tmdbLanguage)
            "tv" -> fetchTmdbTvVideos(numericTmdbId, tmdbLanguage)
            else -> fetchTmdbMovieVideos(numericTmdbId, tmdbLanguage) + fetchTmdbTvVideos(numericTmdbId, tmdbLanguage)
        }
        rankTmdbVideoCandidates(tmdbResults, preferredLanguageCode = tmdbLanguage)
            .firstOrNull()
            ?.key
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.let { "https://www.youtube.com/watch?v=$it" }
    }

    /**
     * TMDB-first resolution using /movie/{id}/videos or /tv/{id}/videos.
     */
    suspend fun getTrailerPlaybackSourceFromTmdbId(
        tmdbId: String?,
        type: String?,
        title: String? = null,
        year: String? = null,
        languageOverride: String? = null
    ): TrailerPlaybackSource? = withContext(Dispatchers.IO) {
        val numericTmdbId = tmdbId?.toIntOrNull() ?: return@withContext null
        val mediaType = normalizeTmdbMediaType(type)
        val tmdbLanguage = languageOverride ?: getPreferredTmdbTrailerLanguage()
        Log.d(
            TAG,
            "TMDB trailer lookup start: tmdbId=$numericTmdbId type=${mediaType ?: "unknown"} language=$tmdbLanguage"
        )

        val tmdbResults = when (mediaType) {
            "movie" -> fetchTmdbMovieVideos(numericTmdbId, tmdbLanguage)
            "tv" -> fetchTmdbTvVideos(numericTmdbId, tmdbLanguage)
            else -> fetchTmdbMovieVideos(numericTmdbId, tmdbLanguage) + fetchTmdbTvVideos(numericTmdbId, tmdbLanguage)
        }

        val candidates = rankTmdbVideoCandidates(tmdbResults, preferredLanguageCode = tmdbLanguage)
        Log.d(TAG, "TMDB candidate count: ${candidates.size}")

        // Big titles list a dozen trailers and teasers. When the best few all fail, the rest
        // almost always fail the same way, and trying them only adds YouTube requests.
        for (candidate in candidates.take(MAX_YOUTUBE_CANDIDATES)) {
            if (inAppYouTubeExtractor.isRateLimited()) {
                Log.w(TAG, "YouTube is rate limiting, not trying the remaining TMDB candidates")
                break
            }
            val key = candidate.key?.trim().orEmpty()
            if (key.isBlank()) continue
            Log.d(
                TAG,
                "TMDB selected candidate: type=${candidate.type.orEmpty()} " +
                    "official=${candidate.official == true} key=${obfuscateYoutubeKey(key)}"
            )

            val youtubeUrl = "https://www.youtube.com/watch?v=$key"
            val source = getTrailerPlaybackSourceFromYouTubeUrl(
                youtubeUrl = youtubeUrl,
                title = title,
                year = year
            )
            if (source != null) {
                return@withContext source
            }

            Log.d(
                TAG,
                "TMDB candidate extraction failed, trying next: key=${obfuscateYoutubeKey(key)}"
            )
        }

        null
    }

    /**
     * Resolve a YouTube trailer URL to a playback source (prefers in-app extraction).
     */
    suspend fun getTrailerPlaybackSourceFromYouTubeUrl(
        youtubeUrl: String,
        title: String? = null,
        year: String? = null
    ): TrailerPlaybackSource? = withContext(Dispatchers.IO) {
        if (!AppFeaturePolicy.youTubeTrailerPlaybackEnabled) return@withContext null
        try {
            val maxHeight = maxTrailerVideoHeight()
            val youtubeKey = extractYouTubeVideoId(youtubeUrl)
            // Same video, different source per height cap, so the cap is part of the cache key.
            val sourceCacheKey = youtubeKey?.takeIf { it.isNotBlank() }?.let { "$it|$maxHeight" }
                ?: return@withContext resolveYouTubeSource(youtubeUrl, null, maxHeight, title, year)

            getValidCachedYoutubeSource(sourceCacheKey)?.let { cached ->
                Log.d(TAG, "YouTube cache hit for key=${obfuscateYoutubeKey(youtubeKey.orEmpty())}")
                return@withContext cached.copy(youtubeKey = youtubeKey)
            }

            resolveYouTubeSourceOnce(sourceCacheKey) {
                // Re-check: another caller may have just finished this video.
                getValidCachedYoutubeSource(sourceCacheKey)
                    ?: resolveYouTubeSource(youtubeUrl, sourceCacheKey, maxHeight, title, year)
            }?.copy(youtubeKey = youtubeKey)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error getting trailer from YouTube: ${e.message}", e)
            null
        }
    }

    /**
     * The home hero, the focused card and the detail screen can all ask for the same video at
     * once. Only one of them runs [resolve]; the others wait for its result. The work stays in
     * the first caller's coroutine, so cancelling it still stops the requests; a waiting caller
     * then takes the work over.
     */
    private suspend fun resolveYouTubeSourceOnce(
        sourceCacheKey: String,
        resolve: suspend () -> TrailerPlaybackSource?
    ): TrailerPlaybackSource? {
        while (true) {
            val pending = CompletableDeferred<TrailerPlaybackSource?>()
            val inFlight = inFlightYoutubeSources.putIfAbsent(sourceCacheKey, pending)
            if (inFlight == null) {
                try {
                    return resolve().also { pending.complete(it) }
                } catch (e: Throwable) {
                    pending.completeExceptionally(e)
                    throw e
                } finally {
                    inFlightYoutubeSources.remove(sourceCacheKey, pending)
                }
            }
            try {
                return inFlight.await()
            } catch (e: kotlinx.coroutines.CancellationException) {
                // Rethrows if this caller was cancelled; otherwise the one doing the work was.
                currentCoroutineContext().ensureActive()
            }
        }
    }

    private suspend fun resolveYouTubeSource(
        youtubeUrl: String,
        sourceCacheKey: String?,
        maxHeight: Int,
        title: String?,
        year: String?
    ): TrailerPlaybackSource? {
        Log.d(TAG, "Attempting in-app YouTube extraction for ${summarizeUrl(youtubeUrl)}")
        val localSource = inAppYouTubeExtractor.extractPlaybackSource(youtubeUrl, maxHeight)
        if (localSource != null) {
            if (sourceCacheKey != null) {
                youtubeSourceCache[sourceCacheKey] = CachedTrailerPlaybackSource(
                    playbackSource = localSource,
                    cachedAt = Instant.now(clock),
                    expiresAt = extractUrlExpireInstant(localSource)
                )
            }
            Log.d(
                TAG,
                "Using in-app YouTube source for ${summarizeUrl(youtubeUrl)} " +
                    "(audioPresent=${!localSource.audioUrl.isNullOrBlank()})"
            )
            return localSource
        }

        // Fallback to remote trailer resolver if in-app extraction fails.
        Log.w(TAG, "In-app extraction failed, falling back to backend resolver for ${summarizeUrl(youtubeUrl)}")
        val response = trailerApi.getTrailer(youtubeUrl = youtubeUrl, title = title, year = year)
        if (!response.isSuccessful) {
            Log.w(TAG, "Backend trailer fallback failed (${response.code()}) for ${summarizeUrl(youtubeUrl)}")
            return null
        }

        val fallbackUrl = response.body()?.url ?: return null
        if (!isValidUrl(fallbackUrl)) return null

        val fallbackSource = TrailerPlaybackSource(videoUrl = fallbackUrl)
        if (sourceCacheKey != null) {
            youtubeSourceCache[sourceCacheKey] = CachedTrailerPlaybackSource(
                playbackSource = fallbackSource,
                cachedAt = Instant.now(clock),
                expiresAt = extractUrlExpireInstant(fallbackSource)
            )
        }
        Log.d(TAG, "Using backend fallback source for ${summarizeUrl(youtubeUrl)}")
        return fallbackSource
    }

    /**
     * Compatibility method for existing callers expecting a single URL.
     */
    suspend fun getTrailerFromYouTubeUrl(
        youtubeUrl: String,
        title: String? = null,
        year: String? = null
    ): String? {
        return getTrailerPlaybackSourceFromYouTubeUrl(
            youtubeUrl = youtubeUrl,
            title = title,
            year = year
        )?.videoUrl
    }

    /** TMDB title search used when the catalog id carries no IMDb/TMDB id. */
    private suspend fun searchTmdbIdByTitle(
        title: String,
        year: String?,
        type: String?
    ): Int? {
        val query = title.trim().takeIf { it.isNotBlank() } ?: return null
        val yearInt = year?.trim()?.take(4)?.toIntOrNull()
        val mediaType = normalizeTmdbMediaType(type)
        suspend fun searchMovie(): List<TmdbRecommendationResult> = try {
            val response = tmdbApi.searchMovies(
                apiKey = tmdbService.apiKey(),
                query = query,
                year = yearInt
            )
            if (response.isSuccessful) response.body()?.results.orEmpty() else emptyList()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        suspend fun searchTv(): List<TmdbRecommendationResult> = try {
            val response = tmdbApi.searchTvByName(
                apiKey = tmdbService.apiKey(),
                query = query,
                year = yearInt
            )
            if (response.isSuccessful) response.body()?.results.orEmpty() else emptyList()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        val results = when (mediaType) {
            "movie" -> searchMovie()
            "tv" -> searchTv()
            else -> searchMovie() + searchTv()
        }
        return pickTmdbSearchMatch(results, query, yearInt)?.also {
            Log.d(TAG, "TMDB title search matched '$query' (${yearInt ?: "?"}) -> $it")
        }
    }

    // TMDB /videos is language-filtered, so a CZ/SK dubbed trailer only
    // shows up when asked for in cs/sk. Fetch the preferred language first;
    // unless it already contains a CZ/SK dubbed trailer, also ask cs, sk
    // and en and merge (ranking then prefers CZ/SK dubbed, then CZ/SK,
    // then the preferred/original language).
    private suspend fun fetchTmdbMovieVideos(tmdbId: Int, preferredLanguage: String): List<TmdbVideoResult> {
        val first = fetchTmdbMovieVideosOnce(tmdbId, preferredLanguage)
        if (hasCzSkDubbedTrailer(first)) return first
        val extra = trailerFetchLanguages(preferredLanguage)
            .filterNot { it.equals(preferredLanguage, ignoreCase = true) }
            .flatMap { fetchTmdbMovieVideosOnce(tmdbId, it) }
        return (first + extra).distinctBy { it.key ?: it.id }
    }

    private suspend fun fetchTmdbTvVideos(tmdbId: Int, preferredLanguage: String): List<TmdbVideoResult> {
        val first = fetchTmdbTvVideosOnce(tmdbId, preferredLanguage)
        if (hasCzSkDubbedTrailer(first)) return first
        val extra = trailerFetchLanguages(preferredLanguage)
            .filterNot { it.equals(preferredLanguage, ignoreCase = true) }
            .flatMap { fetchTmdbTvVideosOnce(tmdbId, it) }
        return (first + extra).distinctBy { it.key ?: it.id }
    }

    private suspend fun fetchTmdbMovieVideosOnce(tmdbId: Int, language: String): List<TmdbVideoResult> {
        return try {
            val response = tmdbApi.getMovieVideos(
                movieId = tmdbId,
                apiKey = tmdbService.apiKey(),
                language = language
            )
            if (!response.isSuccessful) {
                Log.w(TAG, "TMDB movie videos request failed ($tmdbId/$language): ${response.code()}")
                emptyList()
            } else {
                response.body()?.results.orEmpty()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "TMDB movie videos error ($tmdbId/$language): ${e.message}")
            emptyList()
        }
    }

    private suspend fun fetchTmdbTvVideosOnce(tmdbId: Int, language: String): List<TmdbVideoResult> {
        return try {
            val response = tmdbApi.getTvVideos(
                tvId = tmdbId,
                apiKey = tmdbService.apiKey(),
                language = language
            )
            if (!response.isSuccessful) {
                Log.w(TAG, "TMDB tv videos request failed ($tmdbId/$language): ${response.code()}")
                emptyList()
            } else {
                response.body()?.results.orEmpty()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "TMDB tv videos error ($tmdbId/$language): ${e.message}")
            emptyList()
        }
    }

    private suspend fun getPreferredTmdbTrailerLanguage(): String {
        val rawLanguage = runCatching { tmdbSettingsDataStore.settings.first().language }.getOrNull()
        return effectiveTrailerLanguage(normalizeTmdbTrailerLanguage(rawLanguage))
    }

    /** App language cs/sk wins for trailers (CZ/SK dubbed/subtitled first). */
    private fun effectiveTrailerLanguage(tmdbLanguage: String): String =
        when (LocaleCache.localeTag.substringBefore('-').lowercase()) {
            "sk" -> "sk-SK"
            "cs" -> "cs-CZ"
            else -> tmdbLanguage
        }

    private fun isValidUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return url.startsWith("http://") || url.startsWith("https://")
    }

    private fun summarizeUrl(url: String): String {
        return runCatching {
            val uri = URI(url)
            val host = uri.host ?: "unknown-host"
            val path = uri.path ?: "/"
            "$host$path"
        }.getOrDefault(url.take(80))
    }

    private fun obfuscateYoutubeKey(key: String): String {
        if (key.length <= 4) return "****"
        return "***${key.takeLast(4)}"
    }

    private fun getValidCachedYoutubeSource(youtubeKey: String): TrailerPlaybackSource? {
        val cached = youtubeSourceCache[youtubeKey] ?: return null
        val now = Instant.now(clock)

        // Use URL expire timestamp if available, otherwise fall back to TTL
        val expired = cached.expiresAt?.let { now.isAfter(it) }
            ?: (Duration.between(cached.cachedAt, now) > YOUTUBE_SOURCE_CACHE_TTL)

        if (!expired) {
            return cached.playbackSource
        }

        youtubeSourceCache.remove(youtubeKey, cached)
        return null
    }

    fun clearCache() {
        cache.clear()
        youtubeSourceCache.clear()
    }

    /**
     * Extracts the YouTube URL expiration timestamp from the `/expire/EPOCH/` path segment.
     */
    private fun extractUrlExpireInstant(source: TrailerPlaybackSource): Instant? {
        val url = source.videoUrl
        val expireRegex = Regex("/expire/(\\d+)/")
        val match = expireRegex.find(url) ?: return null
        val epoch = match.groupValues[1].toLongOrNull() ?: return null
        return Instant.ofEpochSecond(epoch)
    }

    private fun extractYouTubeVideoId(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.matches(YOUTUBE_VIDEO_ID_REGEX)) return trimmed

        return runCatching {
            val uri = URI(trimmed)
            val host = uri.host?.lowercase()?.removePrefix("www.") ?: return@runCatching null
            when {
                host == "youtu.be" -> {
                    val id = uri.path?.trim('/')?.substringBefore('/')?.trim().orEmpty()
                    id.takeIf { it.matches(YOUTUBE_VIDEO_ID_REGEX) }
                }

                host == "youtube.com" || host.endsWith(".youtube.com") -> {
                    val path = uri.path.orEmpty()
                    val query = uri.rawQuery.orEmpty()

                    if (path.startsWith("/watch")) {
                        query.split("&")
                            .asSequence()
                            .mapNotNull { entry ->
                                val index = entry.indexOf('=')
                                if (index <= 0) return@mapNotNull null
                                val key = entry.substring(0, index)
                                val value = entry.substring(index + 1)
                                if (key == "v") value else null
                            }
                            .firstOrNull { it.matches(YOUTUBE_VIDEO_ID_REGEX) }
                    } else {
                        val segments = path.trim('/').split("/")
                        val candidate = when (segments.firstOrNull()?.lowercase()) {
                            "embed", "shorts", "live" -> segments.getOrNull(1)
                            else -> null
                        }
                        candidate?.takeIf { it.matches(YOUTUBE_VIDEO_ID_REGEX) }
                    }
                }

                else -> null
            }
        }.getOrNull()
    }

    private data class CachedTrailerPlaybackSource(
        val playbackSource: TrailerPlaybackSource,
        val cachedAt: Instant,
        val expiresAt: Instant? = null
    )
}

internal fun normalizeTmdbTrailerLanguage(language: String?): String {
    val normalized = language
        ?.trim()
        ?.replace('_', '-')
        ?.takeIf { it.isNotBlank() }
        ?: return TMDB_TRAILER_FALLBACK_LANGUAGE

    val formatted = if (normalized.contains('-')) {
        val parts = normalized.split("-", limit = 2)
        val locale = parts[0].lowercase()
        val region = parts.getOrNull(1)?.uppercase()?.takeIf { it.isNotBlank() }
        if (region != null) "$locale-$region" else locale
    } else {
        normalized.lowercase()
    }

    if (formatted == "en") return TMDB_TRAILER_FALLBACK_LANGUAGE

    // Map codes unsupported by TMDB to their closest equivalent
    return when (formatted) {
        "es-419" -> "es-MX"
        else -> formatted
    }
}

internal fun normalizeTmdbMediaType(type: String?): String? {
    return when (type?.lowercase()) {
        "movie", "film" -> "movie"
        "tv", "series", "show", "tvshow" -> "tv"
        else -> null
    }
}

/**
 * Languages to ask TMDB /videos for, best first. For a cs/sk app: that
 * language, then the other of cs/sk (dubbed trailer may only exist in
 * one), then English. E.g. sk -> [sk-SK, cs-CZ, en-US],
 * cs -> [cs-CZ, sk-SK, en-US]. Other languages keep the old behaviour:
 * preferred, then English.
 */
internal fun trailerFetchLanguages(preferredLanguageCode: String): List<String> {
    val preferred = normalizeTmdbTrailerLanguage(preferredLanguageCode)
    val base = preferred.substringBefore('-').lowercase()
    val czSk = when (base) {
        "cs" -> listOf("cs-CZ", "sk-SK")
        else -> listOf("sk-SK", "cs-CZ")
    }
    return buildList {
        if (base == "cs" || base == "sk") {
            addAll(czSk)
        } else {
            add(preferred)
        }
        add(TMDB_TRAILER_FALLBACK_LANGUAGE)
    }.distinctBy { it.lowercase() }
}

private fun isCzSkLanguage(iso6391: String?): Boolean =
    iso6391?.trim()?.lowercase() in setOf("cs", "sk")

private fun trailerNameLooksDubbed(name: String?): Boolean {
    val normalized = normalizeTrailerTitle(name)
    return listOf("dabing", "dabovany", "dabovana", "dubbed", "cz dab", "sk dab")
        .any { it in normalized }
}

private fun hasCzSkDubbedTrailer(results: List<TmdbVideoResult>): Boolean =
    results.any { isCzSkLanguage(it.iso6391) && trailerNameLooksDubbed(it.name) }

/**
 * Ranks TMDB trailer candidates: CZ/SK dubbed first (app language of cs/sk
 * first), then other CZ/SK (localized/subtitled), then the preferred
 * language, then English/original, then anything else. Inside a language
 * tier: trailer before teaser, official first, bigger, newer.
 */
internal fun rankTmdbVideoCandidates(
    results: List<TmdbVideoResult>,
    preferredLanguageCode: String = TMDB_TRAILER_FALLBACK_LANGUAGE
): List<TmdbVideoResult> {
    val preferredLanguage = preferredLanguageCode.substringBefore('-').lowercase()
    // CZ/SK priority only for a cs/sk app; other languages keep their
    // preferred/original trailer first.
    val czSkOrder = when (preferredLanguage) {
        "cs" -> listOf("cs", "sk")
        "sk" -> listOf("sk", "cs")
        else -> emptyList()
    }

    fun languageTier(video: TmdbVideoResult): Int {
        val lang = video.iso6391?.trim()?.lowercase()
        val czSkIndex = czSkOrder.indexOf(lang)
        return when {
            czSkIndex >= 0 && trailerNameLooksDubbed(video.name) -> czSkIndex
            czSkIndex >= 0 -> 2 + czSkIndex
            lang != null && lang == preferredLanguage -> 4
            lang == "en" -> 5
            else -> 6
        }
    }

    return results
        .asSequence()
        .filter { (it.site ?: "").equals("YouTube", ignoreCase = true) }
        .filter { !it.key.isNullOrBlank() }
        .filter {
            val normalizedType = it.type?.trim()?.lowercase()
            normalizedType == "trailer" || normalizedType == "teaser"
        }
        .distinctBy { it.key }
        .sortedWith(
            compareBy<TmdbVideoResult> { languageTier(it) }
                .thenBy { videoTypePriority(it.type) }
                .thenBy { if (it.official == true) 0 else 1 }
                .thenByDescending { it.size ?: 0 }
                .thenByDescending { parsePublishedAtEpoch(it.publishedAt) }
        )
        .toList()
}

private fun videoTypePriority(type: String?): Int {
    return when (type?.trim()?.lowercase()) {
        "trailer" -> 0
        "teaser" -> 1
        else -> 2
    }
}

private fun parsePublishedAtEpoch(value: String?): Long {
    if (value.isNullOrBlank()) return Long.MIN_VALUE
    return runCatching { Instant.parse(value).toEpochMilli() }.getOrDefault(Long.MIN_VALUE)
}


/** Normalised title comparison for TMDB search matches (case/diacritic/punctuation-insensitive). */
internal fun normalizeTrailerTitle(title: String?): String =
    java.text.Normalizer.normalize(title.orEmpty(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()

/**
 * Picks the TMDB search result that is actually this title: exact normalised
 * title (or original title) first, year agreement breaks ties, popularity
 * (vote count) last. Returns null rather than guessing a different title's
 * trailer when nothing matches the name.
 */
internal fun pickTmdbSearchMatch(
    results: List<TmdbRecommendationResult>,
    title: String,
    year: Int?
): Int? {
    val wanted = normalizeTrailerTitle(title)
    if (wanted.isBlank()) return null
    fun resultYear(result: TmdbRecommendationResult): Int? =
        (result.releaseDate ?: result.firstAirDate)?.take(4)?.toIntOrNull()
    return results
        .filter { result ->
            normalizeTrailerTitle(result.title ?: result.name) == wanted ||
                normalizeTrailerTitle(result.originalTitle ?: result.originalName) == wanted
        }
        .sortedWith(
            compareByDescending<TmdbRecommendationResult> { result ->
                if (year != null && resultYear(result) == year) 1 else 0
            }.thenByDescending { it.voteCount ?: 0 }
        )
        .firstOrNull()
        ?.id
}
