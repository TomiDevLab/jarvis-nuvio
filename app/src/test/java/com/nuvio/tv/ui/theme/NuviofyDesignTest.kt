package com.nuvio.tv.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nuvio.tv.domain.model.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Test

/** Nuviofy design tokens (see JARVIS_NUVIO.md): island surfaces, white accent. */
class NuviofyDesignTest {
    @Test
    fun nuviofyPaletteUsesIslandSurfacesAndWhiteAccentWithInk() {
        val palette = ThemeColors.getColorPalette(AppTheme.NUVIOFY)

        assertEquals(Color(0xFF0D0D0D), palette.background)
        assertEquals(Color(0xFF121316), palette.panel)
        assertEquals(Color(0xFF121316), palette.menu)
        assertEquals(Color(0xFF121316), palette.modal)
        assertEquals(Color(0xFF24262B), palette.surfaceVariant)
        assertEquals(Color.White, palette.secondary)
        assertEquals(Color(0xFF121316), palette.onSecondary)
        assertEquals(Color.White, palette.focusRing)
        assertEquals(Color(0xFF2E3036), palette.focusBackground)
    }

    @Test
    fun everyThemeSharesTheIslandSurfaces() {
        AppTheme.entries.forEach { theme ->
            val palette = ThemeColors.getColorPalette(theme)
            assertEquals("$theme panel alpha", 1f, palette.panel.alpha)
            assertEquals("$theme overlay veil", 0x6B / 255f, palette.overlay.alpha, 0.01f)
        }
    }

    @Test
    fun focusRingAndShapesFollowNuviofyMeasures() {
        // 4px ring at 1080p = 2dp here; panel corner 28px = 14dp; pill buttons.
        assertEquals(2.dp, NuvioStrokes.tokens.focus)
        assertEquals(14.dp, NuvioRadii.tokens.panel)
        assertEquals(2.dp, NuvioComponents.tokens.posterCard.focusedBorderWidth)
        assertEquals(1.06f, NuvioComponents.tokens.posterCard.focusedScale)
    }
}
