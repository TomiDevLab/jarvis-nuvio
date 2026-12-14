package com.nuvio.tv.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The one button style for the whole app, taken from the Music section
 * (OpenTune) so every section's buttons look like Music's:
 *
 * - Shape: a full pill ([CircleShape]) for labelled buttons and chips, a
 *   circle for icon-only buttons. Music's header Play is a 56dp glass/accent
 *   pill (`PosterPill`), its shuffle/save are 52dp circles (`PosterRound`),
 *   its Material 3 buttons and filter chips are pills, and its segmented
 *   choice is a white pill sliding on a dark track (`PillSegmented`).
 * - Fill: resting buttons sit one step above the island
 *   ([NuvioPrimitives.jarvisIslandRaised], Music's `primaryContainer` /
 *   `surfaceVariant` #24262B) with a hairline edge; over artwork/video they
 *   are island glass instead. The primary, selected and D-pad-focused
 *   button is filled with the accent (white in the Jarvis theme, Music's
 *   `primary`) with dark ink on it, never just outlined.
 * - Rim: an accent-filled button carries Music's faint light rim, a 1dp
 *   white gradient (34% at the top fading to 12%), as light catching the
 *   top edge (`pageButtonFace` in OpenTune).
 * - Focus: D-pad focus takes the same accent fill as selection, plus a 2dp
 *   focus-ring border so focus stays visible on an already-selected or
 *   primary button. Full-width menu/guide rows are the one exception: there
 *   focus is the ring over the soft focus tint and only selection is solid
 *   (see [jarvisRowButtonColors]), because a wall of accent-filled rows
 *   would hide which row is actually chosen.
 * - Size: 48dp minimum height keeps the phone touch target; a primary
 *   action may use Music's 56dp. Disabled buttons fade to 40%, as Music's do.
 *
 * Full-width rows and dialog containers are not pills: a pill radius on a
 * tall wrapped row turns it into an oval and clips its text. They use
 * Music's corner scale instead — 16dp (`AppShapes.medium`) for rows, 24dp
 * (`AppShapes.large`) for dialogs.
 */
object JarvisButtons {
    /** Labelled button / chip shape: Music's pill. */
    val shape: Shape = CircleShape

    /** Icon-only button shape: Music's round button. */
    val roundShape: Shape = CircleShape

    /** Full-width menu/settings row shape (Music `AppShapes.medium`). */
    val rowShape: Shape = RoundedCornerShape(16.dp)

    /** Dialog container shape (Music `AppShapes.large`). */
    val dialogShape: Shape = RoundedCornerShape(24.dp)

    /** Dialog container corner, for callers that take a radius. */
    val dialogRadius: Dp = 24.dp

    /** Minimum button height: the phone touch target. */
    val minHeight: Dp = 48.dp

    /** Primary action height, as Music's header Play pill. */
    val primaryHeight: Dp = 56.dp

    /** Minimum chip height (taller than a Material chip, for touch). */
    val chipMinHeight: Dp = 40.dp

    /** Icon-only button size, as Music's round header buttons. */
    val roundSize: Dp = 52.dp

    /** Horizontal padding of a primary pill (Music's Play pill). */
    val primaryHorizontalPadding: Dp = 26.dp

    /** Horizontal padding of a regular pill button. */
    val horizontalPadding: Dp = 20.dp

    /** Horizontal padding of a chip. */
    val chipHorizontalPadding: Dp = 16.dp

    /** Vertical padding inside a pill button. */
    val verticalPadding: Dp = 12.dp

    /** Icon size inside a pill button. */
    val iconSize: Dp = 24.dp

    /** Gap between a pill button's icon and its label. */
    val iconGap: Dp = 10.dp

    /** Resting hairline edge. */
    val borderWidth: Dp = 1.dp

    /** D-pad focus ring width. */
    val focusedBorderWidth: Dp = 2.dp

    /** Disabled fade, as Music's header buttons. */
    const val disabledAlpha: Float = 0.4f

    /** Music's light rim on an accent fill: white 34% at the top, 12% below. */
    fun rimBrush(): Brush = Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.34f),
        1f to Color.White.copy(alpha = 0.12f)
    )
}

/** Which Music face a button wears at rest. */
enum class JarvisButtonVariant {
    /** Accent-filled (white in Jarvis) with dark ink: the main action. */
    Primary,

    /** Raised island fill: the regular button/chip on a solid surface. */
    Tonal,

    /** Island glass: a button over artwork, a backdrop or video. */
    Glass
}

/** Resolved container/content/border for one button state. */
@Immutable
data class JarvisButtonColors(
    val container: Color,
    val content: Color,
    val border: Color,
    val borderWidth: Dp,
    /** True when the container is the accent fill and takes the light rim. */
    val accentFilled: Boolean
)

/**
 * The shared button colours for [variant] in the given state. Selected and
 * D-pad-focused both take the accent fill; focus additionally takes the
 * 2dp ring so it reads on a primary/selected button too.
 */
fun jarvisButtonColors(
    colors: NuvioColorScheme,
    variant: JarvisButtonVariant = JarvisButtonVariant.Tonal,
    selected: Boolean = false,
    focused: Boolean = false,
    enabled: Boolean = true
): JarvisButtonColors {
    val highlighted = selected || focused
    val resolved = when {
        variant == JarvisButtonVariant.Primary || highlighted -> JarvisButtonColors(
            container = colors.Secondary,
            content = colors.OnSecondary,
            border = if (focused) colors.FocusRing else Color.Transparent,
            borderWidth = if (focused) JarvisButtons.focusedBorderWidth else JarvisButtons.borderWidth,
            accentFilled = true
        )
        variant == JarvisButtonVariant.Glass -> JarvisButtonColors(
            // Island glass over artwork, as the detail hero actions.
            container = NuvioPrimitives.jarvisIsland.copy(alpha = 0.9f),
            content = colors.TextPrimary,
            border = Color.White.copy(alpha = 0.35f),
            borderWidth = JarvisButtons.borderWidth,
            accentFilled = false
        )
        else -> JarvisButtonColors(
            container = colors.SurfaceVariant,
            content = colors.PrimaryVariant,
            border = colors.Border,
            borderWidth = JarvisButtons.borderWidth,
            accentFilled = false
        )
    }
    if (enabled) return resolved
    return resolved.copy(
        container = resolved.container.copy(alpha = JarvisButtons.disabledAlpha),
        content = resolved.content.copy(alpha = 0.45f),
        border = resolved.border.copy(alpha = JarvisButtons.disabledAlpha)
    )
}

/**
 * Colours for a full-width menu/guide row: focus is the ring over the soft
 * focus tint, selection alone is the solid accent fill (the Live TV guide
 * convention, kept so the chosen row stays distinct from the focused one).
 * [idleContainer] is the row's resting fill, transparent inside a panel.
 */
fun jarvisRowButtonColors(
    colors: NuvioColorScheme,
    selected: Boolean = false,
    focused: Boolean = false,
    idleContainer: Color = Color.Transparent
): JarvisButtonColors = when {
    focused -> JarvisButtonColors(
        container = colors.FocusBackground,
        content = colors.TextPrimary,
        border = colors.FocusRing,
        borderWidth = JarvisButtons.focusedBorderWidth,
        accentFilled = false
    )
    selected -> JarvisButtonColors(
        container = colors.Secondary,
        content = colors.OnSecondary,
        border = Color.Transparent,
        borderWidth = JarvisButtons.borderWidth,
        accentFilled = true
    )
    else -> JarvisButtonColors(
        container = idleContainer,
        content = colors.TextPrimary,
        border = Color.Transparent,
        borderWidth = JarvisButtons.borderWidth,
        accentFilled = false
    )
}

/** [jarvisButtonColors] in the current theme. */
@Composable
@ReadOnlyComposable
fun jarvisButtonColors(
    variant: JarvisButtonVariant = JarvisButtonVariant.Tonal,
    selected: Boolean = false,
    focused: Boolean = false,
    enabled: Boolean = true
): JarvisButtonColors = jarvisButtonColors(NuvioTheme.colors, variant, selected, focused, enabled)

/** [jarvisRowButtonColors] in the current theme. */
@Composable
@ReadOnlyComposable
fun jarvisRowButtonColors(
    selected: Boolean = false,
    focused: Boolean = false,
    idleContainer: Color = Color.Transparent
): JarvisButtonColors = jarvisRowButtonColors(NuvioTheme.colors, selected, focused, idleContainer)

/**
 * Paints a button face: clipped to [shape], filled and edged from [colors],
 * with Music's light rim when the fill is the accent and no focus ring is
 * showing. Apply before `clickable`/`combinedClickable` and padding, so the
 * whole face is the touch/D-pad target and the ripple/indication clips to it.
 */
fun Modifier.jarvisButtonFace(
    colors: JarvisButtonColors,
    shape: Shape = JarvisButtons.shape
): Modifier {
    val edge: Brush = if (colors.accentFilled && colors.border == Color.Transparent) {
        JarvisButtons.rimBrush()
    } else {
        SolidColor(colors.border)
    }
    return this
        .clip(shape)
        .background(colors.container)
        .border(colors.borderWidth, edge, shape)
}
