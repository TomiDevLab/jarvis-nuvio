package com.nuvio.tv.modules.youtube

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Native, account-free YouTube data for the YouTube module.
 *
 * Feature set follows LibreTube (GPL-3.0, mobile) and SmartTube (MIT, TV),
 * integrated 2026-12-14 with the user's explicit approval, rendered in the
 * Nuvio Jarvis design (not their original UI). Search/home use YouTube's
 * public InnerTube web endpoints (public web API key read from the watch
 * page, no account, no cookies). Subscriptions use public per-channel RSS.
 * Playback streams come from [com.nuvio.tv.data.trailer.InAppYouTubeExtractor].
 * SponsorBlock + DeArrow use sponsor.ajay.app; likes/dislikes use Return
 * YouTube Dislike — the same community APIs LibreTube/SmartTube use.
 */
data class YtVideo(
    val id: String,
    val title: String,
    val channel: String = "",
    val channelId: String = "",
    val thumbnail: String = "",
    val durationText: String = "",
    val viewsText: String = "",
    val publishedText: String = "",
    /** YouTube category (e.g. "Music"), known only after the detail fetch. */
    val category: String = ""
) {
    val watchUrl: String get() = "https://www.youtube.com/watch?v=$id"
    val thumbOrDefault: String
        get() = thumbnail.ifBlank { "https://i.ytimg.com/vi/$id/hqdefault.jpg" }
}

data class YtChapter(val title: String, val startSec: Long)

/** One comment (or reply) as the account-free InnerTube next endpoint serves it. */
data class YtComment(
    val id: String,
    val author: String = "",
    val authorAvatar: String = "",
    val text: String = "",
    val likesText: String = "",
    val publishedText: String = "",
    val replyCount: Int = 0,
    /** Continuation token that loads this comment's replies; blank = none known. */
    val repliesToken: String = ""
)

data class YtDetail(
    val category: String = "",
    val description: String = "",
    val viewsText: String = "",
    val channelId: String = "",
    val channelName: String = "",
    val channelAvatar: String = "",
    val subscriberText: String = "",
    val chapters: List<YtChapter> = emptyList(),
    /** Continuation token for the comments section; blank when YouTube sends none. */
    val commentsToken: String = "",
    val related: List<YtVideo> = emptyList()
)

data class SponsorSegment(val startSec: Double, val endSec: Double, val category: String)

/** DeArrow community title/thumbnail (clickbait removal, LibreTube/SmartTube). */
data class DeArrowBranding(val title: String = "", val thumbnailUrl: String = "")

/** Return YouTube Dislike counts. */
data class YtVotes(val likes: Long = 0, val dislikes: Long = 0)

class YouTubeApi(
    private val locale: Locale = Locale.getDefault()
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var apiKey: String? = null

    private val hl: String get() = locale.language.ifBlank { "en" }
    private val gl: String get() = locale.country.ifBlank { "US" }

    suspend fun home(): List<YtVideo> {
        // Logged-out home feed, then the (legacy) trending browse, then a
        // plain popular search — whichever first returns videos.
        for (browseId in listOf("FEwhat_to_watch", "FEtrending")) {
            val videos = runCatching { browse(browseId) }.getOrDefault(emptyList())
            if (videos.isNotEmpty()) return videos
        }
        return search("top videos today")
    }

    suspend fun search(query: String): List<YtVideo> {
        val body = JsonObject().apply {
            add("context", context())
            addProperty("query", query)
        }
        return parseVideos(innertube("search", body))
    }

    private suspend fun browse(browseId: String): List<YtVideo> {
        val body = JsonObject().apply {
            add("context", context())
            addProperty("browseId", browseId)
        }
        return parseVideos(innertube("browse", body))
    }

    /** Description + related videos from the watch-next endpoint. */
    suspend fun detail(video: YtVideo): YtDetail {
        val fromNext = runCatching {
            val body = JsonObject().apply {
                add("context", context())
                addProperty("videoId", video.id)
            }
            parseDetail(innertube("next", body), video.id)
        }.getOrNull()
        if (fromNext != null && fromNext.related.isNotEmpty()) return fromNext
        val related = runCatching { search(video.channel.ifBlank { video.title }) }
            .getOrDefault(emptyList())
            .filter { it.id != video.id }
        return (fromNext ?: YtDetail()).copy(related = related)
    }

    /** Latest uploads of one channel via its public RSS feed (no account). */
    suspend fun channelLatest(channelId: String, channelName: String): List<YtVideo> =
        withContext(Dispatchers.IO) {
            val url = "https://www.youtube.com/feeds/videos.xml?channel_id=" +
                URLEncoder.encode(channelId, "UTF-8")
            val request = Request.Builder().url(url).header("User-Agent", UA).build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                parseRss(response.body?.string().orEmpty(), channelId, channelName)
            }
        }

    /** SponsorBlock segments (community database, sponsor.ajay.app). Empty on 404. */
    suspend fun sponsorSegments(videoId: String): List<SponsorSegment> =
        withContext(Dispatchers.IO) {
            val categories = URLEncoder.encode(
                "[\"sponsor\",\"selfpromo\",\"interaction\",\"intro\",\"outro\",\"preview\",\"music_offtopic\"]",
                "UTF-8"
            )
            val url = "https://sponsor.ajay.app/api/skipSegments?videoID=" +
                URLEncoder.encode(videoId, "UTF-8") + "&categories=" + categories
            val request = Request.Builder().url(url).header("User-Agent", UA).build()
            runCatching {
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use emptyList()
                    parseSponsorSegments(response.body?.string().orEmpty())
                }
            }.getOrDefault(emptyList())
        }

    /** DeArrow branding for one video; empty when none submitted. */
    suspend fun deArrow(videoId: String): DeArrowBranding = withContext(Dispatchers.IO) {
        val url = "https://sponsor.ajay.app/api/branding?videoID=" +
            URLEncoder.encode(videoId, "UTF-8")
        runCatching {
            val request = Request.Builder().url(url).header("User-Agent", UA).build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) DeArrowBranding()
                else parseDeArrow(response.body?.string().orEmpty(), videoId)
            }
        }.getOrDefault(DeArrowBranding())
    }

    /** Like/dislike counts from Return YouTube Dislike; null on failure. */
    suspend fun votes(videoId: String): YtVotes? = withContext(Dispatchers.IO) {
        val url = "https://returnyoutubedislikeapi.com/votes?videoId=" +
            URLEncoder.encode(videoId, "UTF-8")
        runCatching {
            val request = Request.Builder().url(url).header("User-Agent", UA).build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null
                else parseVotes(response.body?.string().orEmpty())
            }
        }.getOrNull()
    }

    /**
     * Comments for a video, via the continuation token the watch-next
     * response carries. Account-free: reading works logged out, but posting,
     * liking or replying on YouTube itself needs a Google account, which
     * this module deliberately does not use — likes here are local only.
     */
    suspend fun comments(continuationToken: String): List<YtComment> {
        if (continuationToken.isBlank()) return emptyList()
        val body = JsonObject().apply {
            add("context", context())
            addProperty("continuation", continuationToken)
        }
        return parseComments(innertube("next", body))
    }

    /** Replies under one comment, same continuation mechanism as [comments]. */
    suspend fun commentReplies(repliesToken: String): List<YtComment> = comments(repliesToken)

    private fun context(): JsonObject = JsonObject().apply {
        add("client", JsonObject().apply {
            addProperty("clientName", "WEB")
            addProperty("clientVersion", CLIENT_VERSION)
            addProperty("hl", hl)
            addProperty("gl", gl)
        })
    }

    private suspend fun innertube(endpoint: String, body: JsonObject): JsonElement =
        withContext(Dispatchers.IO) {
            val key = apiKey ?: fetchApiKey().also { apiKey = it }
            val request = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/$endpoint?key=$key&prettyPrint=false")
                .header("User-Agent", UA)
                .header("X-YouTube-Client-Name", "1")
                .header("X-YouTube-Client-Version", CLIENT_VERSION)
                .header("Origin", "https://www.youtube.com")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    if (response.code == 400 || response.code == 403) apiKey = null
                    error("YouTube $endpoint HTTP ${response.code}")
                }
                JsonParser.parseString(text)
            }
        }

    private fun fetchApiKey(): String {
        val request = Request.Builder()
            .url("https://www.youtube.com/")
            .header("User-Agent", UA)
            .header("Accept-Language", "$hl-$gl,$hl;q=0.9")
            .build()
        http.newCall(request).execute().use { response ->
            val html = response.body?.string().orEmpty()
            return API_KEY_REGEX.find(html)?.groupValues?.get(1)
                ?: error("YouTube API key not found")
        }
    }

    companion object {
        private const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"
        private const val CLIENT_VERSION = "2.20250101.00.00"
        private val API_KEY_REGEX = Regex("\"INNERTUBE_API_KEY\":\"([^\"]+)\"")

        /** All videos anywhere in an InnerTube response, de-duplicated, in order. */
        fun parseVideos(root: JsonElement): List<YtVideo> {
            val out = LinkedHashMap<String, YtVideo>()
            collect(root, out)
            return out.values.toList()
        }

        fun parseDetail(root: JsonElement, videoId: String): YtDetail {
            var description = ""
            var views = ""
            var channelId = ""
            var channelName = ""
            var category = ""
            var channelAvatar = ""
            var subscriberText = ""
            var commentsToken = ""
            val chapters = mutableListOf<YtChapter>()
            fun walk(node: JsonElement) {
                if (node.isJsonArray) {
                    node.asJsonArray.forEach(::walk)
                    return
                }
                if (!node.isJsonObject) return
                val obj = node.asJsonObject
                obj.getAsJsonObject("videoPrimaryInfoRenderer")?.let { primary ->
                    views = textOf(primary.get("viewCount")?.asJsonObject
                        ?.getAsJsonObject("videoViewCountRenderer")?.get("viewCount"))
                }
                obj.getAsJsonObject("videoSecondaryInfoRenderer")?.let { secondary ->
                    val ownerTitle = secondary.getAsJsonObject("owner")
                        ?.getAsJsonObject("videoOwnerRenderer")?.get("title")
                    channelName = textOf(ownerTitle)
                    channelId = browseIdOf(ownerTitle)
                    val owner = secondary.getAsJsonObject("owner")
                        ?.getAsJsonObject("videoOwnerRenderer")
                    subscriberText = textOf(owner?.get("subscriberCountText"))
                    channelAvatar = bestThumbnail(owner?.getAsJsonObject("thumbnail"))
                    description = textOf(secondary.get("description"))
                        .ifBlank {
                            textOf(
                                secondary.getAsJsonObject("attributedDescription")
                                    ?.get("content")?.let { content ->
                                        JsonObject().apply { add("simpleText", content) }
                                    }
                            )
                        }
                }
                // The watch-next response carries the category in the
                // microformat block when YouTube includes one; absent on
                // some responses, hence best-effort.
                obj.getAsJsonObject("playerMicroformatRenderer")?.let { micro ->
                    val raw = micro.get("category")
                    val text = when {
                        raw == null -> ""
                        raw.isJsonPrimitive -> raw.asString
                        else -> textOf(raw)
                    }
                    if (text.isNotBlank()) category = text.trim()
                }
                // Chapters from the engagement panel when present.
                obj.getAsJsonObject("chapterRenderer")?.let { chapter ->
                    val startMs = chapter.get("timeRangeStartMillis")
                        ?.takeIf { it.isJsonPrimitive }?.asLong ?: -1L
                    val title = textOf(chapter.get("title"))
                    if (startMs >= 0 && title.isNotBlank()) {
                        chapters += YtChapter(title, startMs / 1000)
                    }
                }
                // The comments section is a continuation: an item section
                // targeted at comments holding a continuation item.
                obj.getAsJsonObject("itemSectionRenderer")?.let { section ->
                    val target = section.get("targetId")
                        ?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                    if (target.contains("comment", ignoreCase = true)) {
                        val token = continuationTokenIn(section)
                        if (token.isNotBlank() && commentsToken.isBlank()) {
                            commentsToken = token
                        }
                    }
                }
                obj.entrySet().forEach { walk(it.value) }
            }
            walk(root)
            return YtDetail(
                category = category,
                description = description,
                viewsText = views,
                channelId = channelId,
                channelName = channelName,
                channelAvatar = channelAvatar,
                subscriberText = subscriberText,
                // Panel chapters first; description timestamps are the
                // fallback creators also use on youtube.com.
                chapters = chapters.distinctBy { it.startSec }.sortedBy { it.startSec }
                    .ifEmpty { parseDescriptionChapters(description) },
                commentsToken = commentsToken,
                related = parseVideos(root).filter { it.id != videoId }
            )
        }

        /** First continuation token anywhere under [node] (comments/replies). */
        fun continuationTokenIn(node: JsonElement): String {
            if (node.isJsonArray) {
                for (child in node.asJsonArray) {
                    val token = continuationTokenIn(child)
                    if (token.isNotBlank()) return token
                }
                return ""
            }
            if (!node.isJsonObject) return ""
            val obj = node.asJsonObject
            obj.getAsJsonObject("continuationCommand")?.get("token")
                ?.takeIf { it.isJsonPrimitive }?.asString
                ?.takeIf { it.isNotBlank() }?.let { return it }
            for ((_, value) in obj.entrySet()) {
                val token = continuationTokenIn(value)
                if (token.isNotBlank()) return token
            }
            return ""
        }

        /** "0:00 Intro" style chapter lines from a description. */
        fun parseDescriptionChapters(description: String): List<YtChapter> {
            val pattern = Regex("""(?m)^\s*(?:[-–•]\s*)?(\d{1,2}(?::\d{2}){1,2})\s+[-–:]?\s*(\S.*)$""")
            val found = pattern.findAll(description).mapNotNull { match ->
                val parts = match.groupValues[1].split(":").mapNotNull { it.toLongOrNull() }
                if (parts.size !in 2..3) return@mapNotNull null
                val sec = parts.fold(0L) { acc, part -> acc * 60 + part }
                val title = match.groupValues[2].trim()
                if (title.isBlank()) null else YtChapter(title, sec)
            }.toList()
            // One timestamp is just a mention, not a chapter list.
            return if (found.size >= 2) found.distinctBy { it.startSec }.sortedBy { it.startSec }
            else emptyList()
        }

        /**
         * Comments/replies from a next-continuation response. Handles both
         * the older commentRenderer and the newer commentViewModel shapes;
         * anything unrecognised is skipped rather than crashing the detail.
         */
        fun parseComments(root: JsonElement): List<YtComment> {
            val out = LinkedHashMap<String, YtComment>()
            fun add(comment: YtComment?) {
                if (comment != null && comment.id.isNotBlank() && comment.id !in out) {
                    out[comment.id] = comment
                }
            }
            fun walk(node: JsonElement) {
                if (node.isJsonArray) {
                    node.asJsonArray.forEach(::walk)
                    return
                }
                if (!node.isJsonObject) return
                val obj = node.asJsonObject
                obj.getAsJsonObject("commentThreadRenderer")?.let { thread ->
                    val renderer = thread.getAsJsonObject("comment")
                        ?.getAsJsonObject("commentRenderer")
                    val replies = thread.getAsJsonObject("replies")
                        ?.getAsJsonObject("commentRepliesRenderer")
                    val replyCount = textOf(replies?.get("viewReplies"))
                        .filter { it.isDigit() }.toIntOrNull() ?: 0
                    add(
                        renderer?.let {
                            parseCommentRenderer(
                                it,
                                replyCount = replyCount,
                                repliesToken = replies?.let(::continuationTokenIn).orEmpty()
                            )
                        }
                    )
                }
                obj.getAsJsonObject("commentRenderer")?.let { add(parseCommentRenderer(it)) }
                obj.getAsJsonObject("commentViewModel")?.let { add(parseCommentViewModel(it)) }
                obj.entrySet().forEach { walk(it.value) }
            }
            walk(root)
            return out.values.toList()
        }

        private fun parseCommentRenderer(
            r: JsonObject,
            replyCount: Int = 0,
            repliesToken: String = ""
        ): YtComment? {
            val id = r.get("commentId")?.takeIf { it.isJsonPrimitive }?.asString ?: return null
            val text = textOf(r.get("contentText"))
            if (text.isBlank()) return null
            return YtComment(
                id = id,
                author = textOf(r.get("authorText")),
                authorAvatar = bestThumbnail(r.getAsJsonObject("authorThumbnail")),
                text = text,
                likesText = textOf(r.get("voteCount")),
                publishedText = textOf(r.get("publishedTimeText")),
                replyCount = replyCount,
                repliesToken = repliesToken
            )
        }

        private fun parseCommentViewModel(vm: JsonObject): YtComment? {
            val id = vm.get("commentId")?.takeIf { it.isJsonPrimitive }?.asString ?: return null
            fun content(key: String): String =
                vm.getAsJsonObject(key)?.get("content")
                    ?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            val text = content("content").ifBlank { textOf(vm.get("content")) }
            if (text.isBlank()) return null
            val avatar = vm.getAsJsonObject("avatar")
                ?.getAsJsonObject("avatarViewModel")
                ?.getAsJsonObject("image")
            return YtComment(
                id = id,
                author = content("author").ifBlank { textOf(vm.get("author")) },
                authorAvatar = bestThumbnail(avatar),
                text = text,
                likesText = content("likeCount").ifBlank { content("toolbar") },
                publishedText = content("publishedTime")
            )
        }

        fun parseRss(xml: String, channelId: String, channelName: String): List<YtVideo> {
            fun tag(block: String, name: String): String =
                Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL)
                    .find(block)?.groupValues?.get(1)?.trim().orEmpty()
                    .replace("&amp;", "&").replace("&quot;", "\"")
                    .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
            return xml.split("<entry>").drop(1).mapNotNull { entry ->
                val id = tag(entry, "yt:videoId")
                if (id.isBlank()) return@mapNotNull null
                val thumb = Regex("url=\"([^\"]+)\"").find(
                    entry.substringAfter("<media:thumbnail", "")
                )?.groupValues?.get(1).orEmpty()
                YtVideo(
                    id = id,
                    title = tag(entry, "title"),
                    channel = channelName.ifBlank { tag(entry, "name") },
                    channelId = channelId,
                    thumbnail = thumb,
                    publishedText = tag(entry, "published").substringBefore('T')
                )
            }
        }

        fun parseSponsorSegments(json: String): List<SponsorSegment> = runCatching {
            JsonParser.parseString(json).asJsonArray.mapNotNull { element ->
                val obj = element.asJsonObject
                val segment = obj.getAsJsonArray("segment") ?: return@mapNotNull null
                if (segment.size() < 2) return@mapNotNull null
                SponsorSegment(
                    startSec = segment[0].asDouble,
                    endSec = segment[1].asDouble,
                    category = obj.get("category")?.asString.orEmpty()
                )
            }.sortedBy { it.startSec }
        }.getOrDefault(emptyList())

        fun parseDeArrow(json: String, videoId: String): DeArrowBranding = runCatching {
            val root = JsonParser.parseString(json).asJsonObject
            val titles = root.getAsJsonArray("titles")
            val title = titles?.firstOrNull { it.asJsonObject.get("original")?.asBoolean != true }
                ?.asJsonObject?.get("title")?.asString.orEmpty()
            val thumbs = root.getAsJsonArray("thumbnails")
            val ts = thumbs?.firstOrNull { it.asJsonObject.get("original")?.asBoolean != true }
                ?.asJsonObject?.get("timestamp")?.asDouble
            DeArrowBranding(
                title = title,
                thumbnailUrl = if (ts != null)
                    "https://dearrow-thumb.ajay.app/api/v1/getThumbnail?videoID=$videoId&time=$ts"
                else ""
            )
        }.getOrDefault(DeArrowBranding())

        fun parseVotes(json: String): YtVotes? = runCatching {
            val root = JsonParser.parseString(json).asJsonObject
            YtVotes(
                likes = root.get("likes")?.asLong ?: 0,
                dislikes = root.get("dislikes")?.asLong ?: 0
            )
        }.getOrNull()

        private fun collect(node: JsonElement, out: MutableMap<String, YtVideo>) {
            if (node.isJsonArray) {
                node.asJsonArray.forEach { collect(it, out) }
                return
            }
            if (!node.isJsonObject) return
            val obj = node.asJsonObject
            for (key in RENDERER_KEYS) {
                obj.getAsJsonObject(key)?.let { renderer ->
                    parseRenderer(renderer)?.let { video ->
                        if (video.id !in out) out[video.id] = video
                    }
                }
            }
            obj.getAsJsonObject("lockupViewModel")?.let { lockup ->
                parseLockup(lockup)?.let { video ->
                    if (video.id !in out) out[video.id] = video
                }
            }
            obj.entrySet().forEach { collect(it.value, out) }
        }

        private val RENDERER_KEYS = listOf(
            "videoRenderer", "compactVideoRenderer", "gridVideoRenderer",
            "playlistVideoRenderer", "videoWithContextRenderer"
        )

        private fun parseRenderer(r: JsonObject): YtVideo? {
            val id = r.get("videoId")?.takeIf { it.isJsonPrimitive }?.asString ?: return null
            if (id.length != 11) return null
            val title = textOf(r.get("title")).ifBlank { textOf(r.get("headline")) }
            if (title.isBlank()) return null
            val byline = r.get("ownerText") ?: r.get("longBylineText") ?: r.get("shortBylineText")
            return YtVideo(
                id = id,
                title = title,
                channel = textOf(byline),
                channelId = browseIdOf(byline),
                thumbnail = bestThumbnail(r.getAsJsonObject("thumbnail")),
                durationText = textOf(r.get("lengthText")),
                viewsText = textOf(r.get("viewCountText"))
                    .ifBlank { textOf(r.get("shortViewCountText")) },
                publishedText = textOf(r.get("publishedTimeText"))
            )
        }

        /** Newer home-feed item shape. Best effort: id/title/thumb/channel/duration. */
        private fun parseLockup(lockup: JsonObject): YtVideo? {
            val type = lockup.get("contentType")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            if (type.isNotBlank() && !type.contains("VIDEO")) return null
            val id = lockup.get("contentId")?.takeIf { it.isJsonPrimitive }?.asString ?: return null
            if (id.length != 11) return null
            val metadata = lockup.getAsJsonObject("metadata")
                ?.getAsJsonObject("lockupMetadataViewModel")
            val title = metadata?.getAsJsonObject("title")?.get("content")
                ?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            if (title.isBlank()) return null
            val rows = metadata?.getAsJsonObject("metadata")
                ?.getAsJsonObject("contentMetadataViewModel")
                ?.getAsJsonArray("metadataRows")
            var channel = ""
            var metaLine = ""
            rows?.forEach { row ->
                row.asJsonObject.getAsJsonArray("metadataParts")?.forEach { part ->
                    val text = part.asJsonObject.getAsJsonObject("text")
                        ?.get("content")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                    if (text.isNotBlank()) {
                        if (channel.isBlank()) channel = text
                        else if (metaLine.isBlank()) metaLine = text
                    }
                }
            }
            val image = lockup.getAsJsonObject("contentImage")
                ?.getAsJsonObject("thumbnailViewModel")
            val sources = image?.getAsJsonObject("image")?.getAsJsonArray("sources")
            val thumb = sources?.lastOrNull()?.asJsonObject?.get("url")
                ?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            var duration = ""
            image?.getAsJsonArray("overlays")?.forEach { overlay ->
                val badge = overlay.asJsonObject
                    .getAsJsonObject("thumbnailBottomOverlayViewModel")
                    ?.getAsJsonArray("badges")?.firstOrNull()?.asJsonObject
                    ?.getAsJsonObject("thumbnailBadgeViewModel")
                val text = badge?.get("text")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                if (text.isNotBlank()) duration = text
            }
            return YtVideo(
                id = id, title = title, channel = channel, thumbnail = thumb,
                durationText = duration, viewsText = metaLine
            )
        }

        private fun bestThumbnail(thumbnail: JsonObject?): String {
            val thumbs: JsonArray = thumbnail?.getAsJsonArray("thumbnails") ?: return ""
            return thumbs.lastOrNull()?.asJsonObject?.get("url")
                ?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        }

        private fun browseIdOf(byline: JsonElement?): String {
            val runs = byline?.takeIf { it.isJsonObject }?.asJsonObject
                ?.getAsJsonArray("runs") ?: return ""
            for (run in runs) {
                val browseId = run.asJsonObject.getAsJsonObject("navigationEndpoint")
                    ?.getAsJsonObject("browseEndpoint")?.get("browseId")
                    ?.takeIf { it.isJsonPrimitive }?.asString
                if (!browseId.isNullOrBlank()) return browseId
            }
            return ""
        }

        /** InnerTube text: {simpleText} or {runs:[{text}]}. */
        fun textOf(node: JsonElement?): String {
            if (node == null || !node.isJsonObject) return ""
            val obj = node.asJsonObject
            obj.get("simpleText")?.takeIf { it.isJsonPrimitive }?.asString?.let { return it }
            val runs = obj.getAsJsonArray("runs") ?: return ""
            return runs.joinToString("") { run ->
                run.asJsonObject.get("text")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            }
        }
    }
}
