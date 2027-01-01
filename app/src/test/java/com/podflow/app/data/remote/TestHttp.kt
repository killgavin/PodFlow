package com.podflow.app.data.remote

/** Deterministic transport for tests; records every request so headers can be asserted. */
class FakeHttpTransport(
    private val handler: suspend (url: String, headers: Map<String, String>) -> HttpResponse,
) : HttpTransport {

    data class Call(val url: String, val headers: Map<String, String>)

    val calls = mutableListOf<Call>()

    override suspend fun get(url: String, headers: Map<String, String>, maxBytes: Long): HttpResponse {
        calls += Call(url, headers)
        return handler(url, headers)
    }
}

fun httpResponse(
    url: String,
    code: Int = 200,
    body: String? = null,
    finalUrl: String = url,
    etag: String? = null,
    lastModified: String? = null,
    retryAfterSeconds: Long? = null,
    contentType: String? = "application/rss+xml",
): HttpResponse = HttpResponse(
    requestedUrl = url,
    finalUrl = finalUrl,
    code = code,
    body = body?.toByteArray(Charsets.UTF_8),
    contentType = contentType,
    etag = etag,
    lastModified = lastModified,
    retryAfterSeconds = retryAfterSeconds,
)

/** Small RSS 2.0 fixtures used by parser/fetcher/repository tests. */
object TestFeeds {

    fun item(
        title: String,
        guid: String? = null,
        audioUrl: String = "https://cdn.example.com/audio/episode.mp3",
        pubDate: String = "Mon, 01 Jan 2024 10:00:00 GMT",
        duration: String = "00:30:00",
        description: String = "節目集數說明",
        enclosureType: String = "audio/mpeg",
    ): String = buildString {
        append("<item>")
        append("<title>").append(title).append("</title>")
        if (guid != null) append("<guid isPermaLink=\"false\">").append(guid).append("</guid>")
        append("<description>").append(description).append("</description>")
        append("<pubDate>").append(pubDate).append("</pubDate>")
        append("<itunes:duration>").append(duration).append("</itunes:duration>")
        append("<enclosure url=\"").append(audioUrl).append("\" type=\"").append(enclosureType)
            .append("\" length=\"12345\"/>")
        append("</item>")
    }

    // Multiline items can reduce the common indent. Keep the XML declaration at byte zero.
    fun rss(
        items: String,
        title: String = "測試節目",
        author: String = "測試作者",
    ): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
          <channel>
            <title>$title</title>
            <link>https://example.com/podcast</link>
            <description>節目說明</description>
            <itunes:author>$author</itunes:author>
            <itunes:image href="https://example.com/cover.jpg"/>
            $items
          </channel>
        </rss>
    """.trimIndent().trimStart()
}
