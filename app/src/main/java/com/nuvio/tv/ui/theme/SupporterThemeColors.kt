package com.nuvio.tv.ui.theme

import androidx.compose.ui.graphics.Color

private val goldGradient = listOf(
    Color(0xFF8A5700),
    Color(0xFFE8A91C),
    Color(0xFFFFF1A8),
    Color(0xFFFFD45C),
    Color(0xFF9A6200)
)

private val jadeGradient = listOf(
    Color(0xFF7BF08D),
    Color(0xFF22D37C),
    Color(0xFF0BBF9A)
)

private val roseGoldGradient = listOf(
    Color(0xFFB75AFF),
    Color(0xFFEC70A9),
    Color(0xFFFFB37A)
)

private val arcticBlueGradient = listOf(
    Color(0xFF4DE3FF),
    Color(0xFF3185F5),
    Color(0xFF4D55E8)
)

private val graphiteGradient = listOf(
    Color(0xFFF3F5F7),
    Color(0xFFAAB2BE),
    Color(0xFF687381)
)

object SupporterThemeColors {
    val Gold = ThemeColorPalette(
        secondary = Color(0xFFE8A91C),
        secondaryVariant = Color(0xFF9A6200),
        onSecondary = NuvioPrimitives.neutral925,
        onSecondaryVariant = NuvioPrimitives.white,
        accentGradient = goldGradient,
        focusRing = Color(0xFFFFD45C),
        focusRingGradient = goldGradient,
        focusBackground = Color(0xFF3D2D1A),
        background = Color(0xFF0F0E0B),
        backgroundElevated = Color(0xFF16140F),
        backgroundCard = Color(0xFF1E1B14),
        surface = Color(0xFF16140F),
        surfaceVariant = Color(0xFF27231A),
        panel = Color(0xFF16140F),
        field = Color(0xFF27231A),
        menu = Color(0xFF16140F),
        modal = Color(0xFF16140F)
    )

    val Jade = ThemeColorPalette(
        secondary = Color(0xFF22D37C),
        secondaryVariant = Color(0xFF0BBF9A),
        onSecondary = NuvioPrimitives.neutral925,
        onSecondaryVariant = NuvioPrimitives.neutral925,
        accentGradient = jadeGradient,
        focusRing = Color(0xFF7BF08D),
        focusRingGradient = jadeGradient,
        focusBackground = Color(0xFF153A2C),
        background = Color(0xFF0B0F0D),
        backgroundElevated = Color(0xFF101613),
        backgroundCard = Color(0xFF151D18),
        surface = Color(0xFF101613),
        surfaceVariant = Color(0xFF1E2822),
        panel = Color(0xFF101613),
        field = Color(0xFF1E2822),
        menu = Color(0xFF101613),
        modal = Color(0xFF101613)
    )

    val RoseGold = ThemeColorPalette(
        secondary = Color(0xFFEC70A9),
        secondaryVariant = Color(0xFFB75AFF),
        onSecondary = NuvioPrimitives.neutral925,
        accentGradient = roseGoldGradient,
        focusRing = Color(0xFFFFB37A),
        focusRingGradient = roseGoldGradient,
        focusBackground = Color(0xFF442037),
        background = Color(0xFF100C0F),
        backgroundElevated = Color(0xFF171216),
        backgroundCard = Color(0xFF1F181E),
        surface = Color(0xFF171216),
        surfaceVariant = Color(0xFF2A2129),
        panel = Color(0xFF171216),
        field = Color(0xFF2A2129),
        menu = Color(0xFF171216),
        modal = Color(0xFF171216)
    )

    val ArcticBlue = ThemeColorPalette(
        secondary = Color(0xFF3185F5),
        secondaryVariant = Color(0xFF4D55E8),
        accentGradient = arcticBlueGradient,
        focusRing = Color(0xFF4DE3FF),
        focusRingGradient = arcticBlueGradient,
        focusBackground = Color(0xFF172844),
        background = Color(0xFF0B0E14),
        backgroundElevated = Color(0xFF11141A),
        backgroundCard = Color(0xFF171C24),
        surface = Color(0xFF11141A),
        surfaceVariant = Color(0xFF212834),
        panel = Color(0xFF11141A),
        field = Color(0xFF212834),
        menu = Color(0xFF11141A),
        modal = Color(0xFF11141A)
    )

    val Graphite = ThemeColorPalette(
        secondary = Color(0xFFAAB2BE),
        secondaryVariant = Color(0xFF687381),
        onSecondary = NuvioPrimitives.neutral925,
        accentGradient = graphiteGradient,
        focusRing = Color(0xFFF3F5F7),
        focusRingGradient = graphiteGradient,
        focusBackground = Color(0xFF30343A),
        background = Color(0xFF0C0D0F),
        backgroundElevated = Color(0xFF121316),
        backgroundCard = Color(0xFF1A1C20),
        surface = Color(0xFF121316),
        surfaceVariant = Color(0xFF24262B),
        panel = Color(0xFF121316),
        field = Color(0xFF24262B),
        menu = Color(0xFF121316),
        modal = Color(0xFF121316)
    )
}
