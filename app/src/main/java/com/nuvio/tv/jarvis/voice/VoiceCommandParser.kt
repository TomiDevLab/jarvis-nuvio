package com.nuvio.tv.jarvis.voice

import java.text.Normalizer

/**
 * Jarvis Nuvio voice commands (Slovak, Czech, German, English).
 * Pure parser kept in its own file so upstream syncs stay clean.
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
    data class Navigate(val destination: VoiceDestination) : VoiceCommand
    data class Search(val query: String) : VoiceCommand
    data class Unknown(val heard: String) : VoiceCommand
}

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
    YOUTUBE("module/youtube"),
    EXTRAS("settings"),
}

object VoiceCommandParser {

    fun parse(raw: String): VoiceCommand {
        val heard = raw.trim()
        val text = normalize(heard)
        if (text.isEmpty()) return VoiceCommand.Unknown(heard)

        // Search first: "hladaj X" / "najdi X" / "suche X" / "search X"
        for (prefix in SEARCH_PREFIXES) {
            if (text == prefix) return VoiceCommand.Navigate(VoiceDestination.SEARCH)
            if (text.startsWith("$prefix ")) {
                val query = heard.substringAfter(' ', "").trim()
                    .ifEmpty { text.removePrefix(prefix).trim() }
                if (query.isNotEmpty()) return VoiceCommand.Search(query)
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
        return VoiceCommand.Unknown(heard)
    }

    fun normalize(raw: String): String {
        val decomposed = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9 ]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private val SEARCH_PREFIXES = listOf(
        // sk / cs
        "hladaj", "najdi", "vyhladaj", "vyhledej", "hledej",
        // de
        "suche", "such", "finde",
        // en
        "search", "find", "look for",
    )

    private val NAV_VERBS = listOf(
        "otvor", "chod na", "chod", "prejdi na", "ukaz",           // sk
        "otevri", "jdi na", "prejdi na", "ukaz",                    // cs (normalized)
        "offne", "gehe zu", "geh zu", "zeige", "zeig",              // de
        "open", "go to", "show",                                    // en
    )

    private val DESTINATIONS: Map<String, VoiceDestination> = buildMap {
        fun put(dest: VoiceDestination, vararg names: String) = names.forEach { put(it, dest) }
        put(VoiceDestination.HOME, "domov", "domu", "uvod", "startseite", "home", "start")
        put(VoiceDestination.LIVE_TV, "live tv", "zive vysielanie", "zive vysilani", "televizia", "televize", "fernsehen", "tv")
        put(VoiceDestination.SPORTS, "sport", "sporty", "sports")
        put(VoiceDestination.CALENDAR, "kalendar", "calendar", "kalender")
        put(VoiceDestination.ON_DEMAND, "on demand", "na vyziadanie", "na vyzadani", "filmy a serialy", "filme und serien", "movies and series")
        put(VoiceDestination.RECORDINGS, "nahravky", "nahravanie", "aufnahmen", "recordings")
        put(VoiceDestination.DOWNLOADS, "stiahnute", "stazene", "downloads", "heruntergeladen", "download")
        put(VoiceDestination.SETTINGS, "nastavenia", "nastaveni", "einstellungen", "settings")
        put(VoiceDestination.SEARCH, "hladanie", "hledani", "suche", "search")
        put(VoiceDestination.MUSIC, "music", "hudba", "musik")
        put(VoiceDestination.LIBRARY, "kniznica", "knihovna", "bibliothek", "library")
        put(VoiceDestination.APPS, "aplikacie", "aplikace", "apps", "anwendungen")
        put(VoiceDestination.COLLECTIONS, "kolekcie", "kolekce", "collections", "sammlungen")
        put(VoiceDestination.ACCOUNT, "ucet", "konto", "account")
        put(VoiceDestination.PROFILES, "profily", "profile", "profil", "profiles")
        put(VoiceDestination.PODCASTS, "podcasty", "podcasts", "podcast")
        put(VoiceDestination.YOUTUBE, "youtube")
        put(VoiceDestination.EXTRAS,
            "jarvis doplnky", "doplnky", "jarvis extras", "extras", "erweiterungen")
        // "What to watch tonight?" opens Discover recommendations.
        put(VoiceDestination.DISCOVER,
            "co pozerat dnes vecer", "co pozerat", "co si pozriet",
            "co se divat dnes vecer", "co sledovat",
            "was soll ich heute abend schauen", "was schauen",
            "what to watch tonight", "what should i watch", "recommend something",
            "odporuc mi nieco", "doporuc mi neco", "empfiehl mir etwas")
    }

    private val PLAYBACK: Map<String, VoiceCommand> = buildMap {
        fun put(cmd: VoiceCommand, vararg phrases: String) = phrases.forEach { put(it, cmd) }
        put(VoiceCommand.Play,
            "pusti", "prehrávaj", "prehravaj", "hraj", "prehraj",           // sk/cs
            "spiele ab", "spiel ab", "abspielen", "wiedergabe",            // de
            "play")                                                        // en
        put(VoiceCommand.Pause,
            "pauza", "pozastav", "pause", "pausiere", "anhalten")
        put(VoiceCommand.Resume,
            "pokracuj", "pokračuj", "weiter", "fortsetzen", "resume", "continue")
        put(VoiceCommand.Stop,
            "stop", "zastav", "stopp", "beenden")
        put(VoiceCommand.Next,
            "dalsi", "dalsia", "dalsie", "dalsi kanal", "naechster", "nachster", "weiterer",
            "next", "next channel", "nasledujúci", "nasledujici")
        put(VoiceCommand.Previous,
            "predchadzajuci", "predchadzajuca", "predchozi", "vorheriger", "previous", "previous channel")
        put(VoiceCommand.SeekBack,
            "spat o 10 sekund", "zpatky o 10 sekund", "zpet o 10 sekund",
            "10 sekunden zuruck", "rewind", "back 10 seconds")
        put(VoiceCommand.SeekForward,
            "dopredu o 10 sekund", "dopredu", "dopredu o 10 sekund",
            "vorwarts", "10 sekunden vorwarts", "vorspulen", "fast forward", "forward 10 seconds", "skip ahead")
        put(VoiceCommand.VolumeUp,
            "hlasnejsie", "hlasiteji", "hlasitejsie", "lauter", "volume up", "louder", "pridaj zvuk")
        put(VoiceCommand.VolumeDown,
            "tichsie", "tiseji", "leiser", "volume down", "quieter", "uber zvuk")
        put(VoiceCommand.MuteToggle,
            "stisit", "stit", "vypni zvuk", "zapni zvuk", "stumm", "ton aus", "ton an",
            "mute", "unmute")
        put(VoiceCommand.Back,
            "spat", "zpet", "zuruck", "back", "go back")
    }
}
