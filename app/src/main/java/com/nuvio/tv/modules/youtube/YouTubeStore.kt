package com.nuvio.tv.modules.youtube

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class YtSubscription(val channelId: String, val name: String)

data class YtPlaylist(val id: String, val name: String, val videos: List<YtVideo>)

/** One video in the local watch log: how often it was opened here, and its category once known. */
data class YtWatchStat(
    val videoId: String,
    val title: String,
    val channel: String,
    val channelId: String,
    val category: String,
    val count: Long,
    val lastWatchedAt: Long
)

/**
 * Local-only YouTube library: subscriptions, watch history and playlists.
 * Stored in SharedPreferences on this device; nothing is synced and no
 * YouTube/Google account is involved.
 */
class YouTubeStore(context: Context) {
    private val prefs = context.getSharedPreferences("youtube_module", Context.MODE_PRIVATE)

    // --- Subscriptions -----------------------------------------------------
    fun subscriptions(): List<YtSubscription> =
        readArray("subscriptions").mapNotNull { obj ->
            val id = obj.optString("channelId")
            if (id.isBlank()) null else YtSubscription(id, obj.optString("name"))
        }

    fun isSubscribed(channelId: String): Boolean =
        channelId.isNotBlank() && subscriptions().any { it.channelId == channelId }

    fun toggleSubscription(channelId: String, name: String): Boolean {
        if (channelId.isBlank()) return false
        val current = subscriptions().toMutableList()
        val removed = current.removeAll { it.channelId == channelId }
        if (!removed) current.add(YtSubscription(channelId, name))
        writeArray("subscriptions", current.map {
            JSONObject().put("channelId", it.channelId).put("name", it.name)
        })
        return !removed
    }

    // --- History -----------------------------------------------------------
    fun history(): List<YtVideo> = readArray("history").mapNotNull(::videoFromJson)

    fun addToHistory(video: YtVideo) {
        // Keep a category learned on an earlier watch when this open has none yet.
        val knownCategory = history().firstOrNull { it.id == video.id }?.category.orEmpty()
        val merged = if (video.category.isBlank() && knownCategory.isNotBlank()) {
            video.copy(category = knownCategory)
        } else video
        val updated = (listOf(merged) + history().filter { it.id != video.id }).take(MAX_HISTORY)
        writeArray("history", updated.map(::videoToJson))
        recordWatch(merged)
    }

    // --- Watch log (top channels / videos / categories) --------------------
    // History above is de-duplicated by video, so it cannot count rewatches.
    // This lightweight log counts every open, on this device only.
    fun watchStats(): List<YtWatchStat> = readArray("watch_stats").mapNotNull { obj ->
        val id = obj.optString("videoId")
        if (id.isBlank()) null else YtWatchStat(
            videoId = id,
            title = obj.optString("title"),
            channel = obj.optString("channel"),
            channelId = obj.optString("channelId"),
            category = obj.optString("category"),
            count = obj.optLong("count").coerceAtLeast(1L),
            lastWatchedAt = obj.optLong("lastWatchedAt")
        )
    }

    private fun recordWatch(video: YtVideo) {
        val now = System.currentTimeMillis()
        val current = watchStats().toMutableList()
        val index = current.indexOfFirst { it.videoId == video.id }
        if (index >= 0) {
            val old = current[index]
            current[index] = old.copy(
                title = video.title.ifBlank { old.title },
                channel = video.channel.ifBlank { old.channel },
                channelId = video.channelId.ifBlank { old.channelId },
                category = video.category.ifBlank { old.category },
                count = old.count + 1,
                lastWatchedAt = now
            )
        } else {
            current += YtWatchStat(
                video.id, video.title, video.channel, video.channelId,
                video.category, count = 1L, lastWatchedAt = now
            )
        }
        saveWatchStats(current)
    }

    /**
     * Fills in channel/category learned from the detail fetch, without
     * counting another watch. Also heals the matching history entry.
     */
    fun updateWatchMetadata(video: YtVideo) {
        val current = watchStats().toMutableList()
        val index = current.indexOfFirst { it.videoId == video.id }
        if (index >= 0) {
            val old = current[index]
            val merged = old.copy(
                title = video.title.ifBlank { old.title },
                channel = video.channel.ifBlank { old.channel },
                channelId = video.channelId.ifBlank { old.channelId },
                category = video.category.ifBlank { old.category }
            )
            if (merged != old) {
                current[index] = merged
                saveWatchStats(current)
            }
        }
        if (video.category.isNotBlank()) {
            val history = history()
            if (history.any { it.id == video.id && it.category != video.category }) {
                writeArray("history", history.map {
                    videoToJson(if (it.id == video.id) it.copy(category = video.category) else it)
                })
            }
        }
    }

    private fun saveWatchStats(stats: List<YtWatchStat>) {
        val kept = stats.sortedByDescending { it.lastWatchedAt }.take(MAX_WATCH_STATS)
        writeArray("watch_stats", kept.map {
            JSONObject()
                .put("videoId", it.videoId).put("title", it.title)
                .put("channel", it.channel).put("channelId", it.channelId)
                .put("category", it.category).put("count", it.count)
                .put("lastWatchedAt", it.lastWatchedAt)
        })
    }

    fun removeFromHistory(videoId: String) {
        writeArray("history", history().filter { it.id != videoId }.map(::videoToJson))
    }

    fun clearHistory() = prefs.edit().remove("history").remove("watch_stats").apply()

    // --- Playlists ---------------------------------------------------------
    fun playlists(): List<YtPlaylist> = readArray("playlists").mapNotNull { obj ->
        val id = obj.optString("id")
        if (id.isBlank()) return@mapNotNull null
        val videos = obj.optJSONArray("videos")?.let { array ->
            (0 until array.length()).mapNotNull { videoFromJson(array.optJSONObject(it)) }
        }.orEmpty()
        YtPlaylist(id, obj.optString("name"), videos)
    }

    fun createPlaylist(name: String): YtPlaylist {
        val playlist = YtPlaylist(
            id = "pl_${System.currentTimeMillis()}",
            name = name.ifBlank { "Playlist" },
            videos = emptyList()
        )
        savePlaylists(playlists() + playlist)
        return playlist
    }

    fun deletePlaylist(playlistId: String) =
        savePlaylists(playlists().filter { it.id != playlistId })

    /** Adds (or, if already present, removes) a video. Returns true if added. */
    fun toggleInPlaylist(playlistId: String, video: YtVideo): Boolean {
        var added = false
        val updated = playlists().map { playlist ->
            if (playlist.id != playlistId) playlist
            else if (playlist.videos.any { it.id == video.id }) {
                playlist.copy(videos = playlist.videos.filter { it.id != video.id })
            } else {
                added = true
                playlist.copy(videos = playlist.videos + video)
            }
        }
        savePlaylists(updated)
        return added
    }

    private fun savePlaylists(playlists: List<YtPlaylist>) {
        writeArray("playlists", playlists.map { playlist ->
            JSONObject()
                .put("id", playlist.id)
                .put("name", playlist.name)
                .put("videos", JSONArray(playlist.videos.map(::videoToJson)))
        })
    }

    // --- JSON plumbing -----------------------------------------------------
    private fun readArray(key: String): List<JSONObject> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { array.optJSONObject(it) }
        }.getOrDefault(emptyList())
    }

    private fun writeArray(key: String, items: List<JSONObject>) {
        prefs.edit().putString(key, JSONArray(items).toString()).apply()
    }

    private fun videoToJson(video: YtVideo): JSONObject = JSONObject()
        .put("id", video.id)
        .put("title", video.title)
        .put("channel", video.channel)
        .put("channelId", video.channelId)
        .put("thumbnail", video.thumbnail)
        .put("durationText", video.durationText)
        .put("viewsText", video.viewsText)
        .put("publishedText", video.publishedText)
        .put("category", video.category)

    private fun videoFromJson(obj: JSONObject?): YtVideo? {
        if (obj == null) return null
        val id = obj.optString("id")
        if (id.isBlank()) return null
        return YtVideo(
            id = id,
            title = obj.optString("title"),
            channel = obj.optString("channel"),
            channelId = obj.optString("channelId"),
            thumbnail = obj.optString("thumbnail"),
            durationText = obj.optString("durationText"),
            viewsText = obj.optString("viewsText"),
            publishedText = obj.optString("publishedText"),
            category = obj.optString("category")
        )
    }

    // --- Local votes -------------------------------------------------------
    // No Google account is used, so a like/dislike cannot be posted to
    // YouTube; it is remembered on this device and shown next to the
    // Return YouTube Dislike counts.
    /** 1 = liked, -1 = disliked, 0 = no vote. */
    fun vote(videoId: String): Int = prefs.getInt("vote_$videoId", 0)

    fun setVote(videoId: String, vote: Int) {
        if (vote == 0) prefs.edit().remove("vote_$videoId").apply()
        else prefs.edit().putInt("vote_$videoId", vote).apply()
    }

    fun commentLiked(commentId: String): Boolean =
        prefs.getBoolean("comment_like_$commentId", false)

    fun setCommentLiked(commentId: String, liked: Boolean) {
        prefs.edit().putBoolean("comment_like_$commentId", liked).apply()
    }

    // --- Player preferences (remembered across videos) ---------------------
    /** Max video height for extraction; 0 = auto (tallest available). */
    var qualityHeight: Int
        get() = prefs.getInt("quality_height", 1080)
        set(value) = prefs.edit().putInt("quality_height", value).apply()

    var playbackSpeed: Float
        get() = prefs.getFloat("playback_speed", 1f)
        set(value) = prefs.edit().putFloat("playback_speed", value).apply()

    /** 0..200; above 100 is the volume amplifier (LoudnessEnhancer). */
    var volumePercent: Int
        get() = prefs.getInt("volume_percent", 100)
        set(value) = prefs.edit().putInt("volume_percent", value.coerceIn(0, 200)).apply()

    /** Subtitle language code, "" = off. */
    var subtitleLanguage: String
        get() = prefs.getString("subtitle_language", "").orEmpty()
        set(value) = prefs.edit().putString("subtitle_language", value).apply()

    companion object {
        private const val MAX_HISTORY = 200
        private const val MAX_WATCH_STATS = 500
    }
}
