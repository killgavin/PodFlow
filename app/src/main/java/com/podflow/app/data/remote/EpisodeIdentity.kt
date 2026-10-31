package com.podflow.app.data.remote

import java.security.MessageDigest

/**
 * Feed-scoped, reproducible episode identity.
 *
 * Algorithm (see DECISIONS.md ADR-018):
 * 1. A usable GUID maps to `g:<sha256(guid)>`.
 * 2. Without a GUID (or when the GUID already exists in the same feed) the fallback key
 *    `e:<sha256(enclosureUrl|publishedAt)>` is used.
 * 3. If both keys already exist the item is an exact duplicate and is skipped instead of
 *    overwriting an existing episode (protects playback progress).
 */
object EpisodeIdentity {

    fun guidKey(guid: String): String = "g:" + sha256Hex(guid.trim())

    fun fallbackKey(audioUrl: String, publishedAt: Long?): String =
        "e:" + sha256Hex(audioUrl.trim() + "|" + (publishedAt ?: 0L))

    /**
     * Resolves the identity key for one feed item, tracking keys already used in this feed.
     * Returns null when the item duplicates another item exactly.
     */
    fun resolveKey(
        guid: String?,
        audioUrl: String,
        publishedAt: Long?,
        usedKeys: MutableSet<String>,
    ): String? {
        val normalizedGuid = guid?.trim()?.takeIf { it.isNotEmpty() }
        val fallback = fallbackKey(audioUrl, publishedAt)
        val primary = if (normalizedGuid != null) guidKey(normalizedGuid) else fallback
        if (primary !in usedKeys) {
            usedKeys.add(primary)
            return primary
        }
        if (fallback != primary && fallback !in usedKeys) {
            usedKeys.add(fallback)
            return fallback
        }
        return null
    }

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
