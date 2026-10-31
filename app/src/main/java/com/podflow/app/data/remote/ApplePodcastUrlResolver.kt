package com.podflow.app.data.remote

import java.net.URI

/**
 * Pure parser for Apple Podcasts show URLs.
 *
 * Supported shapes (host must be exactly `podcasts.apple.com`):
 * - https://podcasts.apple.com/us/podcast/<slug>/id123456789
 * - https://podcasts.apple.com/podcast/<slug>/id123456789
 * - https://podcasts.apple.com/us/podcast/id123456789
 * - optional query string such as `?i=100012345` (episode id is ignored for show resolution)
 *
 * Episode ids (`?i=`) are never used as the show id, and numeric ids are only accepted from a
 * path segment of the form `id<digits>`.
 */
object ApplePodcastUrlResolver {

    const val APPLE_HOST = "podcasts.apple.com"

    private val ID_SEGMENT = Regex("^id(\\d{1,20})$", RegexOption.IGNORE_CASE)

    data class Reference(val collectionId: String, val sourceUrl: String)

    fun isAppleHost(host: String?): Boolean = host?.equals(APPLE_HOST, ignoreCase = true) == true

    fun parse(raw: String): Reference? {
        val uri = try {
            URI(raw.trim())
        } catch (_: Exception) {
            return null
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") return null
        if (!isAppleHost(uri.host)) return null

        val segments = uri.path.orEmpty()
            .split('/')
            .filter { it.isNotBlank() }
        if (segments.isEmpty()) return null

        val idSegment = segments.last()
        val match = ID_SEGMENT.matchEntire(idSegment) ?: return null
        val collectionId = match.groupValues[1]
        if (collectionId.all { it == '0' }) return null

        // A "podcast" path segment must exist before the id segment; this rejects arbitrary paths.
        val podcastIndex = segments.indexOfFirst { it.equals("podcast", ignoreCase = true) }
        if (podcastIndex < 0 || podcastIndex >= segments.lastIndex) return null

        // No other id segment may precede the final one.
        if (segments.dropLast(1).any { ID_SEGMENT.matches(it) }) return null

        return Reference(collectionId = collectionId, sourceUrl = raw.trim())
    }
}
