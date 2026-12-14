package com.nuvio.tv.jarvis.voice

import java.text.Normalizer

/**
 * Jarvis Nuvio voice/text commands (Slovak, Czech, German, English).
 * Pure parser kept in its own file so upstream syncs stay clean.
 *
 * Speech-error tolerance: diacritics are stripped, filler words
 * ("Jarvis", "prosím", "please", "bitte"…) are dropped, common Slovak
 * mis-hearings are corrected, and a unique near-miss (small edit distance)
 * of a known command/destination still matches. Ambiguous near-misses stay
 * [VoiceCommand.Unknown] so the assistant asks instead of guessing.
 */
sealed interface VoiceCommand {
    data object Play : VoiceCommand
    data object Pause : VoiceCommand
    data object Resume : VoiceCommand
    data object Stop : VoiceCommand
    data object Next : VoiceCommand
    data object Previous : VoiceCommand
    data object SeekBack : VoiceCommand
    data object SeekForward : VoiceCommand
    data object VolumeUp : VoiceCommand
    data object VolumeDown : VoiceCommand
    data object MuteToggle : VoiceCommand
    data object Back : VoiceCommand
    data object Help : VoiceCommand
    data object ToggleSubtitles : VoiceCommand
    data object ToggleAudioTrack : VoiceCommand
    data object ChannelUp : VoiceCommand
    data object ChannelDown : VoiceCommand
    data class Navigate(val destination: VoiceDestination) : VoiceCommand
    data class Search(val query: String, val scope: SearchScope = SearchScope.ALL) : VoiceCommand
    /** Play the best match for [query] directly (song/artist in Music, video on YouTube). */
    data class PlayQuery(val query: String, val scope: SearchScope) : VoiceCommand
    /**
     * "Recommend something": [moodQuery] is a search/play query for the mood
     * ("relax music"), null means the scope's own recommendations home
     * (Music home / YouTube feed / Discover).
     */
    data class Recommend(val scope: SearchScope, val moodQuery: String? = null) : VoiceCommand
    /** Find a Live TV channel/program by name; the user picks from results. */
    data class LiveTvChannel(val name: String) : VoiceCommand
    data class Unknown(val heard: String) : VoiceCommand
}

enum class SearchScope { ALL, FILM, SERIES, MUSIC, YOUTUBE, LIVE_TV }

/**
 * Where the assistant was opened from. Plain commands follow the place:
 * in Music "hľadaj Elán" / "pusti Elán" mean the song, on YouTube the
 * video, elsewhere the film/series search.
 */
enum class AssistantContext { APP, MUSIC, YOUTUBE }

enum class VoiceDestination(val route: String) {
    HOME("home"),
    LIVE_TV("live_tv"),
    SPORTS("sports"),
    CALENDAR("calendar"),
    ON_DEMAND("on_demand"),
    RECORDINGS("recordings"),
    DOWNLOADS("downloads"),
    SETTINGS("settings"),
    SEARCH("search"),
    MUSIC("module/music"),
    LIBRARY("library"),
    DISCOVER("discover"),
    APPS("apps"),
    COLLECTIONS("collections"),
    ACCOUNT("account"),
    PROFILES("manage_profiles"),
    PODCASTS("module/podcasts"),
    // Native YouTube screen route is "youtube_module" (Screen.YouTube);
    // "module/youtube" does not exist in the nav graph and failed silently.
    YOUTUBE("youtube_module"),
    EXTRAS("settings"),
    STATISTICS("statistics"),
    PLAYBACK_SETTINGS("playback_settings"),
    THEME_SETTINGS("theme_settings"),
    ABOUT("about"),
    ADDONS("addon_manager"),
    PLUGINS("plugins"),
    TRACKING("trakt"),
    WATCH_PARTY("watch_party"),
    LIVE_TV_SETTINGS("live_tv_settings"),
    MULTIVIEW("live_tv_multiview"),
}

object VoiceCommandParser {

    fun parse(raw: String, context: AssistantContext = AssistantContext.APP): VoiceCommand {
        val heard = raw.trim()
        var text = normalize(heard)
        if (text.isEmpty()) return VoiceCommand.Unknown(heard)
        text = stripFillers(text)
        if (text.isEmpty()) return VoiceCommand.Unknown(heard)
        text = correctMishearings(text)

        // Help first: "pomoc", "co vies", "what can you do"…
        if (text in HELP_PHRASES) return VoiceCommand.Help

        // Live TV channel: "pusti kanal X", "prepni na kanal X", "kanal X".
        for (prefix in CHANNEL_PREFIXES) {
            if (text.startsWith("$prefix ")) {
                val name = originalTail(heard, prefix)
                if (name.isNotEmpty()) return VoiceCommand.LiveTvChannel(name)
            }
        }

        // Recommendations: "odporuc hudbu na relax", "daj nieco na
        // pocuvanie", "odporuc video", music moods ("hudba do auta", "hudbu do auta")…
        parseRecommend(text, context)?.let { return it }

        // Play a named song/artist/video directly: "pusti pesnicku X",
        // "zahraj od Elanu", "pusti video X", "pusti na youtube X".
        parsePlayQuery(text, heard, context)?.let { return it }

        // Scoped search: "hladaj na youtube X", "hladaj film X", "hladaj v hudbe X".
        parseScopedSearch(text, heard)?.let { return it }

        // Plain search: "hladaj X" / "najdi X" / "suche X" / "search X".
        // In Music/YouTube it searches there, not the film catalogue.
        val contextScope = when (context) {
            AssistantContext.MUSIC -> SearchScope.MUSIC
            AssistantContext.YOUTUBE -> SearchScope.YOUTUBE
            AssistantContext.APP -> SearchScope.ALL
        }
        for (prefix in SEARCH_PREFIXES) {
            if (text == prefix) return VoiceCommand.Navigate(
                when (context) {
                    AssistantContext.MUSIC -> VoiceDestination.MUSIC
                    AssistantContext.YOUTUBE -> VoiceDestination.YOUTUBE
                    AssistantContext.APP -> VoiceDestination.SEARCH
                }
            )
            if (text.startsWith("$prefix ")) {
                val query = originalTail(heard, prefix)
                    .ifEmpty { text.removePrefix(prefix).trim() }
                if (query.isNotEmpty()) return VoiceCommand.Search(query, contextScope)
            }
        }

        // Mood / genre picks: "akcny film", "daj komediu", "horor"…
        // (not in Music, where moods mean music moods, handled above).
        if (context != AssistantContext.MUSIC) {
            MOODS[text]?.let { return VoiceCommand.Search(it, contextScope) }
            for ((phrase, query) in MOODS) {
                if (text == "daj $phrase" || text == "pusti $phrase" || text == "chcem $phrase") {
                    return VoiceCommand.Search(query, contextScope)
                }
            }
        }

        // Bare play verb + title: in Music/YouTube it plays the best match
        // there ("pusti Elan", "prehraj macky"); in the app it searches the
        // catalogue ("pusti Dunu"), unless it names a screen or just "it".
        for (verb in PLAY_VERBS) {
            if (text.startsWith("$verb ")) {
                val tail = text.removePrefix(verb).trim()
                val query = originalTail(heard, verb).ifEmpty { tail }
                if (tail in PLAY_STOPLIST) return VoiceCommand.Play
                DESTINATIONS[tail]?.let { return VoiceCommand.Navigate(it) }
                return when (context) {
                    AssistantContext.MUSIC -> VoiceCommand.PlayQuery(query, SearchScope.MUSIC)
                    AssistantContext.YOUTUBE -> VoiceCommand.PlayQuery(query, SearchScope.YOUTUBE)
                    AssistantContext.APP -> VoiceCommand.Search(query)
                }
            }
        }

        // Navigation: optional verb + destination, or destination alone.
        val navText = NAV_VERBS.firstOrNull { text.startsWith("$it ") }
            ?.let { text.removePrefix(it).trim() } ?: text
        DESTINATIONS[navText]?.let { return VoiceCommand.Navigate(it) }

        PLAYBACK[text]?.let { return it }
        // Playback with trailing words ("pauza prosim", "pause please", "stopp bitte")
        for ((phrase, command) in PLAYBACK) {
            if (text.startsWith("$phrase ")) return command
        }

        // Fuzzy fallback: unique near-miss of a known phrase (speech errors).
        fuzzyMatch(navText)?.let { return it }
        if (navText != text) fuzzyMatch(text)?.let { return it }

        return VoiceCommand.Unknown(heard)
    }

    private fun parseScopedSearch(text: String, heard: String): VoiceCommand? {
        // (normalized prefix, scope) — longest prefixes first.
        val scoped = listOf(
            "hladaj na youtube" to SearchScope.YOUTUBE,
            "najdi na youtube" to SearchScope.YOUTUBE,
            "search on youtube" to SearchScope.YOUTUBE,
            "suche auf youtube" to SearchScope.YOUTUBE,
            "youtube hladaj" to SearchScope.YOUTUBE,
            "hladaj v hudbe" to SearchScope.MUSIC,
            "hladaj v music" to SearchScope.MUSIC,
            "najdi v hudbe" to SearchScope.MUSIC,
            "search in music" to SearchScope.MUSIC,
            "suche in musik" to SearchScope.MUSIC,
            "hladaj pesnicku" to SearchScope.MUSIC,
            "najdi pesnicku" to SearchScope.MUSIC,
            "hladaj interpreta" to SearchScope.MUSIC,
            "hladaj umelca" to SearchScope.MUSIC,
            "hladaj video" to SearchScope.YOUTUBE,
            "najdi video" to SearchScope.YOUTUBE,
            "hladaj kanal" to SearchScope.LIVE_TV,
            "najdi kanal" to SearchScope.LIVE_TV,
            "search channel" to SearchScope.LIVE_TV,
            "hladaj film" to SearchScope.FILM,
            "najdi film" to SearchScope.FILM,
            "search movie" to SearchScope.FILM,
            "suche film" to SearchScope.FILM,
            "hladaj serial" to SearchScope.SERIES,
            "najdi serial" to SearchScope.SERIES,
            "search series" to SearchScope.SERIES,
            "suche serie" to SearchScope.SERIES,
        )
        for ((prefix, scope) in scoped) {
            if (text == prefix) {
                return when (scope) {
                    SearchScope.YOUTUBE -> VoiceCommand.Navigate(VoiceDestination.YOUTUBE)
                    SearchScope.MUSIC -> VoiceCommand.Navigate(VoiceDestination.MUSIC)
                    SearchScope.LIVE_TV -> VoiceCommand.Navigate(VoiceDestination.LIVE_TV)
                    else -> VoiceCommand.Navigate(VoiceDestination.SEARCH)
                }
            }
            if (text.startsWith("$prefix ")) {
                val query = originalTail(heard, prefix)
                    .ifEmpty { text.removePrefix(prefix).trim() }
                if (query.isEmpty()) continue
                return if (scope == SearchScope.LIVE_TV) {
                    VoiceCommand.LiveTvChannel(query)
                } else {
                    VoiceCommand.Search(query, scope)
                }
            }
        }
        return null
    }

    /**
     * Direct play of a named song/artist/video. Explicit prefixes win in
     * every context; the bare verb + title case is handled in [parse].
     */
    private fun parsePlayQuery(
        text: String,
        heard: String,
        context: AssistantContext,
    ): VoiceCommand? {
        for ((prefix, scope) in PLAY_QUERY_PREFIXES) {
            if (text == prefix) {
                // Bare "pusti hudbu" / "pusti video": already there means
                // just play; elsewhere it opens that section.
                return when (scope) {
                    SearchScope.MUSIC ->
                        if (context == AssistantContext.MUSIC) VoiceCommand.Play
                        else VoiceCommand.Navigate(VoiceDestination.MUSIC)
                    SearchScope.YOUTUBE ->
                        if (context == AssistantContext.YOUTUBE) VoiceCommand.Play
                        else VoiceCommand.Navigate(VoiceDestination.YOUTUBE)
                    else -> null
                }
            }
            if (text.startsWith("$prefix ")) {
                val query = originalTail(heard, prefix)
                    .ifEmpty { text.removePrefix(prefix).trim() }
                if (query.isNotEmpty()) return VoiceCommand.PlayQuery(query, scope)
            }
        }
        // "zahraj X" always means a song, wherever it is said.
        for (verb in listOf("zahraj mi", "zahraj")) {
            if (text.startsWith("$verb ")) {
                val tail = text.removePrefix(verb).trim()
                if (tail in PLAY_STOPLIST) return VoiceCommand.Play
                val query = originalTail(heard, verb).ifEmpty { tail }
                if (query.isNotEmpty()) return VoiceCommand.PlayQuery(query, SearchScope.MUSIC)
            }
        }
        return null
    }

    /** Recommendations and music moods; see [VoiceCommand.Recommend]. */
    private fun parseRecommend(text: String, context: AssistantContext): VoiceCommand? {
        // Music mood phrases, bare or after daj/pusti/odporuc/chcem/zahraj.
        // Single words ("relax", "rock") only count inside Music, where
        // they cannot mean a film search.
        for ((phrase, query) in MUSIC_MOODS) {
            val bare = text == phrase &&
                (phrase.contains(' ') || context == AssistantContext.MUSIC)
            val prefixed = RECOMMEND_VERBS.any { text == "$it $phrase" }
            if (bare || prefixed) return VoiceCommand.Recommend(SearchScope.MUSIC, query)
        }
        if (text in RECOMMEND_MUSIC_PHRASES) return VoiceCommand.Recommend(SearchScope.MUSIC)
        if (text in RECOMMEND_YOUTUBE_PHRASES) return VoiceCommand.Recommend(SearchScope.YOUTUBE)
        if (text in RECOMMEND_GENERIC_PHRASES) {
            return when (context) {
                AssistantContext.MUSIC -> VoiceCommand.Recommend(SearchScope.MUSIC)
                AssistantContext.YOUTUBE -> VoiceCommand.Recommend(SearchScope.YOUTUBE)
                // In the app "odporuc nieco" keeps opening Discover below.
                AssistantContext.APP -> null
            }
        }
        return null
    }

    /** Tail of the original (diacritics-kept) input after [prefixWords] words. */
    private fun originalTail(heard: String, normalizedPrefix: String): String {
        val words = normalizedPrefix.split(' ').size
        // Filler words may precede the command in the original; drop them too.
        val cleaned = heard.split(Regex("\\s+"))
            .dropWhile { normalize(it) in FILLERS }
        return cleaned.drop(words).joinToString(" ").trim()
    }

    private fun stripFillers(text: String): String {
        var words = text.split(' ')
        while (words.isNotEmpty() && words.first() in FILLERS) words = words.drop(1)
        while (words.isNotEmpty() && words.last() in FILLERS) words = words.dropLast(1)
        return words.joinToString(" ")
    }

    private fun correctMishearings(text: String): String =
        text.split(' ').joinToString(" ") { MISHEARINGS[it] ?: it }

    /**
     * Unique best edit-distance match against known single/multi-word
     * phrases. Threshold scales with length; ties stay unknown.
     */
    private fun fuzzyMatch(text: String): VoiceCommand? {
        if (text.length < 4) return null
        val maxDistance = when {
            text.length >= 9 -> 2
            text.length >= 5 -> 1
            else -> 0
        }
        if (maxDistance == 0) return null
        var best: VoiceCommand? = null
        var bestDistance = Int.MAX_VALUE
        var tied = false
        fun consider(phrase: String, command: VoiceCommand) {
            if (kotlin.math.abs(phrase.length - text.length) > maxDistance) return
            val d = editDistance(text, phrase, maxDistance)
            if (d > maxDistance) return
            if (d < bestDistance) {
                bestDistance = d; best = command; tied = false
            } else if (d == bestDistance && best != command) {
                tied = true
            }
        }
        for ((phrase, dest) in DESTINATIONS) consider(phrase, VoiceCommand.Navigate(dest))
        for ((phrase, command) in PLAYBACK) consider(phrase, command)
        for (phrase in HELP_PHRASES) consider(phrase, VoiceCommand.Help)
        return if (tied) null else best
    }

    private fun editDistance(a: String, b: String, cap: Int): Int {
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            var rowMin = curr[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(prev[j] + 1, curr[j - 1] + 1, prev[j - 1] + cost)
                rowMin = minOf(rowMin, curr[j])
            }
            if (rowMin > cap) return cap + 1
            val tmp = prev; prev = curr; curr = tmp
        }
        return prev[b.length]
    }

    fun normalize(raw: String): String {
        val decomposed = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9 ]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private val FILLERS = setOf(
        "jarvis", "hej", "hey", "prosim", "please", "bitte", "dakujem", "thanks",
    )

    /** Common Slovak/Czech speech-recognition mis-hearings (normalized). */
    private val MISHEARINGS = mapOf(
        "jutub" to "youtube", "jutube" to "youtube", "yutube" to "youtube",
        "ju tub" to "youtube", "musik" to "music", "muzik" to "music",
        "hudbu" to "hudba", "televiziu" to "televizia", "telku" to "tv",
        "pavza" to "pauza", "pauzu" to "pauza", "hladat" to "hladaj",
        "otvorit" to "otvor", "otvory" to "otvor", "nastavenie" to "nastavenia",
        "tytulky" to "titulky", "dubing" to "dabing", "kanaly" to "kanal",
        "statistiky" to "statistika", "stahovanie" to "stiahnute",
        "lajf" to "live", "lajv" to "live",
        "zahrajte" to "zahraj", "odporucte" to "odporuc", "doporuc" to "odporuc",
        "dalsiu" to "dalsia", "predchadzajucu" to "predchadzajuca",
        "pesnicke" to "pesnicku", "videa" to "video",
    )

    private val HELP_PHRASES = setOf(
        "pomoc", "napoveda", "help", "hilfe", "co vies", "co dokazes",
        "co umis", "what can you do", "was kannst du", "prikazy",
        "zoznam prikazov", "commands", "befehle",
    )

    private val CHANNEL_PREFIXES = listOf(
        "pusti kanal", "prepni na kanal", "prepni kanal", "zapni kanal",
        "otvor kanal", "kanal", "play channel", "switch to channel",
        "schalte auf kanal", "sender",
    )

    private val SEARCH_PREFIXES = listOf(
        // sk / cs
        "hladaj", "najdi", "vyhladaj", "vyhledej", "hledej",
        // de
        "suche", "such", "finde",
        // en
        "search", "find", "look for",
    )

    private val NAV_VERBS = listOf(
        "otvor", "chod na", "chod", "prejdi na", "ukaz", "zapni", "prepni na", // sk
        "otevri", "jdi na", "ukaz",                                            // cs
        "offne", "gehe zu", "geh zu", "zeige", "zeig",                         // de
        "open", "go to", "show",                                               // en
    )

    /** Mood/genre phrase -> search query. */
    private val MOODS: Map<String, String> = buildMap {
        fun add(query: String, vararg phrases: String) = phrases.forEach { put(it, query) }
        add("action", "akcia", "akcny film", "akcni film", "action")
        add("comedy", "komedia", "komediu", "komedie", "comedy", "vtipny film", "funny")
        add("rozprávka", "rozpravka", "rozpravku", "pohadka", "pohadku", "fairy tale", "marchen")
        add("vianočný", "vianocny film", "vianocne", "christmas", "weihnachtsfilm")
        add("horror", "horor", "hororovy film", "horror")
        add("romance", "romanticky film", "romantika", "romance", "romantik")
        add("documentary", "dokument", "dokumentarny film", "documentary", "doku")
        add("crime", "krimi", "kriminalka", "crime", "detektivka")
        add("sci-fi", "sci fi", "scifi", "science fiction")
        add("drama", "drama", "dramaticky film")
        add("thriller", "triler", "thriller", "napinavy film")
        add("family", "rodinny film", "family", "familienfilm")
    }

    /** Explicit "play this song/video" prefixes (longest first). */
    private val PLAY_QUERY_PREFIXES: List<Pair<String, SearchScope>> = listOf(
        "pusti pesnicku" to SearchScope.MUSIC,
        "zahraj pesnicku" to SearchScope.MUSIC,
        "prehraj pesnicku" to SearchScope.MUSIC,
        "pusti skladbu" to SearchScope.MUSIC,
        "zahraj skladbu" to SearchScope.MUSIC,
        "prehraj skladbu" to SearchScope.MUSIC,
        "play song" to SearchScope.MUSIC,
        "spiele lied" to SearchScope.MUSIC,
        "pusti hudbu" to SearchScope.MUSIC,
        "prehraj hudbu" to SearchScope.MUSIC,
        "zahraj hudbu" to SearchScope.MUSIC,
        "play music" to SearchScope.MUSIC,
        "pusti od" to SearchScope.MUSIC,
        "zahraj od" to SearchScope.MUSIC,
        "prehraj od" to SearchScope.MUSIC,
        "pusti na youtube" to SearchScope.YOUTUBE,
        "prehraj na youtube" to SearchScope.YOUTUBE,
        "play on youtube" to SearchScope.YOUTUBE,
        "pusti video" to SearchScope.YOUTUBE,
        "prehraj video" to SearchScope.YOUTUBE,
        "zahraj video" to SearchScope.YOUTUBE,
        "play video" to SearchScope.YOUTUBE,
    )

    /** Bare play verbs; with a title they follow the context (see parse). */
    private val PLAY_VERBS = listOf("pusti", "prehraj", "play", "spiele")

    /** "pusti to" / "play it" just means play, no title follows. */
    private val PLAY_STOPLIST = setOf("to", "to znova", "znova", "dalej", "it", "das")

    private val RECOMMEND_VERBS = listOf(
        "daj", "pusti", "zahraj", "chcem", "odporuc", "odporuc mi", "doporuc",
    )

    /** Music mood phrase -> play/search query for that mood. */
    private val MUSIC_MOODS: Map<String, String> = buildMap {
        fun add(query: String, vararg phrases: String) = phrases.forEach { put(it, query) }
        add("relax music", "relax", "na relax", "relaxacna hudba", "hudba na relax", "hudbu na relax", "oddychova hudba")
        add("workout music", "na cvicenie", "hudba na cvicenie", "hudbu na cvicenie", "workout", "na behanie", "hudba na behanie", "hudbu na behanie")
        add("party hits", "na party", "party hudba", "hudba na party", "hudbu na party", "na oslavu", "hudba na oslavu", "hudbu na oslavu")
        add("sleep music", "na spanok", "hudba na spanok", "hudbu na spanok", "na zaspavanie")
        add("driving music", "do auta", "hudba do auta", "na cestu", "hudba na cestu", "hudbu na cestu")
        add("happy hits", "vesela hudba", "veselu hudbu")
        add("sad songs", "smutna hudba", "smutnu hudbu")
        add("rock hits", "rock", "rockova hudba", "rockovu hudbu")
        add("pop hits", "pop", "pop hudba", "popovu hudbu")
        add("jazz", "jazz", "jazzova hudba")
        add("classical music", "klasika", "klasicka hudba", "klasicku hudbu")
        add("vianocne koledy", "koledy", "vianocne koledy", "vianocna hudba", "vianocnu hudbu")
        add("slovenske hity", "slovenske hity", "slovenska hudba", "slovensku hudbu")
        add("ceske hity", "ceske hity", "ceska hudba")
        add("detske pesnicky", "detske pesnicky", "pesnicky pre deti")
        add("study music", "na ucenie", "hudba na ucenie", "hudbu na ucenie", "na pracu", "hudba na pracu", "hudbu na pracu")
        add("romantic music", "romanticka hudba", "romanticku hudbu")
        add("chill hits", "chill", "pohodova hudba", "pohodovu hudbu")
    }

    private val RECOMMEND_MUSIC_PHRASES = setOf(
        "odporuc hudbu", "odporuc mi hudbu", "doporuc hudbu",
        "daj nieco na pocuvanie", "odporuc nieco na pocuvanie",
        "co pocuvat", "co si pustit", "recommend music",
        "empfiehl musik", "odporuc pesnicku", "odporuc mi pesnicku",
    )

    private val RECOMMEND_YOUTUBE_PHRASES = setOf(
        "odporuc video", "odporuc mi video", "odporuc nieco na youtube",
        "daj video", "co pozerat na youtube", "recommend a video",
    )

    /** Scope follows the place the assistant was opened from. */
    private val RECOMMEND_GENERIC_PHRASES = setOf(
        "odporuc nieco", "odporuc nieco", "odporuc mi nieco", "doporuc mi neco",
        "daj nieco", "pusti nieco", "zahraj nieco", "play something",
        "recommend something",
    )

    private val DESTINATIONS: Map<String, VoiceDestination> = buildMap {
        fun add(dest: VoiceDestination, vararg names: String) = names.forEach { put(it, dest) }
        add(VoiceDestination.HOME, "domov", "domu", "uvod", "startseite", "home", "start", "hlavna obrazovka")
        add(VoiceDestination.LIVE_TV, "live tv", "zive vysielanie", "zive vysilani", "televizia", "televize", "fernsehen", "tv")
        add(VoiceDestination.SPORTS, "sport", "sporty", "sports")
        add(VoiceDestination.CALENDAR, "kalendar", "calendar", "kalender")
        add(VoiceDestination.ON_DEMAND, "on demand", "na vyziadanie", "na vyzadani", "filmy a serialy", "filme und serien", "movies and series", "filmy", "serialy")
        add(VoiceDestination.RECORDINGS, "nahravky", "nahravanie", "aufnahmen", "recordings")
        add(VoiceDestination.DOWNLOADS, "stiahnute", "stazene", "downloads", "heruntergeladen", "download", "stahovanie")
        add(VoiceDestination.SETTINGS, "nastavenia", "nastaveni", "einstellungen", "settings")
        add(VoiceDestination.SEARCH, "hladanie", "hledani", "suche", "search")
        add(VoiceDestination.MUSIC, "music", "hudba", "musik")
        add(VoiceDestination.LIBRARY, "kniznica", "knihovna", "bibliothek", "library")
        add(VoiceDestination.APPS, "aplikacie", "aplikace", "apps", "anwendungen", "aplikacia")
        add(VoiceDestination.COLLECTIONS, "kolekcie", "kolekce", "collections", "sammlungen")
        add(VoiceDestination.ACCOUNT, "ucet", "konto", "account")
        add(VoiceDestination.PROFILES, "profily", "profile", "profil", "profiles")
        add(VoiceDestination.PODCASTS, "podcasty", "podcasts", "podcast")
        add(VoiceDestination.YOUTUBE, "youtube")
        add(VoiceDestination.STATISTICS, "statistika", "statistiky", "statistics", "statistik", "stats")
        add(VoiceDestination.PLAYBACK_SETTINGS,
            "nastavenia prehravania", "prehravanie", "playback settings", "wiedergabe einstellungen")
        add(VoiceDestination.THEME_SETTINGS,
            "vyzlad", "vzhled", "tema", "theme", "appearance", "aussehen", "farby")
        add(VoiceDestination.ABOUT, "o aplikacii", "about", "uber die app", "verzia")
        add(VoiceDestination.ADDONS, "doplnky addons", "addons", "add ons")
        add(VoiceDestination.PLUGINS, "pluginy", "plugins")
        add(VoiceDestination.TRACKING, "trakt", "sledovanie", "tracking")
        add(VoiceDestination.WATCH_PARTY, "watch party", "spolocne pozeranie")
        add(VoiceDestination.LIVE_TV_SETTINGS,
            "nastavenia live tv", "nastavenia televizie", "live tv settings")
        add(VoiceDestination.MULTIVIEW, "multiview", "viac obrazoviek", "mehrfachansicht")
        add(VoiceDestination.EXTRAS,
            "jarvis doplnky", "doplnky", "jarvis extras", "extras", "erweiterungen")
        // "What to watch tonight?" opens Discover recommendations.
        add(VoiceDestination.DISCOVER,
            "co pozerat dnes vecer", "co pozerat", "co si pozriet",
            "co se divat dnes vecer", "co sledovat", "odporucania", "discover",
            "was soll ich heute abend schauen", "was schauen",
            "what to watch tonight", "what should i watch", "recommend something",
            "odporuc mi nieco", "doporuc mi neco", "empfiehl mir etwas")
    }

    private val PLAYBACK: Map<String, VoiceCommand> = buildMap {
        fun put(cmd: VoiceCommand, vararg phrases: String) = phrases.forEach { put(it, cmd) }
        put(VoiceCommand.Play,
            "pusti", "prehravaj", "hraj", "prehraj", "daj play", "zahraj", // sk/cs
            "spiele ab", "spiel ab", "abspielen", "wiedergabe",            // de
            "play")                                                        // en
        put(VoiceCommand.Pause,
            "pauza", "pozastav", "daj pauzu", "pauzni", "pozastav hudbu",
            "pozastav video", "pause", "pausiere", "anhalten")
        put(VoiceCommand.Resume,
            "pokracuj", "weiter", "fortsetzen", "resume", "continue")
        put(VoiceCommand.Stop,
            "stop", "zastav", "stopni", "stopp", "beenden")
        put(VoiceCommand.Next,
            "dalsi", "dalsia", "dalsie", "dalsi kanal", "naechster", "nachster", "weiterer",
            "next", "next channel", "nasledujuci", "nasledujici",
            // Music / YouTube: next song, next (related) video, skip.
            "dalsia pesnicka", "dalsia skladba", "dalsie video", "dalsi song",
            "next song", "next video", "next track",
            "preskoc", "preskoc pesnicku", "preskoc video", "skip", "skip song")
        put(VoiceCommand.Previous,
            "predchadzajuci", "predchadzajuca", "predchozi", "vorheriger", "previous", "previous channel",
            "predchadzajuca pesnicka", "predchadzajuca skladba", "predchadzajuce video",
            "minula pesnicka", "previous song", "previous video", "previous track")
        put(VoiceCommand.ChannelUp,
            "kanal hore", "kanal vyssie", "channel up", "sender hoch", "prepni hore")
        put(VoiceCommand.ChannelDown,
            "kanal dole", "kanal nizsie", "channel down", "sender runter", "prepni dole")
        put(VoiceCommand.SeekBack,
            "spat o 10 sekund", "zpatky o 10 sekund", "zpet o 10 sekund",
            "10 sekunden zuruck", "rewind", "back 10 seconds")
        put(VoiceCommand.SeekForward,
            "dopredu o 10 sekund", "dopredu",
            "vorwarts", "10 sekunden vorwarts", "vorspulen", "fast forward", "forward 10 seconds", "skip ahead")
        put(VoiceCommand.VolumeUp,
            "hlasnejsie", "hlasiteji", "hlasitejsie", "lauter", "volume up", "louder", "pridaj zvuk")
        put(VoiceCommand.VolumeDown,
            "tichsie", "tiseji", "leiser", "volume down", "quieter", "uber zvuk")
        put(VoiceCommand.MuteToggle,
            "stisit", "stit", "vypni zvuk", "zapni zvuk", "stumm", "ton aus", "ton an",
            "mute", "unmute")
        put(VoiceCommand.ToggleSubtitles,
            "titulky", "zapni titulky", "vypni titulky", "prepni titulky",
            "subtitles", "captions", "untertitel", "zapnout titulky", "vypnout titulky")
        put(VoiceCommand.ToggleAudioTrack,
            "dabing", "zapni dabing", "vypni dabing", "zvukova stopa", "audio stopa",
            "audio track", "tonspur", "synchronizace")
        put(VoiceCommand.Back,
            "spat", "zpet", "zuruck", "back", "go back")
    }
}
