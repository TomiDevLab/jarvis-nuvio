package com.nuvio.tv.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerUrlPolicyTest {

    @Test
    fun `schemeless host gets https`() {
        assertEquals("https://api.nuvio.tv", ServerUrlPolicy.normalizeOrNull("api.nuvio.tv"))
    }

    @Test
    fun `trailing slash and whitespace are trimmed`() {
        assertEquals(
            "https://api.nuvio.tv",
            ServerUrlPolicy.normalizeOrNull("  https://api.nuvio.tv/  ")
        )
        assertEquals(
            "https://example.com/backend",
            ServerUrlPolicy.normalizeOrNull("example.com/backend/")
        )
    }

    @Test
    fun `blank and invalid values are rejected`() {
        assertNull(ServerUrlPolicy.normalizeOrNull(null))
        assertNull(ServerUrlPolicy.normalizeOrNull(""))
        assertNull(ServerUrlPolicy.normalizeOrNull("   "))
        assertNull(ServerUrlPolicy.normalizeOrNull("not a url"))
        assertNull(ServerUrlPolicy.normalizeOrNull("https://"))
        assertNull(ServerUrlPolicy.normalizeOrNull("ftp://example.com"))
        assertNull(ServerUrlPolicy.normalizeOrNull("localhost-without-dot"))
    }

    @Test
    fun `blank or invalid falls back to official backend`() {
        assertEquals("https://api.nuvio.tv", ServerUrlPolicy.normalize(""))
        assertEquals("https://api.nuvio.tv", ServerUrlPolicy.normalize("garbage value"))
        assertEquals("https://api.nuvio.tv", ServerUrlPolicy.normalize("api.nuvio.tv"))
    }
}
