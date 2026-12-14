package com.nuvio.tv.modules.youtube

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeApiParserTest {

    @Test
    fun `search response videos are parsed with channel id`() {
        val json = """
        {"contents":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[
          {"videoRenderer":{
            "videoId":"dQw4w9WgXcQ",
            "title":{"runs":[{"text":"Never Gonna Give You Up"}]},
            "ownerText":{"runs":[{"text":"Rick Astley","navigationEndpoint":
              {"browseEndpoint":{"browseId":"UCuAXFkgswL7iDfCHnd5JJOw"}}}]},
            "thumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"}]},
            "lengthText":{"simpleText":"3:33"},
            "viewCountText":{"simpleText":"1.5B views"},
            "publishedTimeText":{"simpleText":"15 years ago"}
          }},
          {"channelRenderer":{"channelId":"UCxxxxxxxxxxxxxxxxxxxxxx"}}
        ]}}]}}}
        """.trimIndent()
        val videos = YouTubeApi.parseVideos(JsonParser.parseString(json))
        assertEquals(1, videos.size)
        assertEquals("dQw4w9WgXcQ", videos[0].id)
        assertEquals("Never Gonna Give You Up", videos[0].title)
        assertEquals("Rick Astley", videos[0].channel)
        assertEquals("UCuAXFkgswL7iDfCHnd5JJOw", videos[0].channelId)
        assertEquals("3:33", videos[0].durationText)
    }

    @Test
    fun `home lockup items are parsed and duplicates dropped`() {
        val lockup = """
        {"lockupViewModel":{
          "contentId":"aqz-KE-bpKQ","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
          "contentImage":{"thumbnailViewModel":{
            "image":{"sources":[{"url":"https://i.ytimg.com/vi/aqz-KE-bpKQ/hqdefault.jpg"}]},
            "overlays":[{"thumbnailBottomOverlayViewModel":{"badges":[
              {"thumbnailBadgeViewModel":{"text":"9:56"}}]}}]
          }},
          "metadata":{"lockupMetadataViewModel":{
            "title":{"content":"Big Buck Bunny"},
            "metadata":{"contentMetadataViewModel":{"metadataRows":[
              {"metadataParts":[{"text":{"content":"Blender"}}]},
              {"metadataParts":[{"text":{"content":"12M views"}}]}
            ]}}
          }}
        }}
        """.trimIndent()
        val videos = YouTubeApi.parseVideos(JsonParser.parseString("[$lockup,$lockup]"))
        assertEquals(1, videos.size)
        assertEquals("Big Buck Bunny", videos[0].title)
        assertEquals("Blender", videos[0].channel)
        assertEquals("9:56", videos[0].durationText)
    }

    @Test
    fun `rss feed entries are parsed`() {
        val xml = """
        <feed><entry>
          <yt:videoId>aqz-KE-bpKQ</yt:videoId>
          <title>Big Buck Bunny &amp; Friends</title>
          <published>2026-12-01T10:00:00+00:00</published>
          <media:group><media:thumbnail url="https://i.ytimg.com/vi/aqz-KE-bpKQ/hqdefault.jpg"/></media:group>
        </entry></feed>
        """.trimIndent()
        val videos = YouTubeApi.parseRss(xml, "UC123", "Blender")
        assertEquals(1, videos.size)
        assertEquals("Big Buck Bunny & Friends", videos[0].title)
        assertEquals("2026-12-01", videos[0].publishedText)
    }

    @Test
    fun `sponsorblock segments are parsed and sorted`() {
        val segments = YouTubeApi.parseSponsorSegments(
            """[{"segment":[60.0,75.5],"category":"sponsor"},
                {"segment":[5.0,10.0],"category":"intro"}]"""
        )
        assertEquals(2, segments.size)
        assertEquals("intro", segments[0].category)
        assertTrue(segments[1].endSec > segments[1].startSec)
        assertTrue(YouTubeApi.parseSponsorSegments("not json").isEmpty())
    }

    @Test
    fun `dearrow branding and votes are parsed`() {
        val branding = YouTubeApi.parseDeArrow(
            """{"titles":[{"title":"Calm title","original":false}],
                "thumbnails":[{"timestamp":12.5,"original":false}]}""",
            "dQw4w9WgXcQ"
        )
        assertEquals("Calm title", branding.title)
        assertTrue(branding.thumbnailUrl.contains("videoID=dQw4w9WgXcQ"))
        assertEquals("", YouTubeApi.parseDeArrow("not json", "x").title)
        val votes = YouTubeApi.parseVotes("""{"likes":123,"dislikes":4}""")
        assertEquals(123L, votes?.likes)
        assertEquals(4L, votes?.dislikes)
    }

    @Test
    fun `detail response category is parsed from microformat`() {
        val json = """
        {"microformat":{"playerMicroformatRenderer":{"category":"Music"}},
         "contents":[]}
        """.trimIndent()
        val detail = YouTubeApi.parseDetail(JsonParser.parseString(json), "dQw4w9WgXcQ")
        assertEquals("Music", detail.category)
        val noCategory = YouTubeApi.parseDetail(JsonParser.parseString("{}"), "x")
        assertEquals("", noCategory.category)
    }

    @Test
    fun `comments with replies token are parsed`() {
        val json = """
        {"onResponseReceivedEndpoints":[{"appendContinuationItemsAction":{"continuationItems":[
          {"commentThreadRenderer":{
            "comment":{"commentRenderer":{
              "commentId":"Ugw123",
              "authorText":{"simpleText":"@fan"},
              "contentText":{"runs":[{"text":"Great "},{"text":"video"}]},
              "voteCount":{"simpleText":"1.2K"},
              "publishedTimeText":{"runs":[{"text":"2 days ago"}]},
              "authorThumbnail":{"thumbnails":[{"url":"https://example.com/a.jpg"}]}
            }},
            "replies":{"commentRepliesRenderer":{
              "viewReplies":{"buttonRenderer":{"text":{"runs":[{"text":"3 replies"}]}}},
              "contents":[{"continuationItemRenderer":{"continuationEndpoint":
                {"continuationCommand":{"token":"REPLIES_TOKEN"}}}}]
            }}
          }}
        ]}}]}
        """.trimIndent()
        val comments = YouTubeApi.parseComments(JsonParser.parseString(json))
        assertEquals(1, comments.size)
        assertEquals("@fan", comments[0].author)
        assertEquals("Great video", comments[0].text)
        assertEquals("1.2K", comments[0].likesText)
        assertEquals(3, comments[0].replyCount)
        assertEquals("REPLIES_TOKEN", comments[0].repliesToken)
        assertTrue(YouTubeApi.parseComments(JsonParser.parseString("{}")).isEmpty())
    }

    @Test
    fun `description chapters need at least two timestamps`() {
        val chapters = YouTubeApi.parseDescriptionChapters(
            "Intro text\n0:00 Start\n1:30 Middle part\n1:02:03 End"
        )
        assertEquals(3, chapters.size)
        assertEquals(0L, chapters[0].startSec)
        assertEquals(90L, chapters[1].startSec)
        assertEquals(3723L, chapters[2].startSec)
        assertTrue(YouTubeApi.parseDescriptionChapters("see 1:30 here").isEmpty())
    }

    @Test
    fun `detail carries comments token and chapters`() {
        val json = """
        {"contents":[
          {"itemSectionRenderer":{"targetId":"comments-section","contents":[
            {"continuationItemRenderer":{"continuationEndpoint":
              {"continuationCommand":{"token":"COMMENTS_TOKEN"}}}}
          ]}},
          {"chapterRenderer":{"title":{"simpleText":"Intro"},"timeRangeStartMillis":0}},
          {"chapterRenderer":{"title":{"simpleText":"Main"},"timeRangeStartMillis":60000}}
        ]}
        """.trimIndent()
        val detail = YouTubeApi.parseDetail(JsonParser.parseString(json), "dQw4w9WgXcQ")
        assertEquals("COMMENTS_TOKEN", detail.commentsToken)
        assertEquals(2, detail.chapters.size)
        assertEquals(60L, detail.chapters[1].startSec)
    }
}
