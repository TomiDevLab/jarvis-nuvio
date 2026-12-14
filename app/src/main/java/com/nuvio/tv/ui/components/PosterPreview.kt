package com.nuvio.tv.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PLACEHOLDER_IMAGE_URL
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.localizedGenreLabel

/**
 * Netflix-style expanded poster preview, shown only after a poster is
 * clicked/tapped (TV OK) — never on focus/scroll stop. A second click on the
 * preview artwork (or "More info") opens the full detail; Play starts the
 * same play flow as detail (Detail with playOnLoad, wired in NuvioNavHost);
 * Back / tapping outside closes the preview and returns focus to the poster
 * underneath (the dialog never touches row focus state).
 *
 * Cards ask [LocalPosterPreviewController] to show a preview instead of
 * running their click; when no controller is provided (or the item is not a
 * plain catalog title) they fall back to their normal click, so browsing,
 * D-pad navigation and touch scrolling are unchanged until a click happens.
 */
class PosterPreviewRequest(
    val item: MetaPreview,
    val addonBaseUrl: String,
    val trailerUrl: String?,
    val trailerAudioUrl: String?,
    val onMoreInfo: () -> Unit
)

class PosterPreviewController {
    var request by mutableStateOf<PosterPreviewRequest?>(null)
        private set

    /**
     * Returns false when this card must keep its normal click behaviour:
     * placeholders and the synthetic On Demand / Downloaded / Recordings
     * cards, whose click already means something else (provider page,
     * playing a download/recording).
     */
    fun show(
        item: MetaPreview,
        addonBaseUrl: String,
        trailerUrl: String? = null,
        trailerAudioUrl: String? = null,
        onMoreInfo: () -> Unit
    ): Boolean {
        // User decision 2026-12-14: clicking a film/series opens the FULL
        // Netflix-style detail (banner, Play, My List/Rate/Share, description,
        // cast, episodes/similar/trailers) directly — never the small
        // preview window. Returning false keeps every card's normal click,
        // which navigates to that full detail.
        return false
    }

    /** A trailer resolved after the preview opened (focus extraction) joins it. */
    fun updateTrailer(itemId: String, trailerUrl: String?, trailerAudioUrl: String?) {
        val current = request ?: return
        if (current.item.id != itemId || trailerUrl.isNullOrBlank()) return
        if (current.trailerUrl == trailerUrl && current.trailerAudioUrl == trailerAudioUrl) return
        request = PosterPreviewRequest(
            current.item, current.addonBaseUrl, trailerUrl, trailerAudioUrl, current.onMoreInfo
        )
    }

    fun dismiss() {
        request = null
    }
}

fun isPosterPreviewEligible(item: MetaPreview): Boolean {
    val id = item.id
    if (id.isBlank() || id.startsWith("__placeholder_")) return false
    if (item.poster == PLACEHOLDER_IMAGE_URL) return false
    // Synthetic Live TV home cards (see VodHomeIds / SavedHomeIds).
    return !id.startsWith("nuviovod:") &&
        !id.startsWith("nuviodl:") && !id.startsWith("nuviodlshow:") &&
        !id.startsWith("nuviorec:") && !id.startsWith("nuviorecshow:")
}

val LocalPosterPreviewController = compositionLocalOf<PosterPreviewController?> { null }

@Composable
fun PosterPreviewHost(
    controller: PosterPreviewController,
    onPlay: (item: MetaPreview, addonBaseUrl: String) -> Unit,
    /** Direct detail, for rows whose normal click is not detail (streaming-service rows). */
    onOpenDetail: (item: MetaPreview, addonBaseUrl: String) -> Unit = { _, _ -> }
) {
    val request = controller.request ?: return
    PosterPreviewDialog(
        request = request,
        onDismiss = { controller.dismiss() },
        onPlay = {
            controller.dismiss()
            onPlay(request.item, request.addonBaseUrl)
        },
        onMoreInfo = {
            controller.dismiss()
            // A streaming-service row's normal click opens the official app;
            // "More info" must still mean the full detail page.
            if (request.addonBaseUrl.startsWith("jarvis-streaming://")) {
                onOpenDetail(request.item, "")
            } else {
                request.onMoreInfo()
            }
        }
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PosterPreviewDialog(
    request: PosterPreviewRequest,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onMoreInfo: () -> Unit
) {
    val item = request.item
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val cardShape = RoundedCornerShape(NuvioTheme.radii.xl)
    val width = minOf(640, configuration.screenWidthDp - 32).coerceAtLeast(280).dp
    val maxHeight = (configuration.screenHeightDp - 48).coerceAtLeast(320).dp

    // The OK/tap that opened the preview must not land on the artwork (which
    // would open detail at once): ignore clicks for a short settle window.
    val openedAtMs = remember(request) { SystemClock.uptimeMillis() }
    fun settled(): Boolean = SystemClock.uptimeMillis() - openedAtMs > 400L

    var entered by remember(request) { mutableStateOf(false) }
    LaunchedEffect(request) { entered = true }
    val enterProgress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "posterPreviewEnter"
    )

    val artworkFocusRequester = remember(request) { FocusRequester() }
    LaunchedEffect(request) {
        // Focus the artwork first: OK again = full detail, D-pad down reaches
        // Play / More info. Touch users just tap what they want.
        runCatching { artworkFocusRequester.requestFocus() }
    }

    var trailerEnded by remember(request) { mutableStateOf(false) }
    var trailerFirstFrame by remember(request) { mutableStateOf(false) }
    val showTrailer = !request.trailerUrl.isNullOrBlank() && !trailerEnded
    val artworkUrl = item.backdropUrl ?: item.poster

    val metaLine = remember(item, context) {
        buildList {
            add(item.apiType.replaceFirstChar { it.uppercase() })
            item.releaseInfo?.trim()?.takeIf { it.isNotBlank() }?.let { add(it) }
            item.runtime?.trim()?.takeIf { it.isNotBlank() }?.let { add(it) }
            if ((item.type == ContentType.SERIES ||
                    item.apiType.equals("series", ignoreCase = true)) &&
                item.seasonCount != null
            ) {
                add("${item.seasonCount} ${if (item.seasonCount == 1) "season" else "seasons"}")
            }
            item.imdbRating?.let { add("IMDb " + String.format(java.util.Locale.US, "%.1f", it)) }
            item.ageRating?.trim()?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.joinToString("  •  ")
    }
    val genresLine = remember(item, context) {
        item.genres.take(4).joinToString("  •  ") { localizedGenreLabel(context, it) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .width(width)
                .heightIn(max = maxHeight)
                .graphicsLayer {
                    alpha = enterProgress
                    val scale = 0.94f + 0.06f * enterProgress
                    scaleX = scale
                    scaleY = scale
                }
                .clip(cardShape)
                .background(NuvioTheme.colors.BackgroundElevated, cardShape)
                .border(
                    NuvioTheme.spacing.hairline,
                    Color(0xFF2DD4EE).copy(alpha = 0.35f),
                    cardShape
                )
                .verticalScroll(rememberScrollState())
        ) {
            // Artwork (backdrop, trailer when one was already resolved for
            // this poster). Clicking it again opens the full detail.
            LightweightCard(
                onClick = { if (settled()) onMoreInfo() },
                shape = RoundedCornerShape(topStart = NuvioTheme.radii.xl, topEnd = NuvioTheme.radii.xl),
                containerColor = Color.Black,
                focusedBorder = Border(
                    border = NuvioTheme.focusRing.border(2.dp),
                    shape = RoundedCornerShape(topStart = NuvioTheme.radii.xl, topEnd = NuvioTheme.radii.xl)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .focusRequester(artworkFocusRequester)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (!artworkUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = artworkUrl,
                            contentDescription = item.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        MonochromePosterPlaceholder(contentDescription = item.name)
                    }
                    if (showTrailer) {
                        TrailerPlayer(
                            trailerUrl = request.trailerUrl,
                            trailerAudioUrl = request.trailerAudioUrl,
                            isPlaying = true,
                            onEnded = { trailerEnded = true },
                            onError = { trailerEnded = true },
                            onFirstFrameRendered = { trailerFirstFrame = true },
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = if (trailerFirstFrame) 1f else 0f },
                            muted = true
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                                )
                            )
                    )
                    JarvisRatingBadges(
                        item = item,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    )
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            textDirection = item.name.contentTextDirection()
                        ),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(0.78f)
                            .padding(start = 16.dp, end = 8.dp, bottom = 12.dp)
                    )
                    Text(
                        text = stringResource(R.string.poster_preview_details_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 12.dp)
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (metaLine.isNotBlank()) {
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelLarge,
                        color = NuvioTheme.extendedColors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (genresLine.isNotBlank()) {
                    Text(
                        text = genresLine,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.extendedColors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                item.description?.takeIf { it.isNotBlank() }?.let { description ->
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            textDirection = description.contentTextDirection()
                        ),
                        color = NuvioTheme.colors.TextPrimary,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = { if (settled()) onPlay() },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.colors(
                            containerColor = Color.White,
                            contentColor = Color.Black,
                            focusedContainerColor = Color(0xFF2DD4EE),
                            focusedContentColor = Color.Black
                        ),
                        shape = jarvisTvButtonShape(),
                        border = jarvisTvButtonBorder()
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.hero_play),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Button(
                        onClick = { if (settled()) onMoreInfo() },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.colors(
                            containerColor = NuvioTheme.colors.BackgroundCard,
                            contentColor = NuvioTheme.colors.TextPrimary,
                            focusedContainerColor = Color(0xFF2DD4EE),
                            focusedContentColor = Color.Black
                        ),
                        shape = jarvisTvButtonShape(),
                        border = jarvisTvButtonBorder()
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.poster_preview_more_info),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
    }
}
