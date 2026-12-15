package casa.nuviofy.tv

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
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
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import org.json.JSONArray
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

// Hudba bez reklám a bez účtu: hľadanie cez verejné Piped + Invidious
// inštancie (zdieľaný YtSources klient z YouTubeActivity.kt, paralelný
// race s deadline), texty piesní z lrclib.net.
// Režimy Zvuk / Video / Text piesne; zvuk hrá ďalej aj po odchode z
// prehrávača do zoznamu a po prepnutí aplikácie do pozadia (player žije
// v aktivite; bez foreground service, takže systém/OEM ho pri nedostatku
// pamäte môže ukončiť a notifikácia sa nezobrazuje).
// Playlist a história sú len lokálne v SharedPreferences.

class MusicActivity : Activity() {

    private enum class Mode { AUDIO, VIDEO, LYRICS }

    private val main = Handler(Looper.getMainLooper())
    private val exec: ExecutorService = Executors.newFixedThreadPool(4)
    private val prefs: SharedPreferences by lazy {
        getSharedPreferences("jarvis_music", Context.MODE_PRIVATE)
    }

    private var tv = false
    private var player: ExoPlayer? = null
    private val boost = VolumeBoost()
    private var queue: List<YtVideo> = emptyList()
    private var queueIndex = -1
    private var current: YtVideo? = null
    private var stream: StreamInfo? = null
    private var mode = Mode.AUDIO
    private var seeking = false
    private var lyricsForId = ""
    private var lastSection = "Domov"
    private var repIndex = 0
    private var loadGen = 0

    private lateinit var heading: TextView
    private lateinit var status: TextView
    private lateinit var searchRow: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var nowPlayingBtn: Button
    private lateinit var listScroll: ScrollView
    private lateinit var listColumn: LinearLayout
    private lateinit var playerScroll: ScrollView
    private lateinit var surfaceFrame: FrameLayout
    private lateinit var surfaceView: SurfaceView
    private lateinit var coverView: ImageView
    private lateinit var lyricsScroll: ScrollView
    private lateinit var lyricsView: TextView
    private lateinit var titleView: TextView
    private lateinit var authorView: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var timeView: TextView
    private lateinit var playBtn: Button
    private lateinit var volumeBtn: Button
    private lateinit var playlistBtn: Button
    private lateinit var retryBtn: Button
    private val modeButtons = HashMap<Mode, Button>()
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
        handleQaIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleQaIntent(intent)
    }

    private fun handleQaIntent(intent: Intent?) {
        val id = intent?.getStringExtra("jarvis_qa_music")
            ?: intent?.getStringExtra("jarvis_qa_video") ?: return
        if (id.isBlank()) return
        queue = listOf(YtVideo(id, "QA", "", "", 0,
            "https://i.ytimg.com/vi/$id/mqdefault.jpg", 0))
        playAt(0)
    }

    // ---------- UI ----------

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = if (tv) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        root.setBackgroundColor(JarvisUi.BG)

        val navBar = LinearLayout(this)
        navBar.orientation = if (tv) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        navBar.setBackgroundColor(Color.rgb(20, 21, 26))
        if (tv) {
            val logo = JarvisUi.label(this, "Hudba", 22f, true, JarvisUi.TEXT)
            logo.setPadding(JarvisUi.dp(this, 16), JarvisUi.dp(this, 20), 0, JarvisUi.dp(this, 16))
            navBar.addView(logo)
        }
        for (name in listOf("Domov", "Hľadať", "Playlist", "História")) {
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
                b.setPadding(
                    JarvisUi.dp(this, 2), JarvisUi.dp(this, 10),
                    JarvisUi.dp(this, 2), JarvisUi.dp(this, 10)
                )
                navBar.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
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

        val headerRow = LinearLayout(this)
        headerRow.orientation = LinearLayout.HORIZONTAL
        headerRow.gravity = Gravity.CENTER_VERTICAL
        heading = JarvisUi.label(this, "Domov", if (tv) 26f else 20f, true, JarvisUi.TEXT)
        headerRow.addView(heading, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        nowPlayingBtn = JarvisUi.button(this, "Teraz hrá", tv)
        nowPlayingBtn.visibility = View.GONE
        nowPlayingBtn.setOnClickListener { showPlayer() }
        headerRow.addView(nowPlayingBtn)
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
        searchInput.hint = "Hľadať skladbu alebo interpreta…"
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
        searchRow.addView(searchInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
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
        content.addView(frame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        if (tv) {
            root.addView(content, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        } else {
            root.addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            root.addView(
                navBar, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        setContentView(root)
    }

    private fun buildPlayer(frame: FrameLayout) {
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL

        // Režim Video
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
        surfaceFrame.visibility = View.GONE
        column.addView(
            surfaceFrame, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, JarvisUi.dp(this, if (tv) 420 else 220)
            )
        )

        // Režim Zvuk: veľký obrázok
        coverView = ImageView(this)
        coverView.scaleType = ImageView.ScaleType.CENTER_CROP
        coverView.setBackgroundColor(Color.rgb(40, 42, 50))
        column.addView(
            coverView, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, JarvisUi.dp(this, if (tv) 360 else 220)
            )
        )

        // Režim Text piesne
        lyricsView = JarvisUi.label(this, "", if (tv) 18f else 16f, false, JarvisUi.TEXT)
        lyricsView.setPadding(JarvisUi.dp(this, 12), JarvisUi.dp(this, 12), JarvisUi.dp(this, 12), JarvisUi.dp(this, 12))
        lyricsScroll = ScrollView(this)
        lyricsScroll.background = JarvisUi.focusBg(this)
        lyricsScroll.isFocusable = true
        lyricsScroll.addView(lyricsView)
        lyricsScroll.visibility = View.GONE
        column.addView(
            lyricsScroll, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, JarvisUi.dp(this, if (tv) 360 else 260)
            )
        )

        titleView = JarvisUi.label(this, "", if (tv) 20f else 16f, true, JarvisUi.TEXT)
        titleView.setPadding(0, JarvisUi.dp(this, 10), 0, 0)
        column.addView(titleView)
        authorView = JarvisUi.label(this, "", 14f, false, JarvisUi.MUTED)
        column.addView(authorView)

        val modeRow = LinearLayout(this)
        modeRow.orientation = LinearLayout.HORIZONTAL
        val modes = listOf(Mode.AUDIO to "Zvuk", Mode.VIDEO to "Video", Mode.LYRICS to "Text piesne")
        for ((m, label) in modes) {
            val b = JarvisUi.button(this, label, tv)
            b.setOnClickListener { setMode(m) }
            modeButtons[m] = b
            if (tv) modeRow.addView(b) else modeRow.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        column.addView(modeRow)

        val seekRow = LinearLayout(this)
        seekRow.orientation = LinearLayout.HORIZONTAL
        seekRow.gravity = Gravity.CENTER_VERTICAL
        seekBar = SeekBar(this)
        seekBar.max = 1000
        seekBar.isFocusable = true
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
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
        column.addView(seekRow)

        val controlButtons = ArrayList<Button>()
        val prevBtn = JarvisUi.button(this, "Predchádzajúca", tv)
        prevBtn.setOnClickListener { playRelative(-1) }
        controlButtons.add(prevBtn)
        playBtn = JarvisUi.button(this, "Pauza", tv)
        playBtn.setOnClickListener { togglePlay() }
        controlButtons.add(playBtn)
        val nextBtn = JarvisUi.button(this, "Ďalšia", tv)
        nextBtn.setOnClickListener { playRelative(1) }
        controlButtons.add(nextBtn)
        volumeBtn = JarvisUi.button(this, "Zvuk 100 %", tv)
        volumeBtn.setOnClickListener { volumeBtn.text = "Zvuk ${boost.cycle()} %" }
        controlButtons.add(volumeBtn)
        playlistBtn = JarvisUi.button(this, "+ Playlist", tv)
        playlistBtn.setOnClickListener {
            val v = current ?: return@setOnClickListener
            LocalJson.toggle(prefs, "playlist", v)
            refreshPlaylistBtn()
        }
        controlButtons.add(playlistBtn)
        retryBtn = JarvisUi.button(this, "Skúsiť znova", tv)
        retryBtn.visibility = View.GONE
        retryBtn.setOnClickListener {
            if (queueIndex in queue.indices) playAt(queueIndex)
        }
        controlButtons.add(retryBtn)
        column.addView(JarvisUi.controls(this, tv, controlButtons))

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
        // Hudba hrá ďalej aj v zozname; návrat cez „Teraz hrá“.
        playerScroll.visibility = View.GONE
        listScroll.visibility = View.VISIBLE
        heading.text = name
        searchRow.visibility = if (name == "Hľadať") View.VISIBLE else View.GONE
        nowPlayingBtn.visibility = if (current != null) View.VISIBLE else View.GONE
        for ((key, b) in navButtons) {
            b.setTextColor(if (key == name) JarvisUi.ACCENT else JarvisUi.TEXT)
        }
        when (name) {
            "Domov" -> {
                status.text = "Načítavam trendy…"
                loadAsync(
                    { YtSources.trending(music = true) },
                    "Trendy sa nepodarilo načítať. Skontroluj internet a skús znova."
                ) { showSection("Domov") }
            }
            "Hľadať" -> {
                status.text = "Zadaj skladbu alebo interpreta."
                listColumn.removeAllViews()
                searchInput.requestFocus()
            }
            "Playlist" -> showList(
                LocalJson.videos(prefs, "playlist"),
                "Playlist je prázdny. Pri skladbe stlač „+ Playlist“."
            )
            "História" -> showList(
                LocalJson.videos(prefs, "history"),
                "História je prázdna.",
                "Vymazať históriu"
            ) {
                prefs.edit().remove("history").apply()
                showSection("História")
            }
        }
        if (name != "Hľadať") navButtons[name]?.requestFocus()
    }

    private fun doSearch() {
        val q = searchInput.text.toString().trim()
        if (q.isEmpty()) return
        status.text = "Hľadám: $q"
        loadAsync(
            { YtSources.search(q, music = true) },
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
        queue = videos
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
        videos.forEachIndexed { index, v -> listColumn.addView(trackCard(v, index)) }
    }

    private fun trackCard(v: YtVideo, index: Int): View {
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
        card.setOnClickListener { playAt(index) }

        val thumb = ImageView(this)
        thumb.scaleType = ImageView.ScaleType.CENTER_CROP
        thumb.setBackgroundColor(Color.rgb(40, 42, 50))
        card.addView(
            thumb, LinearLayout.LayoutParams(
                JarvisUi.dp(this, if (tv) 160 else 112),
                JarvisUi.dp(this, if (tv) 90 else 63)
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
        // Live sa v Hudbe z trendov filtruje (YtSources.trending),
        // z hľadania/playlistu hrá cez HLS – označ ho, nech je to jasné.
        val meta = listOf(
            v.author,
            if (v.isLive) "LIVE" else JarvisUi.fmtTime(v.lengthSec)
        ).filter { it.isNotEmpty() }.joinToString(" · ")
        texts.addView(JarvisUi.label(this, meta, 13f, false, JarvisUi.MUTED))
        card.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return card
    }

    // ---------- Prehrávanie ----------

    private fun showPlayer() {
        listScroll.visibility = View.GONE
        searchRow.visibility = View.GONE
        playerScroll.visibility = View.VISIBLE
        heading.text = "Hudba"
        playBtn.requestFocus()
    }

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        val p = ExoPlayer.Builder(this).build()
        p.setVideoSurfaceView(surfaceView)
        p.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playBtn.text = if (isPlaying) "Pauza" else "Prehrať"
                if (isPlaying) status.text = ""
                Log.i("jarvis-music", "playing=$isPlaying id=${current?.id} pos=${player?.currentPosition}")
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) playRelative(1)
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                boost.attach(audioSessionId)
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w("jarvis-music", "error id=${current?.id} rep=$repIndex code=${error.errorCode} cause=${error.cause} ${error.message}")
                val info = stream
                val reps = if (info == null) emptyList()
                else StreamPlayer.reps(info, videoMode = mode == Mode.VIDEO)
                if (info != null && repIndex + 1 < reps.size) {
                    repIndex++
                    status.text = "Zdroj zlyhal, skúšam ďalší stream…"
                    startStream(p.currentPosition.coerceAtLeast(0), true)
                } else {
                    status.text = "Prehrávanie zlyhalo. Zdroj možno odmietol stream, skús znova alebo inú skladbu."
                    retryBtn.visibility = View.VISIBLE
                }
            }
        })
        player = p
        return p
    }

    private fun playAt(index: Int) {
        val v = queue.getOrNull(index) ?: return
        queueIndex = index
        current = v
        stream = null
        repIndex = 0
        retryBtn.visibility = View.GONE
        lyricsForId = ""
        showPlayer()
        titleView.text = v.title
        authorView.text = v.author
        status.text = "Načítavam skladbu…"
        lyricsView.text = ""
        Thumbs.load(v.thumbUrl, coverView, exec, main)
        refreshPlaylistBtn()
        refreshModeButtons()
        LocalJson.pushFront(prefs, "history", v, 100)

        exec.execute {
            val info = YtSources.details(v.id)
            main.post {
                if (isDestroyed || isFinishing || current?.id != v.id) return@post
                if (info == null) Log.w("jarvis-music", "details-null id=${v.id}")
                if (info == null ||
                    StreamPlayer.reps(info, videoMode = mode == Mode.VIDEO).isEmpty()
                ) {
                    status.text = "Skladbu sa nepodarilo načítať z dostupných zdrojov. Skús znova o chvíľu."
                    retryBtn.visibility = View.VISIBLE
                    retryBtn.requestFocus()
                    return@post
                }
                stream = info
                if (info.title.isNotEmpty()) titleView.text = info.title
                if (info.author.isNotEmpty()) authorView.text = info.author
                status.text = ""
                startStream(0L, true)
                if (mode == Mode.LYRICS) loadLyrics()
            }
        }
    }

    private fun playRelative(delta: Int) {
        if (queue.isEmpty()) return
        val next = queueIndex + delta
        if (next in queue.indices) playAt(next)
        else status.text = if (delta > 0) "Koniec zoznamu." else "Začiatok zoznamu."
    }

    /** Spustí stream podľa režimu; zachová pozíciu a stav prehrávania. */
    private fun startStream(positionMs: Long, play: Boolean) {
        val info = stream ?: return
        val reps = StreamPlayer.reps(info, videoMode = mode == Mode.VIDEO)
        val rep = reps.getOrNull(repIndex)
        if (rep == null) {
            status.text = "Pre tento režim nie je dostupný stream."
            retryBtn.visibility = View.VISIBLE
            return
        }
        Log.i("jarvis-music", "play id=${current?.id} rep=$rep mode=$mode audioOrigin=${info.audioOrigin} progressiveOrigin=${info.progressiveOrigin}")
        val p = ensurePlayer()
        p.setMediaSource(StreamPlayer.build(info, rep), positionMs)
        p.prepare()
        p.playWhenReady = play
        boost.attach(p.audioSessionId)
    }

    private fun setMode(newMode: Mode) {
        val old = mode
        mode = newMode
        surfaceFrame.visibility = if (newMode == Mode.VIDEO) View.VISIBLE else View.GONE
        coverView.visibility = if (newMode == Mode.AUDIO) View.VISIBLE else View.GONE
        lyricsScroll.visibility = if (newMode == Mode.LYRICS) View.VISIBLE else View.GONE
        refreshModeButtons()
        if (newMode == Mode.LYRICS) loadLyrics()
        if (stream == null || current == null) return
        // Zvuk <-> Text piesne používajú ten istý audio stream: bez reštartu.
        val oldIsAudio = old != Mode.VIDEO
        val newIsAudio = newMode != Mode.VIDEO
        if (oldIsAudio == newIsAudio) return
        repIndex = 0
        val p = player ?: return
        startStream(p.currentPosition.coerceAtLeast(0), p.playWhenReady)
    }

    private fun refreshModeButtons() {
        for ((m, b) in modeButtons) {
            b.setTextColor(if (m == mode) JarvisUi.ACCENT else JarvisUi.TEXT)
        }
    }

    private fun refreshPlaylistBtn() {
        val v = current ?: return
        playlistBtn.text = if (LocalJson.contains(prefs, "playlist", v.id)) {
            "V playliste"
        } else "+ Playlist"
    }

    private fun togglePlay() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    private fun updateProgress() {
        val p = player ?: return
        val pos = p.currentPosition
        val dur = p.duration
        if (!seeking && dur > 0) seekBar.progress = (pos * 1000 / dur).toInt()
        timeView.text = JarvisUi.fmtTime((pos / 1000).toInt()) + " / " +
            JarvisUi.fmtTime(if (dur > 0) (dur / 1000).toInt() else 0)
    }

    // ---------- Text piesne (lrclib.net) ----------

    private fun loadLyrics() {
        val v = current ?: return
        if (lyricsForId == v.id && lyricsView.text.isNotEmpty()) return
        lyricsForId = v.id
        lyricsView.text = "Hľadám text piesne…"
        val query = cleanTitle(v.title)
        exec.execute {
            var text = ""
            val body = Net.get("https://lrclib.net/api/search?q=" + Net.enc(query))
            if (!body.isNullOrEmpty()) {
                try {
                    val arr = JSONArray(body)
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val plain = o.optString("plainLyrics")
                        if (plain.isNotEmpty()) { text = plain; break }
                        val synced = o.optString("syncedLyrics")
                        if (synced.isNotEmpty()) {
                            text = synced.replace(Regex("\\[[0-9:.]+\\]\\s*"), "")
                            break
                        }
                    }
                } catch (_: Exception) { }
            }
            main.post {
                if (isDestroyed || isFinishing || current?.id != v.id) return@post
                lyricsView.text = text.ifEmpty { "Text piesne sa nenašiel." }
                lyricsScroll.scrollTo(0, 0)
            }
        }
    }

    private fun cleanTitle(title: String): String {
        var t = title
        t = t.replace(Regex("\\[[^\\]]*\\]"), " ")
        t = t.replace(Regex("\\([^)]*\\)"), " ")
        t = t.replace(
            Regex("(?i)official\\s*(music\\s*)?(video|audio|lyric\\s*video)?"), " "
        )
        t = t.replace(Regex("\\s+"), " ").trim(' ', '-', '–', '|')
        return t.ifEmpty { title }
    }

    // ---------- Životný cyklus / klávesy ----------

    private fun onBackAction() {
        if (playerScroll.visibility == View.VISIBLE) {
            // Späť na pôvodný zoznam (fronta ostáva), hudba hrá ďalej.
            playerScroll.visibility = View.GONE
            listScroll.visibility = View.VISIBLE
            heading.text = lastSection
            searchRow.visibility = if (lastSection == "Hľadať") View.VISIBLE else View.GONE
            nowPlayingBtn.visibility = if (current != null) View.VISIBLE else View.GONE
            status.text = ""
        } else {
            finish()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_BACK -> { onBackAction(); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { togglePlay(); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { player?.play(); return true }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> { player?.pause(); return true }
            KeyEvent.KEYCODE_MEDIA_NEXT -> { playRelative(1); return true }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { playRelative(-1); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onStart() {
        super.onStart()
        main.removeCallbacks(ticker)
        main.post(ticker)
    }

    override fun onStop() {
        // Zámerne bez pauzy: zvuk má pokračovať na pozadí.
        main.removeCallbacks(ticker)
        super.onStop()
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
