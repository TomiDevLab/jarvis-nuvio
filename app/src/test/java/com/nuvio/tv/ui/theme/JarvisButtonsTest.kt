package com.nuvio.tv.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nuvio.tv.domain.model.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Music-style button style shared by the whole app (see [JarvisButtons]):
 * pill/circle shapes, raised island fill at rest, accent fill with dark ink
 * when primary, selected or D-pad focused.
 */
class JarvisButtonsTest {
    private val jarvis = NuvioColorScheme(ThemeColors.getColorPalette(AppTheme.JARVIS))

    @Test
    fun shapesAndSizesFollowMusic() {
        assertEquals(CircleShape, JarvisButtons.shape)
        assertEquals(CircleShape, JarvisButtons.roundShape)
        assertEquals(48.dp, JarvisButtons.minHeight)
        assertEquals(56.dp, JarvisButtons.primaryHeight)
        assertEquals(52.dp, JarvisButtons.roundSize)
        assertEquals(24.dp, JarvisButtons.dialogRadius)
        // The shape tokens hand out the same shapes.
        assertEquals(JarvisButtons.shape, NuvioShapes.tokens.button)
        assertEquals(JarvisButtons.shape, NuvioShapes.tokens.chip)
        assertEquals(JarvisButtons.roundShape, NuvioShapes.tokens.iconButton)
        assertEquals(JarvisButtons.dialogShape, NuvioShapes.tokens.dialog)
    }

    @Test
    fun tonalButtonRestsOnRaisedIslandFill() {
        val resting = jarvisButtonColors(jarvis, JarvisButtonVariant.Tonal)

        assertEquals(Color(0xFF24262B), resting.container)
        assertEquals(Color(0xFFEBEBEB), resting.content)
        assertEquals(1.dp, resting.borderWidth)
        assertFalse(resting.accentFilled)
    }

    @Test
    fun primarySelectedAndFocusedTakeAccentFillWithDarkInk() {
        val primary = jarvisButtonColors(jarvis, JarvisButtonVariant.Primary)
        val selected = jarvisButtonColors(jarvis, JarvisButtonVariant.Tonal, selected = true)
        val focused = jarvisButtonColors(jarvis, JarvisButtonVariant.Tonal, focused = true)
        val glassFocused = jarvisButtonColors(jarvis, JarvisButtonVariant.Glass, focused = true)

        listOf(primary, selected, focused, glassFocused).forEach { colors ->
            assertEquals(Color.White, colors.container)
            assertEquals(Color(0xFF121316), colors.content)
            assertTrue(colors.accentFilled)
        }
        // Focus keeps a visible ring even on the accent fill.
        assertEquals(Color.White, focused.border)
        assertEquals(2.dp, focused.borderWidth)
        assertEquals(Color.Transparent, selected.border)
    }

    @Test
    fun glassButtonRestsOnIslandGlass() {
        val resting = jarvisButtonColors(jarvis, JarvisButtonVariant.Glass)

        assertEquals(Color(0xFF121316).copy(alpha = 0.9f), resting.container)
        assertEquals(Color.White, resting.content)
        assertFalse(resting.accentFilled)
    }

    @Test
    fun disabledButtonFades() {
        val disabled = jarvisButtonColors(jarvis, JarvisButtonVariant.Primary, enabled = false)

        assertEquals(JarvisButtons.disabledAlpha, disabled.container.alpha, 0.001f)
        assertTrue(disabled.content.alpha < 1f)
    }

    @Test
    fun rowFocusIsRingAndTintWhileSelectionIsSolid() {
        val focused = jarvisRowButtonColors(jarvis, focused = true)
        val selected = jarvisRowButtonColors(jarvis, selected = true)
        val idle = jarvisRowButtonColors(jarvis)

        assertEquals(jarvis.FocusBackground, focused.container)
        assertEquals(jarvis.FocusRing, focused.border)
        assertEquals(2.dp, focused.borderWidth)
        assertFalse(focused.accentFilled)

        assertEquals(Color.White, selected.container)
        assertEquals(Color(0xFF121316), selected.content)
        assertTrue(selected.accentFilled)

        assertEquals(Color.Transparent, idle.container)
    }

    @Test
    fun accentFollowsTheTheme() {
        val crimson = NuvioColorScheme(ThemeColors.getColorPalette(AppTheme.CRIMSON))
        val selected = jarvisButtonColors(crimson, JarvisButtonVariant.Tonal, selected = true)

        assertEquals(crimson.Secondary, selected.container)
        assertEquals(crimson.OnSecondary, selected.content)
    }
}
