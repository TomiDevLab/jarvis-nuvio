package com.nuvio.tv.ui.util

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeViewportTest {

    @Test
    fun `tv canvas keeps the original hero and row metrics`() {
        // 1080p TV at density 2, and a 4K TV at density 2.
        for ((w, h) in listOf(960 to 540, 1920 to 1080, 1280 to 720)) {
            val m = homeViewportMetrics(w, h)
            assertFalse("$w x $h must not be compact", m.compact)
            assertEquals(0.42f, m.heroTextWidthFraction, 0.001f)
            assertEquals(0.72f, m.heroMediaWidthFraction, 0.001f)
            assertEquals(52.dp, m.rowPadding)
            assertEquals(400.dp, m.heroCarouselHeight)
        }
    }

    @Test
    fun `portrait phone gets full-bleed hero and wide text column`() {
        // OnePlus 12 portrait is roughly 412x915dp.
        val m = homeViewportMetrics(412, 915)
        assertTrue(m.compact)
        assertTrue(m.portraitPhone)
        assertEquals(1f, m.heroMediaWidthFraction, 0.001f)
        assertEquals(0.dp, m.heroMediaOffsetX)
        // Text column must fit the clearlogo instead of the old 42% (~173dp).
        assertTrue(412 * m.heroTextWidthFraction > 340f)
        assertTrue(m.heroLogoMaxWidth <= 412.dp - m.rowPadding * 2)
        assertEquals(16.dp, m.rowPadding)
        // ~3.4 posters visible, never the oversized TV card.
        assertTrue(m.maxPosterCardWidth in 100.dp..120.dp)
    }

    @Test
    fun `landscape phone fits hero and rows into the short height`() {
        val m = homeViewportMetrics(915, 412)
        assertTrue(m.compact)
        assertTrue(m.landscapePhone)
        assertEquals(1f, m.heroMediaWidthFraction, 0.001f)
        assertEquals(0.dp, m.heroMediaOffsetX)
        assertTrue(m.heroCarouselHeight < 412.dp)
        assertEquals(2, m.heroDescriptionMaxLines)
        assertTrue(m.maxPosterCardWidth < 140.dp)
    }
}
