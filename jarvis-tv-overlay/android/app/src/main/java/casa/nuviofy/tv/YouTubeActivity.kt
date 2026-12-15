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
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

// YouTube bez reklám a bez účtu cez verejné Invidious inštancie.
// Žiadne osobné údaje sa neposielajú; von ide len hľadaný text (Invidious),
// ID videa (SponsorBlock / komentáre) a názov skladby (texty piesní v Music).
// Páči sa / odbery / história / playlisty sú len lokálne v SharedPreferences.
// Zdieľané helpery (JarvisUi, Invidious, LocalJson, Thumbs, VolumeBoost)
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
    val views: Long
)

internal data class StreamInfo(
    val progressiveUrl: String,
    val audioUrl: String,
    val title: String,
    val author: String,
    val authorId: String,
    val lengthSec: Int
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
    fun get(url: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 12000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "JarvisTV/1.0 (Android)")
            conn.setRequestProperty("Accept", "application/json")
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

internal object Invidious {
    // Verejné inštancie; poradie = preferencia, pri chybe sa skúša ďalšia.
    // Dostupnosť sa mení, preto fallback a zapamätanie poslednej funkčnej.
    private val instances = listOf(
        "https://inv.nadeko.net",
        "https://invidious.nerdvpn.de",
        "https://invidious.jing.rocks",
        "https://yt.artemislena.eu",
        "https://invidious.privacyredirect.com",
        "https://invidious.reallyaweso.me",
        "https://invidious.0011.lt",
        "https://inv.tux.pizza"
    )

    @Volatile
    private var lastGood: String? = null

    private fun fetch(path: String): String? {
        val ordered = ArrayList<String>()
        lastGood?.let { ordered.add(it) }
        for (i in instances) if (i != lastGood) ordered.add(i)
        for (base in ordered) {
            val body = Net.get(base + path)
            val t = body?.trim()
            if (!t.isNullOrEmpty() && (t.startsWith("{") || t.startsWith("["))) {
                lastGood = base
                return body
            }
        }
        return null
    }

    private fun thumbOf(o: JSONObject): String {
        val arr = o.optJSONArray("videoThumbnails") ?: return ""
        var best = ""
        var bestW = -1
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            val url = t.optString("url")
            if (url.isEmpty()) continue
            val w = t.optInt("width", 0)
            // Cieľ ~320 px: najbližšia šírka k 320 zhora/zdola.
            if (best.isEmpty() || kotlin.math.abs(w - 320) < kotlin.math.abs(bestW - 320)) {
                best = url; bestW = w
            }
        }
        return best
    }

    private fun parseVideo(o: JSONObject): YtVideo? {
        val id = o.optString("videoId")
        if (id.isEmpty()) return null
        val type = o.optString("type")
        if (type.isNotEmpty() && type != "video") return null
        return YtVideo(
            id = id,
            title = o.optString("title").ifEmpty { "(bez názvu)" },
            author = o.optString("author"),
            authorId = o.optString("authorId"),
            lengthSec = o.optInt("lengthSeconds", 0),
            thumbUrl = thumbOf(o),
            views = o.optLong("viewCount", 0L)
        )
    }

    private fun parseList(body: String?): List<YtVideo> {
        if (body.isNullOrEmpty()) return emptyList()
        val out = ArrayList<YtVideo>()
        try {
            val t = body.trim()
            val arr: JSONArray = if (t.startsWith("[")) JSONArray(t) else {
                val o = JSONObject(t)
                o.optJSONArray("videos") ?: o.optJSONArray("results") ?: JSONArray()
            }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                parseVideo(o)?.let { out.add(it) }
            }
        } catch (_: Exception) { }
        return out
    }

    fun trending(): List<YtVideo> =
        parseList(fetch("/api/v1/trending?region=SK&type=default"))

    fun search(query: String): List<YtVideo> =
        parseList(fetch("/api/v1/search?q=" + Net.enc(query) + "&type=video&region=SK"))

    fun channelVideos(authorId: String): List<YtVideo> =
        parseList(fetch("/api/v1/channels/" + Net.enc(authorId) + "/videos"))

    fun details(videoId: String): StreamInfo? {
        val body = fetch("/api/v1/videos/" + Net.enc(videoId)) ?: return null
        return try {
            val o = JSONObject(body)
            // Progresívne (video+audio v jednom) streamy pre Media3.
            var progressive = ""
            var bestHeight = -1
            val fs = o.optJSONArray("formatStreams")
            if (fs != null) {
                for (i in 0 until fs.length()) {
                    val f = fs.optJSONObject(i) ?: continue
                    val url = f.optString("url")
                    if (url.isEmpty()) continue
                    val q = f.optString("qualityLabel") // napr. "720p"
                    val height = q.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 // "720p60" -> 720
                    val score = when {
                        height in 1..720 -> height          // do 720p: vyššie je lepšie
                        height > 720 -> 1440 - height       // nad 720p penalizuj
                        else -> 1
                    }
                    if (score > bestHeight) { bestHeight = score; progressive = url }
                }
            }
            // Samostatné audio (adaptívne) pre Music / režim Zvuk.
            var audio = ""
            var bestBitrate = -1L
            val af = o.optJSONArray("adaptiveFormats")
            if (af != null) {
                for (i in 0 until af.length()) {
                    val f = af.optJSONObject(i) ?: continue
                    val type = f.optString("type")
                    if (!type.startsWith("audio")) continue
                    val url = f.optString("url")
                    if (url.isEmpty()) continue
                    var br = f.optString("bitrate").toLongOrNull() ?: 0L
                    if (type.contains("mp4")) br += 1_000_000L // preferuj mp4/aac
                    if (br > bestBitrate) { bestBitrate = br; audio = url }
                }
            }
            if (progressive.isEmpty() && audio.isEmpty()) null else StreamInfo(
                progressiveUrl = progressive,
                audioUrl = audio,
                title = o.optString("title"),
                author = o.optString("author"),
                authorId = o.optString("authorId"),
                lengthSec = o.optInt("lengthSeconds", 0)
            )
        } catch (_: Exception) {
            null
        }
    }

    /** Vráti zoznam (autor, text) alebo prázdny zoznam. */
    fun comments(videoId: String): List<Pair<String, String>> {
        val body = fetch("/api/v1/comments/" + Net.enc(videoId)) ?: return emptyList()
        val out = ArrayList<Pair<String, String>>()
        try {
            val arr = JSONObject(body).optJSONArray("comments") ?: return emptyList()
            for (i in 0 until minOf(arr.length(), 50)) {
                val c = arr.optJSONObject(i) ?: continue
                val author = c.optString("author")
                val content = c.optString("content")
                if (content.isEmpty()) continue
                val likes = c.optLong("likeCount", 0L)
                val whenText = c.optString("publishedText")
                val meta = listOf(whenText, if (likes > 0) "+ $likes" else "")
                    .filter { it.isNotEmpty() }.joinToString(" · ")
                out.add(author to if (meta.isEmpty()) content else "$content\n$meta")
            }
        } catch (_: Exception) { }
        return out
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
                    o.optString("thumbUrl"), o.optLong("views", 0L)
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
                    conn.setRequestProperty("User-Agent", "JarvisTV/1.0 (Android)")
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

        val controls = LinearLayout(this)
        controls.orientation = LinearLayout.HORIZONTAL
        playBtn = JarvisUi.button(this, "Pauza", tv)
        playBtn.setOnClickListener { togglePlay() }
        controls.addView(playBtn)
        val back10 = JarvisUi.button(this, "−10 s", tv)
        back10.setOnClickListener { seekBy(-10_000) }
        controls.addView(back10)
        val fwd10 = JarvisUi.button(this, "+10 s", tv)
        fwd10.setOnClickListener { seekBy(10_000) }
        controls.addView(fwd10)
        val fsBtn = JarvisUi.button(this, "Celá obrazovka", tv)
        fsBtn.setOnClickListener { setFullscreen(!fullscreen) }
        controls.addView(fsBtn)
        volumeBtn = JarvisUi.button(this, "Zvuk 100 %", tv)
        volumeBtn.setOnClickListener {
            volumeBtn.text = "Zvuk ${boost.cycle()} %"
        }
        controls.addView(volumeBtn)
        likeBtn = JarvisUi.button(this, "Páči sa", tv)
        likeBtn.setOnClickListener { setLike(1) }
        controls.addView(likeBtn)
        dislikeBtn = JarvisUi.button(this, "Nepáči sa", tv)
        dislikeBtn.setOnClickListener { setLike(-1) }
        controls.addView(dislikeBtn)
        subBtn = JarvisUi.button(this, "Odoberať", tv)
        subBtn.setOnClickListener { toggleSubscribe() }
        controls.addView(subBtn)
        playlistBtn = JarvisUi.button(this, "+ Playlist", tv)
        playlistBtn.setOnClickListener { togglePlaylist() }
        controls.addView(playlistBtn)
        val commentsBtn = JarvisUi.button(this, "Komentáre", tv)
        commentsBtn.setOnClickListener {
            commentsVisible = !commentsVisible
            commentsColumn.visibility = if (commentsVisible) View.VISIBLE else View.GONE
        }
        controls.addView(commentsBtn)
        val controlsScroll = HorizontalScrollView(this)
        controlsScroll.isHorizontalScrollBarEnabled = false
        controlsScroll.addView(controls)
        belowPlayer.addView(controlsScroll)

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
                loadAsync({ Invidious.trending() }, "Trendy sa nepodarilo načítať. Skontroluj internet a skús znova.")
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
        loadAsync({ Invidious.search(q) }, "Nič sa nenašlo alebo sú všetky zdroje nedostupné.")
    }

    private fun loadAsync(fetch: () -> List<YtVideo>, emptyText: String) {
        exec.execute {
            val videos = try { fetch() } catch (_: Exception) { emptyList() }
            main.post {
                if (isDestroyed || isFinishing) return@post
                status.text = if (videos.isEmpty()) emptyText else ""
                showList(videos, emptyText)
            }
        }
    }

    private fun showList(
        videos: List<YtVideo>,
        emptyText: String,
        actionLabel: String? = null,
        action: (() -> Unit)? = null
    ) {
        listColumn.removeAllViews()
        if (actionLabel != null && action != null && videos.isNotEmpty()) {
            val b = JarvisUi.button(this, actionLabel, tv)
            b.setOnClickListener { action() }
            listColumn.addView(b)
        }
        if (videos.isEmpty()) {
            val t = JarvisUi.label(this, emptyText, 16f, false, JarvisUi.MUTED)
            t.setPadding(0, JarvisUi.dp(this, 16), 0, 0)
            listColumn.addView(t)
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
            v.author, JarvisUi.fmtTime(v.lengthSec), JarvisUi.fmtViews(v.views)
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
            row.setOnClickListener {
                heading.text = name
                status.text = "Načítavam videá kanála…"
                loadAsync({ Invidious.channelVideos(id) }, "Videá kanála sa nepodarilo načítať.")
            }
            listColumn.addView(row)
        }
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
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                boost.attach(audioSessionId)
            }

            override fun onPlayerError(error: PlaybackException) {
                status.text = "Prehrávanie zlyhalo. Zdroj možno odmietol stream, skús iné video."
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

        exec.execute {
            val info = Invidious.details(v.id)
            val segs = Invidious.sponsorSegments(v.id)
            main.post {
                if (isDestroyed || isFinishing || current?.id != v.id) return@post
                segments = segs
                if (info == null || info.progressiveUrl.isEmpty()) {
                    status.text = "Video sa nepodarilo načítať z dostupných zdrojov. Skús znova o chvíľu."
                    return@post
                }
                if (info.title.isNotEmpty()) titleView.text = info.title
                if (info.author.isNotEmpty()) authorView.text = info.author
                if (current != null && info.authorId.isNotEmpty()) {
                    current = current!!.copy(
                        author = info.author.ifEmpty { current!!.author },
                        authorId = info.authorId
                    )
                    refreshLocalButtons()
                }
                status.text = if (segs.isNotEmpty()) {
                    "SponsorBlock aktívny (${segs.size} úsekov sa preskočí automaticky)."
                } else ""
                val p = ensurePlayer()
                p.setMediaItem(MediaItem.fromUri(info.progressiveUrl))
                p.prepare()
                p.playWhenReady = true
                boost.attach(p.audioSessionId)
            }
        }
        exec.execute {
            val comments = Invidious.comments(v.id)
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
