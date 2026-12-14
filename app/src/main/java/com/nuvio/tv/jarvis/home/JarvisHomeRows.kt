package com.nuvio.tv.jarvis.home

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.TelephonyManager
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale
import java.util.TimeZone

/**
 * Jarvis Nuvio Netflix-style home rows. Two honest data sources, never
 * scraping and never a fabricated chart:
 *
 * 1. TMDB (only when the build carries a TMDB key, see [JarvisTmdbRows]):
 *    trending this week, now playing / on the air in the user's country,
 *    discover sorted by popularity with watch_region = country for the
 *    Top 10 rows, genre / acclaimed / anime / international / short rows.
 *    This is TMDB popularity in that region — it is NOT Netflix's own
 *    Top 10 chart (Netflix publishes no such API for other apps).
 * 2. Catalog signals from already-loaded addon/TMDB/Trakt rows plus watch
 *    history, used whenever TMDB data is unavailable or too thin: how many
 *    loaded rows a title appears in and how high, genres, runtime, rating,
 *    release date, explicit CZ/SK / 4K / ČSFD / award / streaming mentions.
 *
 * A row whose signal is absent is hidden instead of being filled with
 * guesses. Continue Watching is the existing row rendered before these;
 * the original addon catalog rows follow. The user can reorder and hide
 * every row here in Settings (persisted, see [rowOrder] / [hiddenRows]).
 */
object JarvisHomeRows {
    private const val PREFS = "jarvis_home"
    private const val KEY_ENABLED = "netflix_rows_enabled"
    private const val KEY_DISABLED_SERVICES = "streaming_services_disabled"
    private const val KEY_MANUAL_COUNTRY = "top10_country_manual"
    private const val KEY_ROW_ORDER = "home_row_order"
    private const val KEY_HIDDEN_ROWS = "home_rows_hidden"

    // Row keys (= catalogIds). Streaming rows are jarvis_streaming_<id>.
    const val ROW_WATCHING = "jarvis_watching"
    const val ROW_EVENING = "jarvis_evening"
    const val ROW_TRENDING = "jarvis_trending"
    const val ROW_TOP10_MOVIES = "jarvis_top10_movies"
    const val ROW_TOP10_SERIES = "jarvis_top10_series"
    const val ROW_NEW_RELEASES = "jarvis_new_releases"
    const val ROW_BECAUSE = "jarvis_because_watched"
    const val ROW_LATEST_MOVIES = "jarvis_latest_movies"
    const val ROW_LATEST_SERIES = "jarvis_latest_series"
    const val ROW_DUBBING = "jarvis_czsk_dubbing"
    const val ROW_SUBTITLES = "jarvis_czsk_subtitles"
    const val ROW_UHD = "jarvis_4k_hdr"
    const val ROW_ACTION = "jarvis_genre_action"
    const val ROW_COMEDY = "jarvis_genre_comedy"
    const val ROW_DRAMA = "jarvis_genre_drama"
    const val ROW_HORROR = "jarvis_genre_horror"
    const val ROW_ROMANCE = "jarvis_genre_romance"
    const val ROW_DOCUMENTARY = "jarvis_genre_documentary"
    const val ROW_AWARD = "jarvis_award_winners"
    const val ROW_ACCLAIMED = "jarvis_critically_acclaimed"
    const val ROW_CSFD = "jarvis_csfd_top"
    const val ROW_KIDS = "jarvis_kids_family"
    const val ROW_TALES = "jarvis_fairy_tales"
    const val ROW_ANIME = "jarvis_anime"
    const val ROW_INTERNATIONAL = "jarvis_international"
    const val ROW_SHORT = "jarvis_short_evening"
    const val ROW_COMING_SOON = "jarvis_coming_soon"
    const val ROW_CHRISTMAS = "jarvis_christmas"

    /** Default Netflix-like order; streaming rows come last. */
    val DEFAULT_ROW_ORDER: List<String> = listOf(
        ROW_WATCHING, ROW_EVENING, ROW_TRENDING, ROW_TOP10_MOVIES, ROW_TOP10_SERIES,
        ROW_NEW_RELEASES, ROW_BECAUSE, ROW_LATEST_MOVIES, ROW_LATEST_SERIES,
        ROW_DUBBING, ROW_SUBTITLES, ROW_UHD,
        ROW_ACTION, ROW_COMEDY, ROW_DRAMA, ROW_HORROR, ROW_ROMANCE,
        ROW_DOCUMENTARY, ROW_AWARD, ROW_ACCLAIMED, ROW_CSFD,
        ROW_KIDS, ROW_TALES, ROW_ANIME, ROW_INTERNATIONAL, ROW_SHORT,
        ROW_COMING_SOON, ROW_CHRISTMAS,
    ) + StreamingService.entries.map { "jarvis_streaming_${it.id}" }

    fun isTop10Row(catalogId: String?): Boolean =
        catalogId == ROW_TOP10_MOVIES || catalogId == ROW_TOP10_SERIES

    /** Persisted user order; unknown/new keys keep their default place. */
    fun rowOrder(context: Context): List<String> {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ROW_ORDER, null)
            ?.split(',')?.map { it.trim() }?.filter { it in DEFAULT_ROW_ORDER }
            .orEmpty()
        return saved + DEFAULT_ROW_ORDER.filter { it !in saved }
    }

    fun setRowOrder(context: Context, order: List<String>) {
        val clean = order.filter { it in DEFAULT_ROW_ORDER }.distinct()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ROW_ORDER, clean.joinToString(",")).apply()
    }

    fun resetRowOrder(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_ROW_ORDER).remove(KEY_HIDDEN_ROWS).apply()
    }

    fun hiddenRows(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_HIDDEN_ROWS, emptySet()).orEmpty()
            .filter { it in DEFAULT_ROW_ORDER }.toSet()

    fun setRowHidden(context: Context, rowKey: String, hidden: Boolean) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = prefs.getStringSet(KEY_HIDDEN_ROWS, emptySet()).orEmpty().toMutableSet()
        if (hidden) current.add(rowKey) else current.remove(rowKey)
        prefs.edit().putStringSet(KEY_HIDDEN_ROWS, current).apply()
    }

    /** Everything that changes the Jarvis rows, for Home resume refresh. */
    fun settingsSignature(context: Context): String = listOf(
        isEnabled(context).toString(),
        selectedServices(context).map { it.id }.sorted().joinToString(","),
        effectiveCountry(context).orEmpty(),
        manualCountry(context).orEmpty(),
        rowOrder(context).joinToString(","),
        hiddenRows(context).sorted().joinToString(","),
    ).joinToString("|")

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
    // Country for Top 10 (no precise location, no IP lookup, no permission)
    // ------------------------------------------------------------------

    /** Manual override from Settings; null = automatic detection. */
    fun manualCountry(context: Context): String? =
        normalizeCountryCode(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_MANUAL_COUNTRY, null)
        )

    fun setManualCountry(context: Context, code: String?) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val clean = normalizeCountryCode(code)
        if (clean == null) prefs.edit().remove(KEY_MANUAL_COUNTRY).apply()
        else prefs.edit().putString(KEY_MANUAL_COUNTRY, clean).apply()
    }

    fun effectiveCountry(context: Context): String? =
        manualCountry(context) ?: detectedCountry(context)

    /**
     * Automatic country from coarse, permission-free signals only, in
     * order: SIM country, mobile network country, app/system locale
     * region, time zone. Never GPS and never an IP geolocation request.
     */
    fun detectedCountry(context: Context): String? {
        val telephony = runCatching {
            context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        }.getOrNull()
        val localeCountry = runCatching {
            context.resources.configuration.locales[0]?.country
        }.getOrNull() ?: Locale.getDefault().country
        return countryFromSignals(
            simCountry = runCatching { telephony?.simCountryIso }.getOrNull(),
            networkCountry = runCatching { telephony?.networkCountryIso }.getOrNull(),
            localeCountry = localeCountry,
            timeZoneId = runCatching { TimeZone.getDefault().id }.getOrNull(),
        )
    }

    fun countryFromSignals(
        simCountry: String?,
        networkCountry: String?,
        localeCountry: String?,
        timeZoneId: String?,
    ): String? = normalizeCountryCode(simCountry)
        ?: normalizeCountryCode(networkCountry)
        ?: normalizeCountryCode(localeCountry)
        ?: timeZoneId?.let { TIME_ZONE_COUNTRIES[it] }

    /** Valid ISO 3166-1 alpha-2 code, uppercased; null for anything else. */
    fun normalizeCountryCode(code: String?): String? {
        val clean = code?.trim()?.uppercase(Locale.US).orEmpty()
        return clean.takeIf { it.length == 2 && it in Locale.getISOCountries() }
    }

    fun countryDisplayName(code: String, locale: Locale = Locale.getDefault()): String =
        Locale("", code).getDisplayCountry(locale).takeIf { it.isNotBlank() } ?: code

    // Only unambiguous single-country zones we can state honestly; a zone
    // shared by several countries is left out rather than guessed.
    private val TIME_ZONE_COUNTRIES = mapOf(
        "Europe/Zurich" to "CH", "Europe/Bratislava" to "SK",
        "Europe/Prague" to "CZ", "Europe/Berlin" to "DE",
        "Europe/Vienna" to "AT", "Europe/Warsaw" to "PL",
        "Europe/Budapest" to "HU", "Europe/London" to "GB",
        "Europe/Dublin" to "IE", "Europe/Paris" to "FR",
        "Europe/Rome" to "IT", "Europe/Madrid" to "ES",
        "Europe/Amsterdam" to "NL", "Europe/Brussels" to "BE",
        "Europe/Zagreb" to "HR", "Europe/Ljubljana" to "SI",
        "Europe/Copenhagen" to "DK", "Europe/Stockholm" to "SE",
        "Europe/Oslo" to "NO", "Europe/Helsinki" to "FI",
        "Europe/Lisbon" to "PT", "Europe/Athens" to "GR",
        "Europe/Bucharest" to "RO", "Europe/Sofia" to "BG",
        "Europe/Kyiv" to "UA", "Europe/Kiev" to "UA",
    )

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
        val trending: String = "Trending now",
        val newReleases: String = "New releases",
        /** Country display name (or code) goes into the title. */
        val top10Movies: (String) -> String = { "Top 10 movies in $it today" },
        val top10Series: (String) -> String = { "Top 10 series in $it today" },
        val action: String = "Action",
        val comedy: String = "Comedies",
        val drama: String = "Dramas",
        val horror: String = "Horror",
        val romance: String = "Romance",
        val documentary: String = "Documentaries",
        val awardWinners: String = "Award winners",
        val criticallyAcclaimed: String = "Critically acclaimed",
        val anime: String = "Anime",
        val international: String = "International",
        val shortEvening: String = "Short for one evening",
        val evening: String = "What to watch tonight",
    )

    private const val MAX_ITEMS = 20
    private const val MIN_DERIVED = 3

    /** An item plus the texts of every loaded row it appeared in. */
    private class Entry(val item: MetaPreview) {
        val sourceTexts = mutableListOf<String>()
        /** Popularity signal from loaded catalogs: rows seen in / best slot. */
        var appearances = 0
        var bestPosition = Int.MAX_VALUE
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
        countryCode: String? = null,
        countryName: String? = null,
        /** TMDB rows by row key, pre-sorted; empty when no key/no data. */
        tmdbItems: Map<String, List<MetaPreview>> = emptyMap(),
        rowOrder: List<String> = DEFAULT_ROW_ORDER,
        hiddenRows: Set<String> = emptySet(),
    ): List<CatalogRow> {
        val entriesById = LinkedHashMap<String, Entry>()
        for (row in rows) {
            if (isJarvisRow(row.addonId)) continue
            val sourceText = "${row.catalogName} ${row.addonName} ${row.catalogId}"
            row.items.forEachIndexed { index, item ->
                if (item.id.startsWith("__placeholder_")) return@forEachIndexed
                val entry = entriesById.getOrPut(item.id) { Entry(item) }
                if (sourceText !in entry.sourceTexts) entry.sourceTexts += sourceText
                entry.appearances++
                if (index < entry.bestPosition) entry.bestPosition = index
            }
        }
        val all = entriesById.values.toList()
        val built = LinkedHashMap<String, CatalogRow>()
        fun add(id: String, title: String, items: List<MetaPreview>, min: Int = MIN_DERIVED) {
            val distinct = items.distinctBy { it.id }.take(MAX_ITEMS)
            if (distinct.size >= min) built[id] = row(id, title, distinct)
        }
        /** TMDB first when it has enough real posters, else catalog signal. */
        fun addPreferred(
            id: String,
            title: String,
            catalogItems: List<MetaPreview>,
            min: Int = MIN_DERIVED,
            limit: Int = MAX_ITEMS,
        ) {
            val tmdb = tmdbItems[id].orEmpty()
                .filter { !it.poster.isNullOrBlank() }
                .distinctBy { it.id }
            val catalog = catalogItems.distinctBy { it.id }
            // Real TMDB data wins whenever it clears the minimum; the
            // catalog signal is only the no-key / no-data fallback.
            val chosen = (if (tmdb.size >= min) tmdb else catalog).take(limit)
            if (chosen.size >= min) built[id] = row(id, title, chosen)
        }

        // Čo pozerám — series currently being watched (Next Up / in
        // progress), distinct from the Continue Watching resume points.
        add(ROW_WATCHING, titles.watching, watching, min = 1)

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

        // Najnovšie filmy. Catalog items often carry no release date at
        // all (fresh TV install, lazy catalogs) — then the row falls back
        // to every loaded movie, newest-known first, instead of vanishing.
        val recentMovies = all.filter { it.item.type == ContentType.MOVIE && isRecent(it.item) }
        add(
            "jarvis_latest_movies", titles.latestMovies,
            (if (recentMovies.size >= MIN_DERIVED) recentMovies
             else all.filter { it.item.type == ContentType.MOVIE })
                .sortedWith(byNewest).map { it.item },
        )

        // Najnovšie seriály a nové diely — aired new episodes first.
        val recentSeries = all.filter { it.item.type == ContentType.SERIES && isRecent(it.item) }
        val latestSeries = (if (recentSeries.size >= MIN_DERIVED) recentSeries
            else all.filter { it.item.type == ContentType.SERIES })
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

        // Pretože si pozeral… — on-device only: genres of the most recent
        // watched titles (Continue Watching on this device) scored against
        // already-loaded catalog items. Nothing about the watch history
        // leaves the device; there is no server recommendation call.
        val watchedIds = watched.map { it.id }.toSet()
        val seeds = watched.filter { it.genres.isNotEmpty() }.take(3)
        if (seeds.isNotEmpty()) {
            fun score(entry: Entry): Double {
                val genres = entry.item.genres.map { canonicalGenre(it) }.toSet()
                var total = 0.0
                seeds.forEachIndexed { index, seed ->
                    val shared = seed.genres.count { canonicalGenre(it) in genres }
                    total += shared * (3 - index)
                }
                return total
            }
            val similar = all.filter { it.item.id !in watchedIds && score(it) > 0 }
                .sortedWith(
                    compareByDescending<Entry> { score(it) }
                        .thenByDescending { it.item.imdbRating ?: 0f }
                        .thenByDescending { it.appearances }
                )
                .map { it.item }
            add(ROW_BECAUSE, titles.becauseYouWatched(seeds.first().name), similar)
        }

        // Čo pozerať dnes večer — one-evening pick from loaded catalogs:
        // popular + decently rated, movie runtime fits an evening when
        // known, CZ/SK-dubbed signal first (stream itself is auto-selected
        // CZ/SK in best quality at playback). Mood/company/time variants
        // are catalog rows in the Katalógy addon (Dnes večer: …).
        val evening = all.filter { entry ->
            if (entry.item.id in watchedIds || isFuture(entry.item)) return@filter false
            val rating = entry.item.imdbRating
            if (rating != null && rating < 6.8f) return@filter false
            val minutes = parseRuntimeMinutes(entry.item.runtime)
            when (entry.item.type) {
                ContentType.MOVIE -> minutes == null || minutes in 70..155
                ContentType.SERIES -> minutes == null || minutes <= 65
                else -> false
            }
        }.sortedWith(
            compareByDescending<Entry> { isDubbing(it) }
                .thenByDescending { it.appearances }
                .thenBy { it.bestPosition }
                .thenByDescending { it.item.imdbRating ?: 0f }
        ).map { it.item }
        add(ROW_EVENING, titles.evening, evening)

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

        // --------------------------------------------------------------
        // Netflix-style rows. TMDB data (JarvisTmdbRows) wins when present;
        // otherwise the catalog-signal fallback below. Rows with neither
        // signal stay hidden.
        // --------------------------------------------------------------
        // Popularity in the loaded catalogs: seen in many rows, high up.
        val byPopularity = compareByDescending<Entry> { it.appearances }
            .thenBy { it.bestPosition }
            .thenByDescending { it.item.imdbRating ?: 0f }
            .thenByDescending { it.item.voteCount ?: 0 }

        // Trendy teraz — TMDB trending this week, else titles surfacing
        // across several loaded rows or in a trending/popular catalog.
        val trendingWords = listOf(
            "trending", "trend", "popular", "popularne", "oblubene", "top",
            "najsledovanejsie", "najpozeranejsie", "beliebt", "angesagt",
        )
        val trendingSignal = all.filter { entry ->
            entry.appearances >= 2 ||
                trendingWords.any { containsPhrase(entry.sourceNorm, it) }
        }
        addPreferred(
            ROW_TRENDING, titles.trending,
            (if (trendingSignal.size >= MIN_DERIVED) trendingSignal else all)
                .sortedWith(byPopularity).map { it.item },
        )

        // Top 10 krajiny — TMDB popularity among titles streamable in the
        // country (watch_region), else the strongest catalog popularity
        // signal with real posters, country/language matches first. This
        // is not Netflix's own chart; see the class doc.
        val countryLabel = countryName?.takeIf { it.isNotBlank() }
            ?: countryCode?.let { countryDisplayName(it) }
        if (countryLabel != null) {
            fun countryBoost(entry: Entry): Boolean {
                val code = countryCode?.lowercase(Locale.US) ?: return false
                val country = normalize(entry.item.country.orEmpty())
                val language = normalize(entry.item.language.orEmpty())
                return country == code || language == code ||
                    containsPhrase(entry.sourceNorm, normalize(countryLabel))
            }
            fun top10(type: ContentType): List<MetaPreview> = all
                .filter { it.item.type == type && !it.item.poster.isNullOrBlank() }
                .sortedWith(
                    compareByDescending<Entry> { countryBoost(it) }.then(byPopularity)
                )
                .map { it.item }
            addPreferred(
                ROW_TOP10_MOVIES, titles.top10Movies(countryLabel),
                top10(ContentType.MOVIE), limit = 10,
            )
            addPreferred(
                ROW_TOP10_SERIES, titles.top10Series(countryLabel),
                top10(ContentType.SERIES), limit = 10,
            )
        }

        // Nové vydania — TMDB now playing / on the air in the country,
        // else released in the last four months (tighter than Najnovšie).
        fun isNewRelease(item: MetaPreview): Boolean {
            if (isFuture(item)) return false
            val date = releaseDate(item) ?: return false
            return !date.isBefore(today.minusMonths(4))
        }
        addPreferred(
            ROW_NEW_RELEASES, titles.newReleases,
            all.filter { isNewRelease(it.item) }.sortedWith(byNewest).map { it.item },
        )

        // Žánre — genre metadata in any of sk/cs/de/en (TMDB items carry
        // English genre names, catalogs may carry localized ones).
        fun genreRow(id: String, title: String, aliases: Set<String>) {
            addPreferred(
                id, title,
                all.filter { entry ->
                    // Genre metadata is often empty in addon catalogs; the
                    // catalog name itself ("Action Movies", "Komédie") is
                    // an explicit genre signal too.
                    entry.item.genres.any { normalize(it) in aliases } ||
                        aliases.any { containsPhrase(entry.sourceNorm, it) }
                }.sortedWith(byPopularity).map { it.item },
            )
        }
        genreRow(ROW_ACTION, titles.action, setOf(
            "action", "akcny", "akcne", "akcni", "action adventure", "war", "vojnovy"))
        genreRow(ROW_COMEDY, titles.comedy, setOf(
            "comedy", "komedia", "komedie", "komodie", "humor"))
        genreRow(ROW_DRAMA, titles.drama, setOf("drama", "dramaticky"))
        genreRow(ROW_HORROR, titles.horror, setOf("horror", "horor"))
        genreRow(ROW_ROMANCE, titles.romance, setOf(
            "romance", "romanticky", "romanticke", "romantisch", "liebesfilm"))
        genreRow(ROW_DOCUMENTARY, titles.documentary, setOf(
            "documentary", "dokument", "dokumentarny", "dokumentarni", "dokumentation"))

        // Ocenené — only an explicit award signal in loaded metadata
        // (TMDB has no awards data, so there is no TMDB variant).
        val awardWords = listOf(
            "oscar", "academy award", "golden globe", "bafta", "cannes",
            "emmy", "award winning", "award winner", "ocenene", "oceneny",
            "preisgekront", "cesky lev", "slnko v sieti",
        )
        add(
            ROW_AWARD, titles.awardWinners,
            all.filter { entry -> awardWords.any { containsPhrase(entry.allNorm, it) } }
                .sortedWith(byRating).map { it.item },
            min = 1,
        )

        // Kritikmi oceňované — TMDB top-rated with a real vote floor,
        // else high rating in loaded metadata (vote floor when known).
        addPreferred(
            ROW_ACCLAIMED, titles.criticallyAcclaimed,
            all.filter { entry ->
                val rating = entry.item.imdbRating ?: return@filter false
                rating >= 8.0f && (entry.item.voteCount?.let { it >= 500 } ?: true)
            }.sortedWith(byRating).map { it.item },
        )

        // Anime — explicit Anime genre, or animation from Japan / in
        // Japanese / from an anime catalog. Plain animation is not anime.
        fun isAnime(entry: Entry): Boolean {
            val genres = entry.item.genres.map { normalize(it) }
            if ("anime" in genres) return true
            if (!isAnimated(entry)) return false
            val country = normalize(entry.item.country.orEmpty())
            val language = normalize(entry.item.language.orEmpty())
            return country in setOf("jp", "japan", "japonsko") ||
                language in setOf("ja", "japanese", "japonsky") ||
                containsPhrase(entry.sourceNorm, "anime")
        }
        addPreferred(
            ROW_ANIME, titles.anime,
            all.filter(::isAnime).sortedWith(byPopularity).map { it.item },
        )

        // Medzinárodné — non-English/CZ/SK originals: language or origin
        // country present and outside sk/cs/en (and the user's country).
        fun isInternational(entry: Entry): Boolean {
            val language = normalize(entry.item.language.orEmpty())
            if (language.isNotEmpty()) {
                return language !in setOf(
                    "sk", "cs", "en", "slovak", "czech", "english",
                    "slovensky", "cesky", "anglicky",
                ) && language != countryCode?.lowercase(Locale.US)
            }
            val country = normalize(entry.item.country.orEmpty())
            return country.isNotEmpty() && country !in setOf(
                "sk", "cz", "us", "gb", "slovakia", "czechia", "czech republic",
                "usa", "united states", "united kingdom", "slovensko", "cesko",
            ) && country != countryCode?.lowercase(Locale.US)
        }
        addPreferred(
            ROW_INTERNATIONAL, titles.international,
            all.filter(::isInternational).sortedWith(byPopularity).map { it.item },
        )

        // Krátke na jeden večer — runtime metadata: movies up to 100 min,
        // series episodes up to 45 min. No runtime, no guessing.
        addPreferred(
            ROW_SHORT, titles.shortEvening,
            all.filter { entry ->
                val minutes = parseRuntimeMinutes(entry.item.runtime) ?: return@filter false
                when (entry.item.type) {
                    ContentType.MOVIE -> minutes in 40..100
                    ContentType.SERIES -> minutes in 10..45
                    else -> false
                }
            }.sortedWith(byPopularity).map { it.item },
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
                built["jarvis_streaming_${service.id}"] = CatalogRow(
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

        // User order + hidden rows. Each row key exists exactly once in
        // DEFAULT_ROW_ORDER, so the merged category lists never duplicate
        // a row (titles themselves may appear in several rows, as on
        // Netflix); items are distinct within every row.
        val orderedKeys = (rowOrder.filter { it in DEFAULT_ROW_ORDER }.distinct() +
            DEFAULT_ROW_ORDER.filter { it !in rowOrder })
        return orderedKeys.mapNotNull { key ->
            if (key in hiddenRows) null else built[key]
        }
    }

    /** "1h 35m", "1:35", "95 min", "95" -> minutes; null when unknown. */
    internal fun parseRuntimeMinutes(runtime: String?): Int? {
        val text = runtime?.trim()?.lowercase(Locale.US).orEmpty()
        if (text.isEmpty()) return null
        Regex("""^(\d+):(\d{2})(?::\d{2})?$""").find(text)?.let {
            return it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt()
        }
        val hours = Regex("""(\d+)\s*h""").find(text)?.groupValues?.get(1)?.toIntOrNull()
        val minutes = Regex("""(\d+)\s*(?:m|min)""").find(text)?.groupValues?.get(1)?.toIntOrNull()
        if (hours != null || minutes != null) return (hours ?: 0) * 60 + (minutes ?: 0)
        return text.toIntOrNull()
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

    /**
     * Genre name canonicalized across sk/cs/de/en catalogs, so a watched
     * "Drama" matches a catalog "Dráma" and "Action" matches "Akčný".
     */
    internal fun canonicalGenre(genre: String): String {
        val g = normalize(genre)
        return GENRE_ALIASES[g] ?: g
    }

    private val GENRE_ALIASES = mapOf(
        "akcny" to "action", "akcne" to "action", "akcni" to "action",
        "action adventure" to "action",
        "komedia" to "comedy", "komedie" to "comedy", "komodie" to "comedy",
        "dramaticky" to "drama",
        "horor" to "horror",
        "romanticky" to "romance", "romanticke" to "romance",
        "romantisch" to "romance",
        "rodinny" to "family", "detsky" to "family", "kids" to "family",
        "children" to "family",
        "animovany" to "animation", "animovane" to "animation",
        "krimi" to "crime",
        "dokumentarny" to "documentary", "dokumentarni" to "documentary",
        "dokument" to "documentary",
        "vedeckofantasticky" to "science fiction", "sci fi" to "science fiction",
        "vojnovy" to "war", "valecny" to "war",
        "mysteriozny" to "mystery",
        "historicky" to "history",
        "hudobny" to "music",
        "dobrodruzny" to "adventure",
    )

    /** Whole-word/phrase match on normalized text ("max" ≠ "maximum"). */
    internal fun containsPhrase(normalized: String, phrase: String): Boolean =
        " $normalized ".contains(" ${normalize(phrase)} ")
}
