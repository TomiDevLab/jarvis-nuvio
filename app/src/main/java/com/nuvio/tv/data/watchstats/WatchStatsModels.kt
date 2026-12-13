package com.nuvio.tv.data.watchstats

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

enum class WatchActivityKind { MOVIE, EPISODE, LIVE, MUSIC, YOUTUBE, RATING }

data class WatchActivity(
    val profileId: Int,
    val kind: WatchActivityKind,
    val key: String,
    val label: String,
    val genres: List<String> = emptyList(),
    /** Item inside [key]/[label], e.g. a YouTube video id + title under its channel. */
    val itemKey: String = "",
    val itemLabel: String = "",
    /** Item category, e.g. the YouTube video category when known. */
    val category: String = "",
    /** 1..10, only for [WatchActivityKind.RATING]. */
    val rating: Int? = null
)

enum class WatchStatsRange { TODAY, THIS_WEEK, THIS_MONTH, THIS_YEAR, ALL_TIME }

data class WatchStatsBreakdown(
    val name: String,
    val count: Long,
    val durationMillis: Long,
    val moviePlays: Long = 0L,
    val episodePlays: Long = 0L
)

data class WatchStatsSummary(
    val liveMillis: Long = 0L,
    val onDemandMillis: Long = 0L,
    val moviePlays: Long = 0L,
    val episodePlays: Long = 0L,
    val musicMillis: Long = 0L,
    val musicPlays: Long = 0L,
    val youtubeMillis: Long = 0L,
    val youtubePlays: Long = 0L,
    val ratingsGiven: Long = 0L,
    val ratingSum: Long = 0L,
    val channels: List<WatchStatsBreakdown> = emptyList(),
    val genres: List<WatchStatsBreakdown> = emptyList(),
    val artists: List<WatchStatsBreakdown> = emptyList(),
    val youtubeChannels: List<WatchStatsBreakdown> = emptyList(),
    val youtubeVideos: List<WatchStatsBreakdown> = emptyList(),
    val youtubeCategories: List<WatchStatsBreakdown> = emptyList()
) {
    val totalMillis: Long get() = liveMillis + onDemandMillis + musicMillis + youtubeMillis
    val ratingAverage: Double get() = if (ratingsGiven > 0) ratingSum.toDouble() / ratingsGiven else 0.0
}

/** One calendar day of tracked time (all kinds except ratings), for streaks and charts. */
data class StatsDayTotal(val epochDay: Long, val durationMillis: Long = 0L, val plays: Long = 0L)

/** One calendar month of tracked activity. */
data class StatsMonthTotal(val year: Int, val month: Int, val summary: WatchStatsSummary = WatchStatsSummary())

/** Daily/monthly series plus streaks, all computed on-device from the local buckets. */
data class StatisticsSeries(
    val days: List<StatsDayTotal> = emptyList(),
    val months: List<StatsMonthTotal> = emptyList(),
    val activeDays: Int = 0,
    val currentStreak: Int = 0,
    val longestStreak: Int = 0
)

/** Streaks over active epoch days. Today not yet active does not break the current streak. */
internal fun statsStreaks(activeDays: Set<Long>, todayEpochDay: Long): Pair<Int, Int> {
    if (activeDays.isEmpty()) return 0 to 0
    var longest = 0
    var run = 0
    var previous = Long.MIN_VALUE
    for (day in activeDays.sorted()) {
        run = if (day == previous + 1) run + 1 else 1
        if (run > longest) longest = run
        previous = day
    }
    var cursor = if (todayEpochDay in activeDays) todayEpochDay else todayEpochDay - 1
    var current = 0
    while (cursor in activeDays) { current++; cursor-- }
    return current to longest
}

/** Compact daily totals: JSON object epochDay -> [millis, plays]. No titles, no sessions. */
internal fun encodeStatsDayTotals(days: Map<Long, StatsDayTotal>): String = JSONObject().apply {
    days.forEach { (day, total) -> put(day.toString(), JSONArray().put(total.durationMillis).put(total.plays)) }
}.toString()

internal fun decodeStatsDayTotals(value: String?): MutableMap<Long, StatsDayTotal> {
    val out = mutableMapOf<Long, StatsDayTotal>()
    if (value.isNullOrEmpty()) return out
    val data = runCatching { JSONObject(value) }.getOrNull() ?: return out
    data.keys().forEach { key ->
        val day = key.toLongOrNull() ?: return@forEach
        val entry = data.optJSONArray(key) ?: return@forEach
        out[day] = StatsDayTotal(day, entry.optLong(0).coerceAtLeast(0L), entry.optLong(1).coerceAtLeast(0L))
    }
    return out
}

internal data class WatchStatsDaySlice(val epochDay: Long, val durationMs: Long, val plays: Int)

/** Time goes to each calendar day it was played. A start belongs to the day it occurred. */
internal fun watchStatsDaySlices(
    startedAtMs: Long,
    durationMs: Long,
    plays: Int,
    zone: ZoneId
): List<WatchStatsDaySlice> {
    val firstDay = Instant.ofEpochMilli(startedAtMs).atZone(zone).toLocalDate()
    if (durationMs == 0L) return listOf(WatchStatsDaySlice(firstDay.toEpochDay(), 0L, plays))

    val endsAtMs = startedAtMs + durationMs
    return buildList {
        var fromMs = startedAtMs
        while (fromMs < endsAtMs) {
            val day = Instant.ofEpochMilli(fromMs).atZone(zone).toLocalDate()
            val followingMidnight = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val untilMs = minOf(endsAtMs, followingMidnight)
            add(WatchStatsDaySlice(day.toEpochDay(), untilMs - fromMs, if (fromMs == startedAtMs) plays else 0))
            fromMs = untilMs
        }
    }
}

/** A null range uses the separate lifetime aggregate. */
internal fun watchStatsDays(range: WatchStatsRange, today: LocalDate): LongRange? = when (range) {
    WatchStatsRange.TODAY -> today.toEpochDay()..today.toEpochDay()
    WatchStatsRange.THIS_WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toEpochDay()..today.toEpochDay()
    // Month/year/all-time read the month or lifetime buckets, not day buckets.
    WatchStatsRange.THIS_MONTH, WatchStatsRange.THIS_YEAR, WatchStatsRange.ALL_TIME -> null
}

/** Persist aggregate counts and time, without individual title or playback-session logs. */
internal class WatchStatsBucket {
    var liveMillis: Long = 0L
        private set
    var onDemandMillis: Long = 0L
        private set
    var moviePlays: Long = 0L
        private set
    var episodePlays: Long = 0L
        private set
    var musicMillis: Long = 0L
        private set
    var musicPlays: Long = 0L
        private set
    var youtubeMillis: Long = 0L
        private set
    var youtubePlays: Long = 0L
        private set
    var ratingsGiven: Long = 0L
        private set
    var ratingSum: Long = 0L
        private set
    private val artists = mutableMapOf<String, WatchStatsBreakdown>()
    private val youtubeChannels = mutableMapOf<String, WatchStatsBreakdown>()
    private val youtubeVideos = mutableMapOf<String, WatchStatsBreakdown>()
    private val youtubeCategories = mutableMapOf<String, WatchStatsBreakdown>()
    private val channels = mutableMapOf<String, WatchStatsBreakdown>()
    private val genres = mutableMapOf<String, WatchStatsBreakdown>()

    fun record(activity: WatchActivity, durationMs: Long, plays: Int) {
        when (activity.kind) {
            WatchActivityKind.LIVE -> {
                liveMillis += durationMs
                if (activity.label.isNotBlank()) {
                    val id = activity.key.ifBlank { activity.label.lowercase() }
                    channels.add(id, WatchStatsBreakdown(activity.label, plays.toLong(), durationMs))
                }
            }
            WatchActivityKind.MOVIE -> {
                onDemandMillis += durationMs
                moviePlays += plays
            }
            WatchActivityKind.EPISODE -> {
                onDemandMillis += durationMs
                episodePlays += plays
            }
            WatchActivityKind.MUSIC -> {
                musicMillis += durationMs
                musicPlays += plays
                if (activity.label.isNotBlank()) {
                    artists.add(activity.label.lowercase(), WatchStatsBreakdown(activity.label, plays.toLong(), durationMs))
                }
            }
            WatchActivityKind.YOUTUBE -> {
                youtubeMillis += durationMs
                youtubePlays += plays
                if (activity.label.isNotBlank()) {
                    val id = activity.key.ifBlank { activity.label.lowercase() }
                    youtubeChannels.add(id, WatchStatsBreakdown(activity.label, plays.toLong(), durationMs))
                }
                if (activity.itemLabel.isNotBlank()) {
                    val id = activity.itemKey.ifBlank { activity.itemLabel.lowercase() }
                    youtubeVideos.add(id, WatchStatsBreakdown(activity.itemLabel, plays.toLong(), durationMs))
                }
                if (activity.category.isNotBlank()) {
                    youtubeCategories.add(
                        activity.category.lowercase(),
                        WatchStatsBreakdown(activity.category, plays.toLong(), durationMs)
                    )
                }
            }
            WatchActivityKind.RATING -> {
                // One rating event; plays/duration carry nothing for ratings.
                ratingsGiven += 1
                ratingSum += (activity.rating ?: 0).coerceIn(0, 10)
            }
        }
        if (activity.kind == WatchActivityKind.MOVIE || activity.kind == WatchActivityKind.EPISODE) {
            activity.genres.forEach { genre ->
                val count = plays.toLong()
                val item = WatchStatsBreakdown(
                    name = genre,
                    count = count,
                    durationMillis = durationMs,
                    moviePlays = if (activity.kind == WatchActivityKind.MOVIE) count else 0L,
                    episodePlays = if (activity.kind == WatchActivityKind.EPISODE) count else 0L
                )
                genres.add(genre.lowercase(), item)
            }
        }
    }

    fun merge(other: WatchStatsBucket) {
        liveMillis += other.liveMillis
        onDemandMillis += other.onDemandMillis
        moviePlays += other.moviePlays
        episodePlays += other.episodePlays
        musicMillis += other.musicMillis
        musicPlays += other.musicPlays
        youtubeMillis += other.youtubeMillis
        youtubePlays += other.youtubePlays
        ratingsGiven += other.ratingsGiven
        ratingSum += other.ratingSum
        other.artists.forEach { (id, value) -> artists.add(id, value) }
        other.youtubeChannels.forEach { (id, value) -> youtubeChannels.add(id, value) }
        other.youtubeVideos.forEach { (id, value) -> youtubeVideos.add(id, value) }
        other.youtubeCategories.forEach { (id, value) -> youtubeCategories.add(id, value) }
        other.channels.forEach { (id, value) -> channels.add(id, value) }
        other.genres.forEach { (id, value) -> genres.add(id, value) }
    }

    fun summary(): WatchStatsSummary = WatchStatsSummary(
        liveMillis = liveMillis,
        onDemandMillis = onDemandMillis,
        moviePlays = moviePlays,
        episodePlays = episodePlays,
        musicMillis = musicMillis,
        musicPlays = musicPlays,
        youtubeMillis = youtubeMillis,
        youtubePlays = youtubePlays,
        ratingsGiven = ratingsGiven,
        ratingSum = ratingSum,
        channels = channels.values.sortedWith(rankOrder),
        genres = genres.values.sortedWith(rankOrder),
        artists = artists.values.sortedWith(rankOrder),
        youtubeChannels = youtubeChannels.values.sortedWith(rankOrder),
        youtubeVideos = youtubeVideos.values.sortedWith(rankOrder),
        youtubeCategories = youtubeCategories.values.sortedWith(rankOrder)
    )

    fun encode(): String = JSONObject().apply {
        put("liveMillis", liveMillis)
        put("onDemandMillis", onDemandMillis)
        put("moviePlays", moviePlays)
        put("episodePlays", episodePlays)
        put("musicMillis", musicMillis)
        put("musicPlays", musicPlays)
        put("youtubeMillis", youtubeMillis)
        put("youtubePlays", youtubePlays)
        put("ratingsGiven", ratingsGiven)
        put("ratingSum", ratingSum)
        put("channels", encodeBreakdown(channels))
        put("genres", encodeBreakdown(genres))
        put("artists", encodeBreakdown(artists))
        put("youtubeChannels", encodeBreakdown(youtubeChannels))
        put("youtubeVideos", encodeBreakdown(youtubeVideos))
        put("youtubeCategories", encodeBreakdown(youtubeCategories))
    }.toString()

    private fun MutableMap<String, WatchStatsBreakdown>.add(id: String, item: WatchStatsBreakdown) {
        val previous = this[id]
        this[id] = if (previous == null) item else item.copy(
            count = previous.count + item.count,
            durationMillis = previous.durationMillis + item.durationMillis,
            moviePlays = previous.moviePlays + item.moviePlays,
            episodePlays = previous.episodePlays + item.episodePlays
        )
    }

    companion object {
        private val rankOrder = compareByDescending(WatchStatsBreakdown::durationMillis)
            .thenByDescending(WatchStatsBreakdown::count)
            .thenBy { it.name.lowercase() }

        fun decode(value: String?): WatchStatsBucket {
            if (value.isNullOrEmpty()) return WatchStatsBucket()
            val data = runCatching { JSONObject(value) }.getOrNull() ?: return WatchStatsBucket()
            return WatchStatsBucket().apply {
                liveMillis = data.optLong("liveMillis").coerceAtLeast(0L)
                onDemandMillis = data.optLong("onDemandMillis").coerceAtLeast(0L)
                moviePlays = data.optLong("moviePlays").coerceAtLeast(0L)
                episodePlays = data.optLong("episodePlays").coerceAtLeast(0L)
                musicMillis = data.optLong("musicMillis").coerceAtLeast(0L)
                musicPlays = data.optLong("musicPlays").coerceAtLeast(0L)
                youtubeMillis = data.optLong("youtubeMillis").coerceAtLeast(0L)
                youtubePlays = data.optLong("youtubePlays").coerceAtLeast(0L)
                ratingsGiven = data.optLong("ratingsGiven").coerceAtLeast(0L)
                ratingSum = data.optLong("ratingSum").coerceAtLeast(0L)
                decodeBreakdown(data.optJSONArray("channels"), channels)
                decodeBreakdown(data.optJSONArray("genres"), genres)
                decodeBreakdown(data.optJSONArray("artists"), artists)
                decodeBreakdown(data.optJSONArray("youtubeChannels"), youtubeChannels)
                decodeBreakdown(data.optJSONArray("youtubeVideos"), youtubeVideos)
                decodeBreakdown(data.optJSONArray("youtubeCategories"), youtubeCategories)
            }
        }

        /** The most-watched entries kept per bucket, so a channel surfer's list can't grow without end. */
        internal const val MAX_SAVED_ENTRIES = 100

        private fun encodeBreakdown(values: Map<String, WatchStatsBreakdown>): JSONArray = JSONArray().apply {
            val kept = if (values.size <= MAX_SAVED_ENTRIES) values.entries
                else values.entries.sortedWith(compareBy(rankOrder) { it.value }).take(MAX_SAVED_ENTRIES)
            kept.forEach { (id, value) ->
                put(JSONArray().put(id).put(value.name).put(value.count).put(value.durationMillis)
                    .put(value.moviePlays).put(value.episodePlays))
            }
        }

        private fun decodeBreakdown(array: JSONArray?, target: MutableMap<String, WatchStatsBreakdown>) {
            if (array == null) return
            for (index in 0 until array.length()) {
                val entry = array.optJSONArray(index) ?: continue
                val id = entry.optString(0).takeIf(String::isNotBlank) ?: continue
                val name = entry.optString(1).takeIf(String::isNotBlank) ?: continue
                target[id] = WatchStatsBreakdown(
                    name = name,
                    count = entry.optLong(2).coerceAtLeast(0L),
                    durationMillis = entry.optLong(3).coerceAtLeast(0L),
                    moviePlays = entry.optLong(4).coerceAtLeast(0L),
                    episodePlays = entry.optLong(5).coerceAtLeast(0L)
                )
            }
        }
    }
}
