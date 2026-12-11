package com.nuvio.tv.jarvis.home

import android.content.Context
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import java.time.LocalDate

/**
 * Jarvis Nuvio Netflix-style home rows, built from catalogs already loaded
 * (addons/TMDB/Trakt via existing rows) plus watch history genres.
 * No new API/key; degrades to trending/top-rated when there is no history.
 */
object JarvisHomeRows {
    private const val PREFS = "jarvis_home"
    private const val KEY_ENABLED = "netflix_rows_enabled"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, enabled).apply()
    }

    data class Watched(val id: String, val name: String, val genres: List<String>)

    fun build(
        rows: List<CatalogRow>,
        watched: List<Watched>,
        comingSoonTitle: String,
        becauseYouWatchedTitle: (String) -> String,
        recommendedTitle: String,
    ): List<CatalogRow> {
        val kidsMode = false // filtered by caller via rows when enabled
        val all = rows.flatMap { it.items }.distinctBy { it.id }
        if (all.isEmpty()) return emptyList()
        val watchedIds = watched.map { it.id }.toSet()
        val today = LocalDate.now()
        val result = mutableListOf<CatalogRow>()

        // Coming soon: future release date / future year.
        val comingSoon = all.filter { item ->
            val date = item.released?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val year = item.releaseInfo?.take(4)?.toIntOrNull()
            (date != null && date.isAfter(today)) || (year != null && year > today.year)
        }.sortedBy { it.released ?: it.releaseInfo }.take(20)
        if (comingSoon.size >= 3) result += row("jarvis_coming_soon", comingSoonTitle, comingSoon)

        // Because you watched X: shared genres with most recent watched title.
        val seed = watched.firstOrNull { it.genres.isNotEmpty() }
        if (seed != null) {
            val similar = all.filter { it.id !in watchedIds && it.genres.any { g -> g in seed.genres } }
                .sortedByDescending { (it.imdbRating ?: 0f) }.take(20)
            if (similar.size >= 3) {
                result += row("jarvis_because_watched", becauseYouWatchedTitle(seed.name), similar)
            }
        }

        // Recommended for you: genre frequency from history, else top rated.
        val genreWeight = watched.flatMap { it.genres }.groupingBy { it }.eachCount()
        val recommended = all.filter { it.id !in watchedIds }
            .sortedByDescending { item ->
                item.genres.sumOf { genreWeight[it] ?: 0 } * 10 + (item.imdbRating ?: 0f)
            }.take(20)
        if (recommended.size >= 3) result += row("jarvis_recommended", recommendedTitle, recommended)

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
}
