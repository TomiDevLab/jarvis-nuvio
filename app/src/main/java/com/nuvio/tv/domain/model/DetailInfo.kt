package com.nuvio.tv.domain.model

import androidx.compose.runtime.Immutable

/** One synopsis variant, tagged with the language it is actually written in. */
@Immutable
data class SynopsisVariant(
    val language: String,
    val text: String
)

/** A streaming offer from TMDB watch providers (JustWatch data), for one region. */
@Immutable
data class WatchProviderOffer(
    val region: String,
    /** flatrate | free | ads | rent | buy */
    val kind: String,
    val providerName: String,
    val logoUrl: String? = null
)

/** Subtitle languages one installed addon returned for this title (on-demand check). */
@Immutable
data class SubtitleAvailability(
    val addonName: String,
    val languages: List<String>
)

/**
 * Extra detail-screen information that does not fit on [Meta]: localized
 * synopses, spoken/original languages, streaming availability and the
 * installed sources that can serve this title. Everything here is
 * best-effort metadata; empty means "not known", never "does not exist".
 */
@Immutable
data class DetailExtraInfo(
    val synopses: List<SynopsisVariant> = emptyList(),
    /** TMDB spoken_languages (original audio languages of the production). */
    val spokenLanguages: List<String> = emptyList(),
    val watchProviders: List<WatchProviderOffer> = emptyList(),
    /** Installed addons exposing a stream resource for this type: source badges. */
    val streamSources: List<String> = emptyList(),
    /** Installed addons exposing a subtitles resource for this type. */
    val subtitleSources: List<String> = emptyList(),
    /** Dubbing languages parsed from cached stream metadata, when a search already ran. */
    val cachedDubbingLanguages: List<String> = emptyList(),
    /** Embedded subtitle languages from cached stream metadata. */
    val cachedEmbeddedSubtitleLanguages: List<String> = emptyList(),
    val subtitleCheck: List<SubtitleAvailability>? = null,
    val isSubtitleCheckLoading: Boolean = false,
    val subtitleCheckFailed: Boolean = false
)

/**
 * Pick the synopsis to show: app language first, then Slovak, Czech, English,
 * then whatever exists. Returns null when there is no variant at all.
 */
fun selectSynopsis(
    variants: List<SynopsisVariant>,
    appLanguage: String
): SynopsisVariant? {
    val usable = variants.filter { it.text.isNotBlank() }
    if (usable.isEmpty()) return null
    val preference = listOf(appLanguage.lowercase().take(2), "sk", "cs", "en")
        .filter { it.isNotBlank() }
        .distinct()
    for (language in preference) {
        usable.firstOrNull { it.language.lowercase().take(2) == language }?.let { return it }
    }
    return usable.first()
}

/**
 * Dubbing/audio languages mentioned in stream name/title/description/badges.
 * Deliberately conservative: only explicit language words/codes, so a plain
 * release name does not invent a dub. Returns ISO codes, SK/CS first.
 */
fun parseStreamAudioLanguages(texts: List<String>): List<String> {
    val haystack = texts.joinToString(" ").lowercase()
    if (haystack.isBlank()) return emptyList()
    val patterns = listOf(
        "sk" to listOf("slovak", "slovensky", "slovenčina", "dabing sk", "sk dabing", "svk"),
        "cs" to listOf("czech", "česky", "cesky", "čeština", "dabing cz", "cz dabing", "cze"),
        "en" to listOf("english", "eng"),
        "de" to listOf("german", "deutsch", "ger", "deu"),
        "hu" to listOf("hungarian", "magyar", "hun"),
        "pl" to listOf("polish", "polski", "pol"),
        "uk" to listOf("ukrainian", "ukr"),
        "fr" to listOf("french", "français", "fre", "fra"),
        "es" to listOf("spanish", "español", "esp", "spa"),
        "it" to listOf("italian", "italiano", "ita"),
        "ja" to listOf("japanese", "jpn"),
        "ko" to listOf("korean", "kor")
    )
    return patterns.filter { (_, words) ->
        words.any { word ->
            Regex("(?<![a-záčďéíľĺňóôŕšťúýž])${Regex.escape(word)}(?![a-záčďéíľĺňóôŕšťúýž])")
                .containsMatchIn(haystack)
        }
    }.map { it.first }
}
