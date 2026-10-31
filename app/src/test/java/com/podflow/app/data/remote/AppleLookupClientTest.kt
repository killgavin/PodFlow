package com.podflow.app.data.remote

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppleLookupClientTest {

    private fun appleJson(
        collectionId: Any = 123456,
        feedUrl: String? = "https://example.com/feed.xml",
        kind: String = "podcast",
        collectionType: String = "podcast",
        resultCount: Int = 1,
    ): String {
        val feedField = if (feedUrl == null) "" else ""","feedUrl":"$feedUrl""""
        val results = if (resultCount == 0) {
            ""
        } else {
            ""","results":[{"collectionId":$collectionId,"collectionType":"$collectionType","kind":"$kind"$feedField}]"""
        }
        return """{"resultCount":$resultCount$results}"""
    }

    private fun client(
        delays: MutableList<Long> = mutableListOf(),
        handler: suspend (String, Map<String, String>) -> HttpResponse,
    ) = AppleLookupClient(
        http = FakeHttpTransport(handler),
        retryDelay = { delays += it },
    )

    private suspend fun expectKind(expected: PodcastErrorKind, block: suspend () -> Unit) {
        val error = runCatching { block() }.exceptionOrNull()
        assertTrue("expected PodcastException but was $error", error is PodcastException)
        assertEquals(expected, (error as PodcastException).kind)
    }

    @Test
    fun `returns feed url for a podcast`() = runTest {
        val transport = FakeHttpTransport { url, _ -> httpResponse(url, body = appleJson()) }
        val client = AppleLookupClient(transport, retryDelay = {})

        val feedUrl = client.lookupFeedUrl("123456")

        assertEquals("https://example.com/feed.xml", feedUrl)
        assertEquals(1, transport.calls.size)
        assertTrue(transport.calls[0].url.startsWith("https://itunes.apple.com/lookup?id=123456"))
        assertTrue(transport.calls[0].url.contains("entity=podcast"))
    }

    @Test
    fun `empty results map to APPLE_NOT_FOUND`() = runTest {
        val client = client { url, _ -> httpResponse(url, body = appleJson(resultCount = 0)) }
        expectKind(PodcastErrorKind.APPLE_NOT_FOUND) { client.lookupFeedUrl("123456") }
    }

    @Test
    fun `collection id mismatch is rejected`() = runTest {
        val client = client { url, _ ->
            httpResponse(url, body = appleJson(collectionId = 999))
        }
        expectKind(PodcastErrorKind.APPLE_NOT_FOUND) { client.lookupFeedUrl("123456") }
    }

    @Test
    fun `missing feed url maps to APPLE_NO_FEED`() = runTest {
        val client = client { url, _ -> httpResponse(url, body = appleJson(feedUrl = null)) }
        expectKind(PodcastErrorKind.APPLE_NO_FEED) { client.lookupFeedUrl("123456") }
    }

    @Test
    fun `non podcast result is rejected`() = runTest {
        val client = client { url, _ ->
            httpResponse(url, body = appleJson(kind = "song", collectionType = "album"))
        }
        expectKind(PodcastErrorKind.APPLE_INVALID_RESPONSE) { client.lookupFeedUrl("123456") }
    }

    @Test
    fun `rate limit honours retry after and then succeeds`() = runTest {
        var calls = 0
        val delays = mutableListOf<Long>()
        val client = client(delays) { url, _ ->
            calls++
            if (calls == 1) {
                httpResponse(url, code = 429, retryAfterSeconds = 2)
            } else {
                httpResponse(url, body = appleJson())
            }
        }

        val feedUrl = client.lookupFeedUrl("123456")

        assertEquals("https://example.com/feed.xml", feedUrl)
        assertEquals(2, calls)
        assertEquals(listOf(2_000L), delays)
    }

    @Test
    fun `server errors exhaust attempts`() = runTest {
        var calls = 0
        val delays = mutableListOf<Long>()
        val client = client(delays) { url, _ ->
            calls++
            httpResponse(url, code = 503)
        }

        expectKind(PodcastErrorKind.APPLE_UNAVAILABLE) { client.lookupFeedUrl("123456") }

        assertEquals(3, calls)
        assertEquals(2, delays.size)
        assertTrue(delays.all { it <= 5_000L })
    }

    @Test
    fun `malformed json is rejected`() = runTest {
        val client = client { url, _ -> httpResponse(url, body = "{not json") }
        expectKind(PodcastErrorKind.APPLE_INVALID_RESPONSE) { client.lookupFeedUrl("123456") }
    }

    @Test
    fun `oversized response is mapped to an Apple error`() = runTest {
        val client = client { _, _ ->
            throw PodcastException(PodcastErrorKind.TOO_LARGE, "太大")
        }
        expectKind(PodcastErrorKind.APPLE_INVALID_RESPONSE) { client.lookupFeedUrl("123456") }
    }

    @Test
    fun `non http feed url from Apple is rejected`() = runTest {
        val client = client { url, _ ->
            httpResponse(url, body = appleJson(feedUrl = "file:///c:/feed.xml"))
        }
        expectKind(PodcastErrorKind.APPLE_INVALID_RESPONSE) { client.lookupFeedUrl("123456") }
    }
}
