package com.nuvio.tv.livetv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelLogoTest {

    @Test
    fun `logo urls are normalized for the fetcher`() {
        assertEquals("https://cdn.example.com/logo.png", normalizeLogoUrl("//cdn.example.com/logo.png"))
        assertEquals("https://cdn.example.com/my%20logo.png", normalizeLogoUrl(" https://cdn.example.com/my logo.png "))
        assertEquals("http://cdn.example.com/logo.png", normalizeLogoUrl("\"http://cdn.example.com/logo.png\""))
    }

    @Test
    fun `junk logo values give no url`() {
        assertNull(normalizeLogoUrl(null))
        assertNull(normalizeLogoUrl(""))
        assertNull(normalizeLogoUrl("logo.png"))
        assertNull(normalizeLogoUrl("N/A"))
    }

    @Test
    fun `initials skip quality tags`() {
        assertEquals("JP", channelInitials("JOJ Plus HD"))
        assertEquals("M", channelInitials("Markíza FHD"))
        assertEquals("TV", channelInitials(null))
        assertEquals("TV", channelInitials("HD"))
    }
}
