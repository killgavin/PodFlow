package com.podflow.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedUrlTest {

    @Test
    fun `normalizes scheme host and default port`() {
        assertEquals(
            "https://example.com/feed.xml",
            FeedUrl.canonicalize("HTTPS://Example.COM:443/feed.xml"),
        )
        assertEquals(
            "http://example.com/feed.xml",
            FeedUrl.canonicalize("http://example.com:80/feed.xml"),
        )
    }

    @Test
    fun `keeps path casing query and trailing slash`() {
        assertEquals(
            "https://example.com/Feed/Index.xml?lang=zh&x=1",
            FeedUrl.canonicalize("https://example.com/Feed/Index.xml?lang=zh&x=1#fragment"),
        )
        assertEquals("https://example.com/", FeedUrl.canonicalize("https://example.com"))
    }

    @Test
    fun `rejects non http schemes userinfo and missing host`() {
        assertNull(FeedUrl.canonicalize("ftp://example.com/feed.xml"))
        assertNull(FeedUrl.canonicalize("https://user:pass@example.com/feed.xml"))
        assertNull(FeedUrl.canonicalize("https:///feed.xml"))
        assertNull(FeedUrl.canonicalize("not a url"))
    }

    @Test
    fun `upgrades http to https without touching the rest`() {
        assertEquals(
            "https://example.com/Feed.xml?x=1",
            FeedUrl.upgradeHttps("HTTP://example.com/Feed.xml?x=1"),
        )
        assertEquals(
            "HTTPS://example.com/feed.xml",
            FeedUrl.upgradeHttps("  HTTPS://example.com/feed.xml  "),
        )
    }

    @Test
    fun `detects http scheme`() {
        assertTrue(FeedUrl.isHttpScheme("http://example.com"))
        assertTrue(FeedUrl.isHttpScheme("https://example.com"))
        assertTrue(!FeedUrl.isHttpScheme("mailto:a@example.com"))
    }
}
