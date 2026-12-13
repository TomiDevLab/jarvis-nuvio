package com.nuvio.tv.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Layout metrics for the home hero + poster rows.
 *
 * The home screen was designed for a TV canvas (960x540dp and up): the hero
 * text column is 42% of the width, the backdrop is a 72%-wide panel pushed
 * 56dp past the right edge and rows start 52dp in. On a phone in portrait
 * (~412dp wide, e.g. OnePlus 12) that leaves a ~173dp text column, so the
 * clearlogo is clipped and the synopsis is a narrow ribbon, while the
 * backdrop hangs off-screen. A phone in landscape (~915x412dp) has the
 * opposite problem: TV-sized hero/rows in a short viewport.
 *
 * [compact] therefore means "phone-sized in at least one dimension" — width
 * under 600dp (portrait phone / small tablet split-screen) or height under
 * 500dp (landscape phone). A 1080p TV reports 960x540dp, so TV layouts keep
 * the exact previous metrics and D-pad behaviour is untouched.
 */
data class HomeViewportMetrics(
    val compact: Boolean,
    val portraitPhone: Boolean,
    val landscapePhone: Boolean,
    /** Horizontal inset for hero text and poster rows. */
    val rowPadding: Dp,
    /** Hero text column width as a fraction of the full width. */
    val heroTextWidthFraction: Float,
    /** Hero backdrop width as a fraction of the full width (1f = full-bleed). */
    val heroMediaWidthFraction: Float,
    /** Sideways shift of the hero backdrop; 0 on phones so it stays aligned. */
    val heroMediaOffsetX: Dp,
    /** Fraction of the screen height given to the poster rows under the hero. */
    val rowsViewportHeightFraction: Float,
    /** Hero height for the classic/grid carousel. */
    val heroCarouselHeight: Dp,
    /** Largest poster-card width that still shows a useful row on this screen. */
    val maxPosterCardWidth: Dp,
    /** Largest landscape-card width that still shows a useful row on this screen. */
    val maxLandscapeCardWidth: Dp,
    /** Synopsis lines in the hero before it ellipsises/auto-scrolls. */
    val heroDescriptionMaxLines: Int,
    /** Clearlogo box in the hero. */
    val heroLogoMaxWidth: Dp,
    val heroLogoHeight: Dp
)

fun homeViewportMetrics(
    screenWidthDp: Int,
    screenHeightDp: Int,
    useLandscapePosters: Boolean = false
): HomeViewportMetrics {
    val portraitPhone = screenWidthDp < 600 && screenHeightDp >= screenWidthDp
    val landscapePhone = screenHeightDp < 500 && screenWidthDp > screenHeightDp
    val compact = portraitPhone || landscapePhone || screenWidthDp < 600 || screenHeightDp < 500
    if (!compact) {
        return HomeViewportMetrics(
            compact = false,
            portraitPhone = false,
            landscapePhone = false,
            rowPadding = 52.dp,
            heroTextWidthFraction = 0.42f,
            heroMediaWidthFraction = 0.72f,
            heroMediaOffsetX = 56.dp,
            rowsViewportHeightFraction = if (useLandscapePosters) 0.49f else 0.52f,
            heroCarouselHeight = 400.dp,
            maxPosterCardWidth = Dp.Infinity,
            maxLandscapeCardWidth = Dp.Infinity,
            heroDescriptionMaxLines = 4,
            heroLogoMaxWidth = 220.dp,
            heroLogoHeight = 100.dp
        )
    }
    return if (portraitPhone) {
        // Netflix-style portrait hero: full-bleed backdrop, text across most
        // of the width over a bottom gradient, ~3.4 posters per row.
        HomeViewportMetrics(
            compact = true,
            portraitPhone = true,
            landscapePhone = false,
            rowPadding = 16.dp,
            heroTextWidthFraction = 0.92f,
            heroMediaWidthFraction = 1f,
            heroMediaOffsetX = 0.dp,
            rowsViewportHeightFraction = 0.44f,
            heroCarouselHeight = (screenHeightDp * 0.56f).dp.coerceIn(360.dp, 560.dp),
            maxPosterCardWidth = ((screenWidthDp - 32) / 3.4f).dp,
            maxLandscapeCardWidth = ((screenWidthDp - 32) / 1.7f).dp,
            heroDescriptionMaxLines = 3,
            heroLogoMaxWidth = (screenWidthDp * 0.72f).dp.coerceAtMost(300.dp),
            heroLogoHeight = 84.dp
        )
    } else {
        // Landscape phone: full-bleed backdrop, text on the left half, rows
        // sized to the short height so a row + title fits under the hero.
        HomeViewportMetrics(
            compact = true,
            portraitPhone = false,
            landscapePhone = true,
            rowPadding = 24.dp,
            heroTextWidthFraction = 0.54f,
            heroMediaWidthFraction = 1f,
            heroMediaOffsetX = 0.dp,
            rowsViewportHeightFraction = 0.46f,
            heroCarouselHeight = (screenHeightDp * 0.72f).dp.coerceIn(240.dp, 340.dp),
            maxPosterCardWidth = (screenHeightDp * 0.30f).dp,
            maxLandscapeCardWidth = (screenWidthDp / 3.4f).dp,
            heroDescriptionMaxLines = 2,
            heroLogoMaxWidth = 240.dp,
            heroLogoHeight = 64.dp
        )
    }
}

@Composable
fun rememberHomeViewportMetrics(useLandscapePosters: Boolean = false): HomeViewportMetrics {
    val configuration = LocalConfiguration.current
    return homeViewportMetrics(
        screenWidthDp = configuration.screenWidthDp,
        screenHeightDp = configuration.screenHeightDp,
        useLandscapePosters = useLandscapePosters
    )
}
