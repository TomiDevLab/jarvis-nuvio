package com.nuvio.tv.data.watchstats

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.completeWith
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WatchStatsRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val profiles: ProfileDataStoreFactory
) {
    private val settings = context.getSharedPreferences("watch_stats_settings", Context.MODE_PRIVATE)
    private val _trackingEnabled = MutableStateFlow(settings.getBoolean(TRACKING_ENABLED, false))
    val trackingEnabled: StateFlow<Boolean> = _trackingEnabled.asStateFlow()

    private val submissionLock = Any()
    private var settingsRevision = 0L
    private val commands = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        // Commands run in submission order, including a clear queued after an outstanding write.
        // This worker has no timer or polling and suspends whenever there is no command.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            for (command in commands) command()
        }
    }

    suspend fun setTrackingEnabled(enabled: Boolean) {
        val saved = CompletableDeferred<Unit>()
        synchronized(submissionLock) {
            val revision = ++settingsRevision
            if (!enabled) _trackingEnabled.value = false
            commands.trySend {
                saved.completeWith(runCatching {
                    if (!settings.edit().putBoolean(TRACKING_ENABLED, enabled).commit()) {
                        throw IOException("Could not save Watch Stats setting")
                    }
                    synchronized(submissionLock) {
                        if (revision == settingsRevision) _trackingEnabled.value = enabled
                    }
                })
            }.getOrThrow()
        }
        saved.await()
    }

    /** Adds an active segment, or a start with zero duration. No session details are stored. */
    fun record(activity: WatchActivity, startedAtMs: Long, durationMs: Long, plays: Int) {
        if (!_trackingEnabled.value || activity.profileId <= 0 || startedAtMs <= 0L ||
            durationMs !in 0L..MAX_SEGMENT_MS || startedAtMs > Long.MAX_VALUE - MAX_SEGMENT_MS ||
            plays < 0 || (durationMs == 0L && plays == 0 && activity.kind != WatchActivityKind.RATING)
        ) return

        val input = activity.copy(
            key = activity.key.trim().take(MAX_KEY_LENGTH),
            label = activity.label.trim().take(MAX_NAME_LENGTH),
            itemKey = activity.itemKey.trim().take(MAX_KEY_LENGTH),
            itemLabel = activity.itemLabel.trim().take(MAX_NAME_LENGTH),
            category = activity.category.trim().take(MAX_NAME_LENGTH),
            genres = if (activity.kind != WatchActivityKind.MOVIE && activity.kind != WatchActivityKind.EPISODE) emptyList() else activity.genres.asSequence()
                .map { it.trim().take(MAX_NAME_LENGTH) }
                .filter(String::isNotEmpty)
                .distinctBy(String::lowercase)
                .take(MAX_ACTIVITY_GENRES)
                .toList()
        )
        val zone = ZoneId.systemDefault()
        synchronized(submissionLock) {
            if (!_trackingEnabled.value) return
            commands.trySend {
                runCatching {
                    if (!profiles.isProfileDeleted(input.profileId)) append(input, startedAtMs, durationMs, plays, zone)
                }.onFailure { Log.w(TAG, "Could not save Watch Stats", it) }
            }
        }
    }

    /** Lightweight counter hook: a rating the user gave (1..10). No title is stored. */
    fun recordRating(profileId: Int, rating: Int) {
        if (rating !in 1..10) return
        record(
            WatchActivity(profileId, WatchActivityKind.RATING, "", "", rating = rating),
            System.currentTimeMillis(), durationMs = 0L, plays = 0
        )
    }

    /**
     * Lightweight counter hook for the YouTube module: channel, video and
     * (when already known at open time) category + time. No-op unless the
     * user turned activity tracking on.
     */
    fun recordYouTube(
        profileId: Int, channelKey: String, channelName: String,
        startedAtMs: Long, durationMs: Long, plays: Int,
        videoKey: String = "", videoTitle: String = "", category: String = ""
    ) {
        record(
            WatchActivity(
                profileId, WatchActivityKind.YOUTUBE, channelKey, channelName,
                itemKey = videoKey, itemLabel = videoTitle, category = category
            ),
            startedAtMs, durationMs, plays
        )
    }

    /** Lightweight counter hook for Music playback outside OpenTune's own history: artist + time only. */
    fun recordMusic(profileId: Int, artist: String, startedAtMs: Long, durationMs: Long, plays: Int) {
        record(WatchActivity(profileId, WatchActivityKind.MUSIC, "", artist), startedAtMs, durationMs, plays)
    }

    suspend fun read(profileId: Int, range: WatchStatsRange): WatchStatsSummary = submit {
        if (profileId <= 0 || profiles.isProfileDeleted(profileId)) return@submit WatchStatsSummary()
        val data = profileStore(profileId).data.first()
        val days = watchStatsDays(range, LocalDate.now())
        if (range == WatchStatsRange.THIS_MONTH || range == WatchStatsRange.THIS_YEAR) {
            val now = YearMonth.now()
            val months = if (range == WatchStatsRange.THIS_MONTH) listOf(now)
                else (1..now.monthValue).map { YearMonth.of(now.year, it) }
            val combined = WatchStatsBucket()
            months.forEach { combined.merge(WatchStatsBucket.decode(data[monthKey(it)])) }
            combined.summary()
        } else if (days == null) {
            WatchStatsBucket.decode(data[lifetimeKey]).summary()
        } else {
            val combined = WatchStatsBucket()
            for (day in days) combined.merge(WatchStatsBucket.decode(data[dayKey(day)]))
            combined.summary()
        }
    }

    /**
     * Daily totals (last [dayCount] days, zero-filled), monthly summaries (last [monthCount]
     * months, oldest first) and streaks. Ratings do not count as active days.
     */
    suspend fun readSeries(profileId: Int, dayCount: Int = 30, monthCount: Int = 12): StatisticsSeries = submit {
        if (profileId <= 0 || profiles.isProfileDeleted(profileId)) return@submit StatisticsSeries()
        val data = profileStore(profileId).data.first()
        val today = LocalDate.now()
        val stored = decodeStatsDayTotals(data[dailyTotalsKey])
        val days = (dayCount - 1 downTo 0).map { back ->
            val day = today.minusDays(back.toLong()).toEpochDay()
            stored[day] ?: StatsDayTotal(day)
        }
        val thisMonth = YearMonth.now()
        val months = (monthCount - 1 downTo 0).map { back ->
            val month = thisMonth.minusMonths(back.toLong())
            StatsMonthTotal(month.year, month.monthValue, WatchStatsBucket.decode(data[monthKey(month)]).summary())
        }
        val active = stored.values.filter { it.durationMillis > 0 || it.plays > 0 }.mapTo(HashSet()) { it.epochDay }
        val (current, longest) = statsStreaks(active, today.toEpochDay())
        StatisticsSeries(days = days, months = months, activeDays = active.size, currentStreak = current, longestStreak = longest)
    }

    suspend fun clearProfile(profileId: Int) {
        submit {
            if (profileId > 0 && !profiles.isProfileDeleted(profileId)) profileStore(profileId).edit { it.clear() }
        }
    }

    /** Waits for writes already accepted by [record], e.g. before deleting profile stores. */
    suspend fun flushPending() = submit { }

    private fun profileStore(profileId: Int) = profiles.get(profileId, "watch_stats")

    private suspend fun <T> submit(action: suspend () -> T): T {
        val result = CompletableDeferred<T>()
        commands.send { result.completeWith(runCatching { action() }) }
        return result.await()
    }

    private suspend fun append(activity: WatchActivity, startedAtMs: Long, durationMs: Long, plays: Int, zone: ZoneId) {
        val slices = watchStatsDaySlices(startedAtMs, durationMs, plays, zone)
        val today = LocalDate.now(zone).toEpochDay()
        val retainedDays = (today - 7L)..(today + 1L)
        profileStore(activity.profileId).edit { data ->
            val lifetime = WatchStatsBucket.decode(data[lifetimeKey])
            lifetime.record(activity, durationMs, plays)
            data[lifetimeKey] = lifetime.encode()

            for (slice in slices) {
                if (slice.epochDay !in retainedDays) continue
                val key = dayKey(slice.epochDay)
                val bucket = WatchStatsBucket.decode(data[key])
                bucket.record(activity, slice.durationMs, slice.plays)
                data[key] = bucket.encode()
            }

            // Monthly buckets (kept ~3 years) power month/year summaries; compact daily
            // totals (kept ~800 days) power streaks and the daily chart. Both are
            // aggregates only, like the lifetime bucket.
            val retainedMonths = (YearMonth.now(zone).minusMonths(RETAINED_MONTHS - 1L))..YearMonth.now(zone).plusMonths(1)
            for (slice in slices) {
                val month = YearMonth.from(LocalDate.ofEpochDay(slice.epochDay))
                if (month !in retainedMonths) continue
                val key = monthKey(month)
                val bucket = WatchStatsBucket.decode(data[key])
                bucket.record(activity, slice.durationMs, slice.plays)
                data[key] = bucket.encode()
            }
            if (activity.kind != WatchActivityKind.RATING) {
                val totals = decodeStatsDayTotals(data[dailyTotalsKey])
                for (slice in slices) {
                    if (slice.epochDay < today - RETAINED_DAY_TOTALS || slice.epochDay > today + 1) continue
                    val previous = totals[slice.epochDay] ?: StatsDayTotal(slice.epochDay)
                    totals[slice.epochDay] = previous.copy(
                        durationMillis = previous.durationMillis + slice.durationMs,
                        plays = previous.plays + slice.plays
                    )
                }
                totals.keys.retainAll { it in (today - RETAINED_DAY_TOTALS)..(today + 1) }
                data[dailyTotalsKey] = encodeStatsDayTotals(totals)
            }
            data.asMap().keys.filter { it.name.startsWith(DAY_PREFIX) }.forEach { key ->
                val day = key.name.removePrefix(DAY_PREFIX).toLongOrNull()
                if (day == null || day !in retainedDays) data.remove(key)
            }
            data.asMap().keys.filter { it.name.startsWith(MONTH_PREFIX) }.forEach { key ->
                val month = key.name.removePrefix(MONTH_PREFIX).toLongOrNull()
                    ?.let { runCatching { YearMonth.of((it / 100).toInt(), (it % 100).toInt()) }.getOrNull() }
                if (month == null || month !in retainedMonths) data.remove(key)
            }
        }
    }

    private companion object {
        const val TAG = "WatchStatsRepository"
        const val TRACKING_ENABLED = "enabled"
        const val MAX_SEGMENT_MS = 24 * 60 * 60_000L
        const val MAX_KEY_LENGTH = 256
        const val MAX_NAME_LENGTH = 160
        const val MAX_ACTIVITY_GENRES = 16
        const val DAY_PREFIX = "day_"
        const val MONTH_PREFIX = "month_"
        const val RETAINED_MONTHS = 36L
        const val RETAINED_DAY_TOTALS = 800L
        val lifetimeKey = stringPreferencesKey("lifetime")
        val dailyTotalsKey = stringPreferencesKey("daily_totals")
        fun dayKey(day: Long) = stringPreferencesKey("$DAY_PREFIX$day")
        fun monthKey(month: YearMonth) =
            stringPreferencesKey("$MONTH_PREFIX${month.year * 100 + month.monthValue}")
    }
}
