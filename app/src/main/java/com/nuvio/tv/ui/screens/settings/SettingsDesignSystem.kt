@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.annotation.RawRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardBorder
import androidx.tv.material3.CardColors
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.SettingsUiStyle
import com.nuvio.tv.ui.components.FocusMarqueeText
import com.nuvio.tv.ui.components.BrandWordmark
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioComponents
import com.nuvio.tv.ui.theme.NuvioRadii
import com.nuvio.tv.ui.util.rememberRawSvgPainter

internal val SettingsContainerRadius = NuvioComponents.tokens.settings.containerRadius
internal val SettingsPillRadius = NuvioRadii.tokens.full
internal val SettingsSecondaryCardRadius = NuvioComponents.tokens.settings.secondaryCardRadius
internal val SettingsRailItemHeight = NuvioComponents.tokens.settings.railItemHeight

// Jarvis design (the agreed look, theme named "Jarvis"): near-black page,
// dark island panels (#121316), raised chips (#24262B), white accent fill
// with dark ink for the selected/focused item, warm-gray secondary text.
// These legacy names are kept so existing callers restyle in one place;
// they now hold the island tokens, not the old blue/cyan glass values.
internal val JarvisCyan = Color(0xFFFFFFFF)
internal val JarvisCyanSoft = Color(0xFFEBEBEB)
internal val JarvisGold = Color(0xFFA3A19C)
internal val JarvisGlassFill = Color(0xFF1A1C20)
internal val JarvisGlassFillStrong = Color(0xFF24262B)
internal val JarvisGlassBorder = Color(0xFF26282D)
internal val JarvisTextPrimary = Color(0xFFFFFFFF)
internal val JarvisTextSecondary = Color(0xFFA3A19C)

internal fun jarvisGlassBrush(): Brush = Brush.verticalGradient(
    colors = listOf(Color(0xFF121316), Color(0xFF0D0D0D))
)

/**
 * Touch + D-pad click for a settings row. Foundation [clickable] is
 * focusable, activates on D-pad centre/Enter and on a finger tap, so a
 * row never depends on the TV Card's focus-only activation path (the
 * reason rows looked right on a phone but did not respond to taps).
 * Apply it to the row container itself, after clip/background/border.
 */
@Composable
internal fun Modifier.settingsClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    return this.clickable(
        interactionSource = interactionSource,
        indication = null,
        enabled = enabled,
        onClick = onClick
    )
}

/** Phone / narrow window: single-column Settings. 840dp = Material expanded breakpoint. */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
internal fun isCompactSettingsWidth(): Boolean =
    LocalConfiguration.current.screenWidthDp < 840

internal val SettingsZenRowShape = RoundedCornerShape(12.dp)
internal val SettingsHorizonRowShape = RoundedCornerShape(10.dp)
internal val SettingsHorizonGroupShape = RoundedCornerShape(16.dp)

/** Phone card corner: rounded rectangle, never the oval a pill radius makes. */
internal val SettingsCompactCardShape = RoundedCornerShape(16.dp)

@Composable
@androidx.compose.runtime.ReadOnlyComposable
internal fun settingsGroupShape(): RoundedCornerShape = when {
    isCompactSettingsWidth() -> SettingsCompactCardShape
    isFlatSettingsStyle() -> SettingsHorizonGroupShape
    else -> RoundedCornerShape(SettingsSecondaryCardRadius)
}

/**
 * Marks a row that holds several options side by side. Without it, moving into the row uses a
 * geometric search and lands on whichever option sits nearest the full width row above, which is
 * the middle one. With it, coming back to the row takes the option last used, and anything else
 * takes [fallbackOption], which callers point at the first option.
 *
 * The fallback has to be named. Left at the default it hands the choice back to the same geometric
 * search, which puts focus in the middle again.
 */
internal fun Modifier.settingsOptionRow(fallbackOption: FocusRequester): Modifier = this
    .focusRestorer(fallbackOption)
    .focusGroup()

@Composable
@androidx.compose.runtime.ReadOnlyComposable
internal fun isFlatSettingsStyle(): Boolean = NuvioTheme.settingsUiStyle != SettingsUiStyle.CLASSIC

@Composable
@androidx.compose.runtime.ReadOnlyComposable
internal fun settingsFocusFillColor(): Color = NuvioTheme.colors.FocusBackground

@Composable
@androidx.compose.runtime.ReadOnlyComposable
internal fun settingsHeaderInset(): Dp = when (NuvioTheme.settingsUiStyle) {
    SettingsUiStyle.CLASSIC -> 0.dp
    SettingsUiStyle.ZEN -> NuvioTheme.spacing.md
    SettingsUiStyle.HORIZON -> NuvioTheme.spacing.xs
}

@Composable
@androidx.compose.runtime.ReadOnlyComposable
internal fun settingsRowShape(): RoundedCornerShape =
    // Phone: full-width readable card in every style. The CLASSIC pill
    // radius (999dp) made wrapped rows oval and clipped their text.
    if (isCompactSettingsWidth()) SettingsCompactCardShape
    else when (NuvioTheme.settingsUiStyle) {
        SettingsUiStyle.CLASSIC -> RoundedCornerShape(SettingsPillRadius)
        SettingsUiStyle.ZEN -> SettingsZenRowShape
        SettingsUiStyle.HORIZON -> SettingsHorizonRowShape
    }

@Composable
@androidx.compose.runtime.ReadOnlyComposable
internal fun settingsTallRowShape(): RoundedCornerShape = when {
    isCompactSettingsWidth() -> SettingsCompactCardShape
    isFlatSettingsStyle() -> settingsRowShape()
    else -> RoundedCornerShape(SettingsSecondaryCardRadius)
}

@Composable
internal fun settingsRowColors(): CardColors = CardDefaults.colors(
    containerColor = JarvisGlassFill,
    focusedContainerColor = NuvioTheme.colors.FocusBackground,
    pressedContainerColor = JarvisGlassFillStrong
)

@Composable
internal fun settingsRowBorder(
    contentAlpha: Float = 1f,
    shape: RoundedCornerShape = settingsRowShape()
): CardBorder = CardDefaults.border(
    border = Border(
        border = BorderStroke(NuvioTheme.spacing.hairline, JarvisGlassBorder.copy(alpha = contentAlpha)),
        shape = shape
    ),
    focusedBorder = Border(
        border = BorderStroke(NuvioTheme.spacing.xxs, NuvioTheme.colors.FocusRing.copy(alpha = contentAlpha)),
        shape = shape
    )
)

internal object SettingsTestTags {
    const val ROW_ICON = "settings_row_icon"
}

@Composable
private fun SettingsRowLeadingIcon(
    icon: ImageVector,
    enabled: Boolean,
    focused: Boolean
) {
    val contentAlpha = if (enabled) 1f else 0.4f
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = (if (focused && enabled) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary)
            .copy(alpha = contentAlpha),
        modifier = Modifier
            .size(NuvioTheme.spacing.xl)
            .testTag(SettingsTestTags.ROW_ICON)
    )
}

internal data class SettingsPickerOption<T>(
    val value: T,
    val title: String,
    val description: String? = null,
    val trailing: String? = null,
    val titleFontFamily: FontFamily? = null
)

@Composable
internal fun SettingsStandaloneScaffold(
    title: String,
    subtitle: String,
    classicContainer: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val compact = isCompactSettingsWidth()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(jarvisGlassBrush())
            .padding(
                horizontal = if (compact) 12.dp else NuvioTheme.spacing.xxl,
                vertical = if (compact) 12.dp else NuvioTheme.spacing.xl
            )
    ) {
        SettingsWorkspaceSurface(
            modifier = Modifier
                .fillMaxSize(),
            classicContainer = classicContainer
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
            ) {
                content()
            }
        }
    }
}

@Composable
internal fun SettingsBrandPanel(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    showBuiltInHeader: Boolean = true
) {
    val titleColor = if (showBuiltInHeader) NuvioTheme.colors.TextPrimary else Color.Transparent
    val subtitleColor = if (showBuiltInHeader) NuvioTheme.colors.TextSecondary else Color.Transparent

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(SettingsContainerRadius))
            .background(JarvisGlassFillStrong)
            .border(
                width = NuvioTheme.spacing.hairline,
                color = JarvisGlassBorder,
                shape = RoundedCornerShape(SettingsContainerRadius)
            )
            .padding(26.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(NuvioTheme.colors.BackgroundCard),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = null,
                    tint = titleColor
                )
            }
            Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))
            Text(
                text = stringResource(R.string.nav_settings),
                style = MaterialTheme.typography.titleLarge,
                color = titleColor
            )
        }

        Spacer(modifier = Modifier.height(26.dp))

        BrandWordmark(
            contentDescription = stringResource(R.string.cd_nuvio_logo),
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .height(72.dp),
            contentScale = ContentScale.Fit
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = titleColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(NuvioTheme.spacing.sm))

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = subtitleColor,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = stringResource(R.string.settings_rounded_ui),
            style = MaterialTheme.typography.labelMedium,
            letterSpacing = 1.2.sp,
            color = subtitleColor
        )
    }
}

@Composable
internal fun SettingsWorkspaceSurface(
    modifier: Modifier = Modifier,
    classicContainer: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val compact = isCompactSettingsWidth()
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(SettingsContainerRadius))
            .background(jarvisGlassBrush())
            .border(
                width = NuvioTheme.spacing.hairline,
                color = JarvisGlassBorder,
                shape = RoundedCornerShape(SettingsContainerRadius)
            )
            .padding(if (compact) 12.dp else 20.dp),
        content = content
    )
}

@Composable
internal fun SettingsRailButton(
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    icon: ImageVector? = null,
    rawIconRes: Int? = null,
    suppressSelectedVisual: Boolean = false
) {
    var isFocused by remember { mutableStateOf(false) }
    val zen = isFlatSettingsStyle()
    val compact = isCompactSettingsWidth()
    val railShape = if (compact) RoundedCornerShape(14.dp)
        else if (zen) SettingsZenRowShape else RoundedCornerShape(SettingsPillRadius)
    val appliedModifier = if (focusRequester != null) {
        modifier.focusRequester(focusRequester)
    } else {
        modifier
    }
    val showSelected = isSelected && !suppressSelectedVisual
    // White accent fill + dark ink when selected or D-pad focused (Jarvis).
    val highlighted = showSelected || isFocused
    val contentColor = if (highlighted) NuvioTheme.colors.OnSecondary else JarvisTextPrimary
    val secondaryColor = if (highlighted) NuvioTheme.colors.OnSecondary.copy(alpha = 0.7f) else JarvisTextSecondary

    Box(
        modifier = appliedModifier
            .padding(top = NuvioTheme.spacing.xxs, bottom = NuvioTheme.spacing.xxs)
            .fillMaxWidth()
            .heightIn(min = maxOf(SettingsRailItemHeight, 56.dp))
            .clip(railShape)
            .background(
                when {
                    highlighted -> NuvioTheme.colors.Secondary
                    compact -> JarvisGlassFill
                    zen -> Color.Transparent
                    else -> JarvisGlassFill
                }
            )
            .border(
                width = if (isFocused) NuvioTheme.spacing.xxs else NuvioTheme.spacing.hairline,
                color = if (isFocused) NuvioTheme.colors.FocusRing else JarvisGlassBorder,
                shape = railShape
            )
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                if (isFocused != nowFocused) {
                    isFocused = nowFocused
                    if (nowFocused) onFocused()
                }
            }
            .settingsClickable(onClick = onClick)
            .semantics {
                contentDescription = title
                role = Role.Tab
                this.selected = isSelected
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = maxOf(SettingsRailItemHeight, 56.dp))
                .padding(horizontal = if (zen) 14.dp else 18.dp, vertical = if (compact) 10.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(SettingsPillRadius))
                        .background(if (highlighted) NuvioTheme.colors.OnSecondary else Color.Transparent)
                )
                Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))
                if (rawIconRes != null) {
                    Image(
                        painter = rememberRawSvgPainter(rawIconRes),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        contentScale = ContentScale.Fit,
                        colorFilter = ColorFilter.tint(if (highlighted) contentColor else secondaryColor)
                    )
                } else if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (highlighted) contentColor else secondaryColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                if (rawIconRes != null || icon != null) {
                    Spacer(modifier = Modifier.width(10.dp))
                }
                if (compact) {
                    Text(
                        text = title,
                        modifier = Modifier.weight(1f).clearAndSetSemantics {},
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = contentColor,
                        softWrap = true
                    )
                } else {
                    FocusMarqueeText(
                        text = title,
                        focused = isFocused,
                        modifier = Modifier.clearAndSetSemantics {},
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (highlighted) contentColor else secondaryColor,
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = secondaryColor,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
internal fun SettingsTopBarTab(
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    icon: ImageVector? = null,
    rawIconRes: Int? = null,
    onFocusedTabPositioned: ((LayoutCoordinates) -> Unit)? = null,
    suppressSelectedVisual: Boolean = false
) {
    var isFocused by remember { mutableStateOf(false) }
    var tabCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val glideIndicator = onFocusedTabPositioned != null
    val appliedModifier = if (focusRequester != null) {
        modifier.focusRequester(focusRequester)
    } else {
        modifier
    }
    val showSelected = isSelected && !suppressSelectedVisual
    val contentColor by animateColorAsState(
        targetValue = when {
            isFocused -> NuvioTheme.colors.OnSecondary
            showSelected -> NuvioTheme.colors.OnSecondary
            else -> NuvioTheme.colors.TextSecondary
        },
        animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing),
        label = "topBarTabContentColor"
    )

    Box(
        modifier = appliedModifier
            .clip(RoundedCornerShape(SettingsPillRadius))
            .background(
                when {
                    // The gliding white pill behind the focused tab is the fill.
                    isFocused && glideIndicator -> Color.Transparent
                    isFocused || showSelected -> NuvioTheme.colors.Secondary
                    else -> JarvisGlassFillStrong
                }
            )
            .onGloballyPositioned { coordinates ->
                tabCoordinates = coordinates
                if (isFocused) onFocusedTabPositioned?.invoke(coordinates)
            }
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                if (isFocused != nowFocused) {
                    isFocused = nowFocused
                    if (nowFocused) {
                        onFocused()
                        tabCoordinates?.let { onFocusedTabPositioned?.invoke(it) }
                    }
                }
            }
            .settingsClickable(onClick = onClick)
            .semantics {
                role = Role.Tab
                this.selected = isSelected
            }
    ) {
        Row(
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (rawIconRes != null) {
                Image(
                    painter = rememberRawSvgPainter(rawIconRes),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(contentColor)
                )
                Spacer(modifier = Modifier.width(NuvioTheme.spacing.sm))
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(NuvioTheme.spacing.sm))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (showSelected || isFocused) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Phone header: 48dp back target + wrapping title, white accent bar. */
@Composable
internal fun SettingsCompactHeader(
    title: String,
    showBack: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var backFocused by remember { mutableStateOf(false) }
    val backDescription = stringResource(R.string.cd_back)
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showBack) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (backFocused) NuvioTheme.colors.Secondary else JarvisGlassFillStrong)
                    .border(
                        width = if (backFocused) NuvioTheme.spacing.xxs else NuvioTheme.spacing.hairline,
                        color = if (backFocused) NuvioTheme.colors.FocusRing else JarvisGlassBorder,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .onFocusChanged { backFocused = it.isFocused }
                    .settingsClickable(onClick = onBack)
                    .semantics { role = Role.Button; contentDescription = backDescription },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    tint = if (backFocused) NuvioTheme.colors.OnSecondary else JarvisTextPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))
        }
        Box(
            modifier = Modifier.width(4.dp).height(28.dp)
                .clip(RoundedCornerShape(SettingsPillRadius)).background(NuvioTheme.colors.Secondary)
        )
        Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            color = JarvisTextPrimary,
            softWrap = true,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun SettingsDetailHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val compact = isCompactSettingsWidth()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = if (compact) 4.dp else settingsHeaderInset(), bottom = NuvioTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(SettingsPillRadius))
                    .background(NuvioTheme.colors.Secondary)
            )
            Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))
            Text(
                text = title,
                style = (if (compact) MaterialTheme.typography.headlineSmall
                    else MaterialTheme.typography.headlineMedium)
                    .copy(fontWeight = FontWeight.SemiBold),
                color = JarvisTextPrimary,
                softWrap = true,
                modifier = Modifier.weight(1f)
            )
        }
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = JarvisTextSecondary,
                softWrap = true
            )
        }
    }
}

@Composable
internal fun SettingsGroupCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val compact = isCompactSettingsWidth()
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 1.2.sp,
                color = JarvisTextSecondary,
                softWrap = true,
                modifier = Modifier.padding(start = if (compact) 4.dp else NuvioTheme.spacing.lg)
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = JarvisTextSecondary,
                softWrap = true,
                modifier = Modifier.padding(start = if (compact) 4.dp else NuvioTheme.spacing.lg)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(settingsGroupShape())
                .background(JarvisGlassFill)
                .border(
                    width = NuvioTheme.spacing.hairline,
                    color = JarvisGlassBorder.copy(alpha = 0.20f),
                    shape = settingsGroupShape()
                )
                .padding(if (compact) 8.dp else NuvioTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)
        ) {
            content()
        }
    }
}

@Composable
internal fun SettingsToggleRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    enabled: Boolean = true,
    titleTrailingIcon: ImageVector? = null,
    titleTrailingIconTint: Color = NuvioTheme.colors.TextPrimary,
    expandSubtitleOnFocus: Boolean = false
) {
    val contentAlpha = if (enabled) 1f else 0.4f
    val compact = isCompactSettingsWidth()
    var isFocused by remember { mutableStateOf(false) }

    val rowShape = settingsRowShape()
    val titleColor = (if (isFocused) NuvioTheme.colors.OnSecondary else JarvisTextPrimary).copy(alpha = contentAlpha)
    val subtitleColor = (if (isFocused) NuvioTheme.colors.OnSecondary.copy(alpha = 0.7f) else JarvisTextSecondary).copy(alpha = contentAlpha)
    Box(
        modifier = modifier
            .settingsSearchTarget(title, enabled)
            .fillMaxWidth()
            .clip(rowShape)
            .background(if (isFocused) NuvioTheme.colors.Secondary else JarvisGlassFill)
            .border(
                width = if (isFocused) NuvioTheme.spacing.xxs else NuvioTheme.spacing.hairline,
                color = (if (isFocused) NuvioTheme.colors.FocusRing else JarvisGlassBorder).copy(alpha = contentAlpha),
                shape = rowShape
            )
            .focusProperties { canFocus = enabled }
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                if (isFocused != nowFocused) {
                    isFocused = nowFocused
                    if (nowFocused) onFocused()
                }
            }
            .settingsClickable(enabled = enabled, onClick = onToggle)
            .semantics {
                if (!enabled) disabled()
                role = Role.Switch
                toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
            }
    ) {
        Row(
            // The minimum height on the row itself (as on action rows), so a title with no line
            // under it sits in the middle instead of at the top of a taller card.
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 62.dp)
                .padding(horizontal = if (compact) 16.dp else 18.dp, vertical = if (compact) 14.dp else NuvioTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = titleColor,
                        maxLines = if (compact) Int.MAX_VALUE else 1,
                        overflow = if (compact) TextOverflow.Visible else TextOverflow.Ellipsis,
                        softWrap = true,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (titleTrailingIcon != null) {
                        Spacer(modifier = Modifier.width(NuvioTheme.spacing.sm))
                        Icon(
                            imageVector = titleTrailingIcon,
                            contentDescription = null,
                            tint = titleTrailingIconTint.copy(alpha = contentAlpha),
                            modifier = Modifier.size(NuvioTheme.spacing.lg)
                        )
                    }
                }
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(NuvioTheme.spacing.xxs))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        maxLines = if (compact) Int.MAX_VALUE
                            else if (expandSubtitleOnFocus && isFocused) 8 else 3,
                        overflow = if (compact) TextOverflow.Visible else TextOverflow.Ellipsis,
                        softWrap = true
                    )
                }
            }
            Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))
            SettingsTogglePill(
                checked = checked,
                enabled = enabled,
                inverted = isFocused
            )
        }
    }
}

@Composable
internal fun SettingsActionRow(
    title: String,
    subtitle: String?,
    value: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    enabled: Boolean = true,
    trailingIcon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    titleTrailingIcon: ImageVector? = null,
    titleTrailingIconTint: Color = NuvioTheme.colors.TextPrimary,
    leadingIcon: ImageVector? = null,
    @RawRes leadingRawIconRes: Int? = null,
    leadingArtworkSize: Dp = NuvioTheme.spacing.xl,
    valueColor: Color = JarvisTextSecondary
) {
    val contentAlpha = if (enabled) 1f else 0.4f
    val compact = isCompactSettingsWidth()
    var isFocused by remember { mutableStateOf(false) }

    val rowShape = settingsRowShape()
    val titleColor = (if (isFocused) NuvioTheme.colors.OnSecondary else JarvisTextPrimary).copy(alpha = contentAlpha)
    val subtitleColor = (if (isFocused) NuvioTheme.colors.OnSecondary.copy(alpha = 0.7f) else JarvisTextSecondary).copy(alpha = contentAlpha)
    val rowValueColor = (if (isFocused) NuvioTheme.colors.OnSecondary else valueColor).copy(alpha = contentAlpha)
    Box(
        modifier = modifier
            .settingsSearchTarget(title, enabled)
            .padding(top = NuvioTheme.spacing.xxs, bottom = NuvioTheme.spacing.xxs)
            .fillMaxWidth()
            .clip(rowShape)
            .background(if (isFocused) NuvioTheme.colors.Secondary else JarvisGlassFill)
            .border(
                width = if (isFocused) NuvioTheme.spacing.xxs else NuvioTheme.spacing.hairline,
                color = (if (isFocused) NuvioTheme.colors.FocusRing else JarvisGlassBorder).copy(alpha = contentAlpha),
                shape = rowShape
            )
            .focusProperties { canFocus = enabled }
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                if (isFocused != nowFocused) {
                    isFocused = nowFocused
                    if (nowFocused) onFocused()
                }
            }
            .settingsClickable(enabled = enabled, onClick = onClick)
            .semantics {
                if (!enabled) disabled()
                role = Role.Button
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 62.dp)
                .padding(horizontal = if (compact) 16.dp else 18.dp, vertical = if (compact) 14.dp else NuvioTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingRawIconRes != null) {
                Image(
                    painter = rememberRawSvgPainter(leadingRawIconRes, leadingArtworkSize),
                    contentDescription = null,
                    modifier = Modifier
                        .size(leadingArtworkSize)
                        .alpha(contentAlpha),
                    contentScale = ContentScale.Fit
                )
                Spacer(modifier = Modifier.width(NuvioTheme.spacing.lg))
            } else if (leadingIcon != null) {
                SettingsRowLeadingIcon(icon = leadingIcon, enabled = enabled, focused = isFocused)
                Spacer(modifier = Modifier.width(NuvioTheme.spacing.lg))
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = titleColor,
                        maxLines = if (compact) Int.MAX_VALUE else 1,
                        overflow = if (compact) TextOverflow.Visible else TextOverflow.Ellipsis,
                        softWrap = true,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (titleTrailingIcon != null) {
                        Spacer(modifier = Modifier.width(NuvioTheme.spacing.sm))
                        Icon(
                            imageVector = titleTrailingIcon,
                            contentDescription = null,
                            tint = titleTrailingIconTint.copy(alpha = contentAlpha),
                            modifier = Modifier.size(NuvioTheme.spacing.lg)
                        )
                    }
                }
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(NuvioTheme.spacing.xxs))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        maxLines = if (compact) Int.MAX_VALUE else 3,
                        overflow = if (compact) TextOverflow.Visible else TextOverflow.Ellipsis,
                        softWrap = true
                    )
                }
                // On a phone the value goes under the title at full width. Beside the
                // title it squeezed the text column to a few dp (letter-by-letter).
                if (compact && !value.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(NuvioTheme.spacing.xs))
                    Text(
                        text = value,
                        style = MaterialTheme.typography.labelLarge,
                        color = rowValueColor,
                        softWrap = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (!compact && !value.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelLarge,
                    color = rowValueColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = true,
                    modifier = Modifier.widthIn(max = 260.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = subtitleColor,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
internal fun <T> SettingsSingleChoiceDialog(
    title: String,
    options: List<SettingsPickerOption<T>>,
    selectedValue: T,
    onOptionSelected: (T) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    width: Dp = 420.dp,
    maxHeight: Dp = 320.dp
) {
    val focusRequester = remember { FocusRequester() }
    val focusedIndex = options.indexOfFirst { it.value == selectedValue }
        .let { if (it >= 0) it else 0 }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = focusedIndex)

    LaunchedEffect(focusedIndex) {
        focusRequester.requestFocusAfterFrames()
    }

    NuvioDialog(
        onDismiss = onDismiss,
        title = title,
        subtitle = subtitle,
        width = width,
        suppressFirstKeyUp = false
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
        ) {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                contentPadding = PaddingValues(vertical = NuvioTheme.spacing.xs)
            ) {
                itemsIndexed(
                    items = options,
                    key = { index, option -> "$index-${option.value}" }
                ) { index, option ->
                    val isSelected = option.value == selectedValue
                    var optionFocused by remember { mutableStateOf(false) }
                    val highlighted = isSelected || optionFocused
                    val optionContent = if (highlighted) NuvioTheme.colors.OnSecondary else JarvisTextPrimary
                    val optionSecondary = if (highlighted) NuvioTheme.colors.OnSecondary.copy(alpha = 0.7f) else JarvisTextSecondary
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (highlighted) NuvioTheme.colors.Secondary else JarvisGlassFill)
                            .border(
                                width = if (optionFocused) NuvioTheme.spacing.xxs else NuvioTheme.spacing.hairline,
                                color = if (optionFocused) NuvioTheme.colors.FocusRing else JarvisGlassBorder,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .then(if (index == focusedIndex) Modifier.focusRequester(focusRequester) else Modifier)
                            .onFocusChanged { optionFocused = it.isFocused }
                            .settingsClickable { onOptionSelected(option.value) }
                            .semantics {
                                role = Role.RadioButton
                                this.selected = isSelected
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(NuvioTheme.spacing.lg),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.title,
                                    color = optionContent,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontFamily = option.titleFontFamily
                                )
                                if (!option.description.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(NuvioTheme.spacing.xs))
                                    Text(
                                        text = option.description,
                                        color = optionSecondary,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            if (!option.trailing.isNullOrBlank()) {
                                Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))
                                Text(
                                    text = option.trailing,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = optionSecondary
                                )
                            }
                            if (isSelected) {
                                Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = optionContent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun <T> SettingsMultiChoiceDialog(
    title: String,
    options: List<SettingsPickerOption<T>>,
    selectedValues: List<T>,
    onValuesSelected: (List<T>) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    width: Dp = 520.dp,
    maxHeight: Dp = 420.dp,
    maxSelections: Int? = null,
    preserveSelectionOrder: Boolean = false
) {
    val focusRequester = remember { FocusRequester() }
    val selected = remember(selectedValues) { mutableStateListOf<T>().also { it.addAll(selectedValues) } }
    val firstSelectedIndex = options.indexOfFirst { option -> selectedValues.contains(option.value) }
        .let { if (it >= 0) it else 0 }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = firstSelectedIndex)

    LaunchedEffect(firstSelectedIndex) {
        focusRequester.requestFocusAfterFrames()
    }

    NuvioDialog(
        onDismiss = onDismiss,
        title = title,
        subtitle = subtitle,
        width = width,
        suppressFirstKeyUp = false
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            ) {
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                    contentPadding = PaddingValues(vertical = NuvioTheme.spacing.xs)
                ) {
                    itemsIndexed(
                        items = options,
                        key = { index, option -> "$index-${option.value}" }
                    ) { index, option ->
                        val isSelected = selected.contains(option.value)
                        var optionFocused by remember { mutableStateOf(false) }
                        val highlighted = isSelected || optionFocused
                        val optionContent = if (highlighted) NuvioTheme.colors.OnSecondary else JarvisTextPrimary
                        val optionSecondary = if (highlighted) NuvioTheme.colors.OnSecondary.copy(alpha = 0.7f) else JarvisTextSecondary
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (highlighted) NuvioTheme.colors.Secondary else JarvisGlassFill)
                                .border(
                                    width = if (optionFocused) NuvioTheme.spacing.xxs else NuvioTheme.spacing.hairline,
                                    color = if (optionFocused) NuvioTheme.colors.FocusRing else JarvisGlassBorder,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .then(if (index == firstSelectedIndex) Modifier.focusRequester(focusRequester) else Modifier)
                                .onFocusChanged { optionFocused = it.isFocused }
                                .settingsClickable {
                                    if (isSelected) {
                                        selected.remove(option.value)
                                    } else if (maxSelections == null || selected.size < maxSelections) {
                                        selected.add(option.value)
                                    }
                                }
                                .semantics {
                                    role = Role.Checkbox
                                    toggleableState = if (isSelected) ToggleableState.On else ToggleableState.Off
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(NuvioTheme.spacing.lg),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = option.title,
                                        color = optionContent,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontFamily = option.titleFontFamily
                                    )
                                    if (!option.description.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(NuvioTheme.spacing.xs))
                                        Text(
                                            text = option.description,
                                            color = optionSecondary,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = optionContent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            SettingsDialogActionRow {
                SettingsDialogActionButton(
                    text = stringResource(R.string.action_clear),
                    onClick = { selected.clear() }
                )
                SettingsDialogActionButton(
                    text = stringResource(R.string.action_save),
                    onClick = {
                        onValuesSelected(if (preserveSelectionOrder) selected.toList()
                            else options.map { it.value }.filter { it in selected })
                    },
                    primary = true
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsDialogActionRow(
    horizontalAlignment: Alignment.Horizontal = Alignment.End,
    content: @Composable () -> Unit
) {
    // FlowRow: dialog buttons wrap on narrow phones instead of squeezing.
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm, horizontalAlignment),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
        content = { content() }
    )
}

@Composable
internal fun SettingsDialogActionButton(
    text: String,
    onClick: () -> Unit,
    primary: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val highlighted = (primary || isFocused) && enabled
    val compact = isCompactSettingsWidth()
    val buttonShape = if (compact) RoundedCornerShape(14.dp)
        else RoundedCornerShape(SettingsPillRadius)
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(buttonShape)
            .background(if (highlighted) NuvioTheme.colors.Secondary else JarvisGlassFillStrong)
            .border(
                width = if (isFocused) NuvioTheme.spacing.xxs else NuvioTheme.spacing.hairline,
                color = if (isFocused) NuvioTheme.colors.FocusRing else JarvisGlassBorder,
                shape = buttonShape
            )
            .onFocusChanged { isFocused = it.isFocused }
            .settingsClickable(enabled = enabled, onClick = onClick)
            .semantics {
                if (!enabled) disabled()
                role = Role.Button
            }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = (if (highlighted) NuvioTheme.colors.OnSecondary else JarvisTextPrimary)
                .copy(alpha = if (enabled) 1f else 0.4f),
            // Phone: wrap instead of clipping (e.g. long file names).
            maxLines = if (compact) Int.MAX_VALUE else 1,
            overflow = if (compact) TextOverflow.Visible else TextOverflow.Ellipsis,
            softWrap = true
        )
    }
}

@Composable
internal fun SettingsChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    multiSelect: Boolean = false
) {
    var isFocused by remember { mutableStateOf(false) }
    val highlighted = selected || isFocused
    val chipShape = if (isCompactSettingsWidth()) RoundedCornerShape(14.dp)
        else RoundedCornerShape(SettingsPillRadius)
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(chipShape)
            .background(if (highlighted) NuvioTheme.colors.Secondary else JarvisGlassFillStrong)
            .border(
                width = if (isFocused) NuvioTheme.spacing.xxs else NuvioTheme.spacing.hairline,
                color = if (isFocused) NuvioTheme.colors.FocusRing else JarvisGlassBorder,
                shape = chipShape
            )
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                if (isFocused != nowFocused) {
                    isFocused = nowFocused
                    if (nowFocused) onFocused()
                }
            }
            .settingsClickable(onClick = onClick)
            .semantics {
                if (multiSelect) {
                    role = Role.Checkbox
                    toggleableState = if (selected) ToggleableState.On else ToggleableState.Off
                } else {
                    role = Role.RadioButton
                    this.selected = selected
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                textDirection = label.contentTextDirection()
            ),
            color = if (highlighted) NuvioTheme.colors.OnSecondary else JarvisTextPrimary,
            softWrap = true,
            modifier = Modifier.padding(horizontal = NuvioTheme.spacing.lg, vertical = 14.dp)
        )
    }
}

@Composable
internal fun SettingsTogglePill(
    checked: Boolean,
    enabled: Boolean,
    inverted: Boolean = false
) {
    val alpha = if (enabled) 1f else 0.35f
    val trackColor = when {
        inverted && checked -> NuvioTheme.colors.OnSecondary.copy(alpha = alpha)
        inverted -> NuvioTheme.colors.OnSecondary.copy(alpha = 0.25f * alpha)
        checked -> NuvioTheme.colors.Secondary.copy(alpha = alpha)
        else -> JarvisGlassFillStrong.copy(alpha = alpha)
    }
    val knobColor = when {
        inverted && checked -> NuvioTheme.colors.Secondary.copy(alpha = alpha)
        inverted -> NuvioTheme.colors.OnSecondary.copy(alpha = alpha)
        checked -> NuvioTheme.colors.OnSecondary.copy(alpha = alpha)
        else -> JarvisTextSecondary.copy(alpha = alpha)
    }
    Box(
        modifier = Modifier
            .width(46.dp)
            .height(NuvioTheme.spacing.xl)
            .clip(RoundedCornerShape(SettingsPillRadius))
            .background(trackColor)
            .padding(NuvioTheme.spacing.xxs),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(knobColor)
        )
    }
}
