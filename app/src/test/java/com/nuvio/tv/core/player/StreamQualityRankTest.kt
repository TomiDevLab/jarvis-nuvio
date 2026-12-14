package com.nuvio.tv.core.player

import com.nuvio.tv.core.debrid.DirectDebridStreamFilter
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamAutoPlaySource
import com.nuvio.tv.domain.model.DebridStreamLanguage
import com.nuvio.tv.domain.model.DebridStreamPreferences
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import org.junit.Assert.assertEquals
import org.junit.Test

class StreamQualityRankTest {

    @Test
    fun releaseGroupSkipsSourceWords() {
        assertEquals("FLUX", DirectDebridStreamFilter.releaseGroupFromText("Movie.2024.2160p.WEB-DL.DDP5.1.HEVC-FLUX.mkv"))
        assertEquals("", DirectDebridStreamFilter.releaseGroupFromText("Movie 2024 1080p WEB-DL"))
        assertEquals("D-Z0N3", DirectDebridStreamFilter.releaseGroupFromText("Movie.2010.1080p.BluRay.DTS.x264-D-Z0N3"))
    }

    @Test
    fun bestQualityPicksHigherResolutionThenTrustedGroup() {
        val cam = stream("Movie.2024.2160p.CAM.x264-NoGroup.mkv")
        val web1080 = stream("Movie.2024.1080p.WEB-DL.DDP5.1.H.264-FLUX.mkv")
        val uhdUnknown = stream("Movie.2024.2160p.WEB-DL.DDP5.1.HEVC-RANDOM.mkv")
        val uhdTrusted = stream("Movie.2024.2160p.WEB-DL.DDP5.1.HEVC-FLUX.mkv")
        val ranked = StreamQualityRank.rank(listOf(cam, web1080, uhdUnknown, uhdTrusted))
        // CAM is left out by the recommended rules; 4K before 1080p; FLUX (trusted) before an unknown group.
        assertEquals(listOf(uhdTrusted, uhdUnknown, web1080), ranked)
    }

    @Test
    fun lowQualityGroupsGoLast() {
        val yts = stream("Movie.2024.2160p.WEB-DL.x265-YTS.mkv")
        val other = stream("Movie.2024.1080p.WEB-DL.x264-RANDOM.mkv")
        assertEquals(listOf(other, yts), StreamQualityRank.rank(listOf(yts, other)))
        assertEquals(listOf(yts, other), StreamQualityRank.rank(listOf(yts, other), lowQuality = LowQualityGroups.NORMAL))
        assertEquals(listOf(other), StreamQualityRank.rank(listOf(yts, other), lowQuality = LowQualityGroups.HIDE))
    }

    @Test
    fun nothingLeftFallsBackToEverything() {
        val cam = stream("Movie.2024.CAM.x264.mkv")
        assertEquals(listOf(cam), StreamQualityRank.rank(listOf(cam, cam.copy(url = "https://b"))).take(1))
    }

    @Test
    fun autoPlayBestQualityMode() {
        val low = stream("Movie.2024.720p.WEB-DL.x264-RANDOM.mkv")
        val high = stream("Movie.2024.2160p.BluRay.REMUX.HEVC.TrueHD.7.1.Atmos-FraMeSToR.mkv")
        val picked = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(low, high),
            mode = StreamAutoPlayMode.QUALITY_RANK,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("Addon"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )
        assertEquals(high, picked)
    }

    @Test
    fun preferredLanguagesFollowTheAppLanguage() {
        assertEquals(
            listOf(DebridStreamLanguage.SK, DebridStreamLanguage.CS),
            QualityRules.preferredLanguagesForAppLanguage("sk")
        )
        assertEquals(
            listOf(DebridStreamLanguage.SK, DebridStreamLanguage.CS),
            QualityRules.preferredLanguagesForAppLanguage("sk-SK")
        )
        assertEquals(
            listOf(DebridStreamLanguage.CS, DebridStreamLanguage.SK),
            QualityRules.preferredLanguagesForAppLanguage("cs-CZ")
        )
        assertEquals(
            listOf(DebridStreamLanguage.DE),
            QualityRules.preferredLanguagesForAppLanguage("de")
        )
        // Unknown or unset keeps the CZ/SK pair this fork is built for.
        assertEquals(
            listOf(DebridStreamLanguage.SK, DebridStreamLanguage.CS),
            QualityRules.preferredLanguagesForAppLanguage(null)
        )
        assertEquals(
            listOf(DebridStreamLanguage.SK, DebridStreamLanguage.CS),
            QualityRules.preferredLanguagesForAppLanguage("")
        )
    }

    @Test
    fun czSkAudioBeatsHigherResolutionOtherLanguage() {
        val en4k = stream("Movie.2024.2160p.WEB-DL.ENG.DDP5.1.HEVC-FLUX.mkv")
        val cz1080 = stream("Movie.2024.1080p.WEB-DL.CZ.dabing.DDP5.1.H.264-FLUX.mkv")
        val sk720 = stream("Movie.2024.720p.WEB-DL.SK.dabing.AAC.H.264-FLUX.mkv")
        // Slovak app: Slovak first, then Czech, then other languages, whatever the resolution.
        assertEquals(
            listOf(sk720, cz1080, en4k),
            StreamQualityRank.rank(listOf(en4k, cz1080, sk720), rulesForAppLanguage("sk"))
        )
        // Czech app: the same pair, the other way round.
        assertEquals(
            listOf(cz1080, sk720, en4k),
            StreamQualityRank.rank(listOf(en4k, cz1080, sk720), rulesForAppLanguage("cs"))
        )
    }

    @Test
    fun bestQualityDecidesInsideOneLanguage() {
        val cz720 = stream("Movie.2024.720p.WEB-DL.CZ.dabing.AAC.H.264-FLUX.mkv")
        val cz1080Sdr = stream("Movie.2024.1080p.WEB-DL.CZ.dabing.DDP5.1.H.264-FLUX.mkv")
        val cz1080Hdr = stream("Movie.2024.1080p.WEB-DL.CZ.dabing.HDR.DDP5.1.HEVC-FLUX.mkv")
        val cz4kSmall = stream(
            "Movie.2024.2160p.WEB-DL.CZ.dabing.HDR.DDP5.1.HEVC-FLUX.mkv",
            videoSize = 8_000_000_000L
        )
        val cz4kBig = stream(
            "Movie.2024.2160p.WEB-DL.CZ.dabing.HDR.DDP5.1.HEVC-FLUX.mkv",
            videoSize = 24_000_000_000L
        )
        // Resolution first, then HDR over SDR, then the bigger file (the bitrate proxy).
        assertEquals(
            listOf(cz4kBig, cz4kSmall, cz1080Hdr, cz1080Sdr, cz720),
            StreamQualityRank.rank(
                listOf(cz720, cz1080Sdr, cz4kSmall, cz1080Hdr, cz4kBig),
                rulesForAppLanguage("sk")
            )
        )
    }

    @Test
    fun languageAndQualityAreReadFromTheDeclaredFileName() {
        // An addon whose title is only a label: the release words live in behaviorHints.filename.
        val labelled = stream(
            "Movie.2024.2160p.WEB-DL.SK.dabing.HDR.HEVC-FLUX.mkv",
            title = "Addon 4K"
        )
        val en4k = stream("Movie.2024.2160p.WEB-DL.ENG.DDP5.1.HEVC-FLUX.mkv")
        assertEquals(
            listOf(labelled, en4k),
            StreamQualityRank.rank(listOf(en4k, labelled), rulesForAppLanguage("sk"))
        )
    }

    @Test
    fun czechSubtitlesAreNotCzechAudio() {
        val enWithCzSubs = stream("Movie.2024.2160p.WEB-DL.ENG.CZ.titulky.DDP5.1.HEVC-FLUX.mkv")
        val czDub1080 = stream("Movie.2024.1080p.WEB-DL.český.dabing.DDP5.1.H.264-FLUX.mkv")
        val skDub720 = stream("Movie.2024.720p.WEB-DL.slovenský.dabing.AAC.H.264-FLUX.mkv")
        // Only the dabing streams count as CZ/SK audio, diacritics included.
        assertEquals(
            listOf(skDub720, czDub1080, enWithCzSubs),
            StreamQualityRank.rank(listOf(enWithCzSubs, czDub1080, skDub720), rulesForAppLanguage("sk"))
        )
    }

    private fun rulesForAppLanguage(tag: String): DebridStreamPreferences =
        QualityRules.DEFAULT.copy(
            preferredLanguages = QualityRules.preferredLanguagesForAppLanguage(tag)
        )

    private var n = 0

    private fun stream(
        filename: String,
        title: String = filename,
        videoSize: Long? = null
    ): Stream = Stream(
        name = "Addon",
        title = title,
        description = null,
        url = "https://example.com/${n++}",
        ytId = null,
        infoHash = null,
        fileIdx = null,
        externalUrl = null,
        behaviorHints = StreamBehaviorHints(
            notWebReady = null,
            bingeGroup = null,
            countryWhitelist = null,
            proxyHeaders = null,
            videoSize = videoSize,
            filename = filename
        ),
        addonName = "Addon",
        addonLogo = null
    )
}
