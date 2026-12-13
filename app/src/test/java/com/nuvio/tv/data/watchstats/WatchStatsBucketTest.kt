package com.nuvio.tv.data.watchstats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchStatsBucketTest {
    @Test fun savedChannelListKeepsOnlyTheMostWatched() {
        val bucket = WatchStatsBucket()
        val total = WatchStatsBucket.MAX_SAVED_ENTRIES + 50
        for (i in 1..total) {
            bucket.record(WatchActivity(1, WatchActivityKind.LIVE, "ch$i", "Channel $i"), durationMs = i * 1_000L, plays = 1)
        }
        val restored = WatchStatsBucket.decode(bucket.encode()).summary()
        assertEquals(WatchStatsBucket.MAX_SAVED_ENTRIES, restored.channels.size)
        assertEquals("Channel $total", restored.channels.first().name)
        assertTrue(restored.channels.none { it.name == "Channel 1" })
        // Totals still count everything that was watched.
        assertEquals((1..total).sumOf { it * 1_000L }, restored.liveMillis)
    }

    @Test fun musicYoutubeAndRatingsRoundTrip() {
        val bucket = WatchStatsBucket()
        bucket.record(WatchActivity(1, WatchActivityKind.MUSIC, "", "Artist A"), 180_000L, 1)
        bucket.record(WatchActivity(1, WatchActivityKind.MUSIC, "", "Artist A"), 60_000L, 1)
        bucket.record(WatchActivity(1, WatchActivityKind.YOUTUBE, "ch1", "Channel One"), 600_000L, 2)
        bucket.record(WatchActivity(1, WatchActivityKind.RATING, "", "", rating = 8), 0L, 0)
        bucket.record(WatchActivity(1, WatchActivityKind.RATING, "", "", rating = 10), 0L, 0)
        val restored = WatchStatsBucket.decode(bucket.encode()).summary()
        assertEquals(240_000L, restored.musicMillis)
        assertEquals(2L, restored.musicPlays)
        assertEquals("Artist A", restored.artists.single().name)
        assertEquals(600_000L, restored.youtubeMillis)
        assertEquals("Channel One", restored.youtubeChannels.single().name)
        assertEquals(2L, restored.ratingsGiven)
        assertEquals(9.0, restored.ratingAverage, 0.001)
        assertEquals(840_000L, restored.totalMillis)
        // Music/YouTube/rating activity never leaks into genres.
        assertTrue(restored.genres.isEmpty())
    }

    @Test fun youtubeVideosAndCategoriesRoundTrip() {
        val bucket = WatchStatsBucket()
        val activity = WatchActivity(
            1, WatchActivityKind.YOUTUBE, "ch1", "Channel One",
            itemKey = "vid1", itemLabel = "Video One", category = "Music"
        )
        bucket.record(activity, 0L, 1)
        bucket.record(activity, 0L, 1)
        bucket.record(
            activity.copy(itemKey = "vid2", itemLabel = "Video Two", category = "Gaming"),
            0L, 1
        )
        val restored = WatchStatsBucket.decode(bucket.encode()).summary()
        assertEquals("Video One", restored.youtubeVideos.first().name)
        assertEquals(2L, restored.youtubeVideos.first().count)
        assertEquals("Music", restored.youtubeCategories.first().name)
        assertEquals(2L, restored.youtubeCategories.first().count)
        assertEquals(3L, restored.youtubeChannels.single().count)
    }

    @Test fun streaksCountRunsAndForgiveAnInactiveToday() {
        val today = 20_000L
        val (current, longest) = statsStreaks(setOf(today - 4, today - 3, today - 2, today - 1), today)
        assertEquals(4, current)
        assertEquals(4, longest)
        val (broken, longestBroken) = statsStreaks(setOf(today - 10, today - 9, today - 8, today), today)
        assertEquals(1, broken)
        assertEquals(3, longestBroken)
        assertEquals(0 to 0, statsStreaks(emptySet(), today))
    }

    @Test fun dailyTotalsRoundTrip() {
        val days = mapOf(19_999L to StatsDayTotal(19_999L, 3_600_000L, 3L))
        assertEquals(days, decodeStatsDayTotals(encodeStatsDayTotals(days)))
        assertTrue(decodeStatsDayTotals("not json").isEmpty())
        assertTrue(decodeStatsDayTotals(null).isEmpty())
    }
}
