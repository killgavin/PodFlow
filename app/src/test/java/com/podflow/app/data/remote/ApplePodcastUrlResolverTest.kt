package com.podflow.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApplePodcastUrlResolverTest {

    @Test
    fun `parses standard show urls`() {
        assertEquals(
            "123456789",
            ApplePodcastUrlResolver.parse("https://podcasts.apple.com/tw/podcast/節目名稱/id123456789")?.collectionId,
        )
        assertEquals(
            "123456789",
            ApplePodcastUrlResolver.parse("https://podcasts.apple.com/podcast/id123456789")?.collectionId,
        )
        assertEquals(
            "42",
            ApplePodcastUrlResolver.parse("https://podcasts.apple.com/us/podcast/slug/id42?i=1000123")?.collectionId,
        )
    }

    @Test
    fun `episode id is not used as show id`() {
        val reference = ApplePodcastUrlResolver.parse(
            "https://podcasts.apple.com/tw/podcast/show/id777?i=1000999",
        )
        assertEquals("777", reference?.collectionId)
    }

    @Test
    fun `rejects lookalike hosts and malformed paths`() {
        assertNull(ApplePodcastUrlResolver.parse("https://podcasts.apple.com.evil.com/tw/podcast/x/id123"))
        assertNull(ApplePodcastUrlResolver.parse("https://evilapple.com/tw/podcast/x/id123"))
        assertNull(ApplePodcastUrlResolver.parse("https://podcasts.apple.com/tw/charts/id123"))
        assertNull(ApplePodcastUrlResolver.parse("https://podcasts.apple.com/tw/podcast/x"))
        assertNull(ApplePodcastUrlResolver.parse("https://podcasts.apple.com/tw/podcast/x/id0"))
        assertNull(ApplePodcastUrlResolver.parse("https://podcasts.apple.com/tw/podcast/x/id123/id456"))
        assertNull(ApplePodcastUrlResolver.parse("ftp://podcasts.apple.com/tw/podcast/x/id123"))
    }

    @Test
    fun `classifies apple urls versus rss urls`() {
        val apple = SubscriptionInputResolver.resolve(
            "https://podcasts.apple.com/tw/podcast/show/id123456",
        )
        assertEquals(SubscriptionInput.Apple::class.java, apple::class.java)

        val rss = SubscriptionInputResolver.resolve("https://example.com/feed.xml")
        assertEquals(SubscriptionInput.Rss::class.java, rss::class.java)
    }

    @Test
    fun `rejects empty and unsafe rss input`() {
        listOf("", "   ").forEach { input ->
            val error = runCatching { SubscriptionInputResolver.resolve(input) }.exceptionOrNull()
            assertEquals(PodcastErrorKind.INVALID_URL, (error as PodcastException).kind)
        }

        val unsafe = runCatching { SubscriptionInputResolver.resolve("https://127.0.0.1/feed.xml") }
            .exceptionOrNull() as PodcastException
        assertEquals(PodcastErrorKind.UNSAFE_URL, unsafe.kind)
    }
}
