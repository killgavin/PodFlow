package com.podflow.app.data.remote

import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale

/** RSS pubDate parsing (RFC 822 style with several real-world variants) and ISO-8601 fallback. */
object FeedDateParser {

    private val PATTERNS = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, d MMM yyyy HH:mm:ss Z",
        "dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm Z",
        "EEE, dd MMM yyyy HH:mm:ss z",
        "dd MMM yyyy HH:mm:ss z",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd HH:mm:ss",
    )

    fun parse(raw: String?): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null

        runCatching { return OffsetDateTime.parse(text).toInstant().toEpochMilli() }
        runCatching { return Instant.parse(text).toEpochMilli() }

        for (pattern in PATTERNS) {
            val parsed = runCatching {
                val format = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                format.parse(text)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }
}

/** Parses itunes:duration values such as "3723", "62:03" or "01:02:03.5". */
object DurationParser {

    fun parse(raw: String?): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null

        text.toDoubleOrNull()?.let { seconds ->
            return if (seconds >= 0) (seconds * 1000.0).toLong() else null
        }

        val parts = text.split(':')
        if (parts.isEmpty() || parts.size > 3) return null
        var totalSeconds = 0.0
        for (part in parts) {
            val value = part.trim().toDoubleOrNull() ?: return null
            if (value < 0) return null
            totalSeconds = totalSeconds * 60.0 + value
        }
        return (totalSeconds * 1000.0).toLong()
    }
}
