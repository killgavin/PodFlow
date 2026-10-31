package com.podflow.app.data.remote

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URI

/**
 * Defensive RSS 2.0 parser.
 *
 * Security measures:
 * - rejects documents containing a DOCTYPE/ENTITY declaration (XXE / entity expansion),
 * - enforces an input size limit, maximum nesting depth and maximum item count,
 * - caps text field length and converts embedded HTML to plain text,
 * - only keeps items with a usable audio enclosure,
 * - disables namespace-unaware fallback behaviour by enabling namespaces.
 *
 * The parser has no Android dependencies so it can be unit tested on the JVM.
 */
class RssParser(
    private val parserProvider: () -> XmlPullParser = {
        XmlPullParserFactory.newInstance().newPullParser()
    },
    private val maxBytes: Int = 20 * 1024 * 1024,
    private val maxItems: Int = 5_000,
    private val maxDepth: Int = 32,
    private val maxTextLength: Int = 20_000,
) {

    fun parse(raw: ByteArray): ParsedFeed {
        if (raw.size > maxBytes) {
            throw FeedParseException(FeedParseReason.TOO_LARGE, "Feed 超過大小上限")
        }
        if (containsDtdDeclaration(raw)) {
            throw FeedParseException(FeedParseReason.DTD_NOT_ALLOWED, "Feed 含不允許的 DTD/ENTITY 宣告")
        }

        val parser = parserProvider()
        configure(parser)
        try {
            parser.setInput(ByteArrayInputStream(raw), null)
            return parseDocument(parser)
        } catch (e: FeedParseException) {
            throw e
        } catch (e: XmlPullParserException) {
            throw FeedParseException(FeedParseReason.MALFORMED_XML, "Feed XML 格式錯誤：${e.message}")
        } catch (e: IOException) {
            throw FeedParseException(FeedParseReason.MALFORMED_XML, "讀取 Feed 失敗：${e.message}")
        } finally {
            runCatching { parser.setInput(null, null) }
        }
    }

    fun parse(text: String): ParsedFeed = parse(text.toByteArray(Charsets.UTF_8))

    private fun configure(parser: XmlPullParser) {
        runCatching { parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true) }
        runCatching { parser.setFeature(FEATURE_PROCESS_DOCDECL, false) }
    }

    private fun parseDocument(parser: XmlPullParser): ParsedFeed {
        var event = parser.eventType
        if (event == XmlPullParser.START_DOCUMENT) {
            event = parser.next()
        }
        if (event != XmlPullParser.START_TAG || !parser.name.equals("rss", ignoreCase = true)) {
            throw FeedParseException(FeedParseReason.NOT_RSS, "這不是有效的 RSS 2.0 Feed")
        }

        while (true) {
            when (val next = parser.next()) {
                XmlPullParser.END_DOCUMENT ->
                    throw FeedParseException(FeedParseReason.NOT_RSS, "Feed 缺少 channel 資料")
                XmlPullParser.START_TAG -> {
                    if (parser.name.equals("channel", ignoreCase = true)) {
                        return parseChannel(parser)
                    }
                    skipElement(parser)
                }
                else -> Unit
            }
        }
    }

    private fun parseChannel(parser: XmlPullParser): ParsedFeed {
        val channelDepth = parser.depth
        var title: String? = null
        var author: String? = null
        var description: String? = null
        var imageUrl: String? = null
        var link: String? = null
        val episodes = mutableListOf<ParsedEpisode>()
        val usedKeys = mutableSetOf<String>()
        val usedFingerprints = mutableSetOf<String>()
        var skipped = 0

        loop@ while (true) {
            when (val event = parser.next()) {
                XmlPullParser.END_DOCUMENT ->
                    throw FeedParseException(FeedParseReason.MALFORMED_XML, "Feed XML 不完整")
                XmlPullParser.END_TAG -> if (parser.depth == channelDepth) break@loop
                XmlPullParser.START_TAG -> {
                    checkDepth(parser.depth)
                    val namespace = parser.namespace
                    val name = parser.name
                    when {
                        isCore(namespace, name, "title") ->
                            if (title == null) title = readText(parser) else skipElement(parser)

                        isCore(namespace, name, "description") ->
                            if (description == null) description = readText(parser) else skipElement(parser)

                        isCore(namespace, name, "link") ->
                            if (link == null) link = readText(parser) else skipElement(parser)

                        isCore(namespace, name, "image") ->
                            if (imageUrl == null) imageUrl = readImageElement(parser) else skipElement(parser)

                        isItunes(namespace, name, "author") ->
                            if (author == null) author = readText(parser) else skipElement(parser)

                        isItunes(namespace, name, "summary") ->
                            if (description == null) description = readText(parser) else skipElement(parser)

                        isItunes(namespace, name, "image") -> {
                            if (imageUrl == null) imageUrl = readAttribute(parser, "href")
                            skipElement(parser)
                        }

                        isCore(namespace, name, "item") -> {
                            if (episodes.size >= maxItems) {
                                throw FeedParseException(FeedParseReason.TOO_MANY_ITEMS, "Feed 集數超過 $maxItems 筆上限")
                            }
                            val episode = parseItem(parser, usedKeys, usedFingerprints)
                            if (episode == null) skipped++ else episodes.add(episode)
                        }

                        else -> skipElement(parser)
                    }
                }
                else -> Unit
            }
        }

        val safeTitle = TextSanitizer.toPlainText(title, 500)
            ?: throw FeedParseException(FeedParseReason.EMPTY_TITLE, "Feed 缺少節目名稱")

        return ParsedFeed(
            title = safeTitle,
            author = TextSanitizer.toPlainText(author, 500),
            description = TextSanitizer.toPlainText(description, maxTextLength),
            imageUrl = normalizeImageUrl(imageUrl),
            link = link?.trim()?.takeIf { it.isNotEmpty() },
            episodes = episodes,
            skippedItemCount = skipped,
        )
    }

    /**
     * Reads one `<item>` and returns null when it has no usable audio enclosure or is an exact
     * duplicate (same GUID, enclosure and publication date) of an earlier item.
     */
    private fun parseItem(
        parser: XmlPullParser,
        usedKeys: MutableSet<String>,
        usedFingerprints: MutableSet<String>,
    ): ParsedEpisode? {
        val itemDepth = parser.depth
        var title: String? = null
        var description: String? = null
        var contentEncoded: String? = null
        var guid: String? = null
        var pubDate: String? = null
        var duration: String? = null
        var imageUrl: String? = null
        var enclosureUrl: String? = null
        var enclosureType: String? = null

        loop@ while (true) {
            when (val event = parser.next()) {
                XmlPullParser.END_DOCUMENT ->
                    throw FeedParseException(FeedParseReason.MALFORMED_XML, "Feed XML 不完整")
                XmlPullParser.END_TAG -> if (parser.depth == itemDepth) break@loop
                XmlPullParser.START_TAG -> {
                    checkDepth(parser.depth)
                    val namespace = parser.namespace
                    val name = parser.name
                    when {
                        isCore(namespace, name, "title") ->
                            if (title == null) title = readText(parser) else skipElement(parser)

                        isCore(namespace, name, "description") ->
                            if (description == null) description = readText(parser) else skipElement(parser)

                        isCore(namespace, name, "guid") ->
                            if (guid == null) guid = readText(parser) else skipElement(parser)

                        isCore(namespace, name, "pubDate") ->
                            if (pubDate == null) pubDate = readText(parser) else skipElement(parser)

                        isCore(namespace, name, "enclosure") -> {
                            if (enclosureUrl == null) {
                                enclosureUrl = readAttribute(parser, "url")
                                enclosureType = readAttribute(parser, "type")
                            }
                            skipElement(parser)
                        }

                        isItunes(namespace, name, "duration") ->
                            if (duration == null) duration = readText(parser) else skipElement(parser)

                        isItunes(namespace, name, "summary") ->
                            if (description == null) description = readText(parser) else skipElement(parser)

                        isItunes(namespace, name, "image") -> {
                            if (imageUrl == null) imageUrl = readAttribute(parser, "href")
                            skipElement(parser)
                        }

                        isContent(namespace, name, "encoded") ->
                            if (contentEncoded == null) contentEncoded = readText(parser) else skipElement(parser)

                        else -> skipElement(parser)
                    }
                }
                else -> Unit
            }
        }

        val audioUrl = enclosureUrl?.trim().orEmpty()
        if (audioUrl.isEmpty()) return null
        if (!isAudioEnclosure(enclosureType)) return null
        val audioUri = parseHttpUri(audioUrl) ?: return null

        val publishedAt = FeedDateParser.parse(pubDate)

        // Exact duplicates (same GUID, enclosure and date) must not create a second row even
        // though the GUID key is already taken; the fingerprint check runs before key fallback.
        val fingerprint = EpisodeIdentity.sha256Hex(
            (guid?.trim().orEmpty()) + "|" + audioUri.toString() + "|" + (publishedAt ?: 0L),
        )
        if (!usedFingerprints.add(fingerprint)) return null

        val identityKey = EpisodeIdentity.resolveKey(
            guid = guid,
            audioUrl = audioUri.toString(),
            publishedAt = publishedAt,
            usedKeys = usedKeys,
        ) ?: return null

        val safeTitle = TextSanitizer.toPlainText(title, 500) ?: "未命名集數"
        val safeGuid = guid?.trim()?.takeIf { it.isNotEmpty() }?.take(512)

        return ParsedEpisode(
            identityKey = identityKey,
            guid = safeGuid,
            title = safeTitle,
            description = TextSanitizer.toPlainText(contentEncoded ?: description, maxTextLength),
            audioUrl = audioUri.toString(),
            publishedAt = publishedAt,
            durationMs = DurationParser.parse(duration),
            imageUrl = normalizeImageUrl(imageUrl),
        )
    }

    private fun readText(parser: XmlPullParser): String {
        val depth = parser.depth
        val builder = StringBuilder()
        while (true) {
            when (val event = parser.next()) {
                XmlPullParser.END_DOCUMENT -> return builder.toString().trim()
                XmlPullParser.END_TAG -> if (parser.depth == depth) return builder.toString().trim()
                XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> {
                    if (builder.length < maxTextLength) {
                        val text = parser.text ?: ""
                        val remaining = maxTextLength - builder.length
                        builder.append(if (text.length <= remaining) text else text.substring(0, remaining))
                    }
                }
                XmlPullParser.START_TAG -> skipElement(parser)
                else -> Unit
            }
        }
    }

    private fun readImageElement(parser: XmlPullParser): String? {
        val depth = parser.depth
        var url: String? = null
        while (true) {
            when (val event = parser.next()) {
                XmlPullParser.END_DOCUMENT -> return url
                XmlPullParser.END_TAG -> if (parser.depth == depth) return url
                XmlPullParser.START_TAG -> {
                    checkDepth(parser.depth)
                    if (isCore(parser.namespace, parser.name, "url") && url == null) {
                        url = readText(parser)
                    } else {
                        skipElement(parser)
                    }
                }
                else -> Unit
            }
        }
    }

    private fun readAttribute(parser: XmlPullParser, name: String): String? =
        parser.getAttributeValue(null, name)?.trim()?.takeIf { it.isNotEmpty() }

    /** Skips the current element; leaves the parser on its END_TAG. */
    private fun skipElement(parser: XmlPullParser) {
        val depth = parser.depth
        while (true) {
            when (parser.next()) {
                XmlPullParser.END_DOCUMENT -> return
                XmlPullParser.END_TAG -> if (parser.depth == depth) return
                else -> Unit
            }
        }
    }

    private fun checkDepth(depth: Int) {
        if (depth > maxDepth) {
            throw FeedParseException(FeedParseReason.TOO_DEEP, "Feed XML 巢狀深度超過上限")
        }
    }

    private fun normalizeImageUrl(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        return if (parseHttpUri(value) != null) value else null
    }

    private fun parseHttpUri(raw: String): URI? = try {
        val uri = URI(raw)
        val scheme = uri.scheme?.lowercase()
        if (scheme == "http" || scheme == "https") uri else null
    } catch (_: Exception) {
        null
    }

    private fun isAudioEnclosure(type: String?): Boolean {
        val normalized = type?.trim()?.lowercase()
        if (normalized.isNullOrEmpty()) return true
        return normalized.startsWith("audio/")
    }

    private fun isCore(namespace: String?, name: String, expected: String): Boolean =
        (namespace.isNullOrEmpty()) && name.equals(expected, ignoreCase = true)

    private fun isItunes(namespace: String?, name: String, expected: String): Boolean =
        namespace?.equals(NS_ITUNES, ignoreCase = true) == true && name.equals(expected, ignoreCase = true)

    private fun isContent(namespace: String?, name: String, expected: String): Boolean =
        namespace?.equals(NS_CONTENT, ignoreCase = true) == true && name.equals(expected, ignoreCase = true)

    private fun containsDtdDeclaration(bytes: ByteArray): Boolean {
        val head = String(bytes, 0, minOf(bytes.size, 64 * 1024), Charsets.ISO_8859_1).uppercase()
        return head.contains("<!DOCTYPE") || head.contains("<!ENTITY")
    }

    private companion object {
        const val NS_ITUNES = "http://www.itunes.com/dtds/podcast-1.0.dtd"
        const val NS_CONTENT = "http://purl.org/rss/1.0/modules/content/"
        const val FEATURE_PROCESS_DOCDECL = "http://xmlpull.org/v1/doc/features.html#process-docdecl"
    }
}
