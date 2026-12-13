package com.nuvio.tv.modules.youtube

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class YtSubscription(val channelId: String, val name: String)

data class YtPlaylist(val id: String, val name: String, val videos: List<YtVideo>)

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
        val updated = (listOf(video) + history().filter { it.id != video.id }).take(MAX_HISTORY)
        writeArray("history", updated.map(::videoToJson))
    }

    fun removeFromHistory(videoId: String) {
        writeArray("history", history().filter { it.id != videoId }.map(::videoToJson))
    }

    fun clearHistory() = prefs.edit().remove("history").apply()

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
            publishedText = obj.optString("publishedText")
        )
    }

    companion object {
        private const val MAX_HISTORY = 200
    }
}
