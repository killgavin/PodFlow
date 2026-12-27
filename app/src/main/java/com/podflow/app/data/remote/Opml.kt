package com.podflow.app.data.remote

/**
 * Minimal OPML export/import for subscription portability (personal use).
 *
 * Only feed URLs (and titles for readability) are carried; playback progress, downloads and
 * settings intentionally stay out. Parsing is a bounded attribute scan rather than a second
 * XML stack: imported URLs still go through the normal subscribe validation, so a malformed
 * or hostile file can at worst produce URLs that get rejected there.
 */
object Opml {

    private const val MAX_URLS = 1_000
    private val XML_URL_REGEX = Regex("""xmlUrl\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)

    fun build(feeds: List<Pair<String, String>>): String = buildString {
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("""<opml version="2.0">""")
        appendLine("  <head><title>PodFlow subscriptions</title></head>")
        appendLine("  <body>")
        for ((title, feedUrl) in feeds) {
            appendLine(
                """    <outline text="${escape(title)}" title="${escape(title)}" """ +
                    """type="rss" xmlUrl="${escape(feedUrl)}"/>""",
            )
        }
        appendLine("  </body>")
        appendLine("</opml>")
    }

    /** Extracts feed URLs in document order, de-duplicated. */
    fun parseFeedUrls(text: String): List<String> =
        XML_URL_REGEX.findAll(text)
            .map { match -> unescape(match.groupValues[1].ifEmpty { match.groupValues[2] }).trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_URLS)
            .toList()

    private fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun unescape(value: String): String = value
        .replace("&quot;", "\"")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&apos;", "'")
        .replace("&amp;", "&")
}
