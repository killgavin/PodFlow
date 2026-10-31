package com.podflow.app.data.remote

import kotlinx.coroutines.delay
import org.json.JSONObject
import java.net.URI

/**
 * Client for Apple's public iTunes Lookup API, used only to turn an Apple show id into an RSS
 * feed URL. No Apple HTML is scraped and no private API is used.
 *
 * Retries are bounded (3 attempts) and 429 responses honour a capped Retry-After delay.
 */
class AppleLookupClient(
    private val http: HttpTransport,
    private val maxAttempts: Int = 3,
    private val retryDelay: suspend (LongMillis) -> Unit = { delay(it) },
) {

    suspend fun lookupFeedUrl(collectionId: String): String {
        require(collectionId.isNotBlank()) { "collectionId must not be blank" }
        val url = "https://itunes.apple.com/lookup?id=$collectionId&entity=podcast"
        var attempt = 0

        while (true) {
            attempt++
            val response = try {
                http.get(url, maxBytes = MAX_JSON_BYTES)
            } catch (e: PodcastException) {
                when (e.kind) {
                    PodcastErrorKind.TOO_LARGE -> throw PodcastException(
                        PodcastErrorKind.APPLE_INVALID_RESPONSE,
                        "Apple 回應超過大小上限",
                        cause = e,
                    )
                    PodcastErrorKind.TIMEOUT, PodcastErrorKind.NETWORK -> {
                        if (attempt < maxAttempts) {
                            retryDelay(RETRY_BASE_DELAY_MS * attempt)
                            continue
                        }
                        throw e
                    }
                    else -> throw e
                }
            }

            when {
                response.code == 200 -> {
                    val body = response.body
                    if (body == null || body.isEmpty()) {
                        throw PodcastException(PodcastErrorKind.APPLE_INVALID_RESPONSE, "Apple 回應沒有內容")
                    }
                    return parseResponse(body, collectionId)
                }

                response.code == 429 -> {
                    if (attempt >= maxAttempts) {
                        throw PodcastException(
                            PodcastErrorKind.APPLE_RATE_LIMITED,
                            "Apple 服務暫時限制請求，請稍後再試",
                            response.code,
                        )
                    }
                    val wait = ((response.retryAfterSeconds ?: 2L) * 1000L).coerceIn(0L, MAX_RETRY_AFTER_MS)
                    retryDelay(wait)
                    continue
                }

                response.code in 500..599 -> {
                    if (attempt >= maxAttempts) {
                        throw PodcastException(
                            PodcastErrorKind.APPLE_UNAVAILABLE,
                            "Apple 服務暫時無法使用，請稍後再試",
                            response.code,
                        )
                    }
                    retryDelay(RETRY_BASE_DELAY_MS * attempt)
                    continue
                }

                response.code == 400 || response.code == 404 -> throw PodcastException(
                    PodcastErrorKind.APPLE_NOT_FOUND,
                    "找不到此 Apple Podcasts 節目",
                    response.code,
                )

                else -> throw PodcastException(
                    PodcastErrorKind.APPLE_UNAVAILABLE,
                    "Apple 服務回應錯誤（HTTP ${response.code}）",
                    response.code,
                )
            }
        }
    }

    private fun parseResponse(body: ByteArray, collectionId: String): String {
        val root = try {
            JSONObject(String(body, Charsets.UTF_8))
        } catch (e: Exception) {
            throw PodcastException(PodcastErrorKind.APPLE_INVALID_RESPONSE, "Apple 回應格式不正確", cause = e)
        }

        val results = root.optJSONArray("results")
        if (results == null || results.length() == 0 || root.optInt("resultCount", 0) <= 0) {
            throw PodcastException(PodcastErrorKind.APPLE_NOT_FOUND, "找不到此 Apple Podcasts 節目")
        }

        for (index in 0 until results.length()) {
            val item = results.optJSONObject(index) ?: continue
            val itemId = item.opt("collectionId")?.toString()
            if (itemId != collectionId) continue

            val collectionType = item.optString("collectionType")
            val kind = item.optString("kind")
            val isPodcast = collectionType.equals("podcast", ignoreCase = true) ||
                kind.equals("podcast", ignoreCase = true)
            if (!isPodcast) {
                throw PodcastException(PodcastErrorKind.APPLE_INVALID_RESPONSE, "Apple 回應不是 Podcast 節目")
            }

            val feedUrl = item.optString("feedUrl").trim()
            if (feedUrl.isEmpty()) {
                throw PodcastException(
                    PodcastErrorKind.APPLE_NO_FEED,
                    "此 Apple 節目未提供公開 RSS，無法自動訂閱；請改用 RSS 網址手動加入",
                )
            }
            validateFeedUrl(feedUrl)
            return feedUrl
        }

        throw PodcastException(PodcastErrorKind.APPLE_NOT_FOUND, "找不到符合的 Apple Podcasts 節目")
    }

    private fun validateFeedUrl(feedUrl: String) {
        val uri = try {
            URI(feedUrl)
        } catch (_: Exception) {
            throw PodcastException(PodcastErrorKind.APPLE_INVALID_RESPONSE, "Apple 提供的 RSS 網址格式不正確")
        }
        val scheme = uri.scheme?.lowercase()
        if ((scheme != "http" && scheme != "https") || uri.host.isNullOrBlank()) {
            throw PodcastException(PodcastErrorKind.APPLE_INVALID_RESPONSE, "Apple 提供的 RSS 網址格式不正確")
        }
    }

    private companion object {
        const val MAX_JSON_BYTES = 1L * 1024 * 1024
        const val RETRY_BASE_DELAY_MS = 400L
        const val MAX_RETRY_AFTER_MS = 5_000L
    }
}

/** Alias that makes the retry-delay injection self-documenting. */
typealias LongMillis = Long
