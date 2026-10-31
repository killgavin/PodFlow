package com.podflow.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlSafetyTest {

    @Test
    fun `accepts public https urls`() {
        assertTrue(UrlSafety.check("https://example.com/feed.xml").ok)
        assertTrue(UrlSafety.check("http://example.com/feed.xml").ok)
        assertTrue(UrlSafety.check("https://feeds.simplecast.com/abc123").ok)
    }

    @Test
    fun `rejects non http schemes`() {
        val result = UrlSafety.check("file:///etc/passwd")
        assertFalse(result.ok)
        assertEquals(PodcastErrorKind.INVALID_URL, result.kind)
    }

    @Test
    fun `rejects userinfo`() {
        val result = UrlSafety.check("https://user:pass@example.com/feed.xml")
        assertFalse(result.ok)
        assertEquals(PodcastErrorKind.UNSAFE_URL, result.kind)
    }

    @Test
    fun `rejects localhost and internal hostnames`() {
        listOf(
            "https://localhost/feed.xml",
            "https://app.localhost/feed.xml",
            "https://printer.local/feed.xml",
            "https://metadata.google.internal/computeMetadata/v1/",
        ).forEach { url ->
            val result = UrlSafety.check(url)
            assertFalse("expected unsafe: $url", result.ok)
            assertEquals(PodcastErrorKind.UNSAFE_URL, result.kind)
        }
    }

    @Test
    fun `rejects private and loopback ip literals`() {
        listOf(
            "https://127.0.0.1/feed.xml",
            "https://10.0.0.5/feed.xml",
            "https://192.168.1.10/feed.xml",
            "https://172.20.1.1/feed.xml",
            "https://169.254.169.254/latest/meta-data/",
            "https://[::1]/feed.xml",
        ).forEach { url ->
            val result = UrlSafety.check(url)
            assertFalse("expected unsafe: $url", result.ok)
        }
    }

    @Test
    fun `allows public ip literal`() {
        assertTrue(UrlSafety.check("https://8.8.8.8/feed.xml").ok)
    }
}
