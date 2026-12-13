package com.nuvio.tv.modules.youtube

import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.watchstats.WatchStatsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** For the YouTube module screen, which has no ViewModel of its own. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface YouTubeStatsEntryPoint {
    fun watchStatsRepository(): WatchStatsRepository
    fun profileManager(): ProfileManager
}

/**
 * Wires a YouTube open into Statistics via [WatchStatsRepository.recordYouTube].
 * Counts one play at open time; watched duration is recorded on close and is
 * a no-op unless the user turned activity tracking on. The category is only
 * included when already known (e.g. a rewatch); first-watch categories land
 * in the local watch log instead (see [YouTubeStore.updateWatchMetadata]).
 */
object YouTubeStatsHook {
    fun recordOpen(context: Context, video: YtVideo) {
        runCatching {
            val entryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext, YouTubeStatsEntryPoint::class.java
            )
            entryPoint.watchStatsRepository().recordYouTube(
                profileId = entryPoint.profileManager().activeProfileId.value,
                channelKey = video.channelId.ifBlank { video.channel.lowercase() },
                channelName = video.channel,
                startedAtMs = System.currentTimeMillis(),
                durationMs = 0L,
                plays = 1,
                videoKey = video.id,
                videoTitle = video.title,
                category = video.category
            )
        }
    }

    /** Record actually-watched time when the player closes (plays already counted). */
    fun recordDuration(context: Context, video: YtVideo, startedAtMs: Long, durationMs: Long) {
        if (durationMs < 1_000L) return
        runCatching {
            val entryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext, YouTubeStatsEntryPoint::class.java
            )
            entryPoint.watchStatsRepository().recordYouTube(
                profileId = entryPoint.profileManager().activeProfileId.value,
                channelKey = video.channelId.ifBlank { video.channel.lowercase() },
                channelName = video.channel,
                startedAtMs = startedAtMs,
                durationMs = durationMs.coerceAtMost(6L * 3_600_000L),
                plays = 0,
                videoKey = video.id,
                videoTitle = video.title,
                category = video.category
            )
        }
    }
}
