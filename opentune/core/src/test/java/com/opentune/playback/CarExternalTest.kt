package com.opentune.playback

import android.app.Application
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Test data only: invented titles/URLs, no real account content. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CarExternalTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val car = CarLibrary(context)

    private class FakeProvider : CarExternalProvider {
        override suspend fun children(parentId: String): List<CarEntry>? = when (parentId) {
            CarLibrary.YOUTUBE -> listOf(
                CarEntry("car:yt:history", "História", browsable = true),
                CarEntry("car:yt:video:testvideo01", "Testovacie video", "Testovací kanál"),
            )
            CarLibrary.FILMS -> listOf(
                CarEntry("car:film:item:test", "Testovací film", "Pokračovať v pozeraní"),
            )
            else -> null
        }

        override suspend fun search(query: String, kind: CarVoiceKind): List<CarEntry> = when (kind) {
            CarVoiceKind.YOUTUBE -> listOf(CarEntry("car:yt:video:testvideo01", "Testovacie video $query"))
            CarVoiceKind.FILM -> listOf(CarEntry("car:film:item:test", "Testovací film $query"))
            CarVoiceKind.MUSIC -> emptyList()
        }

        override suspend fun voice(query: String, kind: CarVoiceKind): CarEntry? =
            search(query, kind).firstOrNull()

        override suspend fun resolve(entryId: String): CarResolved? = when {
            entryId.startsWith("car:yt:") -> CarResolved(
                listOf(
                    CarCandidate("https://example.invalid/audio.m4a"),
                    CarCandidate("https://example.invalid/video.mp4"),
                ),
            )
            entryId.startsWith("car:film:") -> CarResolved(
                listOf(
                    CarCandidate(
                        "https://example.invalid/film.mkv",
                        headers = mapOf("Referer" to "https://example.invalid/"),
                    ),
                    CarCandidate("https://example.invalid/film2.mkv"),
                ),
                startPositionMs = 42_000L,
            )
            else -> null
        }
    }

    @Before
    fun register() = CarExternalProviders.register(FakeProvider())

    @After
    fun unregister() = CarExternalProviders.register(null)

    @Test
    fun rootAddsYouTubeAndFilmsWhenProviderRegistered() = runBlocking {
        val tabs = car.children(CarLibrary.ROOT, null)
        assertEquals(
            listOf(
                CarLibrary.HOME, CarLibrary.RECENT, CarLibrary.LIBRARY,
                CarLibrary.YOUTUBE, CarLibrary.FILMS,
            ),
            tabs.map { it.mediaId },
        )
        assertTrue(tabs.last().mediaMetadata.title.toString().contains("len zvuk"))
    }

    @Test
    fun externalFoldersBrowseAndPlayAudioCandidates() = runBlocking {
        val yt = car.children(CarLibrary.YOUTUBE, null)
        assertEquals(listOf("car:yt:history", "car:yt:video:testvideo01"), yt.map { it.mediaId })
        assertTrue(yt[0].mediaMetadata.isBrowsable == true)
        assertTrue(yt[1].mediaMetadata.isPlayable == true)

        val queue = car.resolve(listOf(yt[1]), 0, 0L)
        assertEquals(1, queue.mediaItems.size)
        assertEquals("https://example.invalid/audio.m4a", queue.mediaItems[0].localConfiguration?.uri.toString())

        // Failover: next candidate, then exhausted.
        val next = car.failoverItem(queue.mediaItems[0])
        assertEquals("https://example.invalid/video.mp4", next?.localConfiguration?.uri.toString())
        assertNull(car.failoverItem(next!!))
    }

    @Test
    fun filmResolveKeepsResumePositionAndHeaders() = runBlocking {
        val films = car.children(CarLibrary.FILMS, null)
        val queue = car.resolve(listOf(films[0]), 0, 0L)
        assertEquals(42_000L, queue.startPositionMs)
        assertEquals(
            mapOf("Referer" to "https://example.invalid/"),
            CarStreamHeaders.headersFor("https://example.invalid/film.mkv"),
        )
    }

    @Test
    fun keywordSearchRoutesToProviderOnly() = runBlocking {
        // ControllerInfo is only used for artwork grants; null-safe path is
        // covered via children/resolve. Search needs a browser, so route
        // through voice (same parser) here and search parsing below.
        val spoken = MediaItem.Builder()
            .setRequestMetadata(
                MediaItem.RequestMetadata.Builder().setSearchQuery("pusti film testovaci").build(),
            )
            .build()
        val queue = car.resolve(listOf(spoken), 0, 0L)
        assertEquals("car:film:item:test", queue.mediaItems.single().mediaId)
        assertEquals(42_000L, queue.startPositionMs)
    }

    @Test
    fun voiceYouTubeRoutesToProvider() = runBlocking {
        val spoken = MediaItem.Builder()
            .setRequestMetadata(
                MediaItem.RequestMetadata.Builder()
                    .setSearchQuery("zahraj testovacie video na YouTube").build(),
            )
            .build()
        val queue = car.resolve(listOf(spoken), 0, 0L)
        assertEquals("car:yt:video:testvideo01", queue.mediaItems.single().mediaId)
    }

    @Test
    fun voiceKeywordParsing() {
        assertEquals(
            CarVoiceQuery.Parsed(CarVoiceKind.FILM, "testovaci"),
            CarVoiceQuery.parse("pusti film testovaci"),
        )
        assertEquals(CarVoiceKind.FILM, CarVoiceQuery.parse("prehraj seriál Testovací").kind)
        assertEquals(
            CarVoiceQuery.Parsed(CarVoiceKind.YOUTUBE, "testovacie video"),
            CarVoiceQuery.parse("zahraj testovacie video na YouTube"),
        )
        assertEquals(
            CarVoiceQuery.Parsed(CarVoiceKind.YOUTUBE, "some clip"),
            CarVoiceQuery.parse("play some clip on youtube"),
        )
        assertEquals(
            CarVoiceQuery.Parsed(CarVoiceKind.MUSIC, "testovacia"),
            CarVoiceQuery.parse("pusti testovacia pesnicka"),
        )
        assertEquals(
            CarVoiceQuery.Parsed(CarVoiceKind.MUSIC, ""),
            CarVoiceQuery.parse(""),
        )
        assertEquals(
            CarVoiceQuery.Parsed(CarVoiceKind.FILM, ""),
            CarVoiceQuery.parse("film"),
        )
    }

    @Test
    fun carGateLogic() {
        assertFalse(CarGateLogic.audioOnly(false, false, false, false))
        assertTrue(CarGateLogic.audioOnly(true, false, false, false))
        assertTrue(CarGateLogic.audioOnly(false, true, false, false))
        assertTrue(CarGateLogic.audioOnly(false, false, true, false))
        assertTrue(CarGateLogic.audioOnly(false, false, false, true))
    }

    @Test
    fun externalIds() {
        assertTrue(CarExternalProviders.isExternalId("car:yt:video:x"))
        assertTrue(CarExternalProviders.isExternalId("car:film:item:x"))
        assertFalse(CarExternalProviders.isExternalId("aaaaaaaaaa1"))
    }
}
