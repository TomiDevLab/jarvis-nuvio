package com.opentune.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.Normalizer

/**
 * Android Auto content that does not belong to Music (YouTube and
 * films/series, audio-only while driving).
 *
 * Dependency inversion: the app module depends on this core module, so core
 * cannot call app code (YouTube store/extractor, stream repository). Core
 * defines this provider contract and [CarLibrary] merges whatever provider
 * the app registers in [CarExternalProviders] into the car browsing tree,
 * search and voice play. With no provider registered (watch/TV builds of
 * core, unit tests) the car tree is exactly the Music tree as before.
 *
 * Everything a provider hands out is audio-only: [CarResolved] candidates are
 * played by the media session with the video track disabled and no video
 * surface exists in Android Auto at all.
 */

/** One browsable folder or playable item from an external (non-Music) source. */
data class CarEntry(
    /** Stable id, prefixed by the provider (e.g. `car:yt:video:<id>`). */
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val artworkUrl: String? = null,
    val browsable: Boolean = false,
    /** Section heading Android Auto groups this row under, if any. */
    val group: String? = null,
)

/** One playable stream candidate; later candidates are failover for earlier ones. */
data class CarCandidate(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val mimeType: String? = null,
)

/** A resolved external item: ordered failover candidates plus where to start. */
data class CarResolved(
    val candidates: List<CarCandidate>,
    val startPositionMs: Long = 0L,
)

enum class CarVoiceKind { MUSIC, YOUTUBE, FILM }

interface CarExternalProvider {
    /**
     * Children of [parentId] when it belongs to this provider, or null when
     * it does not (so [CarLibrary] falls back to the Music tree).
     */
    suspend fun children(parentId: String): List<CarEntry>?

    /** Search results for [kind] (YOUTUBE or FILM; MUSIC is core's own). */
    suspend fun search(query: String, kind: CarVoiceKind): List<CarEntry>

    /** Best single match for a spoken request, or null when nothing matches. */
    suspend fun voice(query: String, kind: CarVoiceKind): CarEntry?

    /** Resolve a playable entry id to audio stream candidates, or null. */
    suspend fun resolve(entryId: String): CarResolved?
}

/** Registry the app fills at startup; read by [CarLibrary] and the service. */
object CarExternalProviders {
    @Volatile
    var provider: CarExternalProvider? = null
        private set

    fun register(provider: CarExternalProvider?) {
        this.provider = provider
    }

    /**
     * App hook run when the playback service starts without an activity
     * (Android Auto, widget): the app initializes the Music module there,
     * which it otherwise does lazily when Music is opened. Idempotent on
     * the app side.
     */
    @Volatile
    var serviceInitHook: (() -> Unit)? = null

    /** True for ids an external provider owns (`car:yt:…`, `car:film:…`). */
    fun isExternalId(mediaId: String): Boolean =
        mediaId.startsWith("car:yt:") || mediaId.startsWith("car:film:")
}

/**
 * Whether a car host is currently connected, as far as core can tell: the
 * Android Auto host (gearhead) holding a media-session connection. The app
 * combines this with the platform CarConnection/UiMode signals for the
 * phone-side video gate; core only reports what the session sees.
 */
object CarConnectionSignal {
    private val _gearheadConnected = MutableStateFlow(false)
    val gearheadConnected: StateFlow<Boolean> = _gearheadConnected.asStateFlow()

    fun setGearheadConnected(connected: Boolean) {
        _gearheadConnected.value = connected
    }

    /** Android Auto's host package on the phone. */
    const val GEARHEAD_PACKAGE = "com.google.android.projection.gearhead"
}

/**
 * Spoken-request routing: "pusti film …", "zahraj na YouTube …",
 * "play … on YouTube", plain queries stay Music (the previous behaviour).
 * Slovak/Czech/English keywords, diacritics-insensitive. Pure and unit
 * tested; [CarLibrary] uses it for voice play and the app provider receives
 * the cleaned query.
 */
object CarVoiceQuery {
    data class Parsed(val kind: CarVoiceKind, val query: String)

    private val PLAY_VERBS = setOf(
        "pusti", "spusti", "zahraj", "prehraj", "play", "put", "on",
        "prosim", "please",
    )
    private val YOUTUBE_WORDS = setOf("youtube", "you", "tube", "yt")
    private val FILM_WORDS = setOf(
        "film", "filmu", "movie", "serial", "serialu", "series", "show",
        "epizodu", "epizoda", "episode",
    )
    private val MUSIC_WORDS = setOf(
        "hudbu", "hudba", "music", "pesnicku", "pesnicka", "skladbu",
        "song", "track",
    )
    private val FILLER = setOf("na", "z", "zo", "from", "the", "a", "mi", "me")

    fun parse(raw: String): Parsed {
        val original = raw.trim()
        if (original.isEmpty()) return Parsed(CarVoiceKind.MUSIC, "")
        val words = original.split(Regex("\\s+"))
        val folded = words.map(::fold)

        var kind = CarVoiceKind.MUSIC
        val drop = BooleanArray(words.size)
        // Keyword anywhere ("play X on youtube", "pusti film X", "X film").
        folded.forEachIndexed { i, w ->
            when {
                w in YOUTUBE_WORDS -> { kind = CarVoiceKind.YOUTUBE; drop[i] = true }
                w in FILM_WORDS && kind == CarVoiceKind.MUSIC -> { kind = CarVoiceKind.FILM; drop[i] = true }
                w in MUSIC_WORDS && kind == CarVoiceKind.MUSIC -> { drop[i] = true }
            }
        }
        // "you tube" as two words: both already dropped above.
        // Leading play verbs and fillers next to a dropped keyword.
        var i = 0
        while (i < words.size && (folded[i] in PLAY_VERBS || drop[i])) {
            drop[i] = true
            i++
        }
        // Trailing filler left by "… on youtube" / "… na youtube".
        var j = words.size - 1
        while (j >= 0 && (drop[j] || folded[j] in FILLER || folded[j] in PLAY_VERBS)) {
            drop[j] = true
            j--
        }
        // Filler directly before a dropped keyword ("na youtube X" handled
        // by the leading pass only when it leads; cover the middle too).
        for (k in words.indices) {
            if (drop[k] && k > 0 && folded[k - 1] in FILLER) drop[k - 1] = true
        }
        val query = words.filterIndexed { index, _ -> !drop[index] }
            .joinToString(" ").trim()
        // A bare keyword ("film", "youtube") leaves no query: keep the kind
        // with an empty query so the provider can fall back to its home list
        // (continue watching / YouTube history) instead of guessing a title.
        return Parsed(kind, query)
    }

    internal fun fold(word: String): String {
        val lowered = word.lowercase().trim { !it.isLetterOrDigit() }
        val decomposed = Normalizer.normalize(lowered, Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{Mn}+"), "")
    }
}

/**
 * Phone-side video gate decision, pure for unit tests.
 *
 * Honest detection limits: Android Auto's host enforces its own driving
 * restrictions on the car display; the phone cannot read the car's speed or
 * parked state through public APIs. So while any car connection/mode is
 * present, phone video is audio-only — including when parked with Android
 * Auto still connected. Fullscreen video returns when the car disconnects
 * (or car mode ends). There is deliberately no override/bypass.
 */
object CarGateLogic {
    fun audioOnly(
        androidAutoProjection: Boolean,
        nativeCarConnection: Boolean,
        uiModeCar: Boolean,
        gearheadSessionConnected: Boolean,
    ): Boolean =
        androidAutoProjection || nativeCarConnection || uiModeCar || gearheadSessionConnected
}

/**
 * Request headers for external car stream URLs (addon proxy headers), keyed
 * by exact URL. [SongSources] adds them when the player opens such a URL;
 * entries are few and short-lived (stream URLs expire), so the map is capped
 * and simply cleared when it grows past the cap.
 */
object CarStreamHeaders {
    private val byUrl = java.util.concurrent.ConcurrentHashMap<String, Map<String, String>>()

    fun register(candidates: List<CarCandidate>) {
        if (byUrl.size > 64) byUrl.clear()
        candidates.forEach { c ->
            if (c.headers.isNotEmpty()) byUrl[c.url] = c.headers
        }
    }

    fun headersFor(url: String): Map<String, String> = byUrl[url].orEmpty()
}

/** MediaMetadata extras keys for external car items. */
object CarItemExtras {
    const val EXTERNAL = "carExternal"
    const val CANDIDATE_INDEX = "carCandidateIndex"
}
