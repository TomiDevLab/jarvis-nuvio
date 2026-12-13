package com.nuvio.tv.jarvis.sources

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisSourceLabelsTest {

    @Test
    fun `quality and dubbing labels come from the file name`() {
        val labels = JarvisSourceLabels.labelsFor("Film.2024.1080p.WEB-DL.CZ.dabing.mkv")
        assertEquals("1080p", labels.quality)
        assertEquals(1080, labels.qualityValue)
        assertEquals("CZ dabing", labels.dubbing)
        assertEquals("1080p · CZ dabing", labels.display())
    }

    @Test
    fun `slovak dubbing 4k and hdr`() {
        val labels = JarvisSourceLabels.labelsFor("Rozpravka 2160p HDR SK dabing.mp4")
        assertEquals("4K", labels.quality)
        assertEquals("SK dabing", labels.dubbing)
        assertTrue(labels.hdr)
    }

    @Test
    fun `subtitles are not dubbing and nothing is invented`() {
        val labels = JarvisSourceLabels.labelsFor("Movie.720p.CZ.titulky.mkv")
        assertEquals("CZ/SK titulky", labels.subtitles)
        assertNull(labels.dubbing)

        val plain = JarvisSourceLabels.labelsFor("movie.mkv")
        assertNull(plain.quality)
        assertNull(plain.dubbing)
        assertEquals("", plain.display())
        assertFalse(JarvisSourceLabels.isVideoFile("movie.srt"))
        assertTrue(JarvisSourceLabels.isVideoFile("movie.MKV"))
    }

    @Test
    fun `search query for movie and episode`() {
        assertEquals("Film 2024", JarvisSourceLabels.searchQuery("Film", "2024", null, null))
        assertEquals("Serial S01E02", JarvisSourceLabels.searchQuery("Serial", "2024", 1, 2))
        assertTrue(
            JarvisSourceLabels.webSearchUrl("webshare", "Film 2024")
                .startsWith("https://webshare.cz/#/search?what=Film")
        )
        assertTrue(JarvisSourceLabels.webSearchUrl("hellspy", "Film").contains("hellspy.to"))
        assertTrue(
            JarvisSourceLabels.webSearchUrl("sktorrent", "Film 2024")
                .startsWith("https://sktorrent.eu/torrent/browse.php?search=Film")
        )
    }

    @Test
    fun `webshare search xml parses files and entities`() {
        val xml = """
            <response><status>OK</status><total>2</total>
            <file><ident>abc123</ident><name>Film &amp; Co 1080p CZ dabing.mkv</name>
            <size>2147483648</size><type>mkv</type></file>
            <file><ident>def456</ident><name>Film 720p.mp4</name><size>700000000</size></file>
            </response>
        """.trimIndent()
        assertTrue(WebshareXml.isOk(xml))
        val files = WebshareXml.parseSearch(xml)
        assertEquals(2, files.size)
        assertEquals("abc123", files[0].ident)
        assertEquals("Film & Co 1080p CZ dabing.mkv", files[0].name)
        assertEquals(2147483648L, files[0].sizeBytes)
        assertEquals("2.0 GB", JarvisSourceLabels.humanSize(files[0].sizeBytes))
    }

    @Test
    fun `md5crypt matches the generated test vector`() {
        // Generated with a standard crypt implementation for a throwaway
        // test password; never a real credential.
        assertEquals(
            "\$1\$salt1234\$.7mud6zlVsiUrHKq7J2lX/",
            Md5Crypt.crypt("test-password-123", "salt1234")
        )
    }

    @Test
    fun `webshare folder xml parses name and files and searches`() {
        // Shape of the real public /api/folder/ response (Luna folder).
        val xml = """
            <response><status>OK</status><name>Luna - Absolute Cinema 1.10.1</name>
            <total>2</total><size>64505435</size>
            <file><ident>Q2lx4kC9YP</ident><name>luna-1_10_1.apk</name>
            <size>54505435</size><type>apk</type><password>0</password></file>
            <file><ident>vid123</ident><name>Rozprávka 2024 1080p SK dabing.mkv</name>
            <size>10000000</size><type>mkv</type><password>0</password></file>
            </response>
        """.trimIndent()
        val folder = WebshareXml.parseFolder(WebshareFolder.LUNA_IDENT, xml)!!
        assertEquals("Luna - Absolute Cinema 1.10.1", folder.name)
        assertEquals(2, folder.files.size)
        assertEquals(listOf("luna-1_10_1.apk"), folder.search("APK").map { it.name })
        assertEquals(2, folder.search("").size)
        // Only video files matching every title token become streams;
        // app builds in the folder never do.
        assertEquals(
            listOf("Rozprávka 2024 1080p SK dabing.mkv"),
            folder.matchingVideos("Rozpravka").map { it.name }
        )
        assertTrue(folder.matchingVideos("Luna").isEmpty())
        assertNull(WebshareXml.parseFolder("x", "<response><status>ERROR</status></response>"))
    }
}
