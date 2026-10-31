package com.podflow.app.data.remote

import java.net.URI

/**
 * Feed URL helpers.
 *
 * Canonical form rules (DATABASE.md): lowercase scheme/host, drop default ports, drop fragment,
 * keep path casing and query, and normalize an empty path to "/". Trailing slashes are preserved
 * because they can be meaningful to the server.
 */
object FeedUrl {

    fun canonicalize(raw: String): String? {
        val uri = parse(raw) ?: return null
        return canonicalize(uri)
    }

    fun canonicalize(uri: URI): String? {
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.userInfo != null) return null
        val host = uri.host?.lowercase() ?: return null
        if (host.isBlank()) return null

        val defaultPort = (scheme == "http" && uri.port == 80) || (scheme == "https" && uri.port == 443)
        val effectivePort = if (uri.port == -1 || defaultPort) -1 else uri.port
        val path = if (uri.rawPath.isNullOrEmpty()) "/" else uri.rawPath
        val query = uri.rawQuery

        return buildString {
            append(scheme).append("://")
            if (host.contains(':') && !host.startsWith("[")) append('[').append(host).append(']') else append(host)
            if (effectivePort != -1) append(':').append(effectivePort)
            append(path)
            if (!query.isNullOrEmpty()) append('?').append(query)
        }
    }

    /** Replaces an http:// prefix with https:// without otherwise touching the URL. */
    fun upgradeHttps(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("http://", ignoreCase = true)) {
            "https://" + trimmed.substring("http://".length)
        } else {
            trimmed
        }
    }

    fun isHttpScheme(raw: String): Boolean {
        val uri = parse(raw) ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        return scheme == "http" || scheme == "https"
    }

    private fun parse(raw: String): URI? = try {
        URI(raw.trim())
    } catch (_: Exception) {
        null
    }
}
