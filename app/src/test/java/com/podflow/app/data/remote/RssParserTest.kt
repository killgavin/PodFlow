package com.podflow.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser

class RssParserTest {

    private val parser = RssParser(parserProvider = { KXmlParser() })

    @Test
    fun `parses channel metadata and audio items`() {
        val feed = parser.parse(
            TestFeeds.rss(
                TestFeeds.item(title = "第一集", guid = "ep-1") +
                    TestFeeds.item(
                        title = "第二集",
                        guid = "ep-2",
                        audioUrl = "https://cdn.example.com/audio/ep2.m4a",
                        duration = "01:02:03",
                    ),
            ),
        )

        assertEquals("測試節目", feed.title)
        assertEquals("測試作者", feed.author)
        assertEquals("節目說明", feed.description)
        assertEquals("https://example.com/cover.jpg", feed.imageUrl)
        assertEquals(2, feed.episodes.size)
        assertEquals(0, feed.skippedItemCount)

        val first = feed.episodes[0]
        assertEquals("第一集", first.title)
        assertEquals("ep-1", first.guid)
        assertEquals("https://cdn.example.com/audio/episode.mp3", first.audioUrl)
        assertEquals(1_800_000L, first.durationMs)
        assertNotNull(first.publishedAt)
        assertEquals(1_704_103_200_000L, first.publishedAt)

        assertEquals(3_723_000L, feed.episodes[1].durationMs)
    }

    @Test
    fun `rejects DTD and entity declarations`() {
        val xml = """
            <?xml version="1.0"?>
            <!DOCTYPE rss [<!ENTITY xxe SYSTEM "file:///c:/windows/win.ini">]>
            <rss version="2.0"><channel><title>X</title><item><title>&xxe;</title></item></channel></rss>
        """.trimIndent()
        val error = assertThrows(FeedParseException::class.java) { parser.parse(xml) }
        assertEquals(FeedParseReason.DTD_NOT_ALLOWED, error.reason)
    }

    @Test
    fun `rejects non RSS documents`() {
        val error = assertThrows(FeedParseException::class.java) {
            parser.parse("<html><body>not a feed</body></html>")
        }
        assertEquals(FeedParseReason.NOT_RSS, error.reason)
    }

    @Test
    fun `rejects malformed XML`() {
        val error = assertThrows(FeedParseException::class.java) {
            parser.parse("<rss version=\"2.0\"><channel><title>X</title>")
        }
        assertEquals(FeedParseReason.MALFORMED_XML, error.reason)
    }

    @Test
    fun `rejects too many items`() {
        val limited = RssParser(parserProvider = { KXmlParser() }, maxItems = 2)
        val items = (1..3).joinToString("") { index ->
            TestFeeds.item(
                title = "第 $index 集",
                guid = "ep-$index",
                audioUrl = "https://cdn.example.com/$index.mp3",
            )
        }
        val error = assertThrows(FeedParseException::class.java) { limited.parse(TestFeeds.rss(items)) }
        assertEquals(FeedParseReason.TOO_MANY_ITEMS, error.reason)
    }

    @Test
    fun `rejects oversized documents`() {        val parserWithTinyLimit = RssParser(parserProvider = { KXmlParser() }, maxBytes = 100)
        val error = assertThrows(FeedParseException::class.java) {
            parserWithTinyLimit.parse(TestFeeds.rss(TestFeeds.item("一", guid = "a")))
        }
        assertEquals(FeedParseReason.TOO_LARGE, error.reason)
    }

    @Test
    fun `rejects feed without channel title`() {
        val xml = "<rss version=\"2.0\"><channel><description>d</description></channel></rss>"
        val error = assertThrows(FeedParseException::class.java) { parser.parse(xml) }
        assertEquals(FeedParseReason.EMPTY_TITLE, error.reason)
    }

    @Test
    fun `skips items without audio enclosure`() {
        val video = TestFeeds.item(title = "影片", guid = "v1", enclosureType = "video/mp4")
        val noEnclosure = "<item><title>無附件</title><guid>n1</guid></item>"
        val feed = parser.parse(TestFeeds.rss(video + noEnclosure + TestFeeds.item("音檔", guid = "a1")))

        assertEquals(1, feed.episodes.size)
        assertEquals("音檔", feed.episodes[0].title)
        assertEquals(2, feed.skippedItemCount)
    }

    @Test
    fun `duplicate guids fall back to a stable secondary key`() {
        val itemA = TestFeeds.item("一", guid = "same", audioUrl = "https://cdn.example.com/a.mp3")
        val itemB = TestFeeds.item("二", guid = "same", audioUrl = "https://cdn.example.com/b.mp3")
        val feed = parser.parse(TestFeeds.rss(itemA + itemB))
        // Same items, reversed order (as a later refresh might return them).
        val reversed = parser.parse(TestFeeds.rss(itemB + itemA))

        assertEquals(2, feed.episodes.size)
        // Neither duplicate gets the plain GUID key, so keys follow the episode, not the order.
        assertTrue(feed.episodes.all { it.identityKey.startsWith("e:") })
        assertTrue(feed.episodes[0].identityKey != feed.episodes[1].identityKey)
        val keyByTitle = feed.episodes.associate { it.title to it.identityKey }
        reversed.episodes.forEach { episode ->
            assertEquals(keyByTitle[episode.title], episode.identityKey)
        }
    }

    @Test
    fun `first usable audio enclosure wins over earlier non audio enclosures`() {
        val item = """
            <item><title>一</title><guid>g1</guid>
            <enclosure url="https://cdn.example.com/cover.jpg" type="image/jpeg"/>
            <enclosure url="https://cdn.example.com/ep.mp3" type="application/octet-stream"/>
            </item>
        """.trimIndent()
        val feed = parser.parse(TestFeeds.rss(item))

        assertEquals(1, feed.episodes.size)
        assertEquals("https://cdn.example.com/ep.mp3", feed.episodes[0].audioUrl)
        assertEquals(0, feed.skippedItemCount)
    }

    @Test
    fun `exact duplicate item is skipped`() {
        val item = TestFeeds.item("一", guid = "same", audioUrl = "https://cdn.example.com/a.mp3")
        val feed = parser.parse(TestFeeds.rss(item + item))

        assertEquals(1, feed.episodes.size)
        assertEquals(1, feed.skippedItemCount)
    }

    @Test
    fun `missing guid uses fallback key`() {
        val feed = parser.parse(TestFeeds.rss(TestFeeds.item("一", guid = null)))
        assertEquals(1, feed.episodes.size)
        assertNull(feed.episodes[0].guid)
        assertTrue(feed.episodes[0].identityKey.startsWith("e:"))
    }
}
