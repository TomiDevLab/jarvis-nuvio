package com.nuvio.tv.ui.screens.detail

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.DetailExtraInfo
import com.nuvio.tv.domain.model.MDBListRatings
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.selectSynopsis
import com.nuvio.tv.jarvis.translate.CommentTranslator
import com.nuvio.tv.jarvis.translate.rememberOnDeviceTranslation
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.languageCodeToName
import java.util.Locale

/**
 * Info tab: full synopsis (Slovak first, then Czech/English, language
 * labelled; on-device ML Kit translation with an original toggle when it is
 * not in the app language), ratings (ČSFD link, Rotten Tomatoes, IMDb,
 * TMDB), facts (cast/director/writer/country/language…), streaming
 * availability, installed sources and dubbing/subtitle availability.
 * Similar titles and trailers keep their own tabs. Dark island / white
 * design, single column on mobile, D-pad focusable actions on TV.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun DetailInfoSection(
    meta: Meta,
    extraInfo: DetailExtraInfo?,
    isLoading: Boolean,
    mdbListRatings: MDBListRatings?,
    tmdbRating: Float?,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    sectionFocusRequester: FocusRequester? = null,
    onCheckSubtitles: () -> Unit = {}
) {
    val context = LocalContext.current
    val isNarrowScreen = LocalConfiguration.current.screenWidthDp < 600
    val horizontalPadding = if (isNarrowScreen) 16.dp else NuvioTheme.spacing.xxxl
    val appLanguage = remember { CommentTranslator.targetLanguage() }

    val synopsis = remember(extraInfo?.synopses, appLanguage) {
        selectSynopsis(extraInfo?.synopses.orEmpty(), appLanguage)
    }
    val synopsisText = synopsis?.text ?: meta.description?.takeIf { it.isNotBlank() }
    val translationState = rememberOnDeviceTranslation(
        original = synopsisText.orEmpty(),
        sourceLanguageHint = synopsis?.language
    )
    var showOriginal by remember(meta.id, synopsisText) { mutableStateOf(false) }
    val translated = translationState.translation
    val displaySynopsis = if (translated != null && !showOriginal) translated.text else synopsisText
    val synopsisLanguage = synopsis?.language ?: translationState.sourceLanguage

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = NuvioTheme.spacing.sm)
            .then(
                if (sectionFocusRequester != null) {
                    Modifier.focusRequester(sectionFocusRequester)
                } else {
                    Modifier
                }
            )
            .focusRestorer()
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        // --- Synopsis island ---
        InfoIsland {
            SectionTitle(stringResource(R.string.detail_info_synopsis))
            if (displaySynopsis.isNullOrBlank()) {
                MutedText(
                    if (isLoading) stringResource(R.string.detail_info_loading)
                    else stringResource(R.string.detail_info_no_synopsis)
                )
            } else {
                Text(
                    text = displaySynopsis,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White
                )
                synopsisLanguage?.let { language ->
                    MutedText(
                        stringResource(
                            R.string.detail_info_synopsis_language,
                            languageDisplayName(language)
                        )
                    )
                }
                when {
                    translated != null -> {
                        MutedText(
                            stringResource(
                                R.string.detail_info_translated_on_device,
                                languageDisplayName(translated.sourceLanguage)
                            )
                        )
                        InfoActionButton(
                            label = stringResource(
                                if (showOriginal) R.string.detail_info_show_translation
                                else R.string.detail_info_show_original
                            ),
                            upFocusRequester = upFocusRequester,
                            onClick = { showOriginal = !showOriginal }
                        )
                    }
                    translationState.isTranslating -> {
                        MutedText(stringResource(R.string.detail_info_translating))
                        if (translationState.modelDownloadNeeded) {
                            MutedText(stringResource(R.string.detail_info_model_download))
                        }
                    }
                    translationState.modelDownloadNeeded -> {
                        MutedText(stringResource(R.string.detail_info_model_download))
                    }
                }
            }
            if (isLoading && extraInfo == null) {
                MutedText(stringResource(R.string.detail_info_loading))
            }
        }

        // --- Ratings island ---
        InfoIsland {
            SectionTitle(stringResource(R.string.detail_info_ratings))
            val unavailable = stringResource(R.string.detail_info_rating_unavailable)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // No ČSFD rating source exists in the app; never invent one.
                InfoChip("ČSFD: $unavailable")
                val rt = mdbListRatings?.tomatoes
                InfoChip(
                    "Rotten Tomatoes: " + (rt?.let { "${it.toInt()}%" } ?: unavailable)
                )
                mdbListRatings?.audience?.let { InfoChip("RT Audience: ${it.toInt()}%") }
                val imdb = mdbListRatings?.imdb ?: meta.imdbRating?.toDouble()
                InfoChip("IMDb: " + (imdb?.let { formatDetailRating(it) } ?: unavailable))
                val tmdb = mdbListRatings?.tmdb ?: tmdbRating?.toDouble()
                InfoChip("TMDB: " + (tmdb?.let { formatDetailRating(it) } ?: unavailable))
                mdbListRatings?.metacritic?.let { InfoChip("Metacritic: ${it.toInt()}") }
                mdbListRatings?.letterboxd?.let { InfoChip("Letterboxd: ${formatDetailRating(it)}") }
                mdbListRatings?.trakt?.let { InfoChip("Trakt: ${it.toInt()}%") }
            }
            InfoActionButton(
                label = stringResource(R.string.detail_info_csfd_open),
                upFocusRequester = upFocusRequester,
                onClick = {
                    val query = Uri.encode(meta.name)
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.csfd.cz/hledat/?q=$query"))
                        )
                    }
                }
            )
        }

        // --- Facts island ---
        val facts = buildList {
            if (meta.director.isNotEmpty()) {
                add(R.string.detail_info_director to meta.director.joinToString(", "))
            }
            if (meta.writer.isNotEmpty()) {
                add(R.string.detail_info_writer to meta.writer.joinToString(", "))
            }
            val castNames = meta.castMembers
                .filter { member ->
                    member.character == null ||
                        member.character !in listOf("Director", "Writer", "Creator")
                }
                .map { it.name }
                .ifEmpty { meta.cast }
            if (castNames.isNotEmpty()) {
                add(R.string.detail_info_cast to castNames.take(15).joinToString(", "))
            }
            meta.country?.takeIf { it.isNotBlank() }?.let {
                add(R.string.detail_info_country to countryDisplayNames(it))
            }
            meta.language?.takeIf { it.isNotBlank() }?.let {
                add(R.string.detail_info_original_language to languageDisplayName(it))
            }
            extraInfo?.spokenLanguages?.takeIf { it.isNotEmpty() }?.let { languages ->
                add(
                    R.string.detail_info_spoken_languages to
                        languages.joinToString(", ") { languageDisplayName(it) }
                )
            }
            if (meta.genres.isNotEmpty()) {
                add(R.string.detail_info_genres to meta.genres.joinToString(", "))
            }
            meta.runtime?.takeIf { it.isNotBlank() }?.let {
                add(R.string.detail_info_runtime to it)
            }
            (meta.released ?: meta.releaseInfo)?.takeIf { it.isNotBlank() }?.let {
                add(R.string.detail_info_release to it)
            }
            meta.status?.takeIf { it.isNotBlank() }?.let {
                add(R.string.detail_info_status to it)
            }
            meta.ageRating?.takeIf { it.isNotBlank() }?.let {
                add(R.string.detail_info_age_rating to it)
            }
            meta.awards?.takeIf { it.isNotBlank() }?.let {
                add(R.string.detail_info_awards to it)
            }
        }
        if (facts.isNotEmpty()) {
            InfoIsland {
                SectionTitle(stringResource(R.string.detail_info_facts))
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    if (maxWidth < 600.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            facts.forEach { (labelRes, value) ->
                                FactRow(stringResource(labelRes), value)
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            facts.chunked(2).forEach { rowFacts ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                                ) {
                                    rowFacts.forEach { (labelRes, value) ->
                                        Column(modifier = Modifier.weight(1f)) {
                                            FactRow(stringResource(labelRes), value)
                                        }
                                    }
                                    if (rowFacts.size == 1) {
                                        Column(modifier = Modifier.weight(1f)) {}
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- Availability island ---
        InfoIsland {
            SectionTitle(stringResource(R.string.detail_info_availability))
            val offers = extraInfo?.watchProviders.orEmpty()
            if (offers.isEmpty()) {
                MutedText(
                    if (isLoading) stringResource(R.string.detail_info_loading)
                    else stringResource(R.string.detail_info_availability_none)
                )
            } else {
                offers.groupBy { it.region }.forEach { (region, regionOffers) ->
                    Text(
                        text = countryDisplayNames(region),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                    regionOffers.groupBy { it.kind }.forEach { (kind, kindOffers) ->
                        MutedText(stringResource(kindLabelRes(kind)))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            kindOffers.forEach { offer ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.White.copy(alpha = 0.12f))
                                        .border(
                                            BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                            RoundedCornerShape(999.dp)
                                        )
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    offer.logoUrl?.let { logo ->
                                        AsyncImage(
                                            model = logo,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                        )
                                    }
                                    Text(
                                        text = offer.providerName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }
            MutedText(stringResource(R.string.detail_info_availability_source))

            SectionTitle(stringResource(R.string.detail_info_sources))
            val sources = extraInfo?.streamSources.orEmpty()
            if (sources.isEmpty()) {
                MutedText(stringResource(R.string.detail_info_sources_none))
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sources.forEach { InfoChip(it) }
                }
            }
            MutedText(stringResource(R.string.detail_info_sources_note))
        }

        // --- Dubbing / subtitles island ---
        InfoIsland {
            SectionTitle(stringResource(R.string.detail_info_dubbing_subtitles))
            val dubbing = extraInfo?.cachedDubbingLanguages.orEmpty()
            if (dubbing.isNotEmpty()) {
                Text(
                    text = stringResource(
                        R.string.detail_info_dubbing_cached,
                        dubbing.joinToString(", ") { languageDisplayName(it) }
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White
                )
            } else {
                MutedText(stringResource(R.string.detail_info_dubbing_unknown))
            }
            val embedded = extraInfo?.cachedEmbeddedSubtitleLanguages.orEmpty()
            if (embedded.isNotEmpty()) {
                MutedText(
                    stringResource(
                        R.string.detail_info_embedded_subtitles,
                        embedded.joinToString(", ") { languageDisplayName(it) }
                    )
                )
            }
            val subtitleSources = extraInfo?.subtitleSources.orEmpty()
            MutedText(
                if (subtitleSources.isEmpty()) {
                    stringResource(R.string.detail_info_subtitle_sources_none)
                } else {
                    stringResource(
                        R.string.detail_info_subtitle_sources,
                        subtitleSources.joinToString(", ")
                    )
                }
            )

            val check = extraInfo?.subtitleCheck
            when {
                extraInfo?.isSubtitleCheckLoading == true ->
                    MutedText(stringResource(R.string.detail_info_checking_subtitles))
                extraInfo?.subtitleCheckFailed == true ->
                    MutedText(stringResource(R.string.detail_info_subtitles_failed))
                check != null && check.isEmpty() ->
                    MutedText(stringResource(R.string.detail_info_subtitles_none))
                check != null -> check.forEach { availability ->
                    Text(
                        text = availability.addonName + ": " +
                            availability.languages.joinToString(", ") { languageDisplayName(it) },
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White
                    )
                }
            }
            InfoActionButton(
                label = stringResource(R.string.detail_info_check_subtitles),
                upFocusRequester = upFocusRequester,
                downFocusRequester = downFocusRequester,
                onClick = onCheckSubtitles
            )
            MutedText(stringResource(R.string.detail_info_similar_note))
        }
    }
}

@Composable
private fun InfoIsland(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xCC1A3A66), Color(0xE6121316), Color(0xE6071628))
                )
            )
            .border(
                BorderStroke(1.dp, Color.White.copy(alpha = 0.30f)),
                RoundedCornerShape(20.dp)
            )
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        content()
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = Color.White,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun MutedText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = 0.72f)
    )
}

@Composable
private fun FactRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = 0.62f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White
        )
    }
}

@Composable
private fun InfoChip(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .border(
                BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                RoundedCornerShape(999.dp)
            )
            .padding(horizontal = 12.dp, vertical = 7.dp)
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun InfoActionButton(
    label: String,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        modifier = Modifier
            .focusProperties {
                if (upFocusRequester != null) up = upFocusRequester
                if (downFocusRequester != null) down = downFocusRequester
            }
            .onFocusChanged { isFocused = it.isFocused },
        colors = CardDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.14f),
            focusedContainerColor = Color.White
        ),
        border = CardDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(0.dp, Color.Transparent),
                shape = RoundedCornerShape(999.dp)
            )
        ),
        shape = CardDefaults.shape(RoundedCornerShape(999.dp)),
        scale = CardDefaults.scale(focusedScale = 1.03f)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = if (isFocused) Color.Black else Color.White,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
        )
    }
}

private fun kindLabelRes(kind: String): Int = when (kind) {
    "free" -> R.string.detail_info_kind_free
    "ads" -> R.string.detail_info_kind_ads
    "rent" -> R.string.detail_info_kind_rent
    "buy" -> R.string.detail_info_kind_buy
    else -> R.string.detail_info_kind_flatrate
}

private fun formatDetailRating(value: Double): String =
    String.format(Locale.US, "%.1f", value)

private fun languageDisplayName(code: String): String {
    val normalized = code.trim().lowercase().take(2)
    if (normalized.isBlank()) return code
    return runCatching { languageCodeToName(normalized) }
        .getOrDefault(normalized.uppercase(Locale.US))
        .replaceFirstChar { it.uppercase(Locale.getDefault()) }
}

private fun countryDisplayNames(raw: String): String =
    raw.split(",").map { part ->
        val code = part.trim()
        if (code.length == 2) {
            Locale("", code.uppercase(Locale.US))
                .getDisplayCountry(Locale.getDefault())
                .takeIf { it.isNotBlank() } ?: code.uppercase(Locale.US)
        } else {
            code
        }
    }.filter { it.isNotBlank() }.joinToString(", ")
