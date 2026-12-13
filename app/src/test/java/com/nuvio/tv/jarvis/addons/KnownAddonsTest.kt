package com.nuvio.tv.jarvis.addons

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KnownAddonsTest {

    @Test
    fun `catalog entries are honest about login and manifests`() {
        val ids = KnownAddons.all.map { it.id }
        assertEquals(ids.distinct(), ids)
        KnownAddons.all.forEach { addon ->
            assertTrue(addon.id, addon.descriptionSk.isNotBlank())
            assertTrue(addon.id, addon.loginNoteSk.isNotBlank())
            assertTrue(addon.id, addon.configureUrl.startsWith("https://"))
            addon.manifestUrl?.let { manifest ->
                assertTrue(addon.id, manifest.startsWith("https://"))
                assertTrue(addon.id, manifest.endsWith("/manifest.json"))
            }
        }
        // Personal/self-hosted manifests are never bundled as public URLs.
        listOf("aiostreams", "comet", "mediafusion", "nokturno", "luna").forEach { id ->
            val addon = KnownAddons.byId(id)!!
            assertNull(id, addon.manifestUrl)
            assertTrue(id, addon.loginNeeded)
        }
        listOf("cinemeta", "opensubtitles_v3", "watchhub").forEach { id ->
            assertFalse(id, KnownAddons.byId(id)!!.loginNeeded)
        }
    }

    @Test
    fun `manifest url normalization accepts real pastes`() {
        assertEquals(
            "https://v3-cinemeta.strem.io",
            JarvisAddonUrl.normalize("https://v3-cinemeta.strem.io/manifest.json")
        )
        assertEquals(
            "https://v3-cinemeta.strem.io",
            JarvisAddonUrl.normalize("stremio://v3-cinemeta.strem.io/manifest.json")
        )
        assertEquals(
            "https://v3-cinemeta.strem.io",
            JarvisAddonUrl.normalize("v3-cinemeta.strem.io/manifest.json")
        )
        // Configured addon: config segment stays, query/fragment goes.
        assertEquals(
            "https://torrentio.strem.fun/sort=qualitysize|debrid=realdebrid",
            JarvisAddonUrl.normalize(
                "https://torrentio.strem.fun/sort=qualitysize|debrid=realdebrid/manifest.json?x=1"
            )
        )
        // Self-hosted Nokturno/Luna on the LAN stays installable.
        assertEquals(
            "http://192.168.1.10:7777/configblob",
            JarvisAddonUrl.normalize("http://192.168.1.10:7777/configblob/manifest.json/")
        )
        assertEquals(
            "https://example.com/addon",
            JarvisAddonUrl.normalize("  https://example.com/addon/  ")
        )
        assertNull(JarvisAddonUrl.normalize(""))
        assertNull(JarvisAddonUrl.normalize("not a url"))
        assertNull(JarvisAddonUrl.normalize("ftp://example.com/manifest.json"))
    }

    @Test
    fun `same addon detection for catalog installed state`() {
        assertTrue(
            JarvisAddonUrl.sameAddon(
                "https://v3-cinemeta.strem.io",
                "https://v3-cinemeta.strem.io/manifest.json"
            )
        )
        assertFalse(
            JarvisAddonUrl.sameAddon(
                "https://v3-cinemeta.strem.io",
                "https://watchhub.strem.io/manifest.json"
            )
        )
    }
}
