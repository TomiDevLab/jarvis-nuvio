package com.nuvio.tv.ui.screens.statistics

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.data.watchstats.StatsDayTotal
import com.nuvio.tv.data.watchstats.StatisticsSeries
import com.nuvio.tv.data.watchstats.WatchStatsBreakdown
import com.nuvio.tv.data.watchstats.WatchStatsRange
import com.nuvio.tv.data.watchstats.WatchStatsRepository
import com.nuvio.tv.data.watchstats.WatchStatsSummary
import com.nuvio.tv.data.watchstats.statsStreaks
import com.nuvio.tv.livetv.ondemand.VodDownloadStatus
import com.nuvio.tv.livetv.ondemand.VodDownloads
import com.nuvio.tv.modules.youtube.YouTubeStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

data class MusicStats(
    val listenedMillis: Long = 0L,
    val plays: Long = 0L,
    val topArtists: List<WatchStatsBreakdown> = emptyList(),
    val topSongs: List<WatchStatsBreakdown> = emptyList(),
    val topAlbums: List<WatchStatsBreakdown> = emptyList(),
    /** By main artist's known genre (OpenTune's artist_genres cache); unknown artists count for none. */
    val topGenres: List<WatchStatsBreakdown> = emptyList(),
    /** epochDay -> listened millis, all-time (charts/streaks). */
    val byDay: Map<Long, Long> = emptyMap(),
    /** year*100+month -> listened millis, all-time (monthly chart). */
    val byMonth: Map<Int, Long> = emptyMap()
)

/** Top YouTube lists: tracked buckets merged with the module's local watch log (all-time only). */
data class YouTubeTopStats(
    val topChannels: List<WatchStatsBreakdown> = emptyList(),
    val topVideos: List<WatchStatsBreakdown> = emptyList(),
    val topCategories: List<WatchStatsBreakdown> = emptyList()
)

data class DownloadStats(
    val total: Int = 0,
    val complete: Int = 0,
    val bytes: Long = 0L
)

data class StatisticsUiState(
    val loading: Boolean = true,
    val failed: Boolean = false,
    val range: WatchStatsRange = WatchStatsRange.ALL_TIME,
    val profileName: String = "",
    val summary: WatchStatsSummary = WatchStatsSummary(),
    val series: StatisticsSeries = StatisticsSeries(),
    val music: MusicStats = MusicStats(),
    val youtubeTop: YouTubeTopStats = YouTubeTopStats(),
    val downloads: DownloadStats = DownloadStats(),
    val moviesWatched: Int = 0,
    val episodesWatched: Int = 0,
    val showsWatched: Int = 0,
    /** Last 14 days, viewing + Music combined, oldest first. */
    val last14Days: List<StatsDayTotal> = emptyList(),
    /** Last 12 months combined millis (viewing buckets + Music history), oldest first. */
    val monthlyMillis: List<Pair<YearMonth, Long>> = emptyList(),
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val activeDays: Int = 0
) {
    /** Music shown = OpenTune history + any Music counter-hook time (no caller yet, so no double count). */
    val musicMillis: Long get() = music.listenedMillis + summary.musicMillis
    val musicPlays: Long get() = music.plays + summary.musicPlays
    val totalMillis: Long get() = summary.totalMillis + music.listenedMillis
}

/**
 * Statistics in one place. Every source is on-device:
 * - viewing/Live TV/genres/ratings/YouTube counters: [WatchStatsRepository] buckets
 *   (opt-in tracking; aggregates only, no titles),
 * - lifetime watched totals: [WatchedItemsPreferences] history,
 * - Music: OpenTune's own listening history file (`history.json`, read-only here;
 *   Music itself is not initialised just to show statistics). Records carry
 *   title/artist/albumName but no genre, so top genres join the main artist
 *   against OpenTune's `artist_genres` cache (artists never looked up, or
 *   unknown to it, count for no genre),
 * - YouTube top lists: tracked buckets plus the module's local watch log
 *   ([YouTubeStore.watchStats], counts + category learned on watch). The log
 *   has no per-watch timestamps, so it only merges into the all-time range;
 *   narrower ranges show tracked buckets only,
 * - downloads: [VodDownloads] library (count + saved size).
 */
@HiltViewModel
class StatisticsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val stats: WatchStatsRepository,
    private val watched: WatchedItemsPreferences,
    private val profiles: ProfileManager,
    private val downloads: VodDownloads
) : ViewModel() {
    val trackingEnabled: StateFlow<Boolean> = stats.trackingEnabled

    private val _state = MutableStateFlow(StatisticsUiState())
    val state: StateFlow<StatisticsUiState> = _state.asStateFlow()

    init { load(WatchStatsRange.ALL_TIME) }

    fun setRange(range: WatchStatsRange) {
        if (range != _state.value.range) load(range)
    }

    fun setTrackingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { stats.setTrackingEnabled(enabled) }
            load(_state.value.range)
        }
    }

    private fun load(range: WatchStatsRange) {
        _state.value = _state.value.copy(loading = true, failed = false, range = range)
        viewModelScope.launch {
            try {
                val profileId = profiles.activeProfileId.value
                val summary = stats.read(profileId, range)
                val series = stats.readSeries(profileId)
                val music = withContext(Dispatchers.IO) { readMusicHistory(range) }
                val youtubeTop = withContext(Dispatchers.IO) { readYouTubeTop(summary, range) }
                val downloadStats = readDownloads(profileId)
                val items = runCatching { watched.observeAllItems(profileId).first() }.getOrDefault(emptyList())
                val episodes = items.filter { it.season != null && it.episode != null }

                val today = LocalDate.now()
                val watchByDay = series.days.associateBy { it.epochDay }
                val last14 = (13 downTo 0).map { back ->
                    val day = today.minusDays(back.toLong()).toEpochDay()
                    val watch = watchByDay[day]
                    StatsDayTotal(
                        epochDay = day,
                        durationMillis = (watch?.durationMillis ?: 0L) + (music.byDay[day] ?: 0L),
                        plays = watch?.plays ?: 0L
                    )
                }
                val monthly = series.months.map { month ->
                    YearMonth.of(month.year, month.month) to
                        (month.summary.totalMillis + (music.byMonth[month.year * 100 + month.month] ?: 0L))
                }
                // Streaks count a day active for viewing or Music.
                val active = HashSet<Long>()
                series.days.filter { it.durationMillis > 0 || it.plays > 0 }.forEach { active += it.epochDay }
                // series.days only covers the chart window; activeDays/streaks from the
                // repository cover the retained history, Music days extend both.
                music.byDay.keys.forEach { active += it }
                val (musicCurrent, musicLongest) = statsStreaks(active, today.toEpochDay())

                _state.value = StatisticsUiState(
                    loading = false,
                    range = range,
                    profileName = profiles.activeProfile?.name.orEmpty(),
                    summary = summary,
                    series = series,
                    music = music,
                    youtubeTop = youtubeTop,
                    downloads = downloadStats,
                    moviesWatched = items.count {
                        it.contentType.equals("movie", ignoreCase = true) && it.episode == null
                    },
                    episodesWatched = episodes.size,
                    showsWatched = episodes.mapTo(HashSet()) { it.contentId }.size,
                    last14Days = last14,
                    monthlyMillis = monthly,
                    currentStreak = maxOf(series.currentStreak, musicCurrent),
                    longestStreak = maxOf(series.longestStreak, musicLongest),
                    activeDays = maxOf(series.activeDays, active.size)
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.value = _state.value.copy(loading = false, failed = true)
            }
        }
    }

    private suspend fun readDownloads(profileId: Int): DownloadStats {
        val entries = runCatching {
            val flow = downloads.entries(profileId)
            withTimeoutOrNull(2_500L) { flow.first { it.isNotEmpty() } } ?: flow.value
        }.getOrDefault(emptyList())
        return DownloadStats(
            total = entries.size,
            complete = entries.count { it.status == VodDownloadStatus.COMPLETE },
            bytes = entries.sumOf { it.bytes.coerceAtLeast(0L) }
        )
    }

    /** OpenTune history: JSON array of {artist, playedAt, listenedMs, ...}. Read-only, size-capped. */
    private fun readMusicHistory(range: WatchStatsRange): MusicStats {
        val file = File(context.filesDir, "history.json")
        if (!file.isFile || file.length() == 0L || file.length() > MAX_HISTORY_BYTES) return MusicStats()
        val records = runCatching { JSONArray(file.readText()) }.getOrNull() ?: return MusicStats()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val fromMs = when (range) {
            WatchStatsRange.TODAY -> today.atStartOfDay(zone)
            WatchStatsRange.THIS_WEEK ->
                today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(zone)
            WatchStatsRange.THIS_MONTH -> today.withDayOfMonth(1).atStartOfDay(zone)
            WatchStatsRange.THIS_YEAR -> today.withDayOfYear(1).atStartOfDay(zone)
            WatchStatsRange.ALL_TIME -> null
        }?.toInstant()?.toEpochMilli() ?: 0L

        var listened = 0L
        var plays = 0L
        val genresByArtist = readArtistGenres()
        val artists = mutableMapOf<String, WatchStatsBreakdown>()
        val songs = mutableMapOf<String, WatchStatsBreakdown>()
        val albums = mutableMapOf<String, WatchStatsBreakdown>()
        val genres = mutableMapOf<String, WatchStatsBreakdown>()
        fun MutableMap<String, WatchStatsBreakdown>.addPlay(key: String, name: String, ms: Long) {
            val previous = this[key]
            this[key] = WatchStatsBreakdown(
                name = previous?.name ?: name,
                count = (previous?.count ?: 0L) + 1,
                durationMillis = (previous?.durationMillis ?: 0L) + ms
            )
        }
        val byDay = mutableMapOf<Long, Long>()
        val byMonth = mutableMapOf<Int, Long>()
        for (index in 0 until records.length()) {
            val record = records.optJSONObject(index) ?: continue
            val playedAt = record.optLong("playedAt")
            val listenedMs = record.optLong("listenedMs").coerceAtLeast(0L)
            if (playedAt > 0L) {
                val date = Instant.ofEpochMilli(playedAt).atZone(zone).toLocalDate()
                byDay[date.toEpochDay()] = (byDay[date.toEpochDay()] ?: 0L) + listenedMs
                val monthKey = date.year * 100 + date.monthValue
                byMonth[monthKey] = (byMonth[monthKey] ?: 0L) + listenedMs
            }
            if (playedAt < fromMs) continue
            listened += listenedMs
            plays++
            val artist = record.optString("artist").trim()
            if (artist.isNotEmpty()) artists.addPlay(artist.lowercase(), artist, listenedMs)
            val title = record.optString("title").trim()
            if (title.isNotEmpty()) {
                val videoId = record.optString("videoId").trim()
                val key = videoId.ifEmpty { (title + "|" + artist).lowercase() }
                val name = if (artist.isEmpty()) title else "$title · $artist"
                songs.addPlay(key, name, listenedMs)
            }
            val album = record.optString("albumName").trim()
            if (album.isNotEmpty()) {
                val mainArtist = mainArtist(artist)
                val name = if (mainArtist.isEmpty()) album else "$album · $mainArtist"
                albums.addPlay((album + "|" + mainArtist).lowercase(), name, listenedMs)
            }
            val genre = genresByArtist[artistGenreKey(mainArtist(artist))]
                ?: genresByArtist[artistGenreKey(artist)]
            if (!genre.isNullOrBlank()) genres.addPlay(genre.lowercase(), genre, listenedMs)
        }
        val rank = compareByDescending<WatchStatsBreakdown> { it.durationMillis }
            .thenByDescending { it.count }.thenBy { it.name.lowercase() }
        return MusicStats(
            listenedMillis = listened,
            plays = plays,
            topArtists = artists.values.sortedWith(rank),
            topSongs = songs.values.sortedWith(rank),
            topAlbums = albums.values.sortedWith(rank),
            topGenres = genres.values.sortedWith(rank),
            byDay = byDay,
            byMonth = byMonth
        )
    }

    /**
     * OpenTune's artist-genre cache (`artist_genres` prefs: normalised artist
     * key -> "timestamp|genre"), read directly so Music need not start.
     * Empty until Music has looked genres up; a miss is stored as "ts|".
     */
    private fun readArtistGenres(): Map<String, String> = runCatching {
        val prefs = context.getSharedPreferences("artist_genres", Context.MODE_PRIVATE)
        prefs.all.mapNotNull { (key, value) ->
            val genre = (value as? String)?.substringAfter('|', "")?.trim()
            if (genre.isNullOrEmpty()) null else key to genre
        }.toMap()
    }.getOrDefault(emptyMap())

    /** Same main-artist rule as OpenTune's Wrapped: first credited act. */
    private fun mainArtist(artist: String): String =
        artist.substringBefore(",").substringBefore(" & ").trim()

    /** Same key as OpenTune's ArtistGenres.key: case/accents/punctuation-free. */
    private fun artistGenreKey(artist: String): String =
        Normalizer.normalize(artist, Normalizer.Form.NFKD).lowercase(Locale.ROOT)
            .replace(Regex("\\p{M}+"), "").replace(Regex("[^\\p{L}\\p{N}]"), "")

    /**
     * Top YouTube channels/videos/categories. Tracked buckets are
     * range-filtered; the module's local watch log (rewatch counts +
     * category learned on watch) has no per-watch times, so it merges only
     * into all-time, per name taking the larger count so an open counted by
     * both sources is not double-counted. Before the watch log existed,
     * history entries (de-duplicated, one count each) stand in for it.
     */
    private fun readYouTubeTop(summary: WatchStatsSummary, range: WatchStatsRange): YouTubeTopStats {
        if (range != WatchStatsRange.ALL_TIME) {
            return YouTubeTopStats(summary.youtubeChannels, summary.youtubeVideos, summary.youtubeCategories)
        }
        val store = YouTubeStore(context)
        val log = runCatching { store.watchStats() }.getOrDefault(emptyList())
        val local = if (log.isNotEmpty()) log else runCatching { store.history() }
            .getOrDefault(emptyList())
            .map { com.nuvio.tv.modules.youtube.YtWatchStat(it.id, it.title, it.channel, it.channelId, it.category, 1L, 0L) }
        fun aggregate(name: (com.nuvio.tv.modules.youtube.YtWatchStat) -> String): List<WatchStatsBreakdown> {
            val byName = mutableMapOf<String, WatchStatsBreakdown>()
            local.forEach { stat ->
                val label = name(stat).trim()
                if (label.isEmpty()) return@forEach
                val key = label.lowercase()
                val previous = byName[key]
                byName[key] = WatchStatsBreakdown(
                    name = previous?.name ?: label,
                    count = (previous?.count ?: 0L) + stat.count,
                    durationMillis = previous?.durationMillis ?: 0L
                )
            }
            return byName.values.toList()
        }
        fun merge(
            bucket: List<WatchStatsBreakdown>,
            localList: List<WatchStatsBreakdown>
        ): List<WatchStatsBreakdown> {
            val merged = bucket.associateBy { it.name.lowercase() }.toMutableMap()
            localList.forEach { entry ->
                val key = entry.name.lowercase()
                val previous = merged[key]
                merged[key] = if (previous == null) entry else previous.copy(
                    count = maxOf(previous.count, entry.count)
                )
            }
            return merged.values.sortedWith(
                compareByDescending<WatchStatsBreakdown> { it.count }
                    .thenByDescending { it.durationMillis }.thenBy { it.name.lowercase() }
            )
        }
        return YouTubeTopStats(
            topChannels = merge(summary.youtubeChannels, aggregate { it.channel }),
            topVideos = merge(summary.youtubeVideos, aggregate { it.title }),
            topCategories = merge(summary.youtubeCategories, aggregate { it.category })
        )
    }

    /** Plain-text export for the share sheet. */
    fun exportText(): String {
        val s = _state.value
        fun hours(ms: Long) = "%.1f h".format(ms / 3_600_000.0)
        return buildString {
            appendLine(context.getString(R.string.stats_export_title))
            appendLine("${context.getString(R.string.stats_total_time)}: ${hours(s.totalMillis)}")
            appendLine("${context.getString(R.string.watch_stats_movies)}: ${s.moviesWatched}")
            appendLine("${context.getString(R.string.watch_stats_episodes)}: ${s.episodesWatched}")
            appendLine("${context.getString(R.string.watch_stats_shows)}: ${s.showsWatched}")
            appendLine("${context.getString(R.string.stats_movies_series)}: ${hours(s.summary.onDemandMillis)}")
            appendLine("${context.getString(R.string.stats_live_tv)}: ${hours(s.summary.liveMillis)}")
            appendLine("${context.getString(R.string.stats_music)}: ${hours(s.musicMillis)} (${s.musicPlays})")
            appendLine("${context.getString(R.string.stats_youtube)}: ${hours(s.summary.youtubeMillis)} (${s.summary.youtubePlays})")
            appendLine("${context.getString(R.string.stats_ratings)}: ${s.summary.ratingsGiven}")
            appendLine("${context.getString(R.string.stats_downloads)}: ${s.downloads.total} (${s.downloads.bytes} B)")
            appendLine("${context.getString(R.string.stats_streak_current)}: ${s.currentStreak}")
            appendLine("${context.getString(R.string.stats_streak_longest)}: ${s.longestStreak}")
            val genres = s.summary.genres.take(5)
            if (genres.isNotEmpty()) {
                appendLine("${context.getString(R.string.watch_stats_top_genres)}: " +
                    genres.joinToString(", ") { it.name })
            }
            fun topLine(labelRes: Int, entries: List<WatchStatsBreakdown>) {
                val top = entries.take(5)
                if (top.isNotEmpty()) {
                    appendLine("${context.getString(labelRes)}: " +
                        top.joinToString(", ") { it.name })
                }
            }
            topLine(R.string.stats_top_artists, topArtists(s))
            topLine(R.string.stats_top_songs, s.music.topSongs)
            topLine(R.string.stats_top_albums, s.music.topAlbums)
            topLine(R.string.stats_top_music_genres, s.music.topGenres)
            topLine(R.string.stats_top_yt_channels, s.youtubeTop.topChannels)
            topLine(R.string.stats_top_yt_videos, s.youtubeTop.topVideos)
            topLine(R.string.stats_top_yt_categories, s.youtubeTop.topCategories)
        }.trim()
    }

    /** JSON export for the share sheet. Stable English keys, aggregates only. */
    fun exportJson(): String {
        val s = _state.value
        fun breakdown(list: List<WatchStatsBreakdown>) = JSONArray().apply {
            list.take(10).forEach {
                put(JSONObject().put("name", it.name).put("count", it.count)
                    .put("durationMillis", it.durationMillis))
            }
        }
        return JSONObject()
            .put("range", s.range.name)
            .put("totalMillis", s.totalMillis)
            .put("moviesWatched", s.moviesWatched)
            .put("episodesWatched", s.episodesWatched)
            .put("showsWatched", s.showsWatched)
            .put("onDemandMillis", s.summary.onDemandMillis)
            .put("liveMillis", s.summary.liveMillis)
            .put("moviePlays", s.summary.moviePlays)
            .put("episodePlays", s.summary.episodePlays)
            .put("musicMillis", s.musicMillis)
            .put("musicPlays", s.musicPlays)
            .put("youtubeMillis", s.summary.youtubeMillis)
            .put("youtubePlays", s.summary.youtubePlays)
            .put("ratingsGiven", s.summary.ratingsGiven)
            .put("ratingAverage", s.summary.ratingAverage)
            .put("downloads", JSONObject().put("total", s.downloads.total)
                .put("complete", s.downloads.complete).put("bytes", s.downloads.bytes))
            .put("currentStreakDays", s.currentStreak)
            .put("longestStreakDays", s.longestStreak)
            .put("activeDays", s.activeDays)
            .put("topGenres", breakdown(s.summary.genres))
            .put("topChannels", breakdown(s.summary.channels))
            .put("topArtists", breakdown(topArtists(s)))
            .put("topSongs", breakdown(s.music.topSongs))
            .put("topAlbums", breakdown(s.music.topAlbums))
            .put("topMusicGenres", breakdown(s.music.topGenres))
            .put("topYouTubeChannels", breakdown(s.youtubeTop.topChannels))
            .put("topYouTubeVideos", breakdown(s.youtubeTop.topVideos))
            .put("topYouTubeCategories", breakdown(s.youtubeTop.topCategories))
            .put("monthlyMillis", JSONArray().apply {
                s.monthlyMillis.forEach { (month, ms) ->
                    put(JSONObject().put("month", month.toString()).put("durationMillis", ms))
                }
            })
            .toString(2)
    }

    private fun topArtists(s: StatisticsUiState): List<WatchStatsBreakdown> {
        val merged = mutableMapOf<String, WatchStatsBreakdown>()
        (s.music.topArtists + s.summary.artists).forEach { entry ->
            val key = entry.name.lowercase()
            val previous = merged[key]
            merged[key] = if (previous == null) entry else entry.copy(
                name = previous.name,
                count = previous.count + entry.count,
                durationMillis = previous.durationMillis + entry.durationMillis
            )
        }
        return merged.values.sortedWith(
            compareByDescending<WatchStatsBreakdown> { it.durationMillis }.thenByDescending { it.count }
        )
    }

    /** Merged Music top artists for the screen (history + counter hook). */
    fun topArtists(): List<WatchStatsBreakdown> = topArtists(_state.value)

    private companion object {
        const val MAX_HISTORY_BYTES = 32L * 1024 * 1024
    }
}
