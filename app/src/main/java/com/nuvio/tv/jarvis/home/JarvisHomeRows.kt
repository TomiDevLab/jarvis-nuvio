package com.nuvio.tv.jarvis.home

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import java.text.Normalizer
import java.time.LocalDate

/**
 * Jarvis Nuvio home category rows, derived only from catalogs/metadata that
 * are already loaded (addon/TMDB/Trakt rows) plus watch history. No scraping
 * and no new API/key: a row whose signal is absent from the loaded metadata
 * (e.g. no catalog mentions CZ/SK dabing, 4K, ČSFD or a streaming service)
 * is hidden instead of being filled with guesses.
 *
 * Row order on Home (Continue Watching itself is the existing row rendered
 * before these): Čo pozerám, Najnovšie filmy, Najnovšie seriály a nové
 * diely, CZ/SK dabing, CZ/SK titulky, 4K/HDR, Pretože si pozeral…, Čoskoro,
 * ČSFD top, Detské a rodinné, Rozprávky, Vianočné, then one row per
 * selected streaming service. The original addon catalog rows follow.
 */
object JarvisHomeRows {
    private const val PREFS = "jarvis_home"
    private const val KEY_ENABLED = "netflix_rows_enabled"
    private const val KEY_DISABLED_SERVICES = "streaming_services_disabled"

    /** addonBaseUrl marker for streaming rows; click opens the official app. */
    const val STREAMING_MARKER_PREFIX = "jarvis-streaming://"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun isJarvisRow(addonId: String): Boolean = addonId.startsWith("jarvis")

    // ------------------------------------------------------------------
    // Streaming services (nominative names only, no logos/content)
    // ------------------------------------------------------------------

    enum class StreamingService(
        val id: String,
        val displayName: String,
        val packages: List<String>,
        val aliases: List<String>,
        val searchUrl: (String) -> String,
        val homeUrl: String,
    ) {
        NETFLIX(
            "netflix", "Netflix",
            listOf("com.netflix.mediaclient", "com.netflix.ninja"),
            listOf("netflix"),
            { "https://www.netflix.com/search?q=" + Uri.encode(it) },
            "https://www.netflix.com/",
        ),
        DISNEY_PLUS(
            "disney", "Disney+",
            listOf("com.disney.disneyplus"),
            listOf("disney plus", "disneyplus", "disney"),
            { "https://www.disneyplus.com/search?q=" + Uri.encode(it) },
            "https://www.disneyplus.com/",
        ),
        MAX(
            "max", "Max",
            listOf("com.wbd.stream", "com.hbo.hbonow", "eu.hbomax.android"),
            listOf("hbo max", "hbomax", "hbo", "max"),
            { "https://play.max.com/search?q=" + Uri.encode(it) },
            "https://play.max.com/",
        ),
        PRIME_VIDEO(
            "prime", "Prime Video",
            listOf("com.amazon.avod.thirdpartyclient", "com.amazon.amazonvideo.livingroom"),
            listOf("prime video", "amazon prime", "amazon video"),
            { "https://www.primevideo.com/search/?phrase=" + Uri.encode(it) },
            "https://www.primevideo.com/",
        ),
        APPLE_TV(
            "apple", "Apple TV+",
            listOf("com.apple.atve.androidtv.appletv", "com.apple.tv"),
            listOf("apple tv plus", "apple tv"),
            { "https://tv.apple.com/search?term=" + Uri.encode(it) },
            "https://tv.apple.com/",
        ),
        SKYSHOWTIME(
            "skyshowtime", "SkyShowtime",
            listOf("com.skyshowtime.skyshowtime.google", "com.skyshowtime.skyshowtime"),
            listOf("skyshowtime", "sky showtime"),
            { "https://www.skyshowtime.com/search?q=" + Uri.encode(it) },
            "https://www.skyshowtime.com/",
        ),
        VOYO(
            "voyo", "Voyo",
            listOf("sk.markiza.voyo", "cz.nova.voyo", "com.cme.voyo"),
            listOf("voyo"),
            { "https://voyo.markiza.sk/vyhladavanie?q=" + Uri.encode(it) },
            "https://voyo.markiza.sk/",
        ),
        PARAMOUNT_PLUS(
            "paramount", "Paramount+",
            listOf("com.cbs.ott", "com.cbs.ca"),
            listOf("paramount plus", "paramountplus", "paramount"),
            { "https://www.paramountplus.com/search/?q=" + Uri.encode(it) },
            "https://www.paramountplus.com/",
        );

        val marker: String get() = STREAMING_MARKER_PREFIX + id
    }

    fun serviceFromMarker(addonBaseUrl: String?): StreamingService? {
        if (addonBaseUrl == null || !addonBaseUrl.startsWith(STREAMING_MARKER_PREFIX)) return null
        val id = addonBaseUrl.removePrefix(STREAMING_MARKER_PREFIX)
        return StreamingService.entries.firstOrNull { it.id == id }
    }

    /** All services show by default; settings store only the deselected ones. */
    fun selectedServices(context: Context): Set<StreamingService> {
        val disabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_DISABLED_SERVICES, emptySet()).orEmpty()
        return StreamingService.entries.filter { it.id !in disabled }.toSet()
    }

    fun isServiceSelected(context: Context, service: StreamingService): Boolean =
        service in selectedServices(context)

    fun setServiceSelected(context: Context, service: StreamingService, selected: Boolean) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val disabled = prefs.getStringSet(KEY_DISABLED_SERVICES, emptySet()).orEmpty().toMutableSet()
        if (selected) disabled.remove(service.id) else disabled.add(service.id)
        prefs.edit().putStringSet(KEY_DISABLED_SERVICES, disabled).apply()
    }

    /**
     * Opens the title in the official app (deep/search link targeted at the
     * installed package first, then the plain official URL which the app or
     * browser handles, then the app itself). No credentials are collected
     * and nothing plays inside Nuvio Jarvis; Back returns here because the
     * external activity sits on top of this task. Returns false when
     * nothing could be opened so the caller can fall back to the detail.
     */
    fun openInService(context: Context, service: StreamingService, title: String): Boolean {
        val url = if (title.isBlank()) service.homeUrl else service.searchUrl(title)
        fun viewIntent(pkg: String?): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            if (pkg != null) setPackage(pkg)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        for (pkg in service.packages) {
            val installed = runCatching {
                context.packageManager.getLaunchIntentForPackage(pkg) != null
            }.getOrDefault(false)
            if (!installed) continue
            if (runCatching { context.startActivity(viewIntent(pkg)) }.isSuccess) return true
        }
        if (runCatching { context.startActivity(viewIntent(null)) }.isSuccess) return true
        for (pkg in service.packages) {
            val launch = runCatching {
                context.packageManager.getLaunchIntentForPackage(pkg)
            }.getOrNull() ?: continue
            if (context !is Activity) launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(launch) }.isSuccess) return true
        }
        return false
    }

    // ------------------------------------------------------------------
    // Row building
    // ------------------------------------------------------------------

    data class Watched(val id: String, val name: String, val genres: List<String>)

    data class Titles(
        val watching: String,
        val latestMovies: String,
        val latestSeries: String,
        val czSkDubbing: String,
        val czSkSubtitles: String,
        val uhdHdr: String,
        val becauseYouWatched: (String) -> String,
        val comingSoon: String,
        val csfdTop: String,
        val kidsFamily: String,
        val fairyTales: String,
        val christmas: String,
    )

    private const val MAX_ITEMS = 20
    private const val MIN_DERIVED = 3

    /** An item plus the texts of every loaded row it appeared in. */
    private class Entry(val item: MetaPreview) {
        val sourceTexts = mutableListOf<String>()
        val sourceNorm: String by lazy { normalize(sourceTexts.joinToString(" ")) }
        val itemNorm: String by lazy {
            normalize(
                listOfNotNull(
                    item.name, item.description, item.language, item.country, item.status,
                    item.genres.joinToString(" "),
                    item.links.joinToString(" ") { "${it.name} ${it.category}" },
                ).joinToString(" ")
            )
        }
        val allNorm: String get() = "$sourceNorm $itemNorm"
    }

    fun build(
        rows: List<CatalogRow>,
        watched: List<Watched>,
        titles: Titles,
        watching: List<MetaPreview> = emptyList(),
        newEpisodes: List<MetaPreview> = emptyList(),
        selectedServices: Set<StreamingService> = StreamingService.entries.toSet(),
        today: LocalDate = LocalDate.now(),
    ): List<CatalogRow> {
        val entriesById = LinkedHashMap<String, Entry>()
        for (row in rows) {
            if (isJarvisRow(row.addonId)) continue
            val sourceText = "${row.catalogName} ${row.addonName} ${row.catalogId}"
            for (item in row.items) {
                if (item.id.startsWith("__placeholder_")) continue
                val entry = entriesById.getOrPut(item.id) { Entry(item) }
                if (sourceText !in entry.sourceTexts) entry.sourceTexts += sourceText
            }
        }
        val all = entriesById.values.toList()
        val result = mutableListOf<CatalogRow>()
        fun add(id: String, title: String, items: List<MetaPreview>, min: Int = MIN_DERIVED) {
            val distinct = items.distinctBy { it.id }.take(MAX_ITEMS)
            if (distinct.size >= min) result += row(id, title, distinct)
        }

        // Čo pozerám — series currently being watched (Next Up / in
        // progress), distinct from the Continue Watching resume points.
        add("jarvis_watching", titles.watching, watching, min = 1)

        if (all.isEmpty()) return result

        fun releaseDate(item: MetaPreview): LocalDate? =
            item.released?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        fun year(item: MetaPreview): Int? =
            releaseDate(item)?.year ?: item.releaseInfo?.let {
                Regex("""\b(19|20)\d{2}\b""").find(it)?.value?.toIntOrNull()
            }
        fun isFuture(item: MetaPreview): Boolean {
            val date = releaseDate(item)
            val y = year(item)
            return (date != null && date.isAfter(today)) || (date == null && y != null && y > today.year)
        }
        fun isRecent(item: MetaPreview): Boolean {
            if (isFuture(item)) return false
            val date = releaseDate(item)
            if (date != null) return !date.isBefore(today.minusMonths(18))
            val y = year(item) ?: return false
            return y >= today.year - 1
        }
        val byNewest = compareByDescending<Entry> { releaseDate(it.item)?.toEpochDay() ?: Long.MIN_VALUE }
            .thenByDescending { year(it.item) ?: 0 }
            .thenByDescending { it.item.imdbRating ?: 0f }
        val byRating = compareByDescending<Entry> { it.item.imdbRating ?: 0f }
            .thenByDescending { it.item.voteCount ?: 0 }

        // Najnovšie filmy
        add(
            "jarvis_latest_movies", titles.latestMovies,
            all.filter { it.item.type == ContentType.MOVIE && isRecent(it.item) }
                .sortedWith(byNewest).map { it.item },
        )

        // Najnovšie seriály a nové diely — aired new episodes first.
        val latestSeries = all.filter { it.item.type == ContentType.SERIES && isRecent(it.item) }
            .sortedWith(byNewest).map { it.item }
        add(
            "jarvis_latest_series", titles.latestSeries,
            newEpisodes + latestSeries,
            min = if (newEpisodes.isNotEmpty()) 1 else MIN_DERIVED,
        )

        // CZ/SK dabing / titulky — only on an explicit metadata signal
        // (catalog/addon name or title/description tag), never guessed.
        fun hasCzSk(entry: Entry): Boolean =
            listOf("cz", "sk", "cesky", "ceske", "slovensky", "slovenske", "czech", "slovak")
                .any { containsPhrase(entry.allNorm, it) }
        fun isDubbing(entry: Entry): Boolean = hasCzSk(entry) &&
            listOf("dabing", "dabovany", "dabovana", "dubbing", "dubbed")
                .any { containsPhrase(entry.allNorm, it) }
        fun isSubtitles(entry: Entry): Boolean = hasCzSk(entry) &&
            listOf("titulky", "titulkov", "subtitles", "subtitle")
                .any { containsPhrase(entry.allNorm, it) }
        add(
            "jarvis_czsk_dubbing", titles.czSkDubbing,
            all.filter(::isDubbing).sortedWith(byNewest).map { it.item }, min = 1,
        )
        add(
            "jarvis_czsk_subtitles", titles.czSkSubtitles,
            all.filter(::isSubtitles).sortedWith(byNewest).map { it.item }, min = 1,
        )

        // 4K/HDR — explicit quality signal only.
        fun isUhd(entry: Entry): Boolean =
            listOf("4k", "2160p", "uhd", "hdr", "dolby vision")
                .any { containsPhrase(entry.allNorm, it) }
        add(
            "jarvis_4k_hdr", titles.uhdHdr,
            all.filter(::isUhd).sortedWith(byNewest).map { it.item }, min = 1,
        )

        // Pretože si pozeral… — shared genres with the most recent title.
        val watchedIds = watched.map { it.id }.toSet()
        val seed = watched.firstOrNull { it.genres.isNotEmpty() }
        if (seed != null) {
            val similar = all.filter {
                it.item.id !in watchedIds && it.item.genres.any { g -> g in seed.genres }
            }.sortedWith(byRating).map { it.item }
            add("jarvis_because_watched", titles.becauseYouWatched(seed.name), similar)
        }

        // Čoskoro — future release date/year in loaded metadata.
        add(
            "jarvis_coming_soon", titles.comingSoon,
            all.filter { isFuture(it.item) }
                .sortedBy { releaseDate(it.item)?.toEpochDay() ?: Long.MAX_VALUE }
                .map { it.item },
            min = 1,
        )

        // ČSFD top — ČSFD has no free public API and we do not scrape:
        // the row only surfaces items from a loaded catalog that itself is
        // a ČSFD catalog (e.g. an addon providing one), sorted by rating.
        add(
            "jarvis_csfd_top", titles.csfdTop,
            all.filter { containsPhrase(it.sourceNorm, "csfd") }
                .sortedWith(byRating).map { it.item },
            min = 1,
        )

        // Detské a rodinné — family/kids genres or child age rating,
        // CZ/SK-dubbed titles first.
        fun isKidsFamily(entry: Entry): Boolean {
            val genres = entry.item.genres.map { normalize(it) }
            if (genres.any { it in setOf("family", "kids", "children", "rodinny", "detsky") }) return true
            val age = entry.item.ageRating?.trim()?.uppercase() ?: return false
            return age in setOf("G", "PG", "TV-Y", "TV-Y7", "TV-G", "TV-PG", "0+", "6+", "7+", "U")
        }
        add(
            "jarvis_kids_family", titles.kidsFamily,
            all.filter(::isKidsFamily)
                .sortedWith(compareByDescending<Entry> { isDubbing(it) }.then(byRating))
                .map { it.item },
        )

        // Rozprávky — animated fairy tales, CZ/SK first. Strict signal
        // (CZ/SK origin/language/dabing or pohádka/rozprávka) preferred;
        // falls back to animated family titles when that is all that loaded.
        fun isAnimated(entry: Entry): Boolean =
            entry.item.genres.any { normalize(it) == "animation" }
        fun isCzSkOrigin(entry: Entry): Boolean {
            val country = normalize(entry.item.country.orEmpty())
            val language = normalize(entry.item.language.orEmpty())
            return country in setOf("cz", "sk", "czechia", "czech republic", "slovakia", "cesko", "slovensko") ||
                language in setOf("cs", "sk", "czech", "slovak", "cesky", "slovensky") ||
                listOf("pohadka", "rozpravka", "pohadky", "rozpravky")
                    .any { containsPhrase(entry.allNorm, it) }
        }
        val strictTales = all.filter { isAnimated(it) && (isCzSkOrigin(it) || isDubbing(it)) }
        val tales = if (strictTales.size >= MIN_DERIVED) strictTales
            else all.filter { isAnimated(it) && isKidsFamily(it) }
        add(
            "jarvis_fairy_tales", titles.fairyTales,
            tales.sortedWith(
                compareByDescending<Entry> { isDubbing(it) || isCzSkOrigin(it) }.then(byRating)
            ).map { it.item },
        )

        // Vianočné — Christmas signal in name/genres/description.
        val christmasWords = listOf(
            "christmas", "vianoce", "vanoce", "vianocny", "vianocna", "vianocne",
            "vanocni", "santa claus", "santa", "grinch", "advent", "mikulas",
        )
        add(
            "jarvis_christmas", titles.christmas,
            all.filter { entry -> christmasWords.any { containsPhrase(entry.itemNorm, it) } }
                .sortedWith(byRating).map { it.item },
            min = 1,
        )

        // Streaming rows — only selected services, only when a loaded
        // catalog/metadata actually signals that service. Tap opens the
        // official app/deep link (see openInService + HomeScreen).
        for (service in StreamingService.entries) {
            if (service !in selectedServices) continue
            val items = all.filter { entry ->
                service.aliases.any { containsPhrase(entry.sourceNorm, it) } ||
                    entry.item.links.any { link ->
                        service.aliases.any {
                            containsPhrase(normalize("${link.name} ${link.category}"), it)
                        }
                    }
            }.sortedWith(byNewest).map { it.item }
            val distinct = items.distinctBy { it.id }.take(MAX_ITEMS)
            if (distinct.isNotEmpty()) {
                result += CatalogRow(
                    addonId = "jarvis-streaming-${service.id}",
                    addonName = service.displayName,
                    addonBaseUrl = service.marker,
                    catalogId = "jarvis_streaming_${service.id}",
                    catalogName = service.displayName,
                    type = distinct.first().type,
                    items = distinct,
                    hasMore = false,
                )
            }
        }

        return result
    }

    private fun row(id: String, title: String, items: List<MetaPreview>) = CatalogRow(
        addonId = "jarvis",
        addonName = "Jarvis",
        addonBaseUrl = items.firstOrNull()?.sourceAddonBaseUrl.orEmpty(),
        catalogId = id,
        catalogName = title,
        type = items.firstOrNull()?.type ?: ContentType.MOVIE,
        items = items,
        hasMore = false,
    )

    /** Lowercase, diacritics stripped, non-alphanumerics collapsed to spaces. */
    internal fun normalize(text: String): String {
        val stripped = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return stripped.replace(Regex("[^a-z0-9]+"), " ").trim()
    }

    /** Whole-word/phrase match on normalized text ("max" ≠ "maximum"). */
    internal fun containsPhrase(normalized: String, phrase: String): Boolean =
        " $normalized ".contains(" ${normalize(phrase)} ")
}
