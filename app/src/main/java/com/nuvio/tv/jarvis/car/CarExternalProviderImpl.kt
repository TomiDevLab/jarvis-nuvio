package com.nuvio.tv.jarvis.car

import android.content.Context
import android.util.Base64
import android.util.Log
import com.nuvio.tv.core.debrid.DirectDebridPlayableResult
import com.nuvio.tv.core.debrid.DirectDebridResolver
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.player.QualityRules
import com.nuvio.tv.core.player.StreamQualityRank
import com.nuvio.tv.domain.model.DebridStreamLanguage
import com.nuvio.tv.data.local.WatchProgressPreferences
import com.nuvio.tv.data.trailer.InAppYouTubeExtractor
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.model.skipStep
import com.nuvio.tv.domain.model.supportsExtra
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import com.nuvio.tv.domain.repository.StreamRepository
import com.nuvio.tv.modules.youtube.YouTubeApi
import com.nuvio.tv.modules.youtube.YouTubeStore
import com.nuvio.tv.modules.youtube.YtVideo
import com.opentune.playback.CarCandidate
import com.opentune.playback.CarEntry
import com.opentune.playback.CarExternalProvider
import com.opentune.playback.CarResolved
import com.opentune.playback.CarVoiceKind
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Android Auto YouTube + films/series, audio-only (see core
 * [CarExternalProvider]). Registered from NuvioApplication; core's
 * CarLibrary merges it into the car tree next to Music.
 *
 * YouTube: História / Odbery / Playlisty / Domov from [YouTubeStore] and
 * [YouTubeApi]; resolve prefers the extractor's audio-only URL, falling back
 * to the (lowest) video URL whose audio track plays with the video track
 * disabled in the car session.
 *
 * Films/series: Pokračovať v pozeraní from [WatchProgressPreferences] plus
 * catalog search; resolve collects addon streams, ranks them with the same
 * CZ/SK-first best-quality order as autoplay ([StreamQualityRank]) and
 * returns up to [MAX_CANDIDATES] failover candidates. Honest limits: only
 * streams that become a direct HTTP URL here can play in the car — direct
 * addon URLs, cached direct-debrid links and YouTube-id streams. Torrent-only
 * (needs the torrent engine), Usenet and media-server targets are skipped,
 * as are external/web links.
 */
@Singleton
class CarExternalProviderImpl @Inject constructor(
    private val extractor: InAppYouTubeExtractor,
    private val streamRepository: StreamRepository,
    private val catalogRepository: CatalogRepository,
    private val addonRepository: AddonRepository,
    private val watchProgress: WatchProgressPreferences,
    private val directDebridResolver: DirectDebridResolver,
) : CarExternalProvider {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface CarEntryPoint {
        fun provider(): CarExternalProviderImpl
    }

    companion object {
        private const val TAG = "CarExternal"
        private const val MAX_CANDIDATES = 5
        private const val STREAM_COLLECT_TIMEOUT_MS = 20_000L
        private const val STREAM_EARLY_ACCEPT_MS = 7_000L
        private const val CATALOG_TIMEOUT_MS = 8_000L
        private const val MAX_SEARCH_CATALOGS = 12

        /** Register with core; called once from NuvioApplication.onCreate. */
        fun register(context: Context) {
            runCatching {
                val provider = EntryPointAccessors.fromApplication(
                    context.applicationContext,
                    CarEntryPoint::class.java,
                ).provider()
                provider.attach(context.applicationContext)
                com.opentune.playback.CarExternalProviders.register(provider)
                val app = context.applicationContext as? android.app.Application
                if (app != null) {
                    com.opentune.playback.CarExternalProviders.serviceInitHook = {
                        runCatching { com.opentune.OpenTuneApp.init(app) }
                    }
                }
                Log.i(TAG, "Android Auto YouTube/film provider registered")
            }.onFailure { Log.w(TAG, "Android Auto provider registration failed", it) }
        }
    }

    private lateinit var appContext: Context
    private val api by lazy { YouTubeApi() }
    private val store by lazy { YouTubeStore(appContext) }

    /** Videos handed out, so resolve keeps title/channel/artwork. */
    private val videos = ConcurrentHashMap<String, YtVideo>()
    private val channelNames = ConcurrentHashMap<String, String>()

    fun attach(context: Context) {
        appContext = context
    }

    // ---- Browsing -------------------------------------------------------

    override suspend fun children(parentId: String): List<CarEntry>? = when (parentId) {
        "car:yt:root" -> listOf(
            CarEntry("car:yt:history", "História", "Nedávno pozerané", browsable = true),
            CarEntry("car:yt:subs", "Odbery", "Kanály, ktoré odoberáš", browsable = true),
            CarEntry("car:yt:playlists", "Playlisty", "Tvoje playlisty", browsable = true),
            CarEntry("car:yt:feed", "Domov", "Odporúčané videá", browsable = true),
        )
        "car:yt:history" -> store.history().take(50).map(::videoEntry)
        "car:yt:subs" -> store.subscriptions().map { sub ->
            channelNames[sub.channelId] = sub.name
            CarEntry("car:yt:channel:${sub.channelId}", sub.name, "Najnovšie videá", browsable = true)
        }
        "car:yt:playlists" -> store.playlists().map { playlist ->
            CarEntry(
                "car:yt:playlist:${playlist.id}",
                playlist.name,
                "${playlist.videos.size} videí",
                playlist.videos.firstOrNull()?.thumbOrDefault,
                browsable = true,
            )
        }
        "car:yt:feed" -> runCatching { api.home() }.getOrDefault(emptyList())
            .take(50).map(::videoEntry)
        "car:film:root" -> listOf(
            CarEntry(
                "car:film:continue",
                "Pokračovať v pozeraní",
                "Rozpozerané filmy a seriály (len zvuk)",
                browsable = true,
            ),
        ) + continueWatchingEntries()
        "car:film:continue" -> continueWatchingEntries()
        else -> when {
            parentId.startsWith("car:yt:channel:") -> {
                val channelId = parentId.removePrefix("car:yt:channel:")
                runCatching { api.channelLatest(channelId, channelNames[channelId].orEmpty()) }
                    .getOrDefault(emptyList()).take(50).map(::videoEntry)
            }
            parentId.startsWith("car:yt:playlist:") -> {
                val playlistId = parentId.removePrefix("car:yt:playlist:")
                store.playlists().firstOrNull { it.id == playlistId }
                    ?.videos.orEmpty().map(::videoEntry)
            }
            else -> null
        }
    }

    private suspend fun continueWatchingEntries(): List<CarEntry> =
        runCatching { watchProgress.continueWatching.first() }
            .getOrDefault(emptyList())
            .take(50)
            .map { progress -> filmEntry(progress.toFilmRef(), group = "Pokračovať v pozeraní") }

    // ---- Search / voice ---------------------------------------------------

    override suspend fun search(query: String, kind: CarVoiceKind): List<CarEntry> = when (kind) {
        CarVoiceKind.YOUTUBE ->
            if (query.isBlank()) children("car:yt:history").orEmpty()
            else runCatching { api.search(query) }.getOrDefault(emptyList())
                .take(25).map(::videoEntry)
        CarVoiceKind.FILM -> searchFilms(query)
        CarVoiceKind.MUSIC -> emptyList()
    }

    override suspend fun voice(query: String, kind: CarVoiceKind): CarEntry? = when (kind) {
        // Bare "YouTube" / "film": history / continue watching first item.
        CarVoiceKind.YOUTUBE ->
            if (query.isBlank()) {
                store.history().firstOrNull()?.let(::videoEntry)
                    ?: search(query, kind).firstOrNull()
            } else search(query, kind).firstOrNull()
        CarVoiceKind.FILM ->
            if (query.isBlank()) continueWatchingEntries().firstOrNull()
            else searchFilms(query).firstOrNull()
                ?: continueWatchingEntries().firstOrNull {
                    it.title.contains(query, ignoreCase = true)
                }
        CarVoiceKind.MUSIC -> null
    }

    /**
     * Film/series search over the installed addons' searchable catalogs —
     * the same targets the in-app search uses, capped and timed out for the
     * car. Continue-watching title matches come first (they resume).
     */
    private suspend fun searchFilms(query: String): List<CarEntry> {
        if (query.isBlank()) return continueWatchingEntries()
        val resumed = continueWatchingEntries()
            .filter { it.title.contains(query, ignoreCase = true) }
        val catalogResults = runCatching { catalogSearch(query) }.getOrDefault(emptyList())
        return (resumed + catalogResults)
            .distinctBy { it.title.lowercase() }
            .take(25)
    }

    private suspend fun catalogSearch(query: String): List<CarEntry> = coroutineScope {
        val addons = runCatching { addonRepository.getInstalledAddons().first() }
            .getOrDefault(emptyList()).enabledAddons()
        val targets = addons.flatMap { addon ->
            addon.catalogs
                .filter { catalog ->
                    catalog.supportsExtra("search") &&
                        catalog.extra.none {
                            it.isRequired && !it.name.equals("search", ignoreCase = true)
                        } &&
                        catalog.apiType in setOf("movie", "series")
                }
                .map { addon to it }
        }.take(MAX_SEARCH_CATALOGS)
        targets.map { (addon, catalog) ->
            async {
                withTimeoutOrNull(CATALOG_TIMEOUT_MS) {
                    catalogRepository.getCatalog(
                        addonBaseUrl = addon.baseUrl,
                        addonId = addon.id,
                        addonName = addon.displayName,
                        catalogId = catalog.id,
                        catalogName = catalog.name,
                        type = catalog.apiType,
                        extraArgs = mapOf("search" to query),
                        supportsSkip = catalog.supportsExtra("skip"),
                        skipStep = catalog.skipStep(),
                    ).first { it !is NetworkResult.Loading }
                }.let { result ->
                    (result as? NetworkResult.Success)?.data?.items.orEmpty()
                }
            }
        }.flatMap { it.await() }
            .distinctBy { "${it.apiType}:${it.id}" }
            .map { meta -> filmEntry(meta.toFilmRef()) }
    }

    // ---- Resolve ----------------------------------------------------------

    override suspend fun resolve(entryId: String): CarResolved? = when {
        entryId.startsWith("car:yt:video:") ->
            resolveYouTube(entryId.removePrefix("car:yt:video:"))
        entryId.startsWith("car:film:item:") ->
            CarFilmRef.decode(entryId.removePrefix("car:film:item:"))?.let { resolveFilm(it) }
        else -> null
    }

    private suspend fun resolveYouTube(videoId: String): CarResolved? {
        if (videoId.isBlank()) return null
        // Lowest video height: the audio URL is preferred and the video URL
        // is only a fallback for its audio track, so picture quality is moot.
        val source = runCatching {
            extractor.extractPlaybackSource(
                "https://www.youtube.com/watch?v=$videoId",
                maxVideoHeight = 144,
            )
        }.getOrNull() ?: return null
        val candidates = listOfNotNull(
            source.audioUrl?.takeIf { it.isNotBlank() }?.let { CarCandidate(it) },
            source.videoUrl.takeIf { it.isNotBlank() }?.let { CarCandidate(it) },
        ).distinctBy { it.url }
        return candidates.takeIf { it.isNotEmpty() }?.let { CarResolved(it) }
    }

    private suspend fun resolveFilm(ref: CarFilmRef): CarResolved? {
        val streams = collectStreams(ref)
        if (streams.isEmpty()) {
            Log.w(TAG, "No car-playable streams for ${ref.type} ${ref.videoId}")
            return null
        }
        val ranked = CarFilmCandidates.rank(streams)
        val candidates = mutableListOf<CarCandidate>()
        for (stream in ranked) {
            if (candidates.size >= MAX_CANDIDATES) break
            candidateFor(stream, ref)?.let { candidate ->
                if (candidates.none { it.url == candidate.url }) candidates += candidate
            }
        }
        if (candidates.isEmpty()) return null
        Log.i(TAG, "Film ${ref.title}: ${candidates.size} car candidate(s) from ${streams.size} streams")
        return CarResolved(candidates, startPositionMs = ref.positionMs)
    }

    /**
     * Collect addon streams until enough car-playable ones arrived or the
     * timeout hits; the session flow itself may stay open for plugins.
     */
    private suspend fun collectStreams(ref: CarFilmRef): List<Stream> {
        val startedAt = System.currentTimeMillis()
        var latest: List<Stream> = emptyList()
        try {
        withTimeoutOrNull(STREAM_COLLECT_TIMEOUT_MS) {
            streamRepository.getStreamsFromAllAddons(
                type = ref.type,
                videoId = ref.videoId,
                season = ref.season,
                episode = ref.episode,
                contentId = ref.contentId,
            ).collect { result ->
                if (result is NetworkResult.Success) {
                    latest = result.data.flatMap { it.streams }
                    val playable = latest.count { CarFilmCandidates.isCarPlayable(it) }
                    val elapsed = System.currentTimeMillis() - startedAt
                    if (playable >= MAX_CANDIDATES && elapsed >= STREAM_EARLY_ACCEPT_MS) {
                        throw CarCollectDone
                    }
                }
            }
        }
        } catch (_: CarCollectDone) {
            // Enough playable candidates; stop waiting for slower addons.
        }
        return latest
    }

    private object CarCollectDone : Exception()

    /** One stream as a direct-URL candidate, or null when it cannot play in the car. */
    private suspend fun candidateFor(stream: Stream, ref: CarFilmRef): CarCandidate? {
        val headers = stream.behaviorHints?.proxyHeaders?.request.orEmpty()
        stream.youTubeIdToResolve()?.let { ytId ->
            val resolved = resolveYouTube(ytId) ?: return null
            return resolved.candidates.firstOrNull()
        }
        val playable = if (stream.isDirectDebrid()) {
            when (val result = directDebridResolver.resolveToPlayableStream(
                stream, ref.season, ref.episode,
            )) {
                is DirectDebridPlayableResult.Success -> result.stream
                else -> return null
            }
        } else stream
        val url = playable.getStreamUrl()?.takeIf {
            it.startsWith("http://", ignoreCase = true) ||
                it.startsWith("https://", ignoreCase = true)
        } ?: return null
        if (playable.isExternal()) return null
        return CarCandidate(url, headers = headers, mimeType = CarFilmCandidates.mimeFor(url))
    }

    // ---- Entry builders ---------------------------------------------------

    private fun videoEntry(video: YtVideo): CarEntry {
        videos[video.id] = video
        return CarEntry(
            id = "car:yt:video:${video.id}",
            title = video.title,
            subtitle = listOf(video.channel, video.durationText)
                .filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "YouTube" },
            artworkUrl = video.thumbOrDefault,
        )
    }

    private fun filmEntry(ref: CarFilmRef, group: String? = null): CarEntry = CarEntry(
        id = "car:film:item:" + ref.encode(),
        title = ref.title,
        subtitle = ref.subtitle,
        artworkUrl = ref.poster,
        group = group,
    )

    private fun WatchProgress.toFilmRef(): CarFilmRef {
        val episodeLabel = if (season != null && episode != null) {
            "S${season}E${episode}" + (episodeTitle?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
        } else null
        return CarFilmRef(
            type = contentType,
            videoId = videoId,
            season = season,
            episode = episode,
            positionMs = position.coerceAtLeast(0L),
            title = name,
            subtitle = listOfNotNull(episodeLabel, "Pokračovať v pozeraní").joinToString(" · "),
            poster = poster ?: backdrop,
            contentId = contentId,
        )
    }

    private fun MetaPreview.toFilmRef(): CarFilmRef {
        val isSeries = apiType.equals("series", ignoreCase = true)
        return CarFilmRef(
            type = apiType,
            // A series from search starts at S1E1 unless it is already in
            // continue watching (those entries resume the real episode).
            videoId = if (isSeries) "$id:1:1" else id,
            season = if (isSeries) 1 else null,
            episode = if (isSeries) 1 else null,
            positionMs = 0L,
            title = name,
            subtitle = listOfNotNull(
                if (isSeries) "Seriál · S1E1" else "Film",
                releaseInfo?.takeIf { it.isNotBlank() },
            ).joinToString(" · "),
            poster = poster ?: background,
            contentId = id,
        )
    }
}

/** Everything film resolve needs, encoded into the car item id itself. */
data class CarFilmRef(
    val type: String,
    val videoId: String,
    val season: Int?,
    val episode: Int?,
    val positionMs: Long,
    val title: String,
    val subtitle: String?,
    val poster: String?,
    val contentId: String?,
) {
    fun encode(): String {
        val raw = listOf(
            type, videoId, season?.toString().orEmpty(), episode?.toString().orEmpty(),
            positionMs.toString(), title, subtitle.orEmpty(), poster.orEmpty(),
            contentId.orEmpty(),
        ).joinToString(SEP)
        return Base64.encodeToString(raw.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP)
    }

    companion object {
        private const val SEP = "\u001F"

        fun decode(encoded: String): CarFilmRef? = runCatching {
            val raw = String(
                Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP),
                Charsets.UTF_8,
            )
            val parts = raw.split(SEP)
            if (parts.size < 9) return null
            CarFilmRef(
                type = parts[0],
                videoId = parts[1],
                season = parts[2].toIntOrNull(),
                episode = parts[3].toIntOrNull(),
                positionMs = parts[4].toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                title = parts[5],
                subtitle = parts[6].ifBlank { null },
                poster = parts[7].ifBlank { null },
                contentId = parts[8].ifBlank { null },
            )
        }.getOrNull()
    }
}

/** Car-playable filtering + CZ/SK-first ranking, pure enough to unit test. */
object CarFilmCandidates {
    /**
     * A stream can play audio-only in the car when it is, or resolves to, a
     * direct HTTP URL here: direct addon URL, cached direct-debrid, or a
     * YouTube id. Torrent-only/Usenet/media-server/external streams cannot.
     */
    fun isCarPlayable(stream: Stream): Boolean {
        if (stream.serverTarget != null) return false
        if (stream.youTubeIdToResolve() != null) return true
        if (stream.isDirectDebrid()) return true
        if (stream.isTorrent() || stream.isUsenet() || stream.isExternal()) return false
        val url = stream.getStreamUrl() ?: return false
        return url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true)
    }

    /**
     * Best first, CZ/SK audio before quality. Languages are pinned to
     * Slovak/Czech here instead of following the app/device locale, so a
     * 2160p English stream never beats a 1080p CZ/SK dub in the car.
     */
    fun rank(streams: List<Stream>): List<Stream> =
        StreamQualityRank.rank(
            streams.filter(::isCarPlayable),
            QualityRules.DEFAULT.copy(
                preferredLanguages = listOf(DebridStreamLanguage.SK, DebridStreamLanguage.CS)
            )
        )

    fun mimeFor(url: String): String? {
        val path = url.substringBefore('?').lowercase()
        return when {
            path.endsWith(".m3u8") -> "application/x-mpegURL"
            path.endsWith(".mpd") -> "application/dash+xml"
            else -> null
        }
    }
}
