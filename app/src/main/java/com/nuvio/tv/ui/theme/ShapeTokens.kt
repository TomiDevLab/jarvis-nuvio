package com.nuvio.tv.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class NuvioRadiusTokens(
    val none: Dp,
    val xxs: Dp,
    val xs: Dp,
    val sm: Dp,
    val md: Dp,
    val lg: Dp,
    val xl: Dp,
    val xxl: Dp,
    val panel: Dp,
    val full: Dp
)

@Immutable
data class NuvioShapeTokens(
    val posterCard: Shape,
    val backdropCard: Shape,
    val collectionCard: Shape,
    val button: Shape,
    val iconButton: Shape,
    val chip: Shape,
    val badge: Shape,
    val dialog: Shape,
    val sidePanel: Shape,
    val sidebar: Shape,
    val navItem: Shape,
    val progress: Shape,
    val slider: Shape,
    val field: Shape,
    val menu: Shape,
    val circle: Shape
)

object NuvioRadii {
    val tokens = NuvioRadiusTokens(
        none = 0.dp,
        // Jarvis: card corner ~5.5% of the smaller side, sheet/panel
        // corner 28px at 1080p (= 14dp here), buttons and nav are pills.
        xxs = 2.dp,
        xs = 4.dp,
        sm = 6.dp,
        md = 8.dp,
        lg = 10.dp,
        xl = 12.dp,
        xxl = 14.dp,
        panel = 14.dp,
        full = 999.dp
    )
}

object NuvioShapes {
    val tokens = NuvioShapeTokens(
        posterCard = RoundedCornerShape(NuvioRadii.tokens.md),
        backdropCard = RoundedCornerShape(NuvioRadii.tokens.xl),
        collectionCard = RoundedCornerShape(NuvioRadii.tokens.xl),
        // Music-style buttons: full pills and circles (see JarvisButtons).
        button = JarvisButtons.shape,
        iconButton = JarvisButtons.roundShape,
        chip = JarvisButtons.shape,
        badge = RoundedCornerShape(NuvioRadii.tokens.xs),
        dialog = JarvisButtons.dialogShape,
        sidePanel = RoundedCornerShape(NuvioRadii.tokens.panel),
        sidebar = RoundedCornerShape(NuvioRadii.tokens.panel),
        navItem = RoundedCornerShape(NuvioRadii.tokens.full),
        progress = RoundedCornerShape(NuvioRadii.tokens.xxs),
        slider = RoundedCornerShape(NuvioRadii.tokens.full),
        field = RoundedCornerShape(NuvioRadii.tokens.md),
        menu = RoundedCornerShape(NuvioRadii.tokens.lg),
        circle = CircleShape
    )
}
