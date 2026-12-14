package com.nuvio.tv.jarvis.accounts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountServicesTest {

    @Test
    fun `accounts page lists every requested service in order`() {
        assertEquals(
            listOf(
                "Spotify", "YouTube Music", "YouTube", "TMDB", "IMDb", "ČSFD",
                "Letterboxd", "Simkl", "Real-Debrid", "Premiumize", "Google Drive",
                "Trakt", "Last.fm", "Jellyfin", "Plex", "Nuvio"
            ),
            AccountServices.accounts.map { it.name }
        )
        assertEquals(
            listOf(
                "Webshare.cz", "Kra.sk", "SKTorrent", "Torrent.sk", "Hellspy",
                "Nokturno", "Luna: Absolute Cinema"
            ),
            AccountServices.sources.map { it.name }
        )
    }

    @Test
    fun `every service has an honest note and an official https link`() {
        AccountServices.all.forEach { service ->
            assertTrue(service.name, service.limitNoteSk.isNotBlank())
            assertTrue(service.name, service.connectUrl.startsWith("https://"))
        }
        // No public third-party sign-in: link only, nothing stored.
        listOf("imdb", "csfd").forEach { id ->
            val service = AccountServices.byId(id)!!
            assertEquals(AccountKind.LINK_ONLY, service.kind)
            assertTrue(service.fields.isEmpty())
        }
        // Nokturno/Luna are self-hosted addon servers: manifest URL only,
        // logins live inside them, nothing else is stored here.
        listOf("nokturno", "luna").forEach { id ->
            val service = AccountServices.byId(id)!!
            assertEquals(AccountKind.ADDON_MANIFEST, service.kind)
            assertEquals(listOf("manifest_url"), service.fields.map { it.key })
            assertTrue(service.fields.all { it.secret })
        }
        // YouTube / YouTube Music / Spotify use the real Music sign-ins:
        // no token field is stored for them on this page.
        listOf("youtube", "youtube_music", "spotify").forEach { id ->
            val service = AccountServices.byId(id)!!
            assertEquals(AccountKind.EXISTING, service.kind)
            assertTrue(service.fields.isEmpty())
        }
        assertEquals(
            setOf("youtube", "youtube_music", "spotify"),
            MusicAccounts.serviceIds
        )
        // Only Webshare claims a real in-app login among the sources.
        assertEquals(
            listOf("webshare"),
            AccountServices.sources
                .filter { it.kind == AccountKind.SOURCE_LOGIN }
                .map { it.id }
        )
    }
}
