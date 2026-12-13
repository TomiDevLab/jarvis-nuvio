package com.nuvio.tv.ui.theme

import androidx.compose.ui.graphics.Color
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.CustomThemeColors

data class ThemeColorPalette(
    val secondary: Color,
    val secondaryVariant: Color,
    val onSecondary: Color = NuvioPrimitives.white,
    val onSecondaryVariant: Color = NuvioPrimitives.white,
    val accentGradient: List<Color> = listOf(secondary),
    val focusRing: Color,
    val focusRingGradient: List<Color> = listOf(focusRing),
    val focusBackground: Color,
    // Nuviofy surfaces for every theme: near-black page, island panels,
    // raised chips, solid-island veil (black 42%) behind sheets/dialogs.
    val background: Color = NuvioPrimitives.nuviofyBackground,
    val backgroundElevated: Color = NuvioPrimitives.nuviofyIsland,
    val backgroundCard: Color = NuvioPrimitives.nuviofyCard,
    val surface: Color = NuvioPrimitives.nuviofyIsland,
    val surfaceVariant: Color = NuvioPrimitives.nuviofyIslandRaised,
    val panel: Color = NuvioPrimitives.nuviofyIsland,
    val overlay: Color = Color(0x6B000000),
    val field: Color = NuvioPrimitives.nuviofyIslandRaised,
    val menu: Color = NuvioPrimitives.nuviofyIsland,
    val modal: Color = NuvioPrimitives.nuviofyIsland,
    val playerOverlay: Color = Color(0xCC000000)
)

object ThemeColors {
    /**
     * Nuviofy (default): white accent fill with dark ink, white focus ring
     * for artwork cards, focused lines one step above the island. Accent
     * surfaces are filled, not outlined (see JARVIS_NUVIO.md).
     */
    val Nuviofy = ThemeColorPalette(
        secondary = NuvioPrimitives.white,
        secondaryVariant = NuvioPrimitives.nuviofyTextRest,
        onSecondary = NuvioPrimitives.nuviofyInk,
        onSecondaryVariant = NuvioPrimitives.nuviofyInk,
        focusRing = NuvioPrimitives.white,
        focusBackground = NuvioPrimitives.nuviofyFocusLine
    )

    val Crimson = ThemeColorPalette(
        secondary = NuvioPrimitives.red500,
        secondaryVariant = NuvioPrimitives.red600,
        focusRing = NuvioPrimitives.red300,
        focusBackground = Color(0xFF332224),
        backgroundCard = Color(0xFF201A1C)
    )

    val Ocean = ThemeColorPalette(
        secondary = NuvioPrimitives.blue500,
        secondaryVariant = NuvioPrimitives.blue700,
        focusRing = NuvioPrimitives.blue300,
        focusBackground = Color(0xFF222A33),
        background = Color(0xFF0D0D0F),
        backgroundCard = Color(0xFF1A1D24)
    )

    val Violet = ThemeColorPalette(
        secondary = NuvioPrimitives.violet500,
        secondaryVariant = NuvioPrimitives.violet700,
        focusRing = NuvioPrimitives.violet300,
        focusBackground = Color(0xFF2A2433),
        background = Color(0xFF0D0D0F),
        backgroundCard = Color(0xFF1E1A24)
    )

    val Emerald = ThemeColorPalette(
        secondary = NuvioPrimitives.green500,
        secondaryVariant = NuvioPrimitives.green700,
        focusRing = NuvioPrimitives.green300,
        focusBackground = Color(0xFF22302A),
        backgroundCard = Color(0xFF1A201C)
    )

    val Amber = ThemeColorPalette(
        secondary = NuvioPrimitives.amber500,
        secondaryVariant = NuvioPrimitives.amber700,
        focusRing = NuvioPrimitives.amber300,
        focusBackground = Color(0xFF332B22),
        background = Color(0xFF0F0D0D),
        backgroundCard = Color(0xFF211D1A)
    )

    val Rose = ThemeColorPalette(
        secondary = NuvioPrimitives.rose500,
        secondaryVariant = NuvioPrimitives.rose700,
        focusRing = NuvioPrimitives.rose300,
        focusBackground = Color(0xFF33222A),
        backgroundCard = Color(0xFF201A1E)
    )

    val White = ThemeColorPalette(
        secondary = NuvioPrimitives.neutral100,
        secondaryVariant = NuvioPrimitives.neutral200,
        onSecondary = NuvioPrimitives.nuviofyInk,
        onSecondaryVariant = NuvioPrimitives.nuviofyInk,
        focusRing = NuvioPrimitives.white,
        focusBackground = NuvioPrimitives.nuviofyResting
    )

    fun getColorPalette(
        theme: AppTheme,
        customColors: CustomThemeColors = CustomThemeColors.Default
    ): ThemeColorPalette {
        return when (theme) {
            AppTheme.NUVIOFY -> Nuviofy
            AppTheme.CUSTOM -> customColors.toColorPalette()
            AppTheme.GOLD -> SupporterThemeColors.Gold
            AppTheme.JADE -> SupporterThemeColors.Jade
            AppTheme.ROSE_GOLD -> SupporterThemeColors.RoseGold
            AppTheme.ARCTIC_BLUE -> SupporterThemeColors.ArcticBlue
            AppTheme.GRAPHITE -> SupporterThemeColors.Graphite
            AppTheme.CRIMSON -> Crimson
            AppTheme.OCEAN -> Ocean
            AppTheme.VIOLET -> Violet
            AppTheme.EMERALD -> Emerald
            AppTheme.AMBER -> Amber
            AppTheme.ROSE -> Rose
            AppTheme.WHITE -> White
        }
    }
}
