package com.podflow.app.data.remote

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser

class FeedFetcherTest {

    private val parser = RssParser(parserProvider = { KXmlParser() })
    private val feedXml = TestFeeds.rss(TestFeeds.item("第一集", guid = "ep-1"))

    @Test
    fun `parses a successful response and keeps http metadata`() = runTest {
        val transport = FakeHttpTransport { url, _ ->
            httpResponse(
                url,
                body = feedXml,
                etag = "\"abc\"",
                lastModified = "Tue, 02 Jan 2024 00:00:00 GMT",
            )
        }
        val result = FeedFetcher(transport, parser).fetch("https://example.com/feed.xml")

        assertTrue(result is FeedFetchResult.Success)
        result as FeedFetchResult.Success
        assertEquals("測試節目", result.feed.title)
        assertEquals(1, result.feed.episodes.size)
        assertEquals("\"abc\"", result.etag)
        assertEquals("Tue, 02 Jan 2024 00:00:00 GMT", result.lastModified)
    }

    @Test
    fun `sends conditional headers`() = runTest {
        val transport = FakeHttpTransport { url, _ -> httpResponse(url, body = feedXml) }
        FeedFetcher(transport, parser).fetch(
            feedUrl = "https://example.com/feed.xml",
            etag = "\"abc\"",
            lastModified = "Tue, 02 Jan 2024 00:00:00 GMT",
        )

        val headers = transport.calls.single().headers
        assertEquals("\"abc\"", headers["If-None-Match"])
        assertEquals("Tue, 02 Jan 2024 00:00:00 GMT", headers["If-Modified-Since"])
    }

    @Test
    fun `304 maps to NotModified`() = runTest {
        val transport = FakeHttpTransport { url, _ -> httpResponse(url, code = 304) }
        val result = FeedFetcher(transport, parser).fetch("https://example.com/feed.xml")
        assertTrue(result is FeedFetchResult.NotModified)
    }

    @Test
    fun `http error keeps the status code`() = runTest {
        val transport = FakeHttpTransport { url, _ -> httpResponse(url, code = 404) }
        val error = runCatching {
            FeedFetcher(transport, parser).fetch("https://example.com/feed.xml")
        }.exceptionOrNull() as PodcastException

        assertEquals(PodcastErrorKind.HTTP_ERROR, error.kind)
        assertEquals(404, error.httpCode)
    }

    @Test
    fun `empty body is an invalid feed`() = runTest {
        val transport = FakeHttpTransport { url, _ -> httpResponse(url, body = null) }
        val error = runCatching {
            FeedFetcher(transport, parser).fetch("https://example.com/feed.xml")
        }.exceptionOrNull() as PodcastException

        assertEquals(PodcastErrorKind.INVALID_FEED, error.kind)
    }

    @Test
    fun `malformed feed is an invalid feed`() = runTest {
        val transport = FakeHttpTransport { url, _ -> httpResponse(url, body = "<html/>") }
        val error = runCatching {
            FeedFetcher(transport, parser).fetch("https://example.com/feed.xml")
        }.exceptionOrNull() as PodcastException

        assertEquals(PodcastErrorKind.INVALID_FEED, error.kind)
    }

    @Test
    fun `http feed url is upgraded to https`() = runTest {
        val transport = FakeHttpTransport { url, _ -> httpResponse(url, body = feedXml) }
        FeedFetcher(transport, parser).fetch("http://example.com/feed.xml")

        assertEquals("https://example.com/feed.xml", transport.calls.single().url)
    }

    @Test
    fun `http only source reports an explicit unsupported error`() = runTest {
        val transport = FakeHttpTransport { _, _ ->
            throw PodcastException(PodcastErrorKind.HTTP_NOT_SUPPORTED, "只允許 HTTPS")
        }
        val error = runCatching {
            FeedFetcher(transport, parser).fetch("http://example.com/feed.xml")
        }.exceptionOrNull() as PodcastException

        assertEquals(PodcastErrorKind.HTTP_NOT_SUPPORTED, error.kind)
        assertTrue(error.message.contains("HTTPS"))
    }

    @Test
    fun `http input failure keeps the real cause`() = runTest {
        val transport = FakeHttpTransport { _, _ ->
            throw PodcastException(PodcastErrorKind.TIMEOUT, "連線逾時")
        }
        val error = runCatching {
            FeedFetcher(transport, parser).fetch("http://example.com/feed.xml")
        }.exceptionOrNull() as PodcastException

        assertEquals(PodcastErrorKind.TIMEOUT, error.kind)
    }

    @Test
    fun `https error is not rewritten as http unsupported`() = runTest {
        val transport = FakeHttpTransport { _, _ ->
            throw PodcastException(PodcastErrorKind.NETWORK, "網路錯誤")
        }
        val error = runCatching {
            FeedFetcher(transport, parser).fetch("https://example.com/feed.xml")
        }.exceptionOrNull() as PodcastException

        assertEquals(PodcastErrorKind.NETWORK, error.kind)
        assertNull(error.httpCode)
    }
}
