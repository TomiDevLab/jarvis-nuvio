package com.nuvio.tv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.ui.theme.JarvisButtonVariant
import com.nuvio.tv.ui.theme.JarvisButtons
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.jarvisButtonColors
import com.nuvio.tv.ui.theme.jarvisButtonFace
import com.nuvio.tv.ui.util.contentTextDirection

/**
 * The app's buttons, in the Music section's style (see [JarvisButtons]):
 * full pills and circles, raised island fill at rest, accent fill with dark
 * ink when primary, selected or D-pad focused.
 *
 * These are foundation [clickable] buttons, not TV Material3 buttons, so a
 * finger tap on a phone and D-pad centre/Enter on a TV both activate them
 * (TV Material3 tap handling is not guaranteed on touch devices). Focus is
 * tracked here and shown as the accent fill plus the focus ring; callers
 * keep their own focus requesters/properties in [modifier].
 */

/** A labelled pill button, optionally with a leading icon. */
@Composable
fun JarvisPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: JarvisButtonVariant = JarvisButtonVariant.Tonal,
    selected: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    painter: Painter? = null,
    contentDescription: String? = null,
    minHeight: Dp = JarvisButtons.minHeight,
    horizontalPadding: Dp = JarvisButtons.horizontalPadding,
    /** Wrap long labels (dialogs on narrow phones) instead of ellipsising. */
    wrapText: Boolean = false,
    onFocused: () -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    val colors = jarvisButtonColors(variant, selected, focused, enabled)
    Row(
        modifier = modifier
            .heightIn(min = minHeight)
            .jarvisButtonFace(colors)
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused) onFocused()
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                if (!enabled) disabled()
                if (contentDescription != null) this.contentDescription = contentDescription
            }
            .padding(horizontal = horizontalPadding, vertical = JarvisButtons.verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        when {
            painter != null -> Icon(
                painter = painter,
                contentDescription = null,
                tint = colors.content,
                modifier = Modifier.size(JarvisButtons.iconSize)
            )
            icon != null -> Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.content,
                modifier = Modifier.size(JarvisButtons.iconSize)
            )
        }
        if (painter != null || icon != null) {
            Spacer(Modifier.width(JarvisButtons.iconGap))
        }
        Text(
            text = text,
            style = NuvioTheme.textStyles.button.copy(
                textDirection = text.contentTextDirection()
            ),
            color = colors.content,
            maxLines = if (wrapText) Int.MAX_VALUE else 1,
            overflow = if (wrapText) TextOverflow.Visible else TextOverflow.Ellipsis,
            softWrap = true
        )
    }
}

/**
 * A selectable pill chip (a filter/choice): accent-filled while [selected]
 * or D-pad focused, raised island fill otherwise, as Music's filter chips
 * and segmented choice.
 */
@Composable
fun JarvisChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    /** Announce as a checkbox (multi-select) instead of a radio button. */
    multiSelect: Boolean = false,
    /** False for a plain action chip that only borrows the selected look. */
    announceSelection: Boolean = true,
    minHeight: Dp = JarvisButtons.chipMinHeight,
    onFocused: () -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    val colors = jarvisButtonColors(JarvisButtonVariant.Tonal, selected, focused, enabled)
    Row(
        modifier = modifier
            .heightIn(min = minHeight)
            .jarvisButtonFace(colors)
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                if (focused != nowFocused) {
                    focused = nowFocused
                    if (nowFocused) onFocused()
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .semantics {
                if (!enabled) disabled()
                if (!announceSelection) {
                    role = Role.Button
                } else if (multiSelect) {
                    role = Role.Checkbox
                    toggleableState = if (selected) ToggleableState.On else ToggleableState.Off
                } else {
                    role = Role.RadioButton
                    this.selected = selected
                }
            }
            .padding(horizontal = JarvisButtons.chipHorizontalPadding, vertical = JarvisButtons.verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.content,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = label,
            style = NuvioTheme.textStyles.button.copy(
                textDirection = label.contentTextDirection()
            ),
            color = colors.content,
            softWrap = true
        )
    }
}

/** An icon-only round button, as Music's round header buttons. */
@Composable
fun JarvisRoundButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: JarvisButtonVariant = JarvisButtonVariant.Glass,
    selected: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    painter: Painter? = null,
    size: Dp = JarvisButtons.roundSize,
    iconSize: Dp = 22.dp,
    onFocused: () -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    val colors = jarvisButtonColors(variant, selected, focused, enabled)
    Box(
        modifier = modifier
            .size(size)
            .jarvisButtonFace(colors, JarvisButtons.roundShape)
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused) onFocused()
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                if (!enabled) disabled()
                this.contentDescription = contentDescription
            },
        contentAlignment = Alignment.Center
    ) {
        when {
            painter != null -> Icon(
                painter = painter,
                contentDescription = null,
                tint = colors.content,
                modifier = Modifier.size(iconSize)
            )
            icon != null -> Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.content,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * The shared style for the TV Material3 buttons that remain (dialogs and
 * other D-pad-first surfaces): Music's pill shape, raised fill at rest and
 * the accent fill on focus, with the focus ring. Prefer [JarvisPillButton]
 * on surfaces a finger can reach.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun jarvisTvButtonColors(primary: Boolean = false, selected: Boolean = false) =
    ButtonDefaults.colors(
        containerColor = jarvisButtonColors(
            if (primary) JarvisButtonVariant.Primary else JarvisButtonVariant.Tonal,
            selected = selected
        ).container,
        contentColor = jarvisButtonColors(
            if (primary) JarvisButtonVariant.Primary else JarvisButtonVariant.Tonal,
            selected = selected
        ).content,
        focusedContainerColor = NuvioTheme.colors.Secondary,
        focusedContentColor = NuvioTheme.colors.OnSecondary,
        disabledContainerColor = NuvioTheme.colors.DisabledContainer,
        disabledContentColor = NuvioTheme.colors.DisabledContent
    )

/** Music's pill shape for a TV Material3 button. */
@OptIn(ExperimentalTvMaterial3Api::class)
fun jarvisTvButtonShape() = ButtonDefaults.shape(JarvisButtons.shape)

/** Hairline edge at rest, focus ring on D-pad focus, in the pill shape. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun jarvisTvButtonBorder() = ButtonDefaults.border(
    border = Border(
        border = BorderStroke(JarvisButtons.borderWidth, NuvioTheme.colors.Border),
        shape = JarvisButtons.shape
    ),
    focusedBorder = Border(
        border = NuvioTheme.focusRing.border(JarvisButtons.focusedBorderWidth),
        shape = JarvisButtons.shape
    )
)
