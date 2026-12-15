package casa.nuviofy.tv

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

// YouTube bez reklám a bez účtu cez verejné Piped + Invidious inštancie
// (paralelný race s deadline, pozri YtSources).
// Žiadne osobné údaje sa neposielajú; von ide len hľadaný text,
// ID videa (SponsorBlock / komentáre) a názov skladby (texty piesní v Music).
// Páči sa / odbery / história / playlisty sú len lokálne v SharedPreferences.
// Zdieľané helpery (JarvisUi, YtSources, LocalJson, Thumbs, VolumeBoost)
// používa aj MusicActivity v tom istom balíku. Len existujúce závislosti:
// Media3 ExoPlayer (bez media3-ui, preto SurfaceView + vlastné ovládanie),
// core-ktx sa tu ani nepotrebuje. Bez Compose. minSdk 24.

internal data class YtVideo(
    val id: String,
    val title: String,
    val author: String,
    val authorId: String,
    val lengthSec: Int,
    val thumbUrl: String,
    val views: Long,
    // Live stream (Piped duration=-1, Invidious lengthSeconds=0/liveNow).
    // Trendy sú dnes takmer celé live; live sa hrá cez HLS, nie adaptívne.
    val isLive: Boolean = false
)

internal data class StreamInfo(
    val progressiveUrl: String,
    val audioUrl: String,
    val videoOnlyUrl: String = "",
    val hlsUrl: String = "",
    val title: String,
    val author: String,
    val authorId: String,
    val lengthSec: Int,
    val audioBitrate: Long = 0L,
    val videoHeight: Int = 0,
    val isLive: Boolean = false,
    val origin: String = "",
    val audioOrigin: String = "",
    val videoOrigin: String = "",
    val progressiveOrigin: String = "",
    val hlsOrigin: String = ""
)

internal object JarvisUi {
    val BG: Int = Color.rgb(14, 15, 18)
    val CARD: Int = Color.rgb(28, 30, 36)
    val CARD_FOCUS: Int = Color.rgb(48, 20, 24)
    val TEXT: Int = Color.WHITE
    val MUTED: Int = Color.rgb(170, 175, 185)
    val ACCENT: Int = Color.rgb(229, 9, 20)

    @Suppress("DEPRECATION") // FEATURE_TELEVISION
    fun isTv(ctx: Context): Boolean {
        val cfg = ctx.resources.configuration
        val uiModeType = cfg.uiMode and Configuration.UI_MODE_TYPE_MASK
        if (uiModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
        val pm = ctx.packageManager
        if (pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION)
        ) return true
        // Veľká obrazovka bez dotyku = TV/box; telefón/tablet s dotykom = mobil.
        return cfg.smallestScreenWidthDp >= 600 &&
            !pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
    }

    fun dp(ctx: Context, v: Int): Int =
        (v * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(1)

    private fun rounded(ctx: Context, fill: Int, stroke: Int, strokeDp: Int): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = dp(ctx, 10).toFloat()
        d.setColor(fill)
        if (strokeDp > 0) d.setStroke(dp(ctx, strokeDp), stroke)
        return d
    }

    /** Viditeľný D-pad fokus: biely rám + zvýraznené pozadie. */
    fun focusBg(ctx: Context, fill: Int = CARD): StateListDrawable {
        val s = StateListDrawable()
        s.addState(intArrayOf(android.R.attr.state_focused), rounded(ctx, CARD_FOCUS, Color.WHITE, 3))
        s.addState(intArrayOf(android.R.attr.state_pressed), rounded(ctx, CARD_FOCUS, ACCENT, 2))
        s.addState(intArrayOf(), rounded(ctx, fill, Color.TRANSPARENT, 0))
        return s
    }

    fun button(ctx: Context, label: String, tv: Boolean): Button {
        val b = Button(ctx)
        b.text = label
        b.isAllCaps = false
        b.setTextColor(TEXT)
        b.textSize = if (tv) 16f else 13f
        b.background = focusBg(ctx)
        b.isFocusable = true
        b.isFocusableInTouchMode = false
        val padH = dp(ctx, if (tv) 16 else 10)
        val padV = dp(ctx, if (tv) 12 else 8)
        b.setPadding(padH, padV, padH, padV)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 4))
        b.layoutParams = lp
        return b
    }


    /** Ovládacie tlačidlá: TV jeden posúvateľný riadok, mobil riadky po 3
     *  s váhami, aby žiadne tlačidlo nebolo orezané okrajom (QA 15. 12.:
     *  "Zvuk 100 %" aj "Celá obrazovka" boli useknuté). */
    fun controls(ctx: Context, tv: Boolean, buttons: List<Button>): View {
        if (tv) {
            val row = LinearLayout(ctx)
            row.orientation = LinearLayout.HORIZONTAL
            for (b in buttons) row.addView(b)
            val scroll = HorizontalScrollView(ctx)
            scroll.isHorizontalScrollBarEnabled = false
            scroll.addView(row)
            return scroll
        }
        val column = LinearLayout(ctx)
        column.orientation = LinearLayout.VERTICAL
        for (chunk in buttons.chunked(3)) {
            val row = LinearLayout(ctx)
            row.orientation = LinearLayout.HORIZONTAL
            for (b in chunk) {
                b.textSize = 12f
                b.setPadding(dp(ctx, 2), dp(ctx, 8), dp(ctx, 2), dp(ctx, 8))
                val lp = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
                lp.setMargins(dp(ctx, 3), dp(ctx, 3), dp(ctx, 3), dp(ctx, 3))
                row.addView(b, lp)
            }
            column.addView(row)
        }
        return column
    }

    fun label(ctx: Context, text: String, sizeSp: Float, bold: Boolean, color: Int): TextView {
        val t = TextView(ctx)
        t.text = text
        t.textSize = sizeSp
        t.setTextColor(color)
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        return t
    }

    fun fmtTime(totalSec: Int): String {
        if (totalSec <= 0) return ""
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun fmtViews(v: Long): String = when {
        v <= 0L -> ""
        v >= 1_000_000L -> "%.1f mil. pozretí".format(v / 1_000_000.0)
        v >= 1_000L -> "%.1f tis. pozretí".format(v / 1_000.0)
        else -> "$v pozretí"
    }
}

internal object Net {
    // Timeouty: max ~8 s na jeden zdroj (connect 4 s + read 6 s, čítanie
    // je neaktivita, nie celkový čas; celkový deadline drží YtSources).
    fun get(url: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 4000
            conn.readTimeout = 6000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36 JarvisTV/1.0"
            )
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("Accept-Language", "sk,en;q=0.8")
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) { }
        }
    }

    fun postJson(url: String, body: String, headers: Map<String, String>): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 4000
            conn.readTimeout = 8000
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) { }
        }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

/**
 * Dáta z verejných Piped + Invidious inštancií, paralelne (race):
 * prvý zdroj s platným neprázdnym výsledkom vyhráva, chybové JSON
 * ({"error":...}), prázdne zoznamy a timeouty sa preskakujú.
 * Celkový deadline ~9 s, takže UI nikdy nevisí na „Načítavam…“.
 *
 * Overené naživo 15. 12. 2026 (curl, trendy/hľadanie/video/komentáre):
 * - yt.chocolatemoo53.com (Invidious, jediná API inštancia v zozname
 *   api.invidious.io) je jediný zdroj, ktorý dá streamy aj pre
 *   necacheované video/live: adaptívne audio+video aj hlsUrl (~1–3 s).
 *   Občas vráti 200 bez formátov a ďalší pokus už je plný, preto
 *   details() pri prázdnom výsledku raz zopakuje celé kolo.
 * - pipedapi.ducks.party + api.piped.private.coffee: trendy/hľadanie
 *   200, ale /streams pre necacheované video 500 SignInConfirmNotBot
 *   (YouTube blokuje IP inštancie); cacheované video dá len 360p
 *   progresívny stream bez samostatného audia. Sú záloha, nie primár.
 * - pipedapi.kavin.rocks 403 (Cloudflare), inv.nadeko.net 403
 *   „Endpoint disabled“ – odstránené, len zaťažovali race.
 * - Trendy (SK aj iné regióny, Piped aj Invidious, type=music rovnaké
 *   ako default) sú takmer celé live streamy: Piped duration=-1,
 *   Invidious lengthSeconds=0 a liveNow v zozname nespoľahlivé (false).
 *   details() preto výsledky spája a live hrá cez HLS (StreamPlayer).
 */
internal object YtSources {
    private data class Source(val base: String, val piped: Boolean)

    // Poradie = priorita pri spájaní detailov; race zoznamov berie prvý
    // hotový neprázdny výsledok bez ohľadu na poradie.
    private val sources = listOf(
        Source("https://yt.chocolatemoo53.com", false),
        Source("https://pipedapi.ducks.party", true),
        Source("https://api.piped.private.coffee", true)
    )

    // Android org.json: optString() pre JSON null vracia reťazec "null"
    // (napr. Piped "hls":null) – bez čistenia by to bol falošný HLS stream,
    // ktorý v merge() prebil skutočný hlsUrl z Invidious.
    private fun clean(s: String): String = if (s == "null") "" else s

    private val pool: ExecutorService = Executors.newCachedThreadPool { r ->
        Thread(r, "yt-source").apply { isDaemon = true }
    }

    private const val DEADLINE_MS = 14000L

    /** Prvý neprázdny výsledok vyhráva; ostatné sa zrušia. */
    private fun <T> race(tasks: List<() -> T?>): T? {
        val futures = tasks.map { t ->
            pool.submit(Callable<T?> { try { t() } catch (_: Exception) { null } })
        }
        val end = System.currentTimeMillis() + DEADLINE_MS
        val remaining = futures.toMutableList()
        try {
            while (remaining.isNotEmpty()) {
                val it = remaining.iterator()
                while (it.hasNext()) {
                    val f = it.next()
                    if (f.isDone) {
                        it.remove()
                        val v = try { f.get() } catch (_: Exception) { null }
                        if (v != null) return v
                    }
                }
                if (System.currentTimeMillis() >= end) break
                Thread.sleep(40)
            }
            return null
        } finally {
            for (f in futures) try { f.cancel(true) } catch (_: Exception) { }
        }
    }

    private fun thumb(id: String): String =
        if (id.isEmpty()) "" else "https://i.ytimg.com/vi/$id/mqdefault.jpg"

    // ---------- Parsovanie zoznamov ----------

    private fun parsePipedList(body: String?, arrayRoot: Boolean): List<YtVideo> {
        if (body.isNullOrEmpty()) return emptyList()
        val out = ArrayList<YtVideo>()
        try {
            val arr: JSONArray = if (arrayRoot) {
                val t = body.trim()
                if (!t.startsWith("[")) return emptyList()
                JSONArray(t)
            } else {
                val o = JSONObject(body)
                o.optJSONArray("items") ?: o.optJSONArray("relatedStreams")
                    ?: return emptyList()
            }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("type") != "stream") continue
                val id = o.optString("url").substringAfter("v=", "")
                    .substringBefore("&").trim()
                if (id.isEmpty()) continue
                val duration = o.optInt("duration", 0)
                out.add(
                    YtVideo(
                        id = id,
                        title = o.optString("title").ifEmpty { "(bez názvu)" },
                        author = o.optString("uploaderName"),
                        authorId = o.optString("uploaderUrl")
                            .substringAfterLast("/channel/", ""),
                        lengthSec = duration.coerceAtLeast(0),
                        thumbUrl = thumb(id),
                        views = o.optLong("views", 0L),
                        // Piped live v zozname nemá flag, len duration=-1.
                        isLive = duration < 0 || o.optBoolean("isLive", false) ||
                            o.optBoolean("livestream", false)
                    )
                )
            }
        } catch (_: Exception) { }
        return out
    }

    private fun parseInvList(body: String?): List<YtVideo> {
        if (body.isNullOrEmpty()) return emptyList()
        val out = ArrayList<YtVideo>()
        try {
            val t = body.trim()
            val arr: JSONArray = if (t.startsWith("[")) JSONArray(t) else {
                val o = JSONObject(t)
                if (o.has("error")) return emptyList()
                o.optJSONArray("videos") ?: o.optJSONArray("results")
                    ?: return emptyList()
            }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("videoId")
                if (id.isEmpty()) continue
                val type = o.optString("type")
                if (type.isNotEmpty() && type != "video") continue
                val length = o.optInt("lengthSeconds", 0)
                out.add(
                    YtVideo(
                        id = id,
                        title = o.optString("title").ifEmpty { "(bez názvu)" },
                        author = o.optString("author"),
                        authorId = o.optString("authorId"),
                        lengthSec = length.coerceAtLeast(0),
                        thumbUrl = thumb(id),
                        views = o.optLong("viewCount", 0L),
                        // V zozname je liveNow často false aj pri live;
                        // lengthSeconds=0 = live alebo premiéra.
                        isLive = o.optBoolean("liveNow", false) || length <= 0
                    )
                )
            }
        } catch (_: Exception) { }
        return out
    }

    private fun listRace(pipedPath: String, invPath: String, pipedArray: Boolean): List<YtVideo> {
        val tasks = sources.map { s ->
            {
                val list = if (s.piped) {
                    parsePipedList(Net.get(s.base + pipedPath), pipedArray)
                } else {
                    parseInvList(Net.get(s.base + invPath))
                }
                list.takeIf { it.isNotEmpty() }
            }
        }
        return race(tasks) ?: emptyList()
    }

    fun trending(music: Boolean = false): List<YtVideo> {
        val list = listRace(
            "/trending?region=SK",
            "/api/v1/trending?region=SK&type=" + if (music) "music" else "default",
            pipedArray = true
        )
        if (!music) return list
        // Music: trendy sú takmer celé live (type=music inštancie
        // ignorujú), samotný filter by nechal 0–2 položky. Live vyhoď
        // a pri nedostatku doplň hľadaním skladieb (music_songs je
        // bez live, overené), inak by Domov v Hudbe nehral.
        val songs = list.filter { !it.isLive }
        if (songs.size >= 5) return songs
        val found = search("top hits 2026", music = true).filter { !it.isLive }
        if (found.isEmpty()) return songs
        val seen = HashSet<String>()
        return (songs + found).filter { seen.add(it.id) }
    }

    fun search(query: String, music: Boolean = false): List<YtVideo> = listRace(
        "/search?q=" + Net.enc(query) + "&filter=" +
            if (music) "music_songs" else "videos",
        "/api/v1/search?q=" + Net.enc(query) + "&type=video&region=SK",
        pipedArray = false
    )

    fun channelVideos(authorId: String): List<YtVideo> = listRace(
        "/channel/" + Net.enc(authorId),
        "/api/v1/channels/" + Net.enc(authorId) + "/videos",
        pipedArray = false
    )

    // ---------- Detaily / streamy (spájanie zdrojov) ----------

    private fun pipedDetails(base: String, videoId: String): StreamInfo? {
        val body = Net.get(base + "/streams/" + Net.enc(videoId)) ?: return null
        return try {
            val o = JSONObject(body)
            if (o.has("error")) return null
            var progressive = ""
            var bestHeight = -1
            var videoOnly = ""
            var bestVoHeight = -1
            var lbry = ""
            var streamHls = ""
            val vs = o.optJSONArray("videoStreams")
            if (vs != null) {
                for (i in 0 until vs.length()) {
                    val f = vs.optJSONObject(i) ?: continue
                    val url = clean(f.optString("url"))
                    if (url.isEmpty()) continue
                    val mime = f.optString("mimeType")
                    if (mime.contains("mpegurl") || url.contains(".m3u8")) {
                        if (streamHls.isEmpty()) streamHls = url
                        continue
                    }
                    // LBRY mp4 (odycdn, range 206 overené) len ako
                    // posledná progresívna záloha bez číselnej kvality.
                    val height = f.optString("quality")
                        .takeWhile { it.isDigit() }.toIntOrNull()
                    if (height == null) {
                        if (!f.optBoolean("videoOnly", false) &&
                            mime.contains("mp4") && lbry.isEmpty()
                        ) lbry = url
                        continue
                    }
                    if (f.optBoolean("videoOnly", false)) {
                        if (height in 1..1080 && height > bestVoHeight) {
                            bestVoHeight = height; videoOnly = url
                        }
                    } else if (height > bestHeight) {
                        bestHeight = height; progressive = url
                    }
                }
            }
            if (progressive.isEmpty()) progressive = lbry
            var audio = ""
            var bestBitrate = -1L
            val aus = o.optJSONArray("audioStreams")
            if (aus != null) {
                for (i in 0 until aus.length()) {
                    val f = aus.optJSONObject(i) ?: continue
                    val url = f.optString("url")
                    if (url.isEmpty()) continue
                    var br = f.optLong("bitrate", 0L)
                    if (f.optString("mimeType").contains("mp4")) br += 1_000_000L
                    if (br > bestBitrate) { bestBitrate = br; audio = url }
                }
            }
            val hls = clean(o.optString("hls")).ifEmpty { streamHls }
            val duration = o.optInt("duration", 0)
            if (progressive.isEmpty() && audio.isEmpty() &&
                videoOnly.isEmpty() && hls.isEmpty()
            ) null else StreamInfo(
                progressiveUrl = progressive,
                audioUrl = audio,
                videoOnlyUrl = videoOnly,
                hlsUrl = hls,
                title = clean(o.optString("title")),
                author = clean(o.optString("uploader")),
                authorId = o.optString("uploaderUrl")
                    .substringAfterLast("/channel/", ""),
                lengthSec = duration.coerceAtLeast(0),
                origin = "piped",
                audioBitrate = if (audio.isEmpty()) 0L else bestBitrate,
                videoHeight = bestVoHeight.coerceAtLeast(0),
                isLive = o.optBoolean("livestream", false) || duration < 0
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun invDetails(base: String, videoId: String): StreamInfo? {
        val body = Net.get(base + "/api/v1/videos/" + Net.enc(videoId)) ?: return null
        return try {
            val o = JSONObject(body)
            if (o.has("error")) return null
            var progressive = ""
            var bestScore = -1
            val fs = o.optJSONArray("formatStreams")
            if (fs != null) {
                for (i in 0 until fs.length()) {
                    val f = fs.optJSONObject(i) ?: continue
                    val url = f.optString("url")
                    if (url.isEmpty()) continue
                    val height = f.optString("qualityLabel")
                        .takeWhile { it.isDigit() }.toIntOrNull() ?: 0
                    val score = when {
                        height in 1..720 -> height
                        height > 720 -> 1440 - height
                        else -> 1
                    }
                    if (score > bestScore) { bestScore = score; progressive = url }
                }
            }
            var audio = ""
            var bestBitrate = -1L
            var videoOnly = ""
            var bestVoHeight = -1
            var bestVoScore = -1
            val af = o.optJSONArray("adaptiveFormats")
            if (af != null) {
                for (i in 0 until af.length()) {
                    val f = af.optJSONObject(i) ?: continue
                    val type = f.optString("type")
                    val url = f.optString("url")
                    if (url.isEmpty()) continue
                    if (type.startsWith("audio")) {
                        var br = f.optString("bitrate").toLongOrNull() ?: 0L
                        if (type.contains("mp4")) br += 1_000_000L // preferuj mp4/aac
                        if (br > bestBitrate) { bestBitrate = br; audio = url }
                    } else if (type.startsWith("video")) {
                        val height = f.optString("qualityLabel")
                            .takeWhile { it.isDigit() }.toIntOrNull() ?: continue
                        if (height !in 1..1080) continue
                        // avc1/mp4 je najkompatibilnejšie; vp9/av01 len záloha.
                        var score = height * 10
                        if (type.contains("avc1")) score += 5
                        else if (type.contains("vp9")) score += 2
                        if (score > bestVoScore) {
                            bestVoScore = score; bestVoHeight = height; videoOnly = url
                        }
                    }
                }
            }
            val hls = clean(o.optString("hlsUrl"))
            val live = o.optBoolean("liveNow", false)
            // 200 bez formátov (občasný výpadok extrakcie) = null,
            // details() kolo zopakuje; premiéra bez streamu tiež null.
            if (progressive.isEmpty() && audio.isEmpty() &&
                videoOnly.isEmpty() && hls.isEmpty()
            ) null else StreamInfo(
                progressiveUrl = progressive,
                audioUrl = audio,
                videoOnlyUrl = videoOnly,
                hlsUrl = hls,
                title = clean(o.optString("title")),
                author = clean(o.optString("author")),
                authorId = clean(o.optString("authorId")),
                lengthSec = o.optInt("lengthSeconds", 0).coerceAtLeast(0),
                audioBitrate = if (audio.isEmpty()) 0L else bestBitrate,
                videoHeight = bestVoHeight.coerceAtLeast(0),
                isLive = live,
                origin = "inv"
            )
        } catch (_: Exception) {
            null
        }
    }


    // Priamy Innertube extraktor z zariadenia (ako LibreTube/NewPipe):
    // verejné inštancie sú z mnohých IP bot-blokované (emulátor QA aj
    // Music/YouTube na mobile vrátili "nepodarilo sa načítať"), kým
    // požiadavka priamo z IP zariadenia streamy dá. Overené 15. 12. 2026
    // curlom na 6 videách: IOS klient OK 5/6 (live UNPLAYABLE, HLS záloha
    // z inštancií), ANDROID_VR OK 1/3, stream URL range 206.
    private fun innertubeDetails(videoId: String, ios: Boolean): StreamInfo? {
        val client = if (ios) JSONObject()
            .put("clientName", "IOS").put("clientVersion", "20.10.4")
            .put("deviceModel", "iPhone16,2").put("hl", "sk").put("gl", "SK")
        else JSONObject()
            .put("clientName", "ANDROID_VR").put("clientVersion", "1.65.10")
            .put("deviceMake", "Oculus").put("deviceModel", "Quest 3")
            .put("androidSdkVersion", 32).put("osName", "Android")
            .put("osVersion", "12L").put("hl", "sk").put("gl", "SK")
        val body = JSONObject()
            .put("context", JSONObject().put("client", client))
            .put("videoId", videoId)
            .put("racyCheckOk", true).put("contentCheckOk", true)
            .toString()
        val headers = if (ios) mapOf(
            "User-Agent" to "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_2 like Mac OS X;)",
            "X-YouTube-Client-Name" to "5",
            "X-YouTube-Client-Version" to "20.10.4"
        ) else mapOf(
            "User-Agent" to "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L) gzip",
            "X-YouTube-Client-Name" to "28",
            "X-YouTube-Client-Version" to "1.65.10"
        )
        val resp = Net.postJson(
            "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
            body, headers
        ) ?: return null
        return try {
            val o = JSONObject(resp)
            if (o.optJSONObject("playabilityStatus")?.optString("status") != "OK") {
                return null
            }
            val sd = o.optJSONObject("streamingData") ?: return null
            var progressive = ""
            var bestProg = -1
            val fmts = sd.optJSONArray("formats")
            if (fmts != null) for (i in 0 until fmts.length()) {
                val f = fmts.optJSONObject(i) ?: continue
                val url = clean(f.optString("url"))
                val h = f.optInt("height", 0)
                if (url.isNotEmpty() && h > bestProg) { bestProg = h; progressive = url }
            }
            var audio = ""; var bestBr = -1L
            var videoOnly = ""; var bestVoH = -1; var bestVoScore = -1
            val af = sd.optJSONArray("adaptiveFormats")
            if (af != null) for (i in 0 until af.length()) {
                val f = af.optJSONObject(i) ?: continue
                val url = clean(f.optString("url"))
                if (url.isEmpty()) continue
                val mime = f.optString("mimeType")
                if (mime.startsWith("audio")) {
                    var br = f.optLong("bitrate", 0L)
                    if (mime.contains("mp4")) br += 1_000_000L
                    if (br > bestBr) { bestBr = br; audio = url }
                } else if (mime.startsWith("video")) {
                    val h = f.optInt("height", 0)
                    if (h !in 1..1080) continue
                    var score = h * 10
                    if (mime.contains("avc1")) score += 5
                    else if (mime.contains("vp9")) score += 2
                    if (score > bestVoScore) {
                        bestVoScore = score; bestVoH = h; videoOnly = url
                    }
                }
            }
            val hls = clean(sd.optString("hlsManifestUrl"))
            val vd = o.optJSONObject("videoDetails")
            val live = vd?.optBoolean("isLive", false) == true
            if (progressive.isEmpty() && audio.isEmpty() &&
                videoOnly.isEmpty() && hls.isEmpty()
            ) null else StreamInfo(
                progressiveUrl = progressive,
                audioUrl = audio,
                videoOnlyUrl = videoOnly,
                hlsUrl = hls,
                title = clean(vd?.optString("title") ?: ""),
                author = clean(vd?.optString("author") ?: ""),
                authorId = clean(vd?.optString("channelId") ?: ""),
                lengthSec = (vd?.optString("lengthSeconds")?.toIntOrNull() ?: 0)
                    .coerceAtLeast(0),
                audioBitrate = if (audio.isEmpty()) 0L else bestBr,
                videoHeight = bestVoH.coerceAtLeast(0),
                isLive = live,
                origin = if (ios) "ios" else "vr"
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Spýta sa všetkých zdrojov paralelne a spojí najlepšie časti
     * (progresívny z Piped + audio/video-only z Invidious). Skončí skôr,
     * keď má video-only + audio (najlepšia kvalita), inak najneskôr
     * po deadline; čiastočný výsledok sa použije, nie zahodí.
     */
    fun details(videoId: String): StreamInfo? {
        val started = System.currentTimeMillis()
        val first = detailsRound(videoId)
        if (first != null && first.hlsUrl.isNotEmpty()) return first
        if (first != null && System.currentTimeMillis() - started > 7000) {
            val second = detailsRound(videoId)
            return if (second != null && second.hlsUrl.isNotEmpty()) second else first
        }
        // Jediný funkčný zdroj pre necacheované video (Invidious) občas
        // vráti 200 bez formátov a Piped je bot-blokovaný (500) – bez
        // opakovania to skončilo „Video/Skladbu sa nepodarilo načítať“,
        // hoci druhý pokus (overené curlom) streamy vráti. Opakuj len
        // raz a len ak prvé kolo neskončilo dlhým timeoutom.
        return detailsRound(videoId) ?: first
    }

    private fun detailsRound(videoId: String): StreamInfo? {
        val tasks = ArrayList<() -> StreamInfo?>()
        tasks.add { innertubeDetails(videoId, ios = true) }
        tasks.add { innertubeDetails(videoId, ios = false) }
        for (s in sources) tasks.add {
            if (s.piped) pipedDetails(s.base, videoId)
            else invDetails(s.base, videoId)
        }
        val futures = tasks.map { t ->
            pool.submit(Callable<StreamInfo?> {
                try { t() } catch (_: Exception) { null }
            })
        }
        val started = System.currentTimeMillis()
        val end = started + DEADLINE_MS
        val got = ArrayList<StreamInfo>()
        val remaining = futures.toMutableList()
        try {
            while (remaining.isNotEmpty()) {
                val it = remaining.iterator()
                while (it.hasNext()) {
                    val f = it.next()
                    if (f.isDone) {
                        it.remove()
                        try { f.get() } catch (_: Exception) { null }
                            ?.let { info -> got.add(info) }
                    }
                }
                val merged = merge(got)
                // Live: HLS je správna reprezentácia, nečakaj na adaptívne.
                if (merged != null && merged.isLive &&
                    merged.hlsUrl.isNotEmpty()
                ) return merged
                if (merged != null && remaining.isEmpty() && merged.videoOnlyUrl.isNotEmpty() &&
                    merged.audioUrl.isNotEmpty() &&
                    (got.any { it.origin == "vr" || it.origin == "piped" } ||
                        System.currentTimeMillis() - started > 4500)
                ) return merged
                // Už je čo hrať a zvyšné zdroje visia: nečakaj celý deadline.
                if (merged != null && remaining.isEmpty() &&
                    System.currentTimeMillis() - started > 4500 &&
                    got.any { it.origin == "vr" || it.origin == "piped" } &&
                    merged.hlsUrl.isNotEmpty()
                ) return merged
                if (System.currentTimeMillis() >= end) break
                if (remaining.isNotEmpty()) Thread.sleep(40)
            }
        } finally {
            for (f in futures) try { f.cancel(true) } catch (_: Exception) { }
        }
        return merge(got)
    }

    private fun merge(rawParts: List<StreamInfo>): StreamInfo? {
        if (rawParts.isEmpty()) return null
        // ANDROID_VR streamy nepotrebujú poToken a z datacentra
        // (emulátor CI) nedostávajú 403 ako IOS; proxy/LBRY progresívny
        // stream je pred googlevideo. IOS ostáva záloha.
        fun prio(o: String) = when (o) { "vr" -> 0; "piped" -> 1; "ios" -> 2; else -> 3 }
        val parts = rawParts.sortedBy { prio(it.origin) }
        val progPart = parts.firstOrNull {
            it.progressiveUrl.isNotEmpty() &&
                !it.progressiveUrl.contains("googlevideo.com")
        } ?: parts.firstOrNull { it.progressiveUrl.isNotEmpty() }
        val progressive = progPart?.progressiveUrl ?: ""
        val bestAudio = parts.filter { it.audioUrl.isNotEmpty() }
            .sortedWith(compareBy<StreamInfo> { prio(it.origin) }
                .thenByDescending { it.audioBitrate }).firstOrNull()
        val bestVideo = parts.filter { it.videoOnlyUrl.isNotEmpty() }
            .sortedWith(compareBy<StreamInfo> { prio(it.origin) }
                .thenByDescending { it.videoHeight }).firstOrNull()
        val hlsPart = parts.filter { it.hlsUrl.startsWith("http") }.sortedBy { when(it.origin){"inv"->0;"piped"->1;else->2} }.firstOrNull()
        val hls = hlsPart?.hlsUrl ?: ""
        if (progressive.isEmpty() && bestAudio == null &&
            bestVideo == null && hls.isEmpty()
        ) return null
        return StreamInfo(
            progressiveUrl = progressive,
            audioUrl = bestAudio?.audioUrl ?: "",
            videoOnlyUrl = bestVideo?.videoOnlyUrl ?: "",
            hlsUrl = hls,
            title = parts.firstOrNull { it.title.isNotEmpty() }?.title ?: "",
            author = parts.firstOrNull { it.author.isNotEmpty() }?.author ?: "",
            authorId = parts.firstOrNull { it.authorId.isNotEmpty() }?.authorId ?: "",
            lengthSec = parts.maxOfOrNull { it.lengthSec } ?: 0,
            audioBitrate = bestAudio?.audioBitrate ?: 0L,
            videoHeight = bestVideo?.videoHeight ?: 0,
            isLive = parts.any { it.isLive },
            origin = bestAudio?.origin ?: progPart?.origin ?: "",
            audioOrigin = bestAudio?.origin ?: "",
            videoOrigin = bestVideo?.origin ?: "",
            progressiveOrigin = progPart?.origin ?: "",
            hlsOrigin = hlsPart?.origin ?: ""
        )
    }

    // ---------- Komentáre ----------

    private fun unescape(s: String): String = s
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&apos;", "'").replace("&#39;", "'")
        .replace("&quot;", "\"").replace("&lt;", "<")
        .replace("&gt;", ">").replace("&amp;", "&")

    private fun pipedComments(base: String, videoId: String): List<Pair<String, String>> {
        val body = Net.get(base + "/comments/" + Net.enc(videoId)) ?: return emptyList()
        val out = ArrayList<Pair<String, String>>()
        try {
            val arr = JSONObject(body).optJSONArray("comments") ?: return emptyList()
            for (i in 0 until minOf(arr.length(), 50)) {
                val c = arr.optJSONObject(i) ?: continue
                val text = unescape(c.optString("commentText"))
                if (text.isEmpty()) continue
                val likes = c.optLong("likeCount", 0L)
                val meta = listOf(
                    c.optString("commentedTime"),
                    if (likes > 0) "+ $likes" else ""
                ).filter { it.isNotEmpty() }.joinToString(" · ")
                out.add(c.optString("author") to
                    if (meta.isEmpty()) text else "$text\n$meta")
            }
        } catch (_: Exception) { }
        return out
    }

    private fun invComments(base: String, videoId: String): List<Pair<String, String>> {
        val body = Net.get(base + "/api/v1/comments/" + Net.enc(videoId))
            ?: return emptyList()
        val out = ArrayList<Pair<String, String>>()
        try {
            val arr = JSONObject(body).optJSONArray("comments") ?: return emptyList()
            for (i in 0 until minOf(arr.length(), 50)) {
                val c = arr.optJSONObject(i) ?: continue
                val content = c.optString("content")
                if (content.isEmpty()) continue
                val likes = c.optLong("likeCount", 0L)
                val meta = listOf(
                    c.optString("publishedText"),
                    if (likes > 0) "+ $likes" else ""
                ).filter { it.isNotEmpty() }.joinToString(" · ")
                out.add(c.optString("author") to
                    if (meta.isEmpty()) content else "$content\n$meta")
            }
        } catch (_: Exception) { }
        return out
    }

    /** Vráti zoznam (autor, text) z prvého funkčného zdroja. */
    fun comments(videoId: String): List<Pair<String, String>> {
        val tasks = sources.map { s ->
            {
                val list = if (s.piped) pipedComments(s.base, videoId)
                else invComments(s.base, videoId)
                list.takeIf { it.isNotEmpty() }
            }
        }
        return race(tasks) ?: emptyList()
    }

    /** SponsorBlock segmenty (začiatok s, koniec s, kategória); 404 = žiadne. */
    fun sponsorSegments(videoId: String): List<Triple<Double, Double, String>> {
        val cats = "[\"sponsor\",\"selfpromo\",\"interaction\",\"intro\",\"outro\",\"preview\",\"music_offtopic\"]"
        val url = "https://sponsor.ajay.app/api/skipSegments?videoID=" +
            Net.enc(videoId) + "&categories=" + Net.enc(cats)
        val body = Net.get(url) ?: return emptyList()
        val out = ArrayList<Triple<Double, Double, String>>()
        try {
            val arr = JSONArray(body)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val seg = o.optJSONArray("segment") ?: continue
                if (seg.length() < 2) continue
                val start = seg.optDouble(0, -1.0)
                val end = seg.optDouble(1, -1.0)
                if (start >= 0 && end > start) {
                    out.add(Triple(start, end, o.optString("category")))
                }
            }
        } catch (_: Exception) { }
        return out
    }
}

/** Reprezentácie streamu v poradí pokusov; pri chybe prehrávača ďalšia. */
internal enum class StreamRep { MERGED, PROGRESSIVE, HLS, AUDIO }

internal object StreamPlayer {
    fun reps(info: StreamInfo, videoMode: Boolean): List<StreamRep> {
        val out = ArrayList<StreamRep>()
        // Live: adaptívne audio/video sú DASH segmenty bez konca,
        // progresívny prehrávač na nich visí/zlyhá a HLS bol až posledný
        // fallback (v Hudbe za AUDIO). HLS manifest je pre live prvý
        // v oboch režimoch; ostatné ostávajú ako záloha pri chybe.
        if (info.isLive && info.hlsUrl.isNotEmpty()) out.add(StreamRep.HLS)
        if (!videoMode && !info.isLive && info.hlsUrl.isNotEmpty() &&
            info.hlsOrigin.isNotEmpty()) out.add(StreamRep.HLS)
        if (videoMode) {
            if (info.videoOnlyUrl.isNotEmpty() && info.audioUrl.isNotEmpty()) {
                out.add(StreamRep.MERGED)
            }
            if (info.progressiveUrl.isNotEmpty()) out.add(StreamRep.PROGRESSIVE)
            if (!info.isLive && info.hlsUrl.isNotEmpty()) out.add(StreamRep.HLS)
            if (info.audioUrl.isNotEmpty()) out.add(StreamRep.AUDIO)
        } else {
            val riskyAudio = info.audioUrl.contains("googlevideo.com") &&
                info.audioOrigin in listOf("ios", "inv")
            val proxyProg = info.progressiveUrl.isNotEmpty() &&
                !info.progressiveUrl.contains("googlevideo.com")
            if (riskyAudio && proxyProg) {
                out.add(StreamRep.PROGRESSIVE)
                if (info.audioUrl.isNotEmpty()) out.add(StreamRep.AUDIO)
            } else {
                if (info.audioUrl.isNotEmpty()) out.add(StreamRep.AUDIO)
                if (info.progressiveUrl.isNotEmpty()) out.add(StreamRep.PROGRESSIVE)
            }
            if (!info.isLive && info.hlsUrl.isNotEmpty() &&
                StreamRep.HLS !in out) out.add(StreamRep.HLS)
        }
        return out
    }

    private fun httpFactory(origin: String = ""): DefaultHttpDataSource.Factory =
        DefaultHttpDataSource.Factory()
            // UA musí sedieť s klientom extrakcie, inak googlevideo 403.
            .setUserAgent(when (origin) {
                "vr" -> "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L) gzip"
                "ios" -> "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_2 like Mac OS X;)"
                else -> "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"
            })
            .setConnectTimeoutMs(8000)
            .setReadTimeoutMs(15000)
            .setAllowCrossProtocolRedirects(true)

    private fun progressive(url: String, origin: String = ""): MediaSource =
        ProgressiveMediaSource.Factory(httpFactory(origin))
            .createMediaSource(MediaItem.fromUri(url))

    fun build(info: StreamInfo, rep: StreamRep): MediaSource = when (rep) {
        StreamRep.MERGED -> MergingMediaSource(
            progressive(info.videoOnlyUrl, info.videoOrigin),
            progressive(info.audioUrl, info.audioOrigin)
        )
        StreamRep.PROGRESSIVE -> progressive(info.progressiveUrl, info.progressiveOrigin)
        StreamRep.AUDIO -> progressive(info.audioUrl, info.audioOrigin)
        StreamRep.HLS -> HlsMediaSource.Factory(httpFactory(info.hlsOrigin))
            .createMediaSource(
                MediaItem.Builder().setUri(info.hlsUrl)
                    .setMimeType(MimeTypes.APPLICATION_M3U8).build()
            )
    }
}

internal object LocalJson {
    fun arr(prefs: SharedPreferences, key: String): JSONArray = try {
        JSONArray(prefs.getString(key, "[]") ?: "[]")
    } catch (_: Exception) {
        JSONArray()
    }

    fun saveArr(prefs: SharedPreferences, key: String, a: JSONArray) {
        prefs.edit().putString(key, a.toString()).apply()
    }

    fun obj(prefs: SharedPreferences, key: String): JSONObject = try {
        JSONObject(prefs.getString(key, "{}") ?: "{}")
    } catch (_: Exception) {
        JSONObject()
    }

    fun saveObj(prefs: SharedPreferences, key: String, o: JSONObject) {
        prefs.edit().putString(key, o.toString()).apply()
    }

    fun videoToJson(v: YtVideo): JSONObject = JSONObject()
        .put("id", v.id).put("title", v.title).put("author", v.author)
        .put("authorId", v.authorId).put("lengthSec", v.lengthSec)
        .put("thumbUrl", v.thumbUrl).put("views", v.views)
        .put("isLive", v.isLive)

    fun videos(prefs: SharedPreferences, key: String): List<YtVideo> {
        val a = arr(prefs, key)
        val out = ArrayList<YtVideo>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val id = o.optString("id")
            if (id.isEmpty()) continue
            out.add(
                YtVideo(
                    id, o.optString("title"), o.optString("author"),
                    o.optString("authorId"), o.optInt("lengthSec", 0),
                    o.optString("thumbUrl"), o.optLong("views", 0L),
                    o.optBoolean("isLive", false)
                )
            )
        }
        return out
    }

    fun contains(prefs: SharedPreferences, key: String, id: String): Boolean {
        val a = arr(prefs, key)
        for (i in 0 until a.length()) {
            if (a.optJSONObject(i)?.optString("id") == id) return true
        }
        return false
    }

    /** Pridá na začiatok (bez duplicity), oreže na max. */
    fun pushFront(prefs: SharedPreferences, key: String, v: YtVideo, max: Int) {
        val old = arr(prefs, key)
        val out = JSONArray()
        out.put(videoToJson(v))
        var added = 1
        for (i in 0 until old.length()) {
            if (added >= max) break
            val o = old.optJSONObject(i) ?: continue
            if (o.optString("id") == v.id) continue
            out.put(o); added++
        }
        saveArr(prefs, key, out)
    }

    /** Prepne prítomnosť v zozname; vráti true, ak je po prepnutí vnútri. */
    fun toggle(prefs: SharedPreferences, key: String, v: YtVideo): Boolean {
        val old = arr(prefs, key)
        val out = JSONArray()
        var found = false
        for (i in 0 until old.length()) {
            val o = old.optJSONObject(i) ?: continue
            if (o.optString("id") == v.id) { found = true; continue }
            out.put(o)
        }
        if (!found) out.put(videoToJson(v))
        saveArr(prefs, key, out)
        return !found
    }
}

internal object Thumbs {
    private val cache = HashMap<String, Bitmap>()

    fun load(url: String, into: ImageView, exec: ExecutorService, main: Handler) {
        if (url.isEmpty()) return
        into.tag = url
        synchronized(cache) { cache[url] }?.let { into.setImageBitmap(it); return }
        try {
            exec.execute {
                var bmp: Bitmap? = null
                try {
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.connectTimeout = 6000
                    conn.readTimeout = 8000
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; Mobile) JarvisTV/1.0")
                    conn.inputStream.use { input ->
                        val opts = BitmapFactory.Options()
                        opts.inSampleSize = 2
                        bmp = BitmapFactory.decodeStream(input, null, opts)
                    }
                    conn.disconnect()
                } catch (_: Exception) { }
                val b = bmp ?: return@execute
                synchronized(cache) {
                    if (cache.size > 80) cache.clear()
                    cache[url] = b
                }
                main.post { if (into.tag == url) into.setImageBitmap(b) }
            }
        } catch (_: Exception) { }
    }
}

/** Zosilnenie zvuku nad 100 % cez LoudnessEnhancer, kroky do 200 %. */
internal class VolumeBoost {
    var percent: Int = 100
        private set
    private var enhancer: LoudnessEnhancer? = null
    private var sessionId: Int = 0

    fun attach(newSessionId: Int) {
        if (newSessionId == 0 || newSessionId == sessionId) { apply(); return }
        releaseEnhancer()
        sessionId = newSessionId
        try {
            enhancer = LoudnessEnhancer(newSessionId)
        } catch (_: Exception) {
            enhancer = null
        }
        apply()
    }

    fun cycle(): Int {
        percent = when (percent) {
            100 -> 125; 125 -> 150; 150 -> 175; 175 -> 200; else -> 100
        }
        apply()
        return percent
    }

    private fun apply() {
        val e = enhancer ?: return
        try {
            // 200 % amplitúdy = +6,02 dB = 602 mB; gain je logaritmický.
            val gainMb = (2000.0 * kotlin.math.log10(percent / 100.0)).toInt()
            e.setTargetGain(gainMb.coerceIn(0, 602))
            e.enabled = percent > 100
        } catch (_: Exception) { }
    }

    private fun releaseEnhancer() {
        try { enhancer?.release() } catch (_: Exception) { }
        enhancer = null
    }

    fun release() {
        releaseEnhancer()
        sessionId = 0
    }
}

class YouTubeActivity : Activity() {

    private val main = Handler(Looper.getMainLooper())
    private val exec: ExecutorService = Executors.newFixedThreadPool(4)
    private val prefs: SharedPreferences by lazy {
        getSharedPreferences("jarvis_youtube", Context.MODE_PRIVATE)
    }

    private var tv = false
    private var player: ExoPlayer? = null
    private val boost = VolumeBoost()
    private var current: YtVideo? = null
    private var segments: List<Triple<Double, Double, String>> = emptyList()
    private var fullscreen = false
    private var commentsVisible = true
    private var lastSection = "Domov"
    private var seeking = false
    private var streamInfo: StreamInfo? = null
    private var repIndex = 0
    private var loadGen = 0

    private lateinit var navBar: LinearLayout
    private lateinit var headerRow: LinearLayout
    private lateinit var searchRow: LinearLayout
    private lateinit var heading: TextView
    private lateinit var status: TextView
    private lateinit var searchInput: EditText
    private lateinit var listScroll: ScrollView
    private lateinit var listColumn: LinearLayout
    private lateinit var playerScroll: ScrollView
    private lateinit var surfaceFrame: FrameLayout
    private lateinit var surfaceView: SurfaceView
    private lateinit var belowPlayer: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var authorView: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var timeView: TextView
    private lateinit var playBtn: Button
    private lateinit var likeBtn: Button
    private lateinit var dislikeBtn: Button
    private lateinit var subBtn: Button
    private lateinit var playlistBtn: Button
    private lateinit var volumeBtn: Button
    private lateinit var retryBtn: Button
    private lateinit var commentsColumn: LinearLayout
    private val navButtons = HashMap<String, Button>()

    private val ticker = object : Runnable {
        override fun run() {
            updateProgress()
            main.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tv = JarvisUi.isTv(this)
        buildUi()
        showSection("Domov")
        // QA deeplink: am start -n .../YouTubeActivity --es jarvis_qa_video <id>
        intent?.getStringExtra("jarvis_qa_video")?.takeIf { it.isNotEmpty() }?.let { id ->
            playVideo(YtVideo(id, "QA video", "", "", 0, "", 0L, false))
        }
    }

    // ---------- UI ----------

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = if (tv) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        root.setBackgroundColor(JarvisUi.BG)

        // Navigácia: TV = ľavý panel (OpenTubeX štýl), mobil = spodná lišta.
        navBar = LinearLayout(this)
        navBar.orientation = if (tv) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        navBar.setBackgroundColor(Color.rgb(20, 21, 26))
        if (tv) {
            val logo = JarvisUi.label(this, "YouTube", 22f, true, JarvisUi.TEXT)
            logo.setPadding(JarvisUi.dp(this, 16), JarvisUi.dp(this, 20), 0, JarvisUi.dp(this, 16))
            navBar.addView(logo)
        }
        val sections = listOf("Domov", "Odbery", "História", "Playlisty", "Hľadať")
        for (name in sections) {
            val b = JarvisUi.button(this, name, tv)
            b.setOnClickListener { showSection(name) }
            navButtons[name] = b
            if (tv) {
                b.gravity = Gravity.CENTER_VERTICAL or Gravity.START
                navBar.addView(
                    b, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                )
            } else {
                b.textSize = 12f
                b.setPadding(JarvisUi.dp(this, 2), JarvisUi.dp(this, 10), JarvisUi.dp(this, 2), JarvisUi.dp(this, 10))
                navBar.addView(
                    b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                )
            }
        }
        if (tv) {
            root.addView(
                navBar, LinearLayout.LayoutParams(
                    JarvisUi.dp(this, 210), LinearLayout.LayoutParams.MATCH_PARENT
                )
            )
        }

        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        val pad = JarvisUi.dp(this, if (tv) 20 else 12)
        content.setPadding(pad, pad, pad, pad)

        headerRow = LinearLayout(this)
        headerRow.orientation = LinearLayout.HORIZONTAL
        headerRow.gravity = Gravity.CENTER_VERTICAL
        heading = JarvisUi.label(this, "Domov", if (tv) 26f else 20f, true, JarvisUi.TEXT)
        headerRow.addView(
            heading, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val backBtn = JarvisUi.button(this, "← Späť", tv)
        backBtn.setOnClickListener { onBackAction() }
        headerRow.addView(backBtn)
        content.addView(headerRow)

        status = JarvisUi.label(this, "", 14f, false, JarvisUi.MUTED)
        content.addView(status)

        searchRow = LinearLayout(this)
        searchRow.orientation = LinearLayout.HORIZONTAL
        searchRow.gravity = Gravity.CENTER_VERTICAL
        searchInput = EditText(this)
        searchInput.hint = "Hľadať video…"
        searchInput.setTextColor(JarvisUi.TEXT)
        searchInput.setHintTextColor(JarvisUi.MUTED)
        searchInput.background = JarvisUi.focusBg(this)
        searchInput.isFocusable = true
        searchInput.imeOptions = EditorInfo.IME_ACTION_SEARCH
        searchInput.setSingleLine(true)
        searchInput.setPadding(
            JarvisUi.dp(this, 14), JarvisUi.dp(this, 12),
            JarvisUi.dp(this, 14), JarvisUi.dp(this, 12)
        )
        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH ||
                actionId == EditorInfo.IME_ACTION_DONE
            ) { doSearch(); true } else false
        }
        searchRow.addView(
            searchInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val searchBtn = JarvisUi.button(this, "Hľadať", tv)
        searchBtn.setOnClickListener { doSearch() }
        searchRow.addView(searchBtn)
        content.addView(searchRow)

        val frame = FrameLayout(this)
        listColumn = LinearLayout(this)
        listColumn.orientation = LinearLayout.VERTICAL
        listScroll = ScrollView(this)
        listScroll.addView(listColumn)
        frame.addView(
            listScroll, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        buildPlayer(frame)
        content.addView(
            frame, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )

        if (tv) {
            root.addView(
                content, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            )
        } else {
            root.addView(
                content, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
                )
            )
            root.addView(
                navBar, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        setContentView(root)
    }

    private fun buildPlayer(frame: FrameLayout) {
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL

        surfaceFrame = FrameLayout(this)
        surfaceFrame.setBackgroundColor(Color.BLACK)
        surfaceFrame.isFocusable = true
        surfaceFrame.isClickable = true
        surfaceFrame.setOnClickListener { togglePlay() }
        surfaceView = SurfaceView(this)
        surfaceFrame.addView(
            surfaceView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        column.addView(
            surfaceFrame, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                JarvisUi.dp(this, if (tv) 420 else 220)
            )
        )

        belowPlayer = LinearLayout(this)
        belowPlayer.orientation = LinearLayout.VERTICAL

        titleView = JarvisUi.label(this, "", if (tv) 20f else 16f, true, JarvisUi.TEXT)
        titleView.setPadding(0, JarvisUi.dp(this, 10), 0, 0)
        belowPlayer.addView(titleView)
        authorView = JarvisUi.label(this, "", 14f, false, JarvisUi.MUTED)
        belowPlayer.addView(authorView)

        val seekRow = LinearLayout(this)
        seekRow.orientation = LinearLayout.HORIZONTAL
        seekRow.gravity = Gravity.CENTER_VERTICAL
        seekBar = SeekBar(this)
        seekBar.max = 1000
        seekBar.isFocusable = true
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                // D-pad vľavo/vpravo (bez dotyku) seekuje hneď.
                if (fromUser && !seeking) {
                    val p = player ?: return
                    val dur = p.duration
                    if (dur > 0) p.seekTo(dur * progress / 1000)
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) { seeking = true }
            override fun onStopTrackingTouch(sb: SeekBar?) {
                seeking = false
                val p = player ?: return
                val dur = p.duration
                if (dur > 0 && sb != null) p.seekTo(dur * sb.progress / 1000)
            }
        })
        seekRow.addView(seekBar, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        timeView = JarvisUi.label(this, "0:00 / 0:00", 13f, false, JarvisUi.MUTED)
        seekRow.addView(timeView)
        belowPlayer.addView(seekRow)

        val controlButtons = ArrayList<Button>()
        playBtn = JarvisUi.button(this, "Pauza", tv)
        playBtn.setOnClickListener { togglePlay() }
        controlButtons.add(playBtn)
        val back10 = JarvisUi.button(this, "−10 s", tv)
        back10.setOnClickListener { seekBy(-10_000) }
        controlButtons.add(back10)
        val fwd10 = JarvisUi.button(this, "+10 s", tv)
        fwd10.setOnClickListener { seekBy(10_000) }
        controlButtons.add(fwd10)
        val fsBtn = JarvisUi.button(this, "Celá obrazovka", tv)
        fsBtn.setOnClickListener { setFullscreen(!fullscreen) }
        controlButtons.add(fsBtn)
        volumeBtn = JarvisUi.button(this, "Zvuk 100 %", tv)
        volumeBtn.setOnClickListener {
            volumeBtn.text = "Zvuk ${boost.cycle()} %"
        }
        controlButtons.add(volumeBtn)
        likeBtn = JarvisUi.button(this, "Páči sa", tv)
        likeBtn.setOnClickListener { setLike(1) }
        controlButtons.add(likeBtn)
        dislikeBtn = JarvisUi.button(this, "Nepáči sa", tv)
        dislikeBtn.setOnClickListener { setLike(-1) }
        controlButtons.add(dislikeBtn)
        subBtn = JarvisUi.button(this, "Odoberať", tv)
        subBtn.setOnClickListener { toggleSubscribe() }
        controlButtons.add(subBtn)
        playlistBtn = JarvisUi.button(this, "+ Playlist", tv)
        playlistBtn.setOnClickListener { togglePlaylist() }
        controlButtons.add(playlistBtn)
        val commentsBtn = JarvisUi.button(this, "Komentáre", tv)
        commentsBtn.setOnClickListener {
            commentsVisible = !commentsVisible
            commentsColumn.visibility = if (commentsVisible) View.VISIBLE else View.GONE
        }
        controlButtons.add(commentsBtn)
        retryBtn = JarvisUi.button(this, "Skúsiť znova", tv)
        retryBtn.visibility = View.GONE
        retryBtn.setOnClickListener { current?.let { playVideo(it) } }
        controlButtons.add(retryBtn)
        belowPlayer.addView(JarvisUi.controls(this, tv, controlButtons))

        val commentsTitle = JarvisUi.label(this, "Komentáre", 17f, true, JarvisUi.TEXT)
        commentsTitle.setPadding(0, JarvisUi.dp(this, 14), 0, JarvisUi.dp(this, 6))
        belowPlayer.addView(commentsTitle)
        commentsColumn = LinearLayout(this)
        commentsColumn.orientation = LinearLayout.VERTICAL
        belowPlayer.addView(commentsColumn)

        column.addView(belowPlayer)
        playerScroll = ScrollView(this)
        playerScroll.addView(column)
        playerScroll.visibility = View.GONE
        frame.addView(
            playerScroll, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
    }

    // ---------- Sekcie / zoznam ----------

    private fun showSection(name: String) {
        loadGen++
        lastSection = name
        player?.pause()
        setFullscreen(false)
        playerScroll.visibility = View.GONE
        listScroll.visibility = View.VISIBLE
        headerRow.visibility = View.VISIBLE
        heading.text = name
        searchRow.visibility = if (name == "Hľadať") View.VISIBLE else View.GONE
        for ((key, b) in navButtons) {
            b.setTextColor(if (key == name) JarvisUi.ACCENT else JarvisUi.TEXT)
        }
        when (name) {
            "Domov" -> {
                status.text = "Načítavam trendy…"
                loadAsync(
                    { YtSources.trending() },
                    "Trendy sa nepodarilo načítať. Skontroluj internet a skús znova."
                ) { showSection("Domov") }
            }
            "Hľadať" -> {
                status.text = "Zadaj, čo hľadáš."
                listColumn.removeAllViews()
                searchInput.requestFocus()
            }
            "História" -> showList(
                LocalJson.videos(prefs, "history"),
                "História je prázdna.",
                "Vymazať históriu"
            ) {
                prefs.edit().remove("history").apply()
                showSection("História")
            }
            "Playlisty" -> showList(
                LocalJson.videos(prefs, "playlist"),
                "Playlist je prázdny. Pri videu stlač „+ Playlist“."
            )
            "Odbery" -> showSubscriptions()
        }
        if (name != "Hľadať") navButtons[name]?.requestFocus()
    }

    private fun doSearch() {
        val q = searchInput.text.toString().trim()
        if (q.isEmpty()) return
        heading.text = "Hľadať"
        status.text = "Hľadám: $q"
        loadAsync(
            { YtSources.search(q) },
            "Nič sa nenašlo alebo sú všetky zdroje nedostupné."
        ) { doSearch() }
    }

    private fun loadAsync(
        fetch: () -> List<YtVideo>,
        emptyText: String,
        retry: (() -> Unit)? = null
    ) {
        val gen = ++loadGen
        listColumn.removeAllViews()
        exec.execute {
            val videos = try { fetch() } catch (_: Exception) { emptyList() }
            main.post {
                if (isDestroyed || isFinishing || gen != loadGen) return@post
                if (playerScroll.visibility == View.VISIBLE) return@post
                status.text = if (videos.isEmpty()) emptyText else ""
                showList(videos, emptyText, retry = if (videos.isEmpty()) retry else null)
            }
        }
    }

    private fun showList(
        videos: List<YtVideo>,
        emptyText: String,
        actionLabel: String? = null,
        action: (() -> Unit)? = null,
        retry: (() -> Unit)? = null
    ) {
        listColumn.removeAllViews()
        if (actionLabel != null && action != null && videos.isNotEmpty()) {
            val b = JarvisUi.button(this, actionLabel, tv)
            b.setOnClickListener { action() }
            listColumn.addView(b)
        }
        if (videos.isEmpty()) {
            val t = JarvisUi.label(this, emptyText, 16f, false, JarvisUi.MUTED)
            t.setPadding(0, JarvisUi.dp(this, 16), 0, JarvisUi.dp(this, 8))
            listColumn.addView(t)
            if (retry != null) {
                val b = JarvisUi.button(this, "Skúsiť znova", tv)
                b.setOnClickListener { retry() }
                listColumn.addView(b)
                b.requestFocus()
            }
            return
        }
        for (v in videos) listColumn.addView(videoCard(v))
    }

    private fun videoCard(v: YtVideo): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.background = JarvisUi.focusBg(this)
        card.isFocusable = true
        card.isFocusableInTouchMode = false
        card.isClickable = true
        val pad = JarvisUi.dp(this, 8)
        card.setPadding(pad, pad, pad, pad)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(0, JarvisUi.dp(this, 4), 0, JarvisUi.dp(this, 4))
        card.layoutParams = lp
        card.setOnClickListener { playVideo(v) }

        val thumb = ImageView(this)
        thumb.scaleType = ImageView.ScaleType.CENTER_CROP
        thumb.setBackgroundColor(Color.rgb(40, 42, 50))
        card.addView(
            thumb, LinearLayout.LayoutParams(
                JarvisUi.dp(this, if (tv) 192 else 128),
                JarvisUi.dp(this, if (tv) 108 else 72)
            )
        )
        Thumbs.load(v.thumbUrl, thumb, exec, main)

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.setPadding(JarvisUi.dp(this, 12), 0, 0, 0)
        val title = JarvisUi.label(this, v.title, if (tv) 17f else 15f, true, JarvisUi.TEXT)
        title.maxLines = 2
        title.ellipsize = TextUtils.TruncateAt.END
        texts.addView(title)
        val meta = listOf(
            v.author,
            if (v.isLive) "LIVE" else JarvisUi.fmtTime(v.lengthSec),
            JarvisUi.fmtViews(v.views)
        ).filter { it.isNotEmpty() }.joinToString(" · ")
        texts.addView(JarvisUi.label(this, meta, 13f, false, JarvisUi.MUTED))
        card.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return card
    }

    private fun showSubscriptions() {
        listColumn.removeAllViews()
        val subs = LocalJson.obj(prefs, "subs")
        val ids = ArrayList<String>()
        val keys = subs.keys()
        while (keys.hasNext()) ids.add(keys.next())
        if (ids.isEmpty()) {
            status.text = ""
            val t = JarvisUi.label(
                this, "Zatiaľ nič neodoberáš. Pri videu stlač „Odoberať“.",
                16f, false, JarvisUi.MUTED
            )
            t.setPadding(0, JarvisUi.dp(this, 16), 0, 0)
            listColumn.addView(t)
            return
        }
        status.text = "Klikni na kanál pre jeho videá."
        for (id in ids) {
            val name = subs.optString(id).ifEmpty { id }
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.background = JarvisUi.focusBg(this)
            row.isFocusable = true
            row.isClickable = true
            val pad = JarvisUi.dp(this, 12)
            row.setPadding(pad, pad, pad, pad)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(0, JarvisUi.dp(this, 4), 0, JarvisUi.dp(this, 4))
            row.layoutParams = lp
            row.addView(
                JarvisUi.label(this, name, 17f, true, JarvisUi.TEXT),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            val remove = JarvisUi.button(this, "Zrušiť odber", tv)
            remove.setOnClickListener {
                val s = LocalJson.obj(prefs, "subs")
                s.remove(id)
                LocalJson.saveObj(prefs, "subs", s)
                showSubscriptions()
            }
            row.addView(remove)
            row.setOnClickListener { openChannel(id, name) }
            listColumn.addView(row)
        }
    }

    private fun openChannel(id: String, name: String) {
        heading.text = name
        status.text = "Načítavam videá kanála…"
        loadAsync(
            { YtSources.channelVideos(id) },
            "Videá kanála sa nepodarilo načítať."
        ) { openChannel(id, name) }
    }

    // ---------- Prehrávanie ----------

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        val p = ExoPlayer.Builder(this).build()
        p.setVideoSurfaceView(surfaceView)
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                playBtn.text = if (p.isPlaying) "Pauza" else "Prehrať"
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playBtn.text = if (isPlaying) "Pauza" else "Prehrať"
                Log.i("jarvis-yt", "playing=$isPlaying id=${current?.id} pos=${p.currentPosition}")
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                boost.attach(audioSessionId)
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w("jarvis-yt", "error id=${current?.id} rep=$repIndex " +
                    "code=${error.errorCode} ${error.message} cause=${error.cause}")
                val info = streamInfo
                val reps = if (info == null) emptyList()
                else StreamPlayer.reps(info, videoMode = true)
                if (info != null && repIndex + 1 < reps.size) {
                    repIndex++
                    status.text = "Zdroj zlyhal, skúšam ďalší stream…"
                    startRep(info, p.currentPosition.coerceAtLeast(0))
                } else {
                    status.text = "Prehrávanie zlyhalo. Zdroj možno odmietol stream, skús znova alebo iné video."
                    retryBtn.visibility = View.VISIBLE
                }
            }
        })
        player = p
        return p
    }

    private fun playVideo(v: YtVideo) {
        current = v
        segments = emptyList()
        listScroll.visibility = View.GONE
        playerScroll.visibility = View.VISIBLE
        heading.text = "YouTube"
        titleView.text = v.title
        authorView.text = v.author
        status.text = "Načítavam video…"
        commentsColumn.removeAllViews()
        commentsColumn.addView(
            JarvisUi.label(this, "Načítavam komentáre…", 14f, false, JarvisUi.MUTED)
        )
        refreshLocalButtons()
        LocalJson.pushFront(prefs, "history", v, 100)
        surfaceFrame.requestFocus()

        retryBtn.visibility = View.GONE
        streamInfo = null
        repIndex = 0
        exec.execute {
            val segs = YtSources.sponsorSegments(v.id)
            main.post {
                if (isDestroyed || isFinishing || current?.id != v.id) return@post
                segments = segs
                if (segs.isNotEmpty() && retryBtn.visibility != View.VISIBLE) {
                    status.text = "SponsorBlock aktívny (${segs.size} úsekov sa preskočí automaticky)."
                }
            }
        }
        exec.execute {
            // Komentáre až po detailoch v tom istom vlákne: paralelne
            // by details+comments poslali 2× race na tie isté inštancie
            // a jediný funkčný zdroj (Invidious) by súťažil sám so sebou.
            val info = YtSources.details(v.id)
            main.post {
                if (isDestroyed || isFinishing || current?.id != v.id) return@post
                if (info == null || StreamPlayer.reps(info, videoMode = true).isEmpty()) {
                    status.text = "Video sa nepodarilo načítať z dostupných zdrojov. Skús znova o chvíľu."
                    retryBtn.visibility = View.VISIBLE
                    retryBtn.requestFocus()
                    return@post
                }
                streamInfo = info
                repIndex = 0
                if (info.title.isNotEmpty()) titleView.text = info.title
                if (info.author.isNotEmpty()) authorView.text = info.author
                if (current != null && info.authorId.isNotEmpty()) {
                    current = current!!.copy(
                        author = info.author.ifEmpty { current!!.author },
                        authorId = info.authorId
                    )
                    refreshLocalButtons()
                }
                if (segments.isEmpty()) status.text = ""
                startRep(info, 0L)
            }
            val comments = YtSources.comments(v.id)
            main.post {
                if (isDestroyed || isFinishing || current?.id != v.id) return@post
                commentsColumn.removeAllViews()
                if (comments.isEmpty()) {
                    commentsColumn.addView(
                        JarvisUi.label(this, "Komentáre sa nepodarilo načítať.", 14f, false, JarvisUi.MUTED)
                    )
                } else {
                    for ((author, text) in comments) {
                        val block = LinearLayout(this)
                        block.orientation = LinearLayout.VERTICAL
                        block.setPadding(0, JarvisUi.dp(this, 8), 0, JarvisUi.dp(this, 8))
                        block.addView(JarvisUi.label(this, author, 14f, true, JarvisUi.TEXT))
                        block.addView(JarvisUi.label(this, text, 14f, false, JarvisUi.MUTED))
                        commentsColumn.addView(block)
                    }
                }
            }
        }
    }

    private fun startRep(info: StreamInfo, positionMs: Long) {
        val reps = StreamPlayer.reps(info, videoMode = true)
        val rep = reps.getOrNull(repIndex) ?: return
        Log.i("jarvis-yt", "play id=${current?.id} rep=$rep hosts=" +
            listOf(info.videoOnlyUrl, info.audioUrl, info.progressiveUrl, info.hlsUrl)
                .joinToString(",") { u -> try { java.net.URI(u).host ?: "?" } catch (_: Exception) { "?" } })
        val p = ensurePlayer()
        p.setMediaSource(StreamPlayer.build(info, rep), positionMs)
        p.prepare()
        p.playWhenReady = true
        boost.attach(p.audioSessionId)
    }

    private fun togglePlay() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    private fun seekBy(deltaMs: Long) {
        val p = player ?: return
        val target = (p.currentPosition + deltaMs).coerceAtLeast(0)
        val dur = p.duration
        p.seekTo(if (dur > 0) minOf(target, dur) else target)
    }

    private fun updateProgress() {
        val p = player ?: return
        if (playerScroll.visibility != View.VISIBLE) return
        val pos = p.currentPosition
        val dur = p.duration
        if (!seeking && dur > 0) seekBar.progress = (pos * 1000 / dur).toInt()
        timeView.text = JarvisUi.fmtTime((pos / 1000).toInt()) + " / " +
            JarvisUi.fmtTime(if (dur > 0) (dur / 1000).toInt() else 0)
        // SponsorBlock: automatické preskočenie, bez tlačidla.
        if (p.isPlaying && segments.isNotEmpty()) {
            val posSec = pos / 1000.0
            for ((start, end, category) in segments) {
                if (posSec >= start && posSec < end - 0.3) {
                    p.seekTo((end * 1000).toLong())
                    status.text = "SponsorBlock: preskočený úsek ($category)."
                    break
                }
            }
        }
    }

    private fun setFullscreen(on: Boolean) {
        if (fullscreen == on && !on) {
            // aj tak obnov viditeľnosť nižšie
        }
        fullscreen = on
        navBar.visibility = if (on) View.GONE else View.VISIBLE
        headerRow.visibility = if (on) View.GONE else View.VISIBLE
        searchRow.visibility = View.GONE
        status.visibility = if (on) View.GONE else View.VISIBLE
        belowPlayer.visibility = if (on) View.GONE else View.VISIBLE
        val lp = surfaceFrame.layoutParams as LinearLayout.LayoutParams
        lp.height = if (on) {
            resources.displayMetrics.heightPixels
        } else {
            JarvisUi.dp(this, if (tv) 420 else 220)
        }
        surfaceFrame.layoutParams = lp
        if (Build.VERSION.SDK_INT >= 30) {
            val controller = window.insetsController
            if (on) controller?.hide(WindowInsets.Type.systemBars())
            else controller?.show(WindowInsets.Type.systemBars())
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (on) {
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            } else 0
        }
        if (on) surfaceFrame.requestFocus()
    }

    // ---------- Lokálne: páči sa / odber / playlist ----------

    private fun refreshLocalButtons() {
        val v = current ?: return
        val likes = LocalJson.obj(prefs, "likes")
        val like = likes.optInt(v.id, 0)
        likeBtn.text = if (like == 1) "✓ Páči sa" else "Páči sa"
        dislikeBtn.text = if (like == -1) "✕ Nepáči sa" else "Nepáči sa"
        val subs = LocalJson.obj(prefs, "subs")
        subBtn.text = if (v.authorId.isNotEmpty() && subs.has(v.authorId)) {
            "Odoberáte"
        } else "Odoberať"
        playlistBtn.text = if (LocalJson.contains(prefs, "playlist", v.id)) {
            "V playliste"
        } else "+ Playlist"
    }

    private fun setLike(value: Int) {
        val v = current ?: return
        val likes = LocalJson.obj(prefs, "likes")
        if (likes.optInt(v.id, 0) == value) likes.remove(v.id) else likes.put(v.id, value)
        LocalJson.saveObj(prefs, "likes", likes)
        refreshLocalButtons()
    }

    private fun toggleSubscribe() {
        val v = current ?: return
        if (v.authorId.isEmpty()) {
            status.text = "Kanál sa nepodarilo určiť, odber nie je možný."
            return
        }
        val subs = LocalJson.obj(prefs, "subs")
        if (subs.has(v.authorId)) subs.remove(v.authorId)
        else subs.put(v.authorId, v.author)
        LocalJson.saveObj(prefs, "subs", subs)
        refreshLocalButtons()
    }

    private fun togglePlaylist() {
        val v = current ?: return
        LocalJson.toggle(prefs, "playlist", v)
        refreshLocalButtons()
    }

    // ---------- Životný cyklus / klávesy ----------

    private fun onBackAction() {
        when {
            fullscreen -> setFullscreen(false)
            playerScroll.visibility == View.VISIBLE -> {
                // Návrat na pôvodný zoznam (bez nového načítania).
                player?.pause()
                playerScroll.visibility = View.GONE
                listScroll.visibility = View.VISIBLE
                heading.text = lastSection
                searchRow.visibility = if (lastSection == "Hľadať") View.VISIBLE else View.GONE
                status.text = ""
            }
            else -> finish()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_BACK -> { onBackAction(); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { togglePlay(); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { player?.play(); return true }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> { player?.pause(); return true }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seekBy(10_000); return true }
            KeyEvent.KEYCODE_MEDIA_REWIND -> { seekBy(-10_000); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onStart() {
        super.onStart()
        main.removeCallbacks(ticker)
        main.post(ticker)
    }

    override fun onStop() {
        super.onStop()
        main.removeCallbacks(ticker)
        player?.pause()
    }

    override fun onDestroy() {
        main.removeCallbacks(ticker)
        boost.release()
        try { player?.release() } catch (_: Exception) { }
        player = null
        exec.shutdownNow()
        super.onDestroy()
    }
}
