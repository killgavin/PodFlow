package com.podflow.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeIdentityTest {

    @Test
    fun `guid key is stable and hashed`() {
        val a = EpisodeIdentity.guidKey(" episode-1 ")
        val b = EpisodeIdentity.guidKey("episode-1")
        assertEquals(a, b)
        assertTrue(a.startsWith("g:"))
        assertEquals(2 + 64, a.length)
        assertTrue(!a.contains("episode-1"))
    }

    @Test
    fun `fallback key depends on url and date`() {
        val base = EpisodeIdentity.fallbackKey("https://cdn.example.com/a.mp3", 1_700_000_000_000)
        assertEquals(base, EpisodeIdentity.fallbackKey("https://cdn.example.com/a.mp3", 1_700_000_000_000))
        assertTrue(base != EpisodeIdentity.fallbackKey("https://cdn.example.com/b.mp3", 1_700_000_000_000))
        assertTrue(base != EpisodeIdentity.fallbackKey("https://cdn.example.com/a.mp3", null))
        assertTrue(base.startsWith("e:"))
    }

    @Test
    fun `resolve key uses guid first then fallback then null`() {
        val used = mutableSetOf<String>()

        val first = EpisodeIdentity.resolveKey(
            guid = "g1",
            audioUrl = "https://cdn.example.com/a.mp3",
            publishedAt = 1L,
            usedKeys = used,
        )
        assertEquals(EpisodeIdentity.guidKey("g1"), first)

        // Same guid, different audio: fall back instead of clobbering the first episode.
        val second = EpisodeIdentity.resolveKey(
            guid = "g1",
            audioUrl = "https://cdn.example.com/b.mp3",
            publishedAt = 1L,
            usedKeys = used,
        )
        assertEquals(EpisodeIdentity.fallbackKey("https://cdn.example.com/b.mp3", 1L), second)

        // Both keys already used: exact duplicate.
        val third = EpisodeIdentity.resolveKey(
            guid = "g1",
            audioUrl = "https://cdn.example.com/b.mp3",
            publishedAt = 1L,
            usedKeys = used,
        )
        assertNull(third)
    }
}
