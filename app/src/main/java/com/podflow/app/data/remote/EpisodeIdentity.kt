package com.podflow.app.data.remote

import java.security.MessageDigest

/**
 * Feed-scoped, reproducible episode identity.
 *
 * Algorithm (see DECISIONS.md ADR-018):
 * 1. A GUID used by exactly one item in the feed maps to `g:<sha256(guid)>`.
 * 2. Without a GUID, or when the same GUID is shared by several items, every such item uses
 *    the fallback key `e:<sha256(enclosureUrl|publishedAt)>`. Giving the plain GUID key to
 *    whichever duplicate came first would move playback progress to the other episode when
 *    the feed order reverses on a later refresh.
 * 3. Exact duplicates (same GUID, enclosure and date) are skipped by the parser instead of
 *    overwriting an existing episode (protects playback progress).
 */
object EpisodeIdentity {

    fun guidKey(guid: String): String = "g:" + sha256Hex(guid.trim())

    fun fallbackKey(audioUrl: String, publishedAt: Long?): String =
        "e:" + sha256Hex(audioUrl.trim() + "|" + (publishedAt ?: 0L))

    fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        val builder = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val intValue = byte.toInt() and 0xFF
            builder.append(HEX[intValue ushr 4]).append(HEX[intValue and 0x0F])
        }
        return builder.toString()
    }

    private const val HEX = "0123456789abcdef"
}
