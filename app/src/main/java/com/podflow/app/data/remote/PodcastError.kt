package com.podflow.app.data.remote

/**
 * Error kinds surfaced to the UI. The messages are already localized (zh-TW) because this is a
 * single-language personal app and mapping every kind to a string resource would add no value.
 */
enum class PodcastErrorKind {
    INVALID_URL,
    UNSAFE_URL,
    HTTP_NOT_SUPPORTED,
    NETWORK,
    TIMEOUT,
    HTTP_ERROR,
    TOO_LARGE,
    TOO_MANY_REDIRECTS,
    INVALID_FEED,
    NO_EPISODES,
    APPLE_NOT_FOUND,
    APPLE_NO_FEED,
    APPLE_INVALID_RESPONSE,
    APPLE_RATE_LIMITED,
    APPLE_UNAVAILABLE,
    FEED_CONFLICT,
    DATABASE,
    STORAGE,
    UNKNOWN,
}

class PodcastException(
    val kind: PodcastErrorKind,
    override val message: String,
    val httpCode: Int? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

/** Raised by the XML parser; converted to a [PodcastException] by the feed fetcher. */
class FeedParseException(val reason: FeedParseReason, override val message: String) : Exception(message)

enum class FeedParseReason {
    NOT_RSS,
    MALFORMED_XML,
    DTD_NOT_ALLOWED,
    TOO_LARGE,
    TOO_MANY_ITEMS,
    TOO_DEEP,
    EMPTY_TITLE,
}
