package com.podflow.app.data.repository

import com.podflow.app.data.remote.ParsedEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedMergePlannerTest {

    private fun parsed(
        key: String,
        title: String = "Title",
        guid: String? = "guid-$key",
        audioUrl: String = "https://cdn.example.com/$key.mp3",
    ) = ParsedEpisode(
        identityKey = key,
        guid = guid,
        title = title,
        description = "desc",
        audioUrl = audioUrl,
        publishedAt = 1_700_000_000_000,
        durationMs = 1_000,
        imageUrl = null,
    )

    private fun existing(
        id: String,
        key: String,
        title: String = "Title",
        audioUrl: String = "https://cdn.example.com/$key.mp3",
    ) = ExistingEpisode(
        id = id,
        identityKey = key,
        guid = "guid-$key",
        title = title,
        description = "desc",
        audioUrl = audioUrl,
        publishedAt = 1_700_000_000_000,
        durationMs = 1_000,
        imageUrl = null,
    )

    @Test
    fun `new episodes are inserted`() {
        val plan = FeedMergePlanner.plan(emptyList(), listOf(parsed("a"), parsed("b")))
        assertEquals(2, plan.inserts.size)
        assertTrue(plan.updates.isEmpty())
    }

    @Test
    fun `unchanged episodes produce no writes`() {
        val plan = FeedMergePlanner.plan(
            existing = listOf(existing("1", "a")),
            parsed = listOf(parsed("a")),
        )
        assertTrue(plan.inserts.isEmpty())
        assertTrue(plan.updates.isEmpty())
    }

    @Test
    fun `metadata changes update the existing row by id`() {
        val plan = FeedMergePlanner.plan(
            existing = listOf(existing("row-1", "a")),
            parsed = listOf(parsed("a", title = "New title")),
        )
        assertTrue(plan.inserts.isEmpty())
        assertEquals(1, plan.updates.size)
        assertEquals("row-1", plan.updates[0].id)
        assertEquals("New title", plan.updates[0].title)
    }

    @Test
    fun `duplicate parsed keys are only inserted once`() {
        val plan = FeedMergePlanner.plan(
            existing = emptyList(),
            parsed = listOf(parsed("a"), parsed("a")),
        )
        assertEquals(1, plan.inserts.size)
    }

    @Test
    fun `duplicate guid reorder keeps legacy rows aligned`() {
        // Stored before the fix: first duplicate holds the plain GUID key, second the fallback.
        // After the fix both parse with fallback keys, in reversed order.
        val plan = FeedMergePlanner.plan(
            existing = listOf(
                existing("row-a", "g:shared", title = "A", audioUrl = "https://cdn.example.com/a.mp3")
                    .copy(guid = "shared"),
                existing("row-b", "e:b", title = "B", audioUrl = "https://cdn.example.com/b.mp3")
                    .copy(guid = "shared"),
            ),
            parsed = listOf(
                parsed("e:b", title = "B2", guid = "shared", audioUrl = "https://cdn.example.com/b.mp3"),
                parsed("e:a", title = "A2", guid = "shared", audioUrl = "https://cdn.example.com/a.mp3"),
            ),
        )

        assertTrue(plan.inserts.isEmpty())
        assertEquals(2, plan.updates.size)
        assertEquals("row-b", plan.updates[0].id)
        assertEquals("B2", plan.updates[0].title)
        assertEquals("row-a", plan.updates[1].id)
        assertEquals("A2", plan.updates[1].title)
    }

    @Test
    fun `changed guid creates a new row instead of overwriting progress`() {
        val plan = FeedMergePlanner.plan(
            existing = listOf(existing("old", "old-key")),
            parsed = listOf(parsed("new-key")),
        )
        assertEquals(1, plan.inserts.size)
        assertEquals("new-key", plan.inserts[0].identityKey)
        assertTrue(plan.updates.isEmpty())
    }
}
