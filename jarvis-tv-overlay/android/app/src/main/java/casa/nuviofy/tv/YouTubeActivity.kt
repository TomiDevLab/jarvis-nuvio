package casa.nuviofy.tv

import android.app.Activity
import android.app.DownloadManager
import android.app.PictureInPictureParams
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.util.Rational
import android.content.SharedPreferences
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
// Funkčná parita s OpenTubeX/FreeTube (DeArrow, Return YouTube Dislike,
// kapitoly, titulky, fronta, rýchlosť/kvalita, RSS odbery, filtre hľadania,
// nastavenia/témy, miniplayer, sťahovanie, import/export) je implementovaná
// natívne od nuly: z OpenTubeX (AGPL-3.0, JS/Capacitor) sa nekopíruje žiadny
// kód, inak by celé GPL-3.0 dielo muselo prejsť pod AGPL-3.0 vrátane
// povinnosti sprístupniť zdroják aj pri sieťovom použití. Volajú sa len
// verejné API služieb DeArrow/SponsorBlock/ReturnYouTubeDislike.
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
    val isLive: Boolean = false,
    val publishedText: String = "",
    val publishedEpoch: Long = 0L
)

internal data class CaptionTrack(
    val label: String, val lang: String, val url: String, val auto: Boolean = false
)

internal data class Chapter(val title: String, val startSec: Int)

internal data class VideoVariant(val height: Int, val url: String, val origin: String)

internal data class ChannelInfo(
    val name: String, val description: String, val subscribers: Long,
    val avatarUrl: String, val videos: List<YtVideo>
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
    val hlsOrigin: String = "",
    val description: String = "",
    val likeCount: Long = -1L,
    val viewCount: Long = -1L,
    val publishedText: String = "",
    val chapters: List<Chapter> = emptyList(),
    val captions: List<CaptionTrack> = emptyList(),
    val related: List<YtVideo> = emptyList(),
    // Všetky video-only varianty (výber kvality) a progresívne varianty
    // (sťahovanie), zoradené podľa výšky zostupne.
    val videoVariants: List<VideoVariant> = emptyList(),
    val progressiveVariants: List<VideoVariant> = emptyList()
)

internal object JarvisUi {
    // Témy YouTube (Nastavenia): hodnoty sa prepíšu pred buildUi().
    // MusicActivity číta tie isté farby, takže téma drží jednotný dizajn.
    var BG: Int = Color.rgb(5, 5, 7)
    var CARD: Int = Color.argb(215, 34, 35, 40)
    var CARD_FOCUS: Int = Color.argb(235, 52, 48, 42)
    val TEXT: Int = Color.WHITE
    val MUTED: Int = Color.rgb(190, 193, 200)
    val GOLD: Int = Color.rgb(201, 164, 92)
    val SILVER: Int = Color.rgb(205, 210, 218)
    var ACCENT: Int = Color.rgb(229, 9, 20)

    /** Témy: názov, BG, CARD, CARD_FOCUS, ACCENT. */
    val THEMES: List<Pair<String, IntArray>> = listOf(
        "Jarvis sklo" to intArrayOf(
            Color.rgb(5, 5, 7), Color.argb(215, 34, 35, 40),
            Color.argb(235, 52, 48, 42), Color.rgb(229, 9, 20)
        ),
        "Modrá" to intArrayOf(
            Color.rgb(10, 14, 24), Color.rgb(22, 30, 48),
            Color.rgb(20, 40, 72), Color.rgb(41, 121, 255)
        ),
        "Zelená" to intArrayOf(
            Color.rgb(10, 18, 14), Color.rgb(22, 38, 30),
            Color.rgb(18, 54, 38), Color.rgb(0, 200, 120)
        ),
        "Fialová" to intArrayOf(
            Color.rgb(18, 12, 26), Color.rgb(36, 26, 52),
            Color.rgb(56, 32, 84), Color.rgb(160, 90, 255)
        ),
        "Grafit + oranžová" to intArrayOf(
            Color.rgb(24, 24, 24), Color.rgb(42, 42, 42),
            Color.rgb(64, 44, 24), Color.rgb(255, 140, 0)
        )
    )

    fun applyTheme(index: Int) {
        val c = THEMES[index.coerceIn(0, THEMES.size - 1)].second
        BG = c[0]; CARD = c[1]; CARD_FOCUS = c[2]; ACCENT = c[3]
    }

    // Same interface decision as the shell and Music (InterfaceMode):
    // TV hardware / large no-touch box / preference / QA-forced TV.
    fun isTv(ctx: Context): Boolean = InterfaceMode.tvInterface(ctx)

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
        s.addState(intArrayOf(android.R.attr.state_focused), rounded(ctx, CARD_FOCUS, SILVER, 2))
        s.addState(intArrayOf(android.R.attr.state_pressed), rounded(ctx, CARD_FOCUS, GOLD, 2))
        s.addState(intArrayOf(), rounded(ctx, fill, Color.argb(90, 205, 210, 218), 1))
        return s
    }

    fun glassBg(ctx: Context): GradientDrawable {
        val d = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.argb(225, 58, 58, 64), Color.argb(215, 22, 22, 27),
                Color.argb(225, 44, 39, 32))
        )
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = dp(ctx, 14).toFloat()
        d.setStroke(dp(ctx, 1), Color.argb(150, 201, 164, 92))
        return d
    }

    fun badgeBg(ctx: Context): GradientDrawable {
        val d = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.rgb(74, 18, 22), Color.rgb(28, 24, 26))
        )
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = dp(ctx, 12).toFloat()
        d.setStroke(dp(ctx, 1), GOLD)
        return d
    }

    fun button(ctx: Context, label: String, tv: Boolean): Button {
        val b = Button(ctx)
        b.text = label
        b.isAllCaps = false
        b.minWidth = 0
        b.minimumWidth = 0
        b.minHeight = 0
        b.minimumHeight = 0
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
                            o.optBoolean("livestream", false),
                        publishedText = clean(o.optString("uploadedDate")),
                        publishedEpoch = o.optLong("uploaded", 0L)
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
                        isLive = o.optBoolean("liveNow", false) || length <= 0,
                        publishedText = clean(o.optString("publishedText")),
                        publishedEpoch = o.optLong("published", 0L) * 1000L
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

    fun trending(music: Boolean = false, region: String = "SK"): List<YtVideo> {
        val list = listRace(
            "/trending?region=" + Net.enc(region),
            "/api/v1/trending?region=" + Net.enc(region) + "&type=" +
                if (music) "music" else "default",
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

    /** sort: relevance | upload_date | view_count | rating (Invidious);
     *  Piped sort nepodporuje, radenie dotiahne klient. */
    fun search(
        query: String, music: Boolean = false, sort: String = "relevance"
    ): List<YtVideo> = listRace(
        "/search?q=" + Net.enc(query) + "&filter=" +
            if (music) "music_songs" else "videos",
        "/api/v1/search?q=" + Net.enc(query) + "&type=video&region=SK&sort_by=" +
            Net.enc(sort),
        pipedArray = false
    )

    /** Návrhy pri písaní hľadania (verejný suggest endpoint). */
    fun suggestions(query: String): List<String> {
        if (query.length < 2) return emptyList()
        val body = Net.get(
            "https://suggestqueries-clients6.youtube.com/complete/search" +
                "?client=youtube&ds=yt&q=" + Net.enc(query)
        ) ?: return emptyList()
        return try {
            val json = body.substringAfter("(", body).substringBeforeLast(")", body)
            val arr = JSONArray(json).optJSONArray(1) ?: return emptyList()
            (0 until minOf(arr.length(), 8)).mapNotNull { i ->
                arr.optJSONArray(i)?.optString(0)?.takeIf { it.isNotEmpty() }
                    ?: arr.optString(i).takeIf { it.isNotEmpty() }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun channelVideos(authorId: String): List<YtVideo> = listRace(
        "/channel/" + Net.enc(authorId),
        "/api/v1/channels/" + Net.enc(authorId) + "/videos",
        pipedArray = false
    )

    /** Stránka kanála: popis, počet odberateľov, avatar + videá. */
    fun channelInfo(authorId: String): ChannelInfo? {
        val tasks = sources.map { s ->
            {
                if (s.piped) {
                    val body = Net.get(s.base + "/channel/" + Net.enc(authorId))
                    if (body == null) null else try {
                        val o = JSONObject(body)
                        if (o.has("error")) null else ChannelInfo(
                            name = clean(o.optString("name")),
                            description = clean(o.optString("description")),
                            subscribers = o.optLong("subscriberCount", -1L),
                            avatarUrl = clean(o.optString("avatarUrl")),
                            videos = parsePipedList(body, arrayRoot = false)
                        )
                    } catch (_: Exception) { null }
                } else {
                    val body = Net.get(
                        s.base + "/api/v1/channels/" + Net.enc(authorId) +
                            "?sort_by=newest"
                    )
                    if (body == null) null else try {
                        val o = JSONObject(body)
                        if (o.has("error")) null else {
                            val thumbs = o.optJSONArray("authorThumbnails")
                            var avatar = ""
                            if (thumbs != null && thumbs.length() > 0) {
                                avatar = clean(
                                    thumbs.optJSONObject(thumbs.length() - 1)
                                        ?.optString("url") ?: ""
                                )
                                if (avatar.startsWith("//")) avatar = "https:$avatar"
                            }
                            ChannelInfo(
                                name = clean(o.optString("author")),
                                description = clean(o.optString("description")),
                                subscribers = o.optLong("subCount", -1L),
                                avatarUrl = avatar,
                                videos = parseInvList(body)
                            )
                        }
                    } catch (_: Exception) { null }
                }
            }
        }
        val info = race(tasks)
        if (info != null && info.videos.isNotEmpty()) return info
        val videos = channelVideos(authorId)
        if (videos.isEmpty()) return info
        return (info ?: ChannelInfo("", "", -1L, "", emptyList()))
            .copy(videos = videos)
    }

    /**
     * Feed odberov cez verejné RSS kanálov (bez účtu a bez inštancií,
     * ako FreeTube/OpenTubeX subscriptions RSS). Najnovšie prvé.
     */
    fun subscriptionsFeed(channelIds: List<String>): List<YtVideo> {
        if (channelIds.isEmpty()) return emptyList()
        val futures = channelIds.take(60).map { id ->
            pool.submit(Callable<List<YtVideo>> {
                try { rssChannel(id) } catch (_: Exception) { emptyList() }
            })
        }
        val out = ArrayList<YtVideo>()
        val end = System.currentTimeMillis() + DEADLINE_MS
        for (f in futures) {
            val left = end - System.currentTimeMillis()
            if (left <= 0) break
            try {
                out.addAll(f.get(left, java.util.concurrent.TimeUnit.MILLISECONDS))
            } catch (_: Exception) { }
        }
        val seen = HashSet<String>()
        return out.filter { seen.add(it.id) }
            .sortedByDescending { it.publishedEpoch }
            .take(120)
    }

    private fun rssChannel(channelId: String): List<YtVideo> {
        val body = Net.get(
            "https://www.youtube.com/feeds/videos.xml?channel_id=" +
                Net.enc(channelId)
        ) ?: return emptyList()
        fun tag(block: String, name: String): String =
            Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL)
                .find(block)?.groupValues?.get(1)?.trim() ?: ""
        val fmt = java.text.SimpleDateFormat(
            "yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.US
        )
        val out = ArrayList<YtVideo>()
        for (m in Regex("<entry>(.*?)</entry>", RegexOption.DOT_MATCHES_ALL)
            .findAll(body)) {
            val e = m.groupValues[1]
            val id = tag(e, "yt:videoId")
            if (id.isEmpty()) continue
            val published = tag(e, "published")
            val epoch = try { fmt.parse(published)?.time ?: 0L }
            catch (_: Exception) { 0L }
            val author = Regex("<author>.*?<name>(.*?)</name>",
                RegexOption.DOT_MATCHES_ALL).find(e)?.groupValues?.get(1) ?: ""
            out.add(
                YtVideo(
                    id = id,
                    title = unescape(tag(e, "title")).ifEmpty { "(bez názvu)" },
                    author = unescape(author),
                    authorId = channelId,
                    lengthSec = 0,
                    thumbUrl = thumb(id),
                    views = Regex("views=\"(\\d+)\"").find(e)
                        ?.groupValues?.get(1)?.toLongOrNull() ?: 0L,
                    publishedText = published.take(10),
                    publishedEpoch = epoch
                )
            )
        }
        return out
    }

    /** Kapitoly z časových značiek v popise (0:00 Úvod …). */
    fun parseChapters(description: String): List<Chapter> {
        val out = ArrayList<Chapter>()
        val re = Regex(
            "^\\s*\\(?((\\d+):)?(\\d{1,2}):(\\d{2})\\)?\\s*[-–—:]?\\s+(.+)$"
        )
        for (line in description.lines()) {
            val m = re.find(line.trim()) ?: continue
            val h = m.groupValues[2].toIntOrNull() ?: 0
            val min = m.groupValues[3].toIntOrNull() ?: continue
            val sec = m.groupValues[4].toIntOrNull() ?: continue
            val title = m.groupValues[5].trim().trim('-', '–', '—', ' ')
            if (title.isEmpty() || title.length > 90) continue
            val start = h * 3600 + min * 60 + sec
            if (out.isNotEmpty() && start <= out.last().startSec) continue
            out.add(Chapter(title, start))
        }
        // YouTube kapitoly musia začínať pri 0:00 a byť aspoň 3.
        return if (out.size >= 3 && out.first().startSec <= 10) out
        else emptyList()
    }

    /**
     * DeArrow: komunitný ne-clickbait titulok + náhľad. Vráti
     * (titulok alebo null, URL náhľadu alebo null).
     */
    fun deArrow(videoId: String): Pair<String?, String?> {
        val body = Net.get(
            "https://sponsor.ajay.app/api/branding?videoID=" + Net.enc(videoId)
        ) ?: return null to null
        return try {
            val o = JSONObject(body)
            var title: String? = null
            val titles = o.optJSONArray("titles")
            if (titles != null) {
                var bestVotes = Int.MIN_VALUE
                for (i in 0 until titles.length()) {
                    val t = titles.optJSONObject(i) ?: continue
                    if (t.optBoolean("original", false)) continue
                    val votes = t.optInt("votes", 0) +
                        if (t.optBoolean("locked", false)) 1000 else 0
                    val text = clean(t.optString("title"))
                    if (text.isNotEmpty() && votes > bestVotes) {
                        bestVotes = votes; title = text
                    }
                }
            }
            var thumbUrl: String? = null
            val thumbs = o.optJSONArray("thumbnails")
            if (thumbs != null) {
                var bestVotes = Int.MIN_VALUE
                for (i in 0 until thumbs.length()) {
                    val t = thumbs.optJSONObject(i) ?: continue
                    if (t.optBoolean("original", false)) continue
                    val ts = t.optDouble("timestamp", -1.0)
                    if (ts < 0) continue
                    val votes = t.optInt("votes", 0) +
                        if (t.optBoolean("locked", false)) 1000 else 0
                    if (votes > bestVotes) {
                        bestVotes = votes
                        thumbUrl = "https://dearrow-thumb.ajay.app/api/v1/" +
                            "getThumbnail?videoID=" + Net.enc(videoId) +
                            "&time=" + ts
                    }
                }
            }
            title to thumbUrl
        } catch (_: Exception) {
            null to null
        }
    }

    /** Return YouTube Dislike: (páči sa, nepáči sa), -1 = neznáme. */
    fun returnDislike(videoId: String): Pair<Long, Long> {
        val body = Net.get(
            "https://returnyoutubedislikeapi.com/votes?videoId=" +
                Net.enc(videoId)
        ) ?: return -1L to -1L
        return try {
            val o = JSONObject(body)
            o.optLong("likes", -1L) to o.optLong("dislikes", -1L)
        } catch (_: Exception) {
            -1L to -1L
        }
    }

    /** Titulky vo formáte WebVTT: zoznam (od s, do s, text). */
    fun captionCues(url: String): List<Triple<Double, Double, String>> {
        val body = Net.get(url) ?: return emptyList()
        fun stamp(s: String): Double {
            val parts = s.trim().replace(',', '.').split(":")
            return try {
                when (parts.size) {
                    3 -> parts[0].toDouble() * 3600 + parts[1].toDouble() * 60 +
                        parts[2].toDouble()
                    2 -> parts[0].toDouble() * 60 + parts[1].toDouble()
                    else -> -1.0
                }
            } catch (_: Exception) { -1.0 }
        }
        val out = ArrayList<Triple<Double, Double, String>>()
        val blocks = body.replace("\r\n", "\n").split("\n\n")
        for (block in blocks) {
            val lines = block.lines().filter { it.isNotBlank() }
            val timeIdx = lines.indexOfFirst { it.contains("-->") }
            if (timeIdx < 0) continue
            val times = lines[timeIdx].split("-->")
            if (times.size < 2) continue
            val start = stamp(times[0])
            val end = stamp(times[1].trim().substringBefore(" "))
            val text = lines.drop(timeIdx + 1).joinToString("\n")
                .replace(Regex("<[^>]+>"), "").trim()
            if (start >= 0 && end > start && text.isNotEmpty()) {
                out.add(Triple(start, end, unescape(text)))
            }
        }
        return out
    }

    // ---------- Detaily / streamy (spájanie zdrojov) ----------

    private fun pipedChapters(o: JSONObject): List<Chapter> {
        val arr = o.optJSONArray("chapters") ?: return emptyList()
        val out = ArrayList<Chapter>()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val title = clean(c.optString("title"))
            val start = c.optInt("start", -1)
            if (title.isNotEmpty() && start >= 0) out.add(Chapter(title, start))
        }
        return out.sortedBy { it.startSec }
    }

    private fun pipedCaptions(o: JSONObject): List<CaptionTrack> {
        val arr = o.optJSONArray("subtitles") ?: return emptyList()
        val out = ArrayList<CaptionTrack>()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val url = clean(c.optString("url"))
            if (url.isEmpty()) continue
            out.add(
                CaptionTrack(
                    label = clean(c.optString("name"))
                        .ifEmpty { clean(c.optString("code")) },
                    lang = clean(c.optString("code")),
                    url = url,
                    auto = c.optBoolean("autoGenerated", false)
                )
            )
        }
        return out
    }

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
            val voVariants = ArrayList<VideoVariant>()
            val progVariants = ArrayList<VideoVariant>()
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
                        if (height in 1..2160) {
                            voVariants.add(VideoVariant(height, url, "piped"))
                        }
                        if (height in 1..1080 && height > bestVoHeight) {
                            bestVoHeight = height; videoOnly = url
                        }
                    } else {
                        progVariants.add(VideoVariant(height, url, "piped"))
                        if (height > bestHeight) {
                            bestHeight = height; progressive = url
                        }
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
                isLive = o.optBoolean("livestream", false) || duration < 0,
                description = unescape(clean(o.optString("description"))),
                likeCount = o.optLong("likes", -1L),
                viewCount = o.optLong("views", -1L),
                publishedText = clean(o.optString("uploadDate")),
                chapters = pipedChapters(o),
                captions = pipedCaptions(o),
                related = parsePipedList(body, arrayRoot = false),
                videoVariants = voVariants,
                progressiveVariants = progVariants
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun invCaptions(base: String, o: JSONObject): List<CaptionTrack> {
        val arr = o.optJSONArray("captions") ?: return emptyList()
        val out = ArrayList<CaptionTrack>()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            var url = clean(c.optString("url"))
            if (url.isEmpty()) continue
            if (url.startsWith("/")) url = base + url
            val lang = clean(c.optString("languageCode"))
            out.add(
                CaptionTrack(
                    label = clean(c.optString("label")).ifEmpty { lang },
                    lang = lang,
                    url = url,
                    auto = lang.startsWith("a.") ||
                        clean(c.optString("label")).contains("auto", true)
                )
            )
        }
        return out
    }

    private fun invDetails(base: String, videoId: String): StreamInfo? {
        val body = Net.get(base + "/api/v1/videos/" + Net.enc(videoId)) ?: return null
        return try {
            val o = JSONObject(body)
            if (o.has("error")) return null
            var progressive = ""
            var bestScore = -1
            val voVariants = ArrayList<VideoVariant>()
            val progVariants = ArrayList<VideoVariant>()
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
                    if (height > 0) progVariants.add(VideoVariant(height, url, "inv"))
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
                        if (height in 1..2160 && type.contains("avc1")) {
                            voVariants.add(VideoVariant(height, url, "inv"))
                        }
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
                origin = "inv",
                description = unescape(clean(o.optString("description"))),
                likeCount = o.optLong("likeCount", -1L),
                viewCount = o.optLong("viewCount", -1L),
                publishedText = clean(o.optString("publishedText")),
                captions = invCaptions(base, o),
                related = parseInvList(
                    JSONObject().put(
                        "videos", o.optJSONArray("recommendedVideos") ?: JSONArray()
                    ).toString()
                ),
                videoVariants = voVariants,
                progressiveVariants = progVariants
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
    private fun innertubeCaptions(o: JSONObject): List<CaptionTrack> {
        val tracks = o.optJSONObject("captions")
            ?.optJSONObject("playerCaptionsTracklistRenderer")
            ?.optJSONArray("captionTracks") ?: return emptyList()
        val out = ArrayList<CaptionTrack>()
        for (i in 0 until tracks.length()) {
            val t = tracks.optJSONObject(i) ?: continue
            var url = clean(t.optString("baseUrl"))
            if (url.isEmpty()) continue
            if (!url.contains("fmt=")) url += "&fmt=vtt"
            val nameObj = t.optJSONObject("name")
            val label = clean(nameObj?.optString("simpleText") ?: "")
                .ifEmpty {
                    val runs = nameObj?.optJSONArray("runs")
                    if (runs != null && runs.length() > 0) {
                        clean(runs.optJSONObject(0)?.optString("text") ?: "")
                    } else ""
                }
            val lang = clean(t.optString("languageCode"))
            out.add(
                CaptionTrack(
                    label = label.ifEmpty { lang }, lang = lang, url = url,
                    auto = clean(t.optString("kind")) == "asr"
                )
            )
        }
        return out
    }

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
            val originName = if (ios) "ios" else "vr"
            var progressive = ""
            var bestProg = -1
            val voVariants = ArrayList<VideoVariant>()
            val progVariants = ArrayList<VideoVariant>()
            val fmts = sd.optJSONArray("formats")
            if (fmts != null) for (i in 0 until fmts.length()) {
                val f = fmts.optJSONObject(i) ?: continue
                val url = clean(f.optString("url"))
                val h = f.optInt("height", 0)
                if (url.isNotEmpty() && h > 0) {
                    progVariants.add(VideoVariant(h, url, originName))
                }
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
                    if (h in 1..2160 && mime.contains("avc1")) {
                        voVariants.add(VideoVariant(h, url, originName))
                    }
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
                origin = originName,
                description = clean(vd?.optString("shortDescription") ?: ""),
                viewCount = vd?.optString("viewCount")?.toLongOrNull() ?: -1L,
                captions = innertubeCaptions(o),
                videoVariants = voVariants,
                progressiveVariants = progVariants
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
            hlsOrigin = hlsPart?.origin ?: "",
            description = parts.maxByOrNull { it.description.length }
                ?.description ?: "",
            likeCount = parts.maxOfOrNull { it.likeCount } ?: -1L,
            viewCount = parts.maxOfOrNull { it.viewCount } ?: -1L,
            publishedText = parts.firstOrNull { it.publishedText.isNotEmpty() }
                ?.publishedText ?: "",
            chapters = parts.firstOrNull { it.chapters.isNotEmpty() }?.chapters
                ?: parseChapters(
                    parts.maxByOrNull { it.description.length }?.description ?: ""
                ),
            captions = parts.flatMap { it.captions }
                .distinctBy { it.lang + "|" + it.label + "|" + it.auto }
                .sortedWith(
                    compareBy<CaptionTrack> {
                        when {
                            it.lang.startsWith("sk") -> 0
                            it.lang.startsWith("cs") -> 1
                            it.lang.startsWith("en") -> 2
                            else -> 3
                        }
                    }.thenBy { it.auto }
                ),
            related = parts.firstOrNull { it.related.isNotEmpty() }?.related
                ?: emptyList(),
            videoVariants = parts.flatMap { it.videoVariants }
                .sortedWith(
                    compareBy<VideoVariant> { prio(it.origin) }
                        .thenByDescending { it.height }
                )
                .distinctBy { it.height }
                .sortedByDescending { it.height },
            progressiveVariants = parts.flatMap { it.progressiveVariants }
                .sortedWith(
                    compareBy<VideoVariant> { prio(it.origin) }
                        .thenByDescending { it.height }
                )
                .distinctBy { it.height }
                .sortedByDescending { it.height }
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
        .put("isLive", v.isLive).put("publishedText", v.publishedText)
        .put("publishedEpoch", v.publishedEpoch)

    fun videosFromArray(a: JSONArray): List<YtVideo> {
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
                    o.optBoolean("isLive", false),
                    o.optString("publishedText"), o.optLong("publishedEpoch", 0L)
                )
            )
        }
        return out
    }

    fun videos(prefs: SharedPreferences, key: String): List<YtVideo> =
        videosFromArray(arr(prefs, key))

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

    // Fronta / autoplay / opakovanie (OpenTubeX queue + loop + shuffle).
    private val queue = ArrayList<YtVideo>()
    private var queueIndex = -1
    private var repeatMode = 0 // 0 vyp, 1 všetko, 2 jedno video
    private var shuffle = false
    private var related: List<YtVideo> = emptyList()

    // Rýchlosť / kvalita / titulky.
    private val speeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
    private var speedIndex = 3
    private var qualityHeight = 0 // 0 = automaticky
    private var captionTracks: List<CaptionTrack> = emptyList()
    private var captionIndex = -1 // -1 = vypnuté
    private var captionCues: List<Triple<Double, Double, String>> = emptyList()
    private var descVisible = false
    private var chapters: List<Chapter> = emptyList()
    private var lastPosSave = 0L
    private var searchFilter = "Všetko"
    private var searchSort = "relevance"
    private var subsMode = "feed" // feed | channels
    private var suggestGen = 0
    private var deArrowPending = 0

    private fun prefBool(key: String, def: Boolean): Boolean =
        prefs.getBoolean(key, def)

    private fun setPrefBool(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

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
    private lateinit var filterRow: LinearLayout
    private lateinit var chipRow: LinearLayout
    private val chipButtons = HashMap<String, Button>()
    private lateinit var suggestRow: LinearLayout
    private lateinit var miniBar: LinearLayout
    private lateinit var miniTitle: TextView
    private lateinit var miniPlayBtn: Button
    private lateinit var captionView: TextView
    private lateinit var statsView: TextView
    private lateinit var descView: TextView
    private lateinit var chaptersRow: LinearLayout
    private lateinit var relatedColumn: LinearLayout
    private lateinit var speedBtn: Button
    private lateinit var qualityBtn: Button
    private lateinit var captionsBtn: Button
    private lateinit var repeatBtn: Button
    private lateinit var shuffleBtn: Button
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
        JarvisUi.applyTheme(prefs.getInt("yt_theme", 0))
        speedIndex = prefs.getInt("yt_speed_idx", 3).coerceIn(0, speeds.size - 1)
        migratePlaylists()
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
        if (!tv) root.setPadding(0, 0, 0, JarvisUi.dp(this, 30))

        // Navigácia: TV = ľavý panel (OpenTubeX štýl), mobil = spodná lišta.
        navBar = LinearLayout(this)
        navBar.orientation = if (tv) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        navBar.background = JarvisUi.glassBg(this)
        if (tv) {
            val logo = JarvisUi.label(this, "▶ Jarvis YouTube", 22f, true, JarvisUi.TEXT)
            logo.setPadding(JarvisUi.dp(this, 16), JarvisUi.dp(this, 20), 0, JarvisUi.dp(this, 16))
            navBar.addView(logo)
        }
        val sections = listOf(
            "Domov", "Odbery", "História", "Playlisty", "Fronta", "Hľadať",
            "Nastavenia"
        )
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
                b.textSize = 9f
                if (name == "Nastavenia") b.text = "Nastav."
                b.setPadding(JarvisUi.dp(this, 1), JarvisUi.dp(this, 10), JarvisUi.dp(this, 1), JarvisUi.dp(this, 10))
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

        // Hlavička ako YouTube/NepTune: logo Jarvis, hľadanie, profil.
        headerRow = LinearLayout(this)
        headerRow.orientation = LinearLayout.HORIZONTAL
        headerRow.gravity = Gravity.CENTER_VERTICAL
        val badge = JarvisUi.label(this, "▶", if (tv) 20f else 16f, true, Color.WHITE)
        badge.gravity = Gravity.CENTER
        badge.background = JarvisUi.badgeBg(this)
        headerRow.addView(badge, LinearLayout.LayoutParams(
            JarvisUi.dp(this, if (tv) 52 else 42), JarvisUi.dp(this, if (tv) 38 else 32)))
        val brand = JarvisUi.label(this, " JARVIS", if (tv) 26f else 19f, true, JarvisUi.SILVER)
        headerRow.addView(brand)
        val brandSub = JarvisUi.label(this, " YouTube", if (tv) 20f else 14f, false, JarvisUi.GOLD)
        headerRow.addView(brandSub, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val searchIcon = JarvisUi.button(this, "⌕", tv)
        searchIcon.contentDescription = "Hľadať"
        searchIcon.setOnClickListener { showSection("Hľadať") }
        searchIcon.setPadding(0, 0, 0, 0)
        headerRow.addView(searchIcon, LinearLayout.LayoutParams(
            JarvisUi.dp(this, if (tv) 56 else 44), JarvisUi.dp(this, if (tv) 48 else 40)))
        val profileBtn = JarvisUi.button(this, "◯", tv)
        profileBtn.contentDescription = "Profil a nastavenia"
        profileBtn.setOnClickListener { showSection("Nastavenia") }
        profileBtn.setPadding(0, 0, 0, 0)
        headerRow.addView(profileBtn, LinearLayout.LayoutParams(
            JarvisUi.dp(this, if (tv) 56 else 44), JarvisUi.dp(this, if (tv) 48 else 40)))
        val backBtn = JarvisUi.button(this, "←", tv)
        backBtn.contentDescription = "Späť"
        backBtn.setOnClickListener { onBackAction() }
        backBtn.setPadding(0, 0, 0, 0)
        headerRow.addView(backBtn, LinearLayout.LayoutParams(
            JarvisUi.dp(this, if (tv) 56 else 44), JarvisUi.dp(this, if (tv) 48 else 40)))
        content.addView(headerRow)
        heading = JarvisUi.label(this, "Domov", if (tv) 20f else 16f, true, JarvisUi.MUTED)
        content.addView(heading)
        // Kategórie ako na YouTube.
        chipRow = LinearLayout(this)
        chipRow.orientation = LinearLayout.HORIZONTAL
        val chips = listOf("Pre vás", "Trendy", "Odbery", "Naživo", "Hudba", "Playlisty", "História")
        for (chip in chips) {
            val b = JarvisUi.button(this, chip, tv)
            b.setOnClickListener {
                when (chip) {
                    "Pre vás", "Trendy" -> showSection("Domov")
                    "Odbery" -> showSection("Odbery")
                    "Playlisty" -> showSection("Playlisty")
                    "História" -> showSection("História")
                    "Naživo" -> { showSection("Hľadať"); searchFilter = "Živé"; searchInput.setText("live"); doSearch() }
                    "Hudba" -> { showSection("Hľadať"); searchInput.setText("hudba"); doSearch() }
                }
                refreshChips(chip)
            }
            chipButtons[chip] = b
            chipRow.addView(b)
        }
        val chipScroll = HorizontalScrollView(this)
        chipScroll.isHorizontalScrollBarEnabled = false
        chipScroll.addView(chipRow)
        content.addView(chipScroll)
        refreshChips("Pre vás")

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

        // Filtre a radenie hľadania (OpenTubeX search filters).
        filterRow = LinearLayout(this)
        filterRow.orientation = LinearLayout.VERTICAL
        filterRow.visibility = View.GONE
        val filterButtons = ArrayList<Button>()
        for (f in listOf("Všetko", "Videá", "Živé", "Krátke", "Dlhé")) {
            val b = JarvisUi.button(this, f, tv)
            b.setOnClickListener {
                searchFilter = f
                refreshFilterButtons()
                if (searchInput.text.toString().isNotBlank()) doSearch()
            }
            b.tag = "filter:$f"
            filterButtons.add(b)
        }
        for ((label, sort) in listOf(
            "Relevancia" to "relevance", "Najnovšie" to "upload_date",
            "Najsledovanejšie" to "view_count", "Hodnotenie" to "rating"
        )) {
            val b = JarvisUi.button(this, label, tv)
            b.setOnClickListener {
                searchSort = sort
                refreshFilterButtons()
                if (searchInput.text.toString().isNotBlank()) doSearch()
            }
            b.tag = "sort:$sort"
            filterButtons.add(b)
        }
        filterRow.addView(JarvisUi.controls(this, tv, filterButtons))
        content.addView(filterRow)
        refreshFilterButtons()

        suggestRow = LinearLayout(this)
        suggestRow.orientation = LinearLayout.VERTICAL
        suggestRow.visibility = View.GONE
        content.addView(suggestRow)
        searchInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                val q = s?.toString()?.trim() ?: ""
                val gen = ++suggestGen
                if (q.length < 2) {
                    suggestRow.visibility = View.GONE
                    return
                }
                main.postDelayed({
                    if (gen != suggestGen) return@postDelayed
                    exec.execute {
                        val found = YtSources.suggestions(q)
                        main.post {
                            if (isDestroyed || gen != suggestGen) return@post
                            showSuggestions(found)
                        }
                    }
                }, 350)
            }
        })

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

        // Miniplayer: video hrá ďalej pri prezeraní zoznamov.
        miniBar = LinearLayout(this)
        miniBar.orientation = LinearLayout.HORIZONTAL
        miniBar.gravity = Gravity.CENTER_VERTICAL
        miniBar.background = JarvisUi.focusBg(this)
        miniBar.visibility = View.GONE
        miniBar.setPadding(
            JarvisUi.dp(this, 12), JarvisUi.dp(this, 6),
            JarvisUi.dp(this, 6), JarvisUi.dp(this, 6)
        )
        miniTitle = JarvisUi.label(this, "", 14f, true, JarvisUi.TEXT)
        miniTitle.maxLines = 1
        miniTitle.ellipsize = TextUtils.TruncateAt.END
        miniBar.addView(
            miniTitle,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        miniPlayBtn = JarvisUi.button(this, "Pauza", tv)
        miniPlayBtn.setOnClickListener { togglePlay() }
        miniBar.addView(miniPlayBtn)
        val miniOpen = JarvisUi.button(this, "Otvoriť", tv)
        miniOpen.setOnClickListener { reopenPlayer() }
        miniBar.addView(miniOpen)
        val miniClose = JarvisUi.button(this, "✕", tv)
        miniClose.setOnClickListener {
            savePosition()
            player?.pause()
            miniBar.visibility = View.GONE
        }
        miniBar.addView(miniClose)
        content.addView(miniBar)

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
        captionView = JarvisUi.label(this, "", if (tv) 20f else 15f, true, Color.WHITE)
        captionView.gravity = Gravity.CENTER
        captionView.setBackgroundColor(Color.argb(160, 0, 0, 0))
        captionView.setPadding(
            JarvisUi.dp(this, 10), JarvisUi.dp(this, 4),
            JarvisUi.dp(this, 10), JarvisUi.dp(this, 4)
        )
        captionView.visibility = View.GONE
        val captionLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        )
        captionLp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        captionLp.bottomMargin = JarvisUi.dp(this, 18)
        surfaceFrame.addView(captionView, captionLp)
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
        authorView.isFocusable = true
        authorView.isClickable = true
        authorView.background = JarvisUi.focusBg(this)
        authorView.setOnClickListener {
            val v = current
            if (v != null && v.authorId.isNotEmpty()) openChannel(v.authorId, v.author)
        }
        belowPlayer.addView(authorView)
        statsView = JarvisUi.label(this, "", 13f, false, JarvisUi.MUTED)
        belowPlayer.addView(statsView)
        descView = JarvisUi.label(this, "", 14f, false, JarvisUi.MUTED)
        descView.visibility = View.GONE
        descView.setPadding(0, JarvisUi.dp(this, 6), 0, JarvisUi.dp(this, 6))
        belowPlayer.addView(descView)
        chaptersRow = LinearLayout(this)
        chaptersRow.orientation = LinearLayout.VERTICAL
        chaptersRow.visibility = View.GONE
        belowPlayer.addView(chaptersRow)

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
        speedBtn = JarvisUi.button(this, "Rýchlosť 1×", tv)
        speedBtn.setOnClickListener { cycleSpeed() }
        controlButtons.add(speedBtn)
        qualityBtn = JarvisUi.button(this, "Kvalita auto", tv)
        qualityBtn.setOnClickListener { cycleQuality() }
        controlButtons.add(qualityBtn)
        captionsBtn = JarvisUi.button(this, "Titulky vyp", tv)
        captionsBtn.setOnClickListener { cycleCaptions() }
        controlButtons.add(captionsBtn)
        val descBtn = JarvisUi.button(this, "Popis", tv)
        descBtn.setOnClickListener {
            descVisible = !descVisible
            descView.visibility = if (descVisible &&
                descView.text.isNotEmpty()
            ) View.VISIBLE else View.GONE
        }
        controlButtons.add(descBtn)
        val queueBtn = JarvisUi.button(this, "+ Fronta", tv)
        queueBtn.setOnClickListener {
            current?.let { addToQueue(it) }
        }
        controlButtons.add(queueBtn)
        val nextBtn = JarvisUi.button(this, "Ďalšie ⏭", tv)
        nextBtn.setOnClickListener { playNext(auto = false) }
        controlButtons.add(nextBtn)
        repeatBtn = JarvisUi.button(this, "Opakovanie vyp", tv)
        repeatBtn.setOnClickListener {
            repeatMode = (repeatMode + 1) % 3
            refreshPlaybackButtons()
        }
        controlButtons.add(repeatBtn)
        shuffleBtn = JarvisUi.button(this, "Náhodne vyp", tv)
        shuffleBtn.setOnClickListener {
            shuffle = !shuffle
            refreshPlaybackButtons()
        }
        controlButtons.add(shuffleBtn)
        val downloadBtn = JarvisUi.button(this, "Stiahnuť", tv)
        downloadBtn.setOnClickListener { downloadCurrent() }
        controlButtons.add(downloadBtn)
        val shareBtn = JarvisUi.button(this, "Zdieľať", tv)
        shareBtn.setOnClickListener { shareCurrent() }
        controlButtons.add(shareBtn)
        val channelBtn = JarvisUi.button(this, "Kanál", tv)
        channelBtn.setOnClickListener {
            val v = current
            if (v != null && v.authorId.isNotEmpty()) {
                openChannel(v.authorId, v.author)
            } else status.text = "Kanál sa nepodarilo určiť."
        }
        controlButtons.add(channelBtn)
        val pipBtn = JarvisUi.button(this, "PiP / pozadie", tv)
        pipBtn.setOnClickListener { enterPipOrBackground() }
        controlButtons.add(pipBtn)
        val miniBtn = JarvisUi.button(this, "Miniplayer", tv)
        miniBtn.setOnClickListener { minimizePlayer() }
        controlButtons.add(miniBtn)
        belowPlayer.addView(JarvisUi.controls(this, tv, controlButtons))

        val relatedTitle = JarvisUi.label(this, "Súvisiace videá", 17f, true, JarvisUi.TEXT)
        relatedTitle.setPadding(0, JarvisUi.dp(this, 14), 0, JarvisUi.dp(this, 6))
        belowPlayer.addView(relatedTitle)
        relatedColumn = LinearLayout(this)
        relatedColumn.orientation = LinearLayout.VERTICAL
        belowPlayer.addView(relatedColumn)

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

    private fun refreshChips(active: String) {
        for ((name, b) in chipButtons) {
            val on = name == active ||
                (active == "Domov" && name == "Pre vás")
            b.setTextColor(if (on) JarvisUi.ACCENT else JarvisUi.TEXT)
            b.background = if (on) JarvisUi.badgeBg(this) else JarvisUi.focusBg(this)
        }
    }

    private fun showSection(name: String) {
        loadGen++
        lastSection = name
        // Miniplayer: pri prezeraní zoznamov video hrá ďalej.
        val keepPlaying = current != null && player != null &&
            prefBool("yt_miniplayer", true)
        if (!keepPlaying) player?.pause()
        setFullscreen(false)
        playerScroll.visibility = View.GONE
        listScroll.visibility = View.VISIBLE
        headerRow.visibility = View.VISIBLE
        heading.text = name
        refreshChips(name)
        searchRow.visibility = if (name == "Hľadať") View.VISIBLE else View.GONE
        filterRow.visibility = if (name == "Hľadať") View.VISIBLE else View.GONE
        if (name != "Hľadať") suggestRow.visibility = View.GONE
        updateMiniBar()
        for ((key, b) in navButtons) {
            b.setTextColor(if (key == name) JarvisUi.ACCENT else JarvisUi.TEXT)
        }
        when (name) {
            "Domov" -> {
                val region = prefs.getString("yt_region", "SK") ?: "SK"
                status.text = "Načítavam trendy ($region)…"
                loadAsync(
                    { YtSources.trending(region = region) },
                    "Trendy sa nepodarilo načítať. Skontroluj internet a skús znova."
                ) { showSection("Domov") }
            }
            "Hľadať" -> {
                status.text = "Zadaj, čo hľadáš."
                listColumn.removeAllViews()
                val recent = LocalJson.arr(prefs, "search_history")
                if (recent.length() > 0) {
                    listColumn.addView(
                        JarvisUi.label(this, "Nedávne hľadania", 16f, true, JarvisUi.TEXT)
                    )
                    val buttons = ArrayList<Button>()
                    for (i in 0 until minOf(recent.length(), 10)) {
                        val q = recent.optString(i)
                        if (q.isEmpty()) continue
                        val b = JarvisUi.button(this, q, tv)
                        b.setOnClickListener {
                            searchInput.setText(q)
                            doSearch()
                        }
                        buttons.add(b)
                    }
                    if (buttons.isNotEmpty()) {
                        listColumn.addView(JarvisUi.controls(this, tv, buttons))
                    }
                }
                searchInput.requestFocus()
            }
            "História" -> {
                val history = LocalJson.videos(prefs, "history")
                val liked = likedVideos()
                listColumn.removeAllViews()
                if (liked.isNotEmpty()) {
                    listColumn.addView(
                        JarvisUi.label(this, "Páči sa mi", 17f, true, JarvisUi.TEXT)
                    )
                    for (v in liked.take(20)) listColumn.addView(videoCard(v))
                    listColumn.addView(
                        JarvisUi.label(this, "História pozerania", 17f, true, JarvisUi.TEXT)
                    )
                }
                if (history.isEmpty() && liked.isEmpty()) {
                    showList(history, "História je prázdna.")
                } else if (history.isNotEmpty()) {
                    val clear = JarvisUi.button(this, "Vymazať históriu", tv)
                    clear.setOnClickListener {
                        prefs.edit().remove("history").apply()
                        showSection("História")
                    }
                    listColumn.addView(clear)
                    for (v in history) listColumn.addView(videoCard(v))
                }
                status.text = ""
            }
            "Playlisty" -> showPlaylists()
            "Fronta" -> showQueue()
            "Odbery" -> showSubscriptions()
            "Nastavenia" -> showSettings()
        }
        if (name != "Hľadať") navButtons[name]?.requestFocus()
    }

    private fun likedVideos(): List<YtVideo> {
        val likes = LocalJson.obj(prefs, "likes")
        val known = HashMap<String, YtVideo>()
        for (v in LocalJson.videos(prefs, "history")) known[v.id] = v
        for ((_, arr) in playlistsMap()) {
            for (v in LocalJson.videosFromArray(arr)) known[v.id] = v
        }
        val out = ArrayList<YtVideo>()
        val keys = likes.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            if (likes.optInt(id, 0) == 1) {
                out.add(
                    known[id] ?: YtVideo(
                        id, id, "", "", 0,
                        "https://i.ytimg.com/vi/$id/mqdefault.jpg", 0L
                    )
                )
            }
        }
        return out
    }

    private fun refreshFilterButtons() {
        fun walk(view: View) {
            if (view is Button) {
                val tag = view.tag as? String ?: ""
                val active = tag == "filter:$searchFilter" ||
                    tag == "sort:$searchSort"
                view.setTextColor(if (active) JarvisUi.ACCENT else JarvisUi.TEXT)
            }
            if (view is LinearLayout) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
            if (view is HorizontalScrollView) {
                view.getChildAt(0)?.let { walk(it) }
            }
        }
        if (::filterRow.isInitialized) walk(filterRow)
    }

    private fun showSuggestions(found: List<String>) {
        suggestRow.removeAllViews()
        if (found.isEmpty() || lastSection != "Hľadať") {
            suggestRow.visibility = View.GONE
            return
        }
        val buttons = found.map { q ->
            JarvisUi.button(this, q, tv).apply {
                setOnClickListener {
                    searchInput.setText(q)
                    suggestRow.visibility = View.GONE
                    doSearch()
                }
            }
        }
        suggestRow.addView(JarvisUi.controls(this, tv, buttons))
        suggestRow.visibility = View.VISIBLE
    }

    private fun doSearch() {
        val q = searchInput.text.toString().trim()
        if (q.isEmpty()) return
        heading.text = "Hľadať"
        status.text = "Hľadám: $q"
        suggestRow.visibility = View.GONE
        // História hľadania (len lokálne).
        val recent = LocalJson.arr(prefs, "search_history")
        val out = JSONArray()
        out.put(q)
        for (i in 0 until recent.length()) {
            val old = recent.optString(i)
            if (old.isNotEmpty() && old != q && out.length() < 15) out.put(old)
        }
        LocalJson.saveArr(prefs, "search_history", out)
        val filter = searchFilter
        val sort = searchSort
        loadAsync(
            {
                var list = YtSources.search(q, sort = sort)
                list = when (filter) {
                    "Videá" -> list.filter { !it.isLive }
                    "Živé" -> list.filter { it.isLive }
                    "Krátke" -> list.filter { !it.isLive && it.lengthSec in 1..239 }
                    "Dlhé" -> list.filter { it.lengthSec > 1200 }
                    else -> list
                }
                when (sort) {
                    "view_count" -> list.sortedByDescending { it.views }
                    "upload_date" -> list.sortedByDescending { it.publishedEpoch }
                    else -> list
                }
            },
            "Nič sa nenašlo pre filter „$filter“ alebo sú zdroje nedostupné."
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
        // Veľká karta ako YouTube: náhľad cez celú šírku, pod ním avatar
        // kanála, názov a meta. TV rovnako, len väčšie.
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = JarvisUi.focusBg(this, JarvisUi.BG)
        card.isFocusable = true
        card.isFocusableInTouchMode = false
        card.isClickable = true
        val pad = JarvisUi.dp(this, 6)
        card.setPadding(pad, pad, pad, pad)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(0, JarvisUi.dp(this, 8), 0, JarvisUi.dp(this, 8))
        card.layoutParams = lp
        card.setOnClickListener { playVideo(v) }
        card.setOnLongClickListener { addToQueue(v); true }

        val thumbFrame = FrameLayout(this)
        val thumb = ImageView(this)
        thumb.scaleType = ImageView.ScaleType.CENTER_CROP
        thumb.setBackgroundColor(Color.rgb(40, 42, 50))
        thumbFrame.addView(thumb, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val badgeText = if (v.isLive) "● LIVE" else JarvisUi.fmtTime(v.lengthSec)
        if (badgeText.isNotEmpty()) {
            val dur = JarvisUi.label(this, badgeText, 12f, true, Color.WHITE)
            dur.setPadding(JarvisUi.dp(this, 6), JarvisUi.dp(this, 2),
                JarvisUi.dp(this, 6), JarvisUi.dp(this, 2))
            dur.background = if (v.isLive) JarvisUi.badgeBg(this)
                else JarvisUi.focusBg(this, Color.argb(200, 0, 0, 0))
            val dlp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT)
            dlp.gravity = Gravity.BOTTOM or Gravity.END
            dlp.setMargins(0, 0, JarvisUi.dp(this, 8), JarvisUi.dp(this, 8))
            thumbFrame.addView(dur, dlp)
        }
        val queueBtn = JarvisUi.button(this, "+ Fronta", tv)
        queueBtn.textSize = if (tv) 13f else 11f
        queueBtn.setOnClickListener { addToQueue(v) }
        val qlp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT)
        qlp.gravity = Gravity.TOP or Gravity.END
        thumbFrame.addView(queueBtn, qlp)
        card.addView(thumbFrame, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            JarvisUi.dp(this, if (tv) 300 else 205)))
        Thumbs.load(v.thumbUrl, thumb, exec, main)

        val below = LinearLayout(this)
        below.orientation = LinearLayout.HORIZONTAL
        below.gravity = Gravity.CENTER_VERTICAL
        below.setPadding(0, JarvisUi.dp(this, 10), 0, JarvisUi.dp(this, 4))
        val avatar = JarvisUi.label(this,
            v.author.trim().take(1).uppercase().ifEmpty { "J" },
            if (tv) 18f else 15f, true, Color.WHITE)
        avatar.gravity = Gravity.CENTER
        avatar.background = JarvisUi.badgeBg(this)
        val avSize = JarvisUi.dp(this, if (tv) 48 else 40)
        below.addView(avatar, LinearLayout.LayoutParams(avSize, avSize))
        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.setPadding(JarvisUi.dp(this, 12), 0, 0, 0)
        val title = JarvisUi.label(this, v.title, if (tv) 19f else 16f, true, JarvisUi.TEXT)
        title.maxLines = 2
        title.ellipsize = TextUtils.TruncateAt.END
        texts.addView(title)
        val resumeMs = savedPosition(v.id)
        val meta = listOf(
            v.author,
            JarvisUi.fmtViews(v.views),
            v.publishedText,
            if (resumeMs > 10_000 && !v.isLive) {
                "▶ pokračovať " + JarvisUi.fmtTime((resumeMs / 1000).toInt())
            } else ""
        ).filter { it.isNotEmpty() }.joinToString(" · ")
        texts.addView(JarvisUi.label(this, meta, 13f, false, JarvisUi.MUTED))
        below.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(below)
        applyDeArrow(v, title, thumb)
        return card
    }

    /** DeArrow titulok/náhľad do karty; cache v prefs, max. raz za video. */
    private fun applyDeArrow(v: YtVideo, title: TextView, thumb: ImageView) {
        if (!prefBool("yt_dearrow", true) || v.id.isEmpty()) return
        val cache = LocalJson.obj(prefs, "dearrow_cache")
        if (cache.has(v.id)) {
            val entry = cache.optJSONObject(v.id) ?: return
            val t = entry.optString("title")
            if (t.isNotEmpty() && t != "null") title.text = t
            val th = entry.optString("thumb")
            if (th.isNotEmpty() && th != "null") Thumbs.load(th, thumb, exec, main)
            return
        }
        if (deArrowPending >= 12) return
        deArrowPending++
        exec.execute {
            val (newTitle, newThumb) = YtSources.deArrow(v.id)
            main.post {
                deArrowPending--
                if (isDestroyed || isFinishing) return@post
                val c = LocalJson.obj(prefs, "dearrow_cache")
                if (c.length() > 400) {
                    val keys = c.keys()
                    var removed = 0
                    while (keys.hasNext() && removed < 100) {
                        keys.next(); keys.remove(); removed++
                    }
                }
                c.put(
                    v.id, JSONObject()
                        .put("title", newTitle ?: "")
                        .put("thumb", newThumb ?: "")
                )
                LocalJson.saveObj(prefs, "dearrow_cache", c)
                if (newTitle != null) title.text = newTitle
                if (newThumb != null) Thumbs.load(newThumb, thumb, exec, main)
            }
        }
    }

    private fun subscriptionIds(): List<String> {
        val subs = LocalJson.obj(prefs, "subs")
        val ids = ArrayList<String>()
        val keys = subs.keys()
        while (keys.hasNext()) ids.add(keys.next())
        return ids
    }

    private fun showSubscriptions() {
        val ids = subscriptionIds()
        listColumn.removeAllViews()
        val modeButtons = ArrayList<Button>()
        val feedBtn = JarvisUi.button(this, "Nové od odberov", tv)
        feedBtn.setTextColor(
            if (subsMode == "feed") JarvisUi.ACCENT else JarvisUi.TEXT
        )
        feedBtn.setOnClickListener { subsMode = "feed"; showSubscriptions() }
        modeButtons.add(feedBtn)
        val channelsBtn = JarvisUi.button(this, "Kanály (${ids.size})", tv)
        channelsBtn.setTextColor(
            if (subsMode == "channels") JarvisUi.ACCENT else JarvisUi.TEXT
        )
        channelsBtn.setOnClickListener {
            subsMode = "channels"; showSubscriptions()
        }
        modeButtons.add(channelsBtn)
        val exportBtn = JarvisUi.button(this, "Export odberov", tv)
        exportBtn.setOnClickListener { exportData(onlySubs = true) }
        modeButtons.add(exportBtn)
        val importBtn = JarvisUi.button(this, "Import zo schránky", tv)
        importBtn.setOnClickListener { importData() }
        modeButtons.add(importBtn)
        listColumn.addView(JarvisUi.controls(this, tv, modeButtons))

        if (ids.isEmpty()) {
            status.text = ""
            val t = JarvisUi.label(
                this,
                "Zatiaľ nič neodoberáš. Pri videu stlač „Odoberať“, " +
                    "alebo importuj odbery zo schránky (FreeTube/NewPipe/OPML).",
                16f, false, JarvisUi.MUTED
            )
            t.setPadding(0, JarvisUi.dp(this, 16), 0, 0)
            listColumn.addView(t)
            return
        }
        if (subsMode == "feed") {
            status.text = "Načítavam nové videá od ${ids.size} kanálov (RSS)…"
            val gen = ++loadGen
            exec.execute {
                var videos = YtSources.subscriptionsFeed(ids)
                if (videos.isEmpty()) {
                    // RSS nedostupné: záloha cez inštancie, kanál po kanáli.
                    val merged = ArrayList<YtVideo>()
                    for (id in ids.take(10)) {
                        merged.addAll(YtSources.channelVideos(id).take(5))
                    }
                    videos = merged.sortedByDescending { it.publishedEpoch }
                }
                main.post {
                    if (isDestroyed || isFinishing || gen != loadGen) return@post
                    if (playerScroll.visibility == View.VISIBLE) return@post
                    status.text = if (videos.isEmpty()) {
                        "Feed sa nepodarilo načítať."
                    } else ""
                    // Mode tlačidlá nechaj, videá pridaj pod ne.
                    for (v in videos) listColumn.addView(videoCard(v))
                }
            }
            return
        }
        status.text = "Klikni na kanál pre jeho stránku."
        val subs = LocalJson.obj(prefs, "subs")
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
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(0, JarvisUi.dp(this, 4), 0, JarvisUi.dp(this, 4))
            row.layoutParams = lp
            row.addView(
                JarvisUi.label(this, name, 17f, true, JarvisUi.TEXT),
                LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
            )
            val remove = JarvisUi.button(this, "Zrušiť odber", tv)
            remove.setOnClickListener {
                val s2 = LocalJson.obj(prefs, "subs")
                s2.remove(id)
                LocalJson.saveObj(prefs, "subs", s2)
                showSubscriptions()
            }
            row.addView(remove)
            row.setOnClickListener { openChannel(id, name) }
            listColumn.addView(row)
        }
    }

    /** Stránka kanála: avatar, popis, odberatelia, odber, videá. */
    private fun openChannel(id: String, name: String) {
        loadGen++
        playerScroll.visibility = View.GONE
        listScroll.visibility = View.VISIBLE
        updateMiniBar()
        heading.text = name.ifEmpty { "Kanál" }
        status.text = "Načítavam kanál…"
        listColumn.removeAllViews()
        val gen = loadGen
        exec.execute {
            val info = YtSources.channelInfo(id)
            main.post {
                if (isDestroyed || isFinishing || gen != loadGen) return@post
                if (playerScroll.visibility == View.VISIBLE) return@post
                listColumn.removeAllViews()
                if (info == null || (info.videos.isEmpty() && info.name.isEmpty())) {
                    status.text = "Kanál sa nepodarilo načítať."
                    val retry = JarvisUi.button(this, "Skúsiť znova", tv)
                    retry.setOnClickListener { openChannel(id, name) }
                    listColumn.addView(retry)
                    retry.requestFocus()
                    return@post
                }
                status.text = ""
                if (info.name.isNotEmpty()) heading.text = info.name
                val header = LinearLayout(this)
                header.orientation = LinearLayout.HORIZONTAL
                header.gravity = Gravity.CENTER_VERTICAL
                if (info.avatarUrl.isNotEmpty()) {
                    val avatar = ImageView(this)
                    avatar.scaleType = ImageView.ScaleType.CENTER_CROP
                    val size = JarvisUi.dp(this, if (tv) 96 else 64)
                    header.addView(avatar, LinearLayout.LayoutParams(size, size))
                    Thumbs.load(info.avatarUrl, avatar, exec, main)
                }
                val texts = LinearLayout(this)
                texts.orientation = LinearLayout.VERTICAL
                texts.setPadding(JarvisUi.dp(this, 12), 0, 0, 0)
                texts.addView(
                    JarvisUi.label(
                        this, info.name.ifEmpty { name },
                        if (tv) 22f else 18f, true, JarvisUi.TEXT
                    )
                )
                if (info.subscribers >= 0) {
                    texts.addView(
                        JarvisUi.label(
                            this,
                            JarvisUi.fmtViews(info.subscribers)
                                .replace("pozretí", "odberateľov"),
                            14f, false, JarvisUi.MUTED
                        )
                    )
                }
                header.addView(
                    texts,
                    LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                    )
                )
                val subs = LocalJson.obj(prefs, "subs")
                val subToggle = JarvisUi.button(
                    this, if (subs.has(id)) "Odoberáte ✓" else "Odoberať", tv
                )
                subToggle.setOnClickListener {
                    val s2 = LocalJson.obj(prefs, "subs")
                    if (s2.has(id)) s2.remove(id)
                    else s2.put(id, info.name.ifEmpty { name })
                    LocalJson.saveObj(prefs, "subs", s2)
                    refreshLocalButtons()
                    openChannel(id, name)
                }
                header.addView(subToggle)
                listColumn.addView(header)
                if (info.description.isNotEmpty()) {
                    val desc = JarvisUi.label(
                        this, info.description.take(600), 14f, false,
                        JarvisUi.MUTED
                    )
                    desc.setPadding(0, JarvisUi.dp(this, 10), 0, JarvisUi.dp(this, 10))
                    listColumn.addView(desc)
                }
                val sortButtons = ArrayList<Button>()
                val newest = JarvisUi.button(this, "Najnovšie", tv)
                newest.setOnClickListener { openChannel(id, name) }
                sortButtons.add(newest)
                val popular = JarvisUi.button(this, "Najsledovanejšie", tv)
                popular.setOnClickListener {
                    val sorted = info.videos.sortedByDescending { it.views }
                    status.text = "Zoradené podľa pozretí."
                    val keep = if (info.description.isNotEmpty()) 3 else 2
                    while (listColumn.childCount > keep) {
                        listColumn.removeViewAt(listColumn.childCount - 1)
                    }
                    for (v in sorted) listColumn.addView(videoCard(v))
                }
                sortButtons.add(popular)
                val playAll = JarvisUi.button(this, "Prehrať všetko", tv)
                playAll.setOnClickListener { playAll(info.videos) }
                sortButtons.add(playAll)
                listColumn.addView(JarvisUi.controls(this, tv, sortButtons))
                for (v in info.videos) listColumn.addView(videoCard(v))
            }
        }
    }

    // ---------- Playlisty / fronta / nastavenia / import-export ----------

    /** Starý jediný playlist („playlist“) -> pomenovaný „Obľúbené“. */
    private fun migratePlaylists() {
        if (prefs.contains("playlists")) return
        val legacy = LocalJson.arr(prefs, "playlist")
        val all = JSONObject()
        all.put("Obľúbené", legacy)
        LocalJson.saveObj(prefs, "playlists", all)
    }

    private fun playlistsMap(): List<Pair<String, JSONArray>> {
        migratePlaylists()
        val all = LocalJson.obj(prefs, "playlists")
        val out = ArrayList<Pair<String, JSONArray>>()
        val keys = all.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            out.add(name to (all.optJSONArray(name) ?: JSONArray()))
        }
        return out.sortedBy { it.first.lowercase() }
    }

    private fun savePlaylist(name: String, videos: JSONArray) {
        val all = LocalJson.obj(prefs, "playlists")
        all.put(name, videos)
        LocalJson.saveObj(prefs, "playlists", all)
    }

    private fun defaultPlaylist(): String =
        prefs.getString("yt_last_playlist", "Obľúbené") ?: "Obľúbené"

    private fun showPlaylists() {
        status.text = ""
        listColumn.removeAllViews()
        val createRow = LinearLayout(this)
        createRow.orientation = LinearLayout.HORIZONTAL
        createRow.gravity = Gravity.CENTER_VERTICAL
        val nameInput = EditText(this)
        nameInput.hint = "Názov nového playlistu…"
        nameInput.setTextColor(JarvisUi.TEXT)
        nameInput.setHintTextColor(JarvisUi.MUTED)
        nameInput.background = JarvisUi.focusBg(this)
        nameInput.isFocusable = true
        nameInput.setSingleLine(true)
        nameInput.setPadding(
            JarvisUi.dp(this, 14), JarvisUi.dp(this, 12),
            JarvisUi.dp(this, 14), JarvisUi.dp(this, 12)
        )
        createRow.addView(
            nameInput,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val createBtn = JarvisUi.button(this, "Vytvoriť", tv)
        createBtn.setOnClickListener {
            val name = nameInput.text.toString().trim()
            if (name.isEmpty()) {
                status.text = "Zadaj názov playlistu."
                return@setOnClickListener
            }
            if (LocalJson.obj(prefs, "playlists").has(name)) {
                status.text = "Playlist „$name“ už existuje."
                return@setOnClickListener
            }
            savePlaylist(name, JSONArray())
            prefs.edit().putString("yt_last_playlist", name).apply()
            showPlaylists()
        }
        createRow.addView(createBtn)
        listColumn.addView(createRow)

        val ioButtons = ArrayList<Button>()
        val exportBtn = JarvisUi.button(this, "Export (schránka)", tv)
        exportBtn.setOnClickListener { exportData(onlySubs = false) }
        ioButtons.add(exportBtn)
        val importBtn = JarvisUi.button(this, "Import zo schránky", tv)
        importBtn.setOnClickListener { importData() }
        ioButtons.add(importBtn)
        listColumn.addView(JarvisUi.controls(this, tv, ioButtons))

        for ((name, arr) in playlistsMap()) {
            val videos = LocalJson.videosFromArray(arr)
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.background = JarvisUi.focusBg(this)
            row.isFocusable = true
            row.isClickable = true
            val pad = JarvisUi.dp(this, 12)
            row.setPadding(pad, pad, pad, pad)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(0, JarvisUi.dp(this, 4), 0, JarvisUi.dp(this, 4))
            row.layoutParams = lp
            val label = if (name == defaultPlaylist()) {
                "$name (${videos.size}) ★"
            } else "$name (${videos.size})"
            row.addView(
                JarvisUi.label(this, label, 17f, true, JarvisUi.TEXT),
                LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
            )
            val playBtn = JarvisUi.button(this, "Prehrať", tv)
            playBtn.setOnClickListener {
                if (videos.isEmpty()) status.text = "Playlist je prázdny."
                else playAll(videos)
            }
            row.addView(playBtn)
            if (name != "Obľúbené") {
                val delBtn = JarvisUi.button(this, "Zmazať", tv)
                delBtn.setOnClickListener {
                    val all = LocalJson.obj(prefs, "playlists")
                    all.remove(name)
                    LocalJson.saveObj(prefs, "playlists", all)
                    if (defaultPlaylist() == name) {
                        prefs.edit().putString("yt_last_playlist", "Obľúbené")
                            .apply()
                    }
                    showPlaylists()
                }
                row.addView(delBtn)
            }
            row.setOnClickListener { openPlaylist(name) }
            listColumn.addView(row)
        }
        listColumn.addView(
            JarvisUi.label(
                this,
                "★ = playlist, do ktorého pridáva tlačidlo „+ Playlist“ pri videu.",
                13f, false, JarvisUi.MUTED
            )
        )
    }

    private fun openPlaylist(name: String) {
        prefs.edit().putString("yt_last_playlist", name).apply()
        heading.text = name
        status.text = ""
        listColumn.removeAllViews()
        val arr = LocalJson.obj(prefs, "playlists").optJSONArray(name)
            ?: JSONArray()
        val videos = LocalJson.videosFromArray(arr)
        val buttons = ArrayList<Button>()
        val playAllBtn = JarvisUi.button(this, "Prehrať všetko", tv)
        playAllBtn.setOnClickListener {
            if (videos.isEmpty()) status.text = "Playlist je prázdny."
            else playAll(videos)
        }
        buttons.add(playAllBtn)
        val queueBtn = JarvisUi.button(this, "Pridať do fronty", tv)
        queueBtn.setOnClickListener {
            queue.addAll(videos)
            status.text = "Do fronty pridaných ${videos.size} videí."
        }
        buttons.add(queueBtn)
        val backBtn = JarvisUi.button(this, "← Playlisty", tv)
        backBtn.setOnClickListener {
            heading.text = "Playlisty"
            showPlaylists()
        }
        buttons.add(backBtn)
        listColumn.addView(JarvisUi.controls(this, tv, buttons))
        if (videos.isEmpty()) {
            listColumn.addView(
                JarvisUi.label(
                    this,
                    "Playlist je prázdny. Pri videu stlač „+ Playlist“.",
                    16f, false, JarvisUi.MUTED
                )
            )
            return
        }
        for (v in videos) {
            val wrap = LinearLayout(this)
            wrap.orientation = LinearLayout.VERTICAL
            wrap.addView(videoCard(v))
            val remove = JarvisUi.button(this, "Odstrániť z playlistu", tv)
            remove.setOnClickListener {
                val all = LocalJson.obj(prefs, "playlists")
                val old = all.optJSONArray(name) ?: JSONArray()
                val kept = JSONArray()
                for (i in 0 until old.length()) {
                    val o = old.optJSONObject(i) ?: continue
                    if (o.optString("id") != v.id) kept.put(o)
                }
                savePlaylist(name, kept)
                refreshLocalButtons()
                openPlaylist(name)
            }
            wrap.addView(remove)
            listColumn.addView(wrap)
        }
    }

    private fun addToQueue(v: YtVideo) {
        queue.add(v)
        status.text = "Pridané do fronty (${queue.size}): ${v.title}"
    }

    private fun playAll(videos: List<YtVideo>) {
        if (videos.isEmpty()) return
        queue.clear()
        queue.addAll(videos)
        queueIndex = 0
        playVideo(queue[0])
    }

    private fun showQueue() {
        status.text = if (queue.isEmpty()) {
            "Fronta je prázdna. Pri videu stlač „+ Fronta“."
        } else "Vo fronte: ${queue.size} videí."
        listColumn.removeAllViews()
        val buttons = ArrayList<Button>()
        val playBtn = JarvisUi.button(this, "Prehrať frontu", tv)
        playBtn.setOnClickListener {
            if (queue.isNotEmpty()) {
                queueIndex = 0
                playVideo(queue[0])
            }
        }
        buttons.add(playBtn)
        val shuffleBtn2 = JarvisUi.button(
            this, if (shuffle) "Náhodne zap" else "Náhodne vyp", tv
        )
        shuffleBtn2.setOnClickListener {
            shuffle = !shuffle
            refreshPlaybackButtons()
            showQueue()
        }
        buttons.add(shuffleBtn2)
        val clearBtn = JarvisUi.button(this, "Vymazať frontu", tv)
        clearBtn.setOnClickListener {
            queue.clear()
            queueIndex = -1
            showQueue()
        }
        buttons.add(clearBtn)
        listColumn.addView(JarvisUi.controls(this, tv, buttons))
        for ((index, v) in queue.withIndex()) {
            val wrap = LinearLayout(this)
            wrap.orientation = LinearLayout.VERTICAL
            if (index == queueIndex && current?.id == v.id) {
                wrap.addView(
                    JarvisUi.label(this, "▶ Práve hrá", 13f, true, JarvisUi.ACCENT)
                )
            }
            val card = videoCard(v)
            card.setOnClickListener {
                queueIndex = index
                playVideo(v)
            }
            wrap.addView(card)
            val remove = JarvisUi.button(this, "Odstrániť z fronty", tv)
            remove.setOnClickListener {
                if (index in queue.indices) queue.removeAt(index)
                if (queueIndex > index) queueIndex--
                showQueue()
            }
            wrap.addView(remove)
            listColumn.addView(wrap)
        }
    }

    private fun showSettings() {
        status.text = ""
        listColumn.removeAllViews()
        fun toggleRow(label: String, key: String, def: Boolean) {
            val b = JarvisUi.button(
                this, "$label: ${if (prefBool(key, def)) "zap" else "vyp"}", tv
            )
            b.setOnClickListener {
                setPrefBool(key, !prefBool(key, def))
                showSettings()
            }
            listColumn.addView(b)
        }
        fun cycleRow(label: String, value: String, action: () -> Unit) {
            val b = JarvisUi.button(this, "$label: $value", tv)
            b.setOnClickListener {
                action()
                val msg = status.text.toString()
                showSettings()
                if (msg.isNotEmpty()) status.text = msg
            }
            listColumn.addView(b)
        }
        listColumn.addView(
            JarvisUi.label(this, "Prehrávanie", 18f, true, JarvisUi.TEXT)
        )
        toggleRow("SponsorBlock", "yt_sponsorblock", true)
        toggleRow("DeArrow titulky/náhľady", "yt_dearrow", true)
        toggleRow("Return YouTube Dislike", "yt_ryd", true)
        toggleRow("Automatické ďalšie video", "yt_autoplay", true)
        toggleRow("Miniplayer pri prezeraní", "yt_miniplayer", true)
        toggleRow("Hrať na pozadí / PiP", "yt_background", false)
        toggleRow("Ukladať históriu", "yt_history_on", true)
        cycleRow(
            "Predvolená rýchlosť",
            "${speeds[speedIndex]}×".replace(".0×", "×")
        ) { cycleSpeed() }
        val caps = listOf(0, 2160, 1440, 1080, 720, 480, 360, 240, 144)
        val cap = prefs.getInt("yt_quality_cap", 0)
        cycleRow(
            "Max. kvalita", if (cap == 0) "automaticky" else "${cap}p"
        ) {
            val next = caps[(caps.indexOf(cap) + 1).mod(caps.size)]
            prefs.edit().putInt("yt_quality_cap", next).apply()
        }
        val regions = listOf("SK", "CZ", "DE", "AT", "PL", "GB", "US")
        val region = prefs.getString("yt_region", "SK") ?: "SK"
        cycleRow("Región trendov", region) {
            val next = regions[(regions.indexOf(region) + 1).mod(regions.size)]
            prefs.edit().putString("yt_region", next).apply()
        }
        listColumn.addView(
            JarvisUi.label(this, "Vzhľad", 18f, true, JarvisUi.TEXT)
        )
        val themeIdx = prefs.getInt("yt_theme", 0)
        cycleRow("Téma", JarvisUi.THEMES[themeIdx.coerceIn(
            0, JarvisUi.THEMES.size - 1
        )].first) {
            val next = (themeIdx + 1).mod(JarvisUi.THEMES.size)
            prefs.edit().putInt("yt_theme", next).apply()
            JarvisUi.applyTheme(next)
            status.text = "Téma sa prejaví po opätovnom otvorení YouTube."
        }
        listColumn.addView(
            JarvisUi.label(this, "Dáta", 18f, true, JarvisUi.TEXT)
        )
        val exportBtn = JarvisUi.button(this, "Export odberov a playlistov", tv)
        exportBtn.setOnClickListener { exportData(onlySubs = false) }
        listColumn.addView(exportBtn)
        val importBtn = JarvisUi.button(this, "Import zo schránky", tv)
        importBtn.setOnClickListener { importData() }
        listColumn.addView(importBtn)
        val clearCache = JarvisUi.button(this, "Vymazať DeArrow cache", tv)
        clearCache.setOnClickListener {
            prefs.edit().remove("dearrow_cache").apply()
            status.text = "Cache vymazaná."
        }
        listColumn.addView(clearCache)
        val clearPos = JarvisUi.button(this, "Vymazať pozície pozerania", tv)
        clearPos.setOnClickListener {
            prefs.edit().remove("positions").apply()
            status.text = "Pozície vymazané."
        }
        listColumn.addView(clearPos)
        val downloadsBtn = JarvisUi.button(this, "Stiahnuté videá", tv)
        downloadsBtn.setOnClickListener { showDownloads() }
        listColumn.addView(downloadsBtn)
        listColumn.addView(
            JarvisUi.label(
                this,
                "Bez účtu a bez reklám. Odbery, história, playlisty a " +
                    "pozície sú len v tomto zariadení. Funkcie ako " +
                    "OpenTubeX/FreeTube (SponsorBlock, DeArrow, Return " +
                    "YouTube Dislike, RSS odbery) sú implementované " +
                    "natívne; kód OpenTubeX (AGPL-3.0) sa nekopíruje.",
                13f, false, JarvisUi.MUTED
            )
        )
    }

    private fun showDownloads() {
        status.text = ""
        listColumn.removeAllViews()
        val back = JarvisUi.button(this, "← Nastavenia", tv)
        back.setOnClickListener { showSettings() }
        listColumn.addView(back)
        try {
            val dm = getSystemService(Context.DOWNLOAD_SERVICE)
                as DownloadManager
            val cursor = dm.query(DownloadManager.Query())
            var count = 0
            if (cursor != null) {
                val titleIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TITLE)
                val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val uriIdx = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                while (cursor.moveToNext()) {
                    val title = if (titleIdx >= 0) cursor.getString(titleIdx) else ""
                    if (!title.startsWith("Jarvis YouTube")) continue
                    count++
                    val st = if (statusIdx >= 0) cursor.getInt(statusIdx) else 0
                    val state = when (st) {
                        DownloadManager.STATUS_SUCCESSFUL -> "hotové"
                        DownloadManager.STATUS_RUNNING -> "sťahuje sa"
                        DownloadManager.STATUS_PENDING -> "čaká"
                        DownloadManager.STATUS_FAILED -> "zlyhalo"
                        else -> "pozastavené"
                    }
                    val uri = if (uriIdx >= 0) cursor.getString(uriIdx) else ""
                    listColumn.addView(
                        JarvisUi.label(
                            this, "$title — $state\n$uri", 14f, false,
                            JarvisUi.MUTED
                        )
                    )
                }
                cursor.close()
            }
            if (count == 0) {
                listColumn.addView(
                    JarvisUi.label(
                        this, "Zatiaľ nič stiahnuté. Pri videu stlač „Stiahnuť“.",
                        15f, false, JarvisUi.MUTED
                    )
                )
            }
        } catch (_: Exception) {
            listColumn.addView(
                JarvisUi.label(
                    this, "Zoznam sťahovaní sa nepodarilo načítať.",
                    15f, false, JarvisUi.MUTED
                )
            )
        }
    }

    /** Export do schránky (JSON). onlySubs = len odbery. */
    private fun exportData(onlySubs: Boolean) {
        val root = JSONObject()
            .put("app", "jarvis-youtube")
            .put("version", 1)
            .put("subs", LocalJson.obj(prefs, "subs"))
        if (!onlySubs) {
            root.put("playlists", LocalJson.obj(prefs, "playlists"))
            root.put("likes", LocalJson.obj(prefs, "likes"))
            root.put("history", LocalJson.arr(prefs, "history"))
        }
        val text = root.toString()
        try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE)
                as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Jarvis YouTube", text))
            status.text = "Export skopírovaný do schránky " +
                "(${subscriptionIds().size} odberov" +
                if (onlySubs) ")." else ", ${playlistsMap().size} playlistov)."
        } catch (_: Exception) {
            status.text = "Export sa nepodarilo skopírovať."
        }
    }

    /**
     * Import zo schránky: Jarvis JSON, FreeTube odbery, NewPipe odbery,
     * OPML, alebo holé URL/ID kanálov. Existujúce dáta sa dopĺňajú.
     */
    private fun importData() {
        val text = try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE)
                as ClipboardManager
            clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)
                ?.toString() ?: ""
        } catch (_: Exception) {
            ""
        }
        if (text.isBlank()) {
            status.text = "Schránka je prázdna. Najprv skopíruj export."
            return
        }
        val subs = LocalJson.obj(prefs, "subs")
        var addedSubs = 0
        var addedPlaylists = 0
        fun addSub(id: String, name: String) {
            if (id.matches(Regex("UC[\\w-]{22}")) && !subs.has(id)) {
                subs.put(id, name.ifEmpty { id })
                addedSubs++
            }
        }
        try {
            val trimmed = text.trim()
            if (trimmed.startsWith("{")) {
                val root = JSONObject(trimmed)
                val importedSubs = root.optJSONObject("subs")
                if (importedSubs != null) {
                    val keys = importedSubs.keys()
                    while (keys.hasNext()) {
                        val id = keys.next()
                        addSub(id, importedSubs.optString(id))
                    }
                }
                // NewPipe: {"subscriptions":[{"url":...,"name":...}]}
                val npSubs = root.optJSONArray("subscriptions")
                if (npSubs != null) {
                    for (i in 0 until npSubs.length()) {
                        val o = npSubs.optJSONObject(i) ?: continue
                        val id = Regex("UC[\\w-]{22}")
                            .find(o.optString("url"))?.value ?: continue
                        addSub(id, o.optString("name"))
                    }
                }
                val importedPlaylists = root.optJSONObject("playlists")
                if (importedPlaylists != null) {
                    val all = LocalJson.obj(prefs, "playlists")
                    val keys = importedPlaylists.keys()
                    while (keys.hasNext()) {
                        val name = keys.next()
                        val arr = importedPlaylists.optJSONArray(name)
                            ?: continue
                        if (!all.has(name)) {
                            all.put(name, arr)
                            addedPlaylists++
                        }
                    }
                    LocalJson.saveObj(prefs, "playlists", all)
                }
            } else if (trimmed.startsWith("[")) {
                // FreeTube: [{"name":..,"subscriptions":[{"id":..,"name":..}]}]
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val inner = o.optJSONArray("subscriptions")
                    if (inner != null) {
                        for (j in 0 until inner.length()) {
                            val sub = inner.optJSONObject(j) ?: continue
                            addSub(sub.optString("id"), sub.optString("name"))
                        }
                    } else {
                        addSub(o.optString("id"), o.optString("name"))
                    }
                }
            }
        } catch (_: Exception) { }
        if (addedSubs == 0 && addedPlaylists == 0) {
            // OPML / holý text: nájdi všetky channel_id a UC… ID.
            for (m in Regex("channel_id=(UC[\\w-]{22})").findAll(text)) {
                addSub(m.groupValues[1], "")
            }
            for (m in Regex("UC[\\w-]{22}").findAll(text)) {
                addSub(m.value, "")
            }
        }
        LocalJson.saveObj(prefs, "subs", subs)
        val msg = if (addedSubs == 0 && addedPlaylists == 0) {
            "V schránke sa nenašli odbery ani playlisty na import."
        } else {
            "Importované: $addedSubs odberov, $addedPlaylists playlistov."
        }
        if (lastSection == "Odbery" && addedSubs > 0) showSubscriptions()
        if (lastSection == "Playlisty" && addedPlaylists > 0) showPlaylists()
        status.text = msg
    }

    // ---------- Prehrávanie ----------

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        val p = ExoPlayer.Builder(this).build()
        p.setVideoSurfaceView(surfaceView)
        p.setPlaybackSpeed(speeds[speedIndex])
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                playBtn.text = if (p.isPlaying) "Pauza" else "Prehrať"
                miniPlayBtn.text = playBtn.text
                if (playbackState == Player.STATE_ENDED) onVideoEnded()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playBtn.text = if (isPlaying) "Pauza" else "Prehrať"
                miniPlayBtn.text = playBtn.text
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

    private fun onVideoEnded() {
        val v = current ?: return
        clearPosition(v.id)
        when {
            repeatMode == 2 -> {
                player?.seekTo(0)
                player?.play()
            }
            queueIndex in queue.indices && queueIndex + 1 < queue.size -> {
                queueIndex++
                playVideo(queue[queueIndex])
            }
            repeatMode == 1 && queue.isNotEmpty() -> {
                queueIndex = 0
                playVideo(queue[0])
            }
            shuffle && queue.size > 1 -> {
                var next = queue.random()
                if (next.id == v.id) next = queue.first { it.id != v.id }
                queueIndex = queue.indexOf(next)
                playVideo(next)
            }
            prefBool("yt_autoplay", true) && related.isNotEmpty() -> {
                val next = if (shuffle) related.random()
                else related.firstOrNull { it.id != v.id }
                if (next != null) {
                    status.text = "Ďalšie video: ${next.title}"
                    playVideo(next)
                }
            }
        }
    }

    /** Ručné „Ďalšie“: fronta má prednosť, inak súvisiace. */
    private fun playNext(auto: Boolean) {
        val v = current
        when {
            queueIndex in queue.indices && queueIndex + 1 < queue.size -> {
                queueIndex++
                playVideo(queue[queueIndex])
            }
            shuffle && queue.size > 1 -> {
                val next = queue.filter { it.id != v?.id }.randomOrNull()
                if (next != null) {
                    queueIndex = queue.indexOf(next)
                    playVideo(next)
                }
            }
            related.isNotEmpty() -> {
                val next = if (shuffle) {
                    related.filter { it.id != v?.id }.randomOrNull()
                } else related.firstOrNull { it.id != v?.id }
                if (next != null) playVideo(next)
                else status.text = "Ďalšie video nie je k dispozícii."
            }
            else -> status.text =
                "Fronta je prázdna a súvisiace videá sa ešte nenačítali."
        }
    }

    private fun savedPosition(id: String): Long =
        LocalJson.obj(prefs, "positions").optLong(id, 0L)

    private fun savePosition() {
        val v = current ?: return
        val p = player ?: return
        if (v.isLive) return
        val pos = p.currentPosition
        val dur = p.duration
        if (pos < 5_000 || (dur > 0 && pos > dur - 15_000)) return
        val positions = LocalJson.obj(prefs, "positions")
        if (positions.length() > 300) {
            val keys = positions.keys()
            var removed = 0
            while (keys.hasNext() && removed < 100) {
                keys.next(); keys.remove(); removed++
            }
        }
        positions.put(v.id, pos)
        LocalJson.saveObj(prefs, "positions", positions)
    }

    private fun clearPosition(id: String) {
        val positions = LocalJson.obj(prefs, "positions")
        if (positions.has(id)) {
            positions.remove(id)
            LocalJson.saveObj(prefs, "positions", positions)
        }
    }

    private fun playVideo(v: YtVideo) {
        savePosition()
        current = v
        segments = emptyList()
        related = emptyList()
        chapters = emptyList()
        captionTracks = emptyList()
        captionIndex = -1
        captionCues = emptyList()
        captionView.visibility = View.GONE
        qualityHeight = 0
        descVisible = false
        descView.visibility = View.GONE
        descView.text = ""
        statsView.text = ""
        chaptersRow.removeAllViews()
        chaptersRow.visibility = View.GONE
        relatedColumn.removeAllViews()
        miniBar.visibility = View.GONE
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
        refreshPlaybackButtons()
        if (prefBool("yt_history_on", true)) {
            LocalJson.pushFront(prefs, "history", v, 100)
        }
        surfaceFrame.requestFocus()

        retryBtn.visibility = View.GONE
        streamInfo = null
        repIndex = 0
        if (prefBool("yt_sponsorblock", true)) {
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
        }
        if (prefBool("yt_dearrow", true)) {
            exec.execute {
                val (deTitle, _) = YtSources.deArrow(v.id)
                if (deTitle != null) {
                    main.post {
                        if (isDestroyed || isFinishing || current?.id != v.id) {
                            return@post
                        }
                        titleView.text = deTitle
                    }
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
                val capped = applyQualityCap(info)
                streamInfo = capped
                repIndex = 0
                if (info.title.isNotEmpty() &&
                    titleView.text.toString() == v.title
                ) titleView.text = info.title
                if (info.author.isNotEmpty()) authorView.text = info.author
                if (current != null && info.authorId.isNotEmpty()) {
                    current = current!!.copy(
                        author = info.author.ifEmpty { current!!.author },
                        authorId = info.authorId,
                        lengthSec = if (info.lengthSec > 0) info.lengthSec
                        else current!!.lengthSec
                    )
                    refreshLocalButtons()
                }
                related = info.related.filter { it.id != v.id }
                chapters = info.chapters
                captionTracks = info.captions
                renderStats(info, -1L, -1L)
                renderDescription(info)
                renderChapters()
                renderRelated()
                refreshPlaybackButtons()
                if (segments.isEmpty()) status.text = ""
                val resume = if (v.isLive || info.isLive) 0L
                else savedPosition(v.id)
                val durMs = info.lengthSec * 1000L
                val startAt = if (resume > 10_000 &&
                    (durMs <= 0 || resume < durMs - 15_000)
                ) resume else 0L
                if (startAt > 0) {
                    status.text = "Pokračujem od " +
                        JarvisUi.fmtTime((startAt / 1000).toInt()) + "."
                }
                startRep(capped, startAt)
            }
            if (prefBool("yt_ryd", true)) {
                val (likes, dislikes) = YtSources.returnDislike(v.id)
                if (likes >= 0 || dislikes >= 0) {
                    main.post {
                        if (isDestroyed || isFinishing || current?.id != v.id) {
                            return@post
                        }
                        streamInfo?.let { renderStats(it, likes, dislikes) }
                    }
                }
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

    private fun renderStats(info: StreamInfo, rydLikes: Long, rydDislikes: Long) {
        val likes = if (rydLikes >= 0) rydLikes else info.likeCount
        val parts = ArrayList<String>()
        if (info.viewCount >= 0) {
            parts.add(JarvisUi.fmtViews(info.viewCount))
        }
        if (likes >= 0) parts.add("Páči sa " + fmtCount(likes))
        if (rydDislikes >= 0) parts.add("Nepáči sa " + fmtCount(rydDislikes))
        if (info.publishedText.isNotEmpty()) parts.add(info.publishedText)
        if (info.isLive) parts.add("LIVE")
        statsView.text = parts.joinToString(" · ")
    }

    private fun fmtCount(v: Long): String = when {
        v >= 1_000_000L -> "%.1f mil.".format(v / 1_000_000.0)
        v >= 1_000L -> "%.1f tis.".format(v / 1_000.0)
        else -> v.toString()
    }

    private fun renderDescription(info: StreamInfo) {
        descView.text = info.description
        descView.visibility = if (descVisible &&
            info.description.isNotEmpty()
        ) View.VISIBLE else View.GONE
    }

    private fun renderChapters() {
        chaptersRow.removeAllViews()
        if (chapters.isEmpty()) {
            chaptersRow.visibility = View.GONE
            return
        }
        chaptersRow.addView(
            JarvisUi.label(this, "Kapitoly", 16f, true, JarvisUi.TEXT)
        )
        val buttons = chapters.map { chapter ->
            JarvisUi.button(
                this,
                JarvisUi.fmtTime(chapter.startSec) + " " + chapter.title,
                tv
            ).apply {
                setOnClickListener {
                    player?.seekTo(chapter.startSec * 1000L)
                    player?.play()
                    status.text = "Kapitola: ${chapter.title}"
                }
            }
        }
        chaptersRow.addView(JarvisUi.controls(this, tv, buttons))
        chaptersRow.visibility = View.VISIBLE
    }

    private fun renderRelated() {
        relatedColumn.removeAllViews()
        if (related.isEmpty()) {
            relatedColumn.addView(
                JarvisUi.label(
                    this, "Súvisiace videá sa nepodarilo načítať.",
                    14f, false, JarvisUi.MUTED
                )
            )
            return
        }
        for (v in related.take(20)) relatedColumn.addView(videoCard(v))
    }

    /** Predvolený strop kvality z nastavení. */
    private fun applyQualityCap(info: StreamInfo): StreamInfo {
        val cap = prefs.getInt("yt_quality_cap", 0)
        if (cap <= 0 || info.videoVariants.isEmpty()) return info
        val variant = info.videoVariants.firstOrNull { it.height <= cap }
            ?: return info
        qualityHeight = variant.height
        return info.copy(
            videoOnlyUrl = variant.url,
            videoOrigin = variant.origin,
            videoHeight = variant.height
        )
    }

    private fun refreshPlaybackButtons() {
        if (!::speedBtn.isInitialized) return
        speedBtn.text = "Rýchlosť " +
            "${speeds[speedIndex]}×".replace(".0×", "×")
        qualityBtn.text = if (qualityHeight > 0) {
            "Kvalita ${qualityHeight}p"
        } else {
            val h = streamInfo?.videoHeight ?: 0
            if (h > 0) "Kvalita auto (${h}p)" else "Kvalita auto"
        }
        captionsBtn.text = if (captionIndex in captionTracks.indices) {
            "Titulky: " + captionTracks[captionIndex].label
        } else "Titulky vyp"
        repeatBtn.text = when (repeatMode) {
            1 -> "Opakovanie: všetko"
            2 -> "Opakovanie: jedno"
            else -> "Opakovanie vyp"
        }
        shuffleBtn.text = if (shuffle) "Náhodne zap" else "Náhodne vyp"
    }

    private fun cycleSpeed() {
        speedIndex = (speedIndex + 1) % speeds.size
        prefs.edit().putInt("yt_speed_idx", speedIndex).apply()
        player?.setPlaybackSpeed(speeds[speedIndex])
        refreshPlaybackButtons()
        status.text = "Rýchlosť prehrávania: ${speeds[speedIndex]}×"
    }

    private fun cycleQuality() {
        val info = streamInfo
        if (info != null && info.isLive) {
            status.text = "Pri live streame kvalitu riadi HLS automaticky."
            return
        }
        if (info == null || info.videoVariants.isEmpty()) {
            status.text = "Pre toto video nie sú dostupné varianty kvality."
            return
        }
        val heights = info.videoVariants.map { it.height }
        val currentHeight = if (qualityHeight > 0) qualityHeight
        else info.videoHeight
        val nextHeight = heights.firstOrNull { it < currentHeight }
            ?: heights.first()
        val variant = info.videoVariants.first { it.height == nextHeight }
        qualityHeight = nextHeight
        val updated = info.copy(
            videoOnlyUrl = variant.url,
            videoOrigin = variant.origin,
            videoHeight = variant.height
        )
        streamInfo = updated
        repIndex = 0
        val pos = player?.currentPosition?.coerceAtLeast(0) ?: 0L
        status.text = "Kvalita: ${nextHeight}p"
        refreshPlaybackButtons()
        startRep(updated, pos)
    }

    private fun cycleCaptions() {
        if (captionTracks.isEmpty()) {
            status.text = "Pre toto video nie sú dostupné titulky."
            return
        }
        captionIndex++
        if (captionIndex >= captionTracks.size) {
            captionIndex = -1
            captionCues = emptyList()
            captionView.visibility = View.GONE
            refreshPlaybackButtons()
            status.text = "Titulky vypnuté."
            return
        }
        val track = captionTracks[captionIndex]
        refreshPlaybackButtons()
        status.text = "Načítavam titulky: ${track.label}…"
        val videoId = current?.id
        exec.execute {
            val cues = YtSources.captionCues(track.url)
            main.post {
                if (isDestroyed || isFinishing || current?.id != videoId) {
                    return@post
                }
                captionCues = cues
                status.text = if (cues.isEmpty()) {
                    "Titulky sa nepodarilo načítať."
                } else "Titulky: ${track.label}"
            }
        }
    }

    private fun downloadCurrent() {
        val v = current ?: return
        val info = streamInfo
        if (info == null) {
            status.text = "Video sa ešte nenačítalo, skús o chvíľu."
            return
        }
        // Bez muxovania vieme stiahnuť progresívny stream (obraz+zvuk),
        // inak len zvuk. Najvyššia progresívna kvalita.
        val prog = info.progressiveVariants.firstOrNull()
        val url: String
        val ext: String
        val kind: String
        when {
            prog != null -> {
                url = prog.url; ext = "mp4"; kind = "video ${prog.height}p"
            }
            info.progressiveUrl.isNotEmpty() -> {
                url = info.progressiveUrl; ext = "mp4"; kind = "video"
            }
            info.audioUrl.isNotEmpty() -> {
                url = info.audioUrl; ext = "m4a"; kind = "len zvuk"
            }
            else -> {
                status.text = "Pre toto video nie je čo stiahnuť (len HLS/live)."
                return
            }
        }
        val safeTitle = v.title.replace(Regex("[^\\p{L}\\p{N} _-]"), "")
            .trim().take(60).ifEmpty { v.id }
        try {
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle("Jarvis YouTube: ${v.title}")
                .setDescription("Sťahovanie videa ($kind)")
                .setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                .setDestinationInExternalFilesDir(
                    this, Environment.DIRECTORY_DOWNLOADS,
                    "$safeTitle.${v.id}.$ext"
                )
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
            val dm = getSystemService(Context.DOWNLOAD_SERVICE)
                as DownloadManager
            dm.enqueue(request)
            status.text = "Sťahujem ($kind). Zoznam: Nastavenia → " +
                "Stiahnuté videá."
        } catch (_: Exception) {
            status.text = "Sťahovanie sa nepodarilo spustiť."
        }
    }

    private fun shareCurrent() {
        val v = current ?: return
        val url = "https://www.youtube.com/watch?v=${v.id}"
        try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE)
                as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("YouTube", url))
        } catch (_: Exception) { }
        try {
            val intent = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, v.title)
                .putExtra(Intent.EXTRA_TEXT, "${v.title}\n$url")
            startActivity(Intent.createChooser(intent, "Zdieľať video"))
        } catch (_: Exception) {
            status.text = "Odkaz skopírovaný do schránky: $url"
        }
    }

    private fun updateMiniBar() {
        if (!::miniBar.isInitialized) return
        val v = current
        val show = v != null && player != null &&
            playerScroll.visibility != View.VISIBLE &&
            prefBool("yt_miniplayer", true)
        miniBar.visibility = if (show) View.VISIBLE else View.GONE
        if (show && v != null) {
            miniTitle.text = "▶ " + titleView.text.toString().ifEmpty { v.title }
            miniPlayBtn.text = if (player?.isPlaying == true) "Pauza" else "Prehrať"
        }
    }

    private fun minimizePlayer() {
        savePosition()
        playerScroll.visibility = View.GONE
        listScroll.visibility = View.VISIBLE
        heading.text = lastSection
        searchRow.visibility = if (lastSection == "Hľadať") {
            View.VISIBLE
        } else View.GONE
        filterRow.visibility = searchRow.visibility
        status.text = ""
        updateMiniBar()
        if (miniBar.visibility != View.VISIBLE) {
            // Miniplayer vypnutý v nastaveniach: pauza ako predtým.
            player?.pause()
        }
    }

    private fun reopenPlayer() {
        if (current == null) return
        miniBar.visibility = View.GONE
        listScroll.visibility = View.GONE
        playerScroll.visibility = View.VISIBLE
        heading.text = "YouTube"
        searchRow.visibility = View.GONE
        filterRow.visibility = View.GONE
        suggestRow.visibility = View.GONE
        surfaceFrame.requestFocus()
    }

    /**
     * PiP vyžaduje android:supportsPictureInPicture v manifeste
     * (mimo tohto súboru). Bez neho enterPictureInPictureMode hodí
     * výnimku; vtedy necháme hrať zvuk na pozadí a povieme to nahlas.
     */
    private fun enterPipOrBackground() {
        setPrefBool("yt_background", true)
        if (Build.VERSION.SDK_INT >= 26 && !tv) {
            try {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                if (enterPictureInPictureMode(params)) return
            } catch (_: Exception) { }
        }
        status.text = "PiP nie je v manifeste povolené, video hrá na " +
            "pozadí (zvuk). Po návrate pokračuje tu."
        minimizePlayer()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!tv && player?.isPlaying == true &&
            prefBool("yt_background", false) &&
            Build.VERSION.SDK_INT >= 26
        ) {
            try {
                enterPictureInPictureMode(
                    PictureInPictureParams.Builder()
                        .setAspectRatio(Rational(16, 9)).build()
                )
            } catch (_: Exception) { }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        navBar.visibility = if (isInPictureInPictureMode) {
            View.GONE
        } else View.VISIBLE
        headerRow.visibility = navBar.visibility
        belowPlayer.visibility = navBar.visibility
        status.visibility = navBar.visibility
        if (!isInPictureInPictureMode && playerScroll.visibility != View.VISIBLE) {
            reopenPlayer()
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
        p.setPlaybackSpeed(speeds[speedIndex])
        boost.attach(p.audioSessionId)
    }

    private fun togglePlay() {
        val p = player ?: return
        if (p.isPlaying) {
            p.pause()
            savePosition()
        } else p.play()
        miniPlayBtn.text = if (p.isPlaying) "Pauza" else "Prehrať"
    }

    private fun seekBy(deltaMs: Long) {
        val p = player ?: return
        val target = (p.currentPosition + deltaMs).coerceAtLeast(0)
        val dur = p.duration
        p.seekTo(if (dur > 0) minOf(target, dur) else target)
    }

    private fun updateProgress() {
        val p = player ?: return
        val pos = p.currentPosition
        val dur = p.duration
        if (playerScroll.visibility == View.VISIBLE) {
            if (!seeking && dur > 0) seekBar.progress = (pos * 1000 / dur).toInt()
            val chapter = chapters.lastOrNull { it.startSec * 1000L <= pos }
            timeView.text = JarvisUi.fmtTime((pos / 1000).toInt()) + " / " +
                JarvisUi.fmtTime(if (dur > 0) (dur / 1000).toInt() else 0) +
                if (chapter != null) " · " + chapter.title else ""
        }
        // Titulky.
        if (captionCues.isNotEmpty() && captionIndex >= 0) {
            val posSec = pos / 1000.0
            val cue = captionCues.firstOrNull {
                posSec >= it.first && posSec < it.second
            }
            if (cue != null) {
                if (captionView.text.toString() != cue.third) {
                    captionView.text = cue.third
                }
                captionView.visibility = View.VISIBLE
            } else {
                captionView.visibility = View.GONE
            }
        }
        // Priebežné uloženie pozície (resume) každých ~5 s.
        val now = System.currentTimeMillis()
        if (p.isPlaying && now - lastPosSave > 5_000) {
            lastPosSave = now
            savePosition()
        }
        // SponsorBlock: automatické preskočenie, bez tlačidla.
        if (p.isPlaying && segments.isNotEmpty() &&
            prefBool("yt_sponsorblock", true)
        ) {
            val posSec = pos / 1000.0
            for ((start, end, category) in segments) {
                if (posSec >= start && posSec < end - 0.3) {
                    p.seekTo((end * 1000).toLong())
                    status.text = "SponsorBlock: preskočený úsek (" +
                        sponsorCategorySk(category) + ")."
                    break
                }
            }
        }
    }

    private fun sponsorCategorySk(category: String): String = when (category) {
        "sponsor" -> "sponzor"
        "selfpromo" -> "vlastná reklama"
        "interaction" -> "výzva na odber/like"
        "intro" -> "intro"
        "outro" -> "outro"
        "preview" -> "ukážka"
        "music_offtopic" -> "mimo hudby"
        else -> category
    }

    private fun setFullscreen(on: Boolean) {
        if (fullscreen == on && !on) {
            // aj tak obnov viditeľnosť nižšie
        }
        fullscreen = on
        navBar.visibility = if (on) View.GONE else View.VISIBLE
        headerRow.visibility = if (on) View.GONE else View.VISIBLE
        searchRow.visibility = View.GONE
        if (::filterRow.isInitialized) filterRow.visibility = View.GONE
        if (::suggestRow.isInitialized) suggestRow.visibility = View.GONE
        if (::miniBar.isInitialized && on) miniBar.visibility = View.GONE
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
        val name = defaultPlaylist()
        val arr = LocalJson.obj(prefs, "playlists").optJSONArray(name)
        var inside = false
        if (arr != null) {
            for (i in 0 until arr.length()) {
                if (arr.optJSONObject(i)?.optString("id") == v.id) inside = true
            }
        }
        playlistBtn.text = if (inside) "V playliste ✓" else "+ Playlist"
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
        val name = defaultPlaylist()
        val all = LocalJson.obj(prefs, "playlists")
        val old = all.optJSONArray(name) ?: JSONArray()
        val out = JSONArray()
        var found = false
        for (i in 0 until old.length()) {
            val o = old.optJSONObject(i) ?: continue
            if (o.optString("id") == v.id) { found = true; continue }
            out.put(o)
        }
        if (!found) out.put(LocalJson.videoToJson(v))
        all.put(name, out)
        LocalJson.saveObj(prefs, "playlists", all)
        status.text = if (found) {
            "Odstránené z playlistu „$name“."
        } else "Pridané do playlistu „$name“."
        refreshLocalButtons()
    }

    // ---------- Životný cyklus / klávesy ----------

    private fun onBackAction() {
        when {
            fullscreen -> setFullscreen(false)
            playerScroll.visibility == View.VISIBLE -> {
                // Návrat na pôvodný zoznam (bez nového načítania);
                // s miniplayerom video hrá ďalej.
                minimizePlayer()
            }
            else -> {
                savePosition()
                finish()
            }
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
            KeyEvent.KEYCODE_MEDIA_NEXT -> { playNext(auto = false); return true }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                if (queueIndex > 0) {
                    queueIndex--
                    playVideo(queue[queueIndex])
                } else seekBy(-10_000)
                return true
            }
            KeyEvent.KEYCODE_CAPTIONS -> { cycleCaptions(); return true }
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
        savePosition()
        // Pozadie/PiP: bez foreground service (mimo tohto súboru) môže
        // systém proces po čase zabiť; prehrávanie aspoň nezastavíme sami.
        val keepPlaying = prefBool("yt_background", false) ||
            (Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode)
        if (!keepPlaying) {
            main.removeCallbacks(ticker)
            player?.pause()
        }
    }

    override fun onDestroy() {
        savePosition()
        main.removeCallbacks(ticker)
        boost.release()
        try { player?.release() } catch (_: Exception) { }
        player = null
        exec.shutdownNow()
        super.onDestroy()
    }
}
