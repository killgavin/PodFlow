package com.podflow.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpmlTest {

    @Test
    fun `export then import round trips feed urls`() {
        val feeds = listOf(
            "節目 & 一" to "https://example.com/feed.xml?a=1&b=2",
            "節目二" to "https://example.org/rss",
        )
        val opml = Opml.build(feeds)
        assertTrue(opml.contains("&amp;"))
        assertEquals(feeds.map { it.second }, Opml.parseFeedUrls(opml))
    }

    @Test
    fun `parse ignores outlines without xmlUrl and deduplicates`() {
        val text = """
            <opml><body>
              <outline text="folder">
                <outline text="A" xmlUrl='https://example.com/a.xml'/>
                <outline text="A again" xmlUrl="https://example.com/a.xml"/>
                <outline text="B" htmlUrl="https://example.com/"/>
              </outline>
            </body></opml>
        """.trimIndent()
        assertEquals(listOf("https://example.com/a.xml"), Opml.parseFeedUrls(text))
    }
}
