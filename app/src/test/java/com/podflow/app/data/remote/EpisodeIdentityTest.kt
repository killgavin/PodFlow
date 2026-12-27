package com.podflow.app.data.remote

import org.junit.Assert.assertEquals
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

}
