package com.podflow.app.data.remote

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Exercises the real production transport. All cases fail before any socket is opened, so these
 * tests are deterministic and never touch the network.
 */
class SafeHttpClientTest {

    private val client = SafeHttpClient(OkHttpClient())

    @Test
    fun `rejects plain http`() = runBlocking {
        val error = runCatching { client.get("http://example.com/feed.xml") }
            .exceptionOrNull() as PodcastException
        assertEquals(PodcastErrorKind.HTTP_NOT_SUPPORTED, error.kind)
    }

    @Test
    fun `304 without location is not treated as redirect`() = runBlocking {
        // Real SafeHttpClient over an OkHttp interceptor: no socket, but the production
        // status-code handling runs (the old fake-transport tests never exercised it).
        val okHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(304)
                    .message("Not Modified")
                    .header("ETag", "\"abc\"")
                    .body("".toResponseBody(null))
                    .build()
            }
            .build()
        val response = SafeHttpClient(okHttp).get("https://example.com/feed.xml")
        assertEquals(304, response.code)
        assertEquals(null, response.body)
        assertEquals("\"abc\"", response.etag)
    }

    @Test
    fun `rejects loopback and private addresses`() = runBlocking {
        listOf(
            "https://127.0.0.1/feed.xml",
            "https://10.1.2.3/feed.xml",
            "https://localhost/feed.xml",
        ).forEach { url ->
            val error = runCatching { client.get(url) }.exceptionOrNull()
            assertTrue("expected PodcastException for $url", error is PodcastException)
            assertTrue(
                "expected unsafe url for $url but was ${(error as PodcastException).kind}",
                error.kind == PodcastErrorKind.UNSAFE_URL || error.kind == PodcastErrorKind.INVALID_URL,
            )
        }
    }
}
