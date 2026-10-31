package com.podflow.app.data.remote

/** Result of a feed fetch; 304 responses keep existing data untouched. */
sealed interface FeedFetchResult {
    data class Success(
        val feed: ParsedFeed,
        val finalUrl: String,
        val etag: String?,
        val lastModified: String?,
    ) : FeedFetchResult

    data object NotModified : FeedFetchResult
}

/**
 * Downloads and parses RSS feeds. HTTP sources are upgraded to HTTPS; if the upgrade fails the
 * user receives an explicit error instead of a cleartext fallback (see ADR-011).
 */
class FeedFetcher(
    private val http: HttpTransport,
    private val parser: RssParser = RssParser(),
) {

    suspend fun fetch(
        feedUrl: String,
        etag: String? = null,
        lastModified: String? = null,
    ): FeedFetchResult {
        val trimmed = feedUrl.trim()
        val requestedHttp = trimmed.startsWith("http://", ignoreCase = true)
        val httpsUrl = FeedUrl.upgradeHttps(trimmed)

        val headers = buildMap {
            if (!etag.isNullOrBlank()) put("If-None-Match", etag)
            if (!lastModified.isNullOrBlank()) put("If-Modified-Since", lastModified)
        }

        val response = try {
            http.get(httpsUrl, headers)
        } catch (e: PodcastException) {
            if (requestedHttp) {
                throw PodcastException(
                    PodcastErrorKind.HTTP_NOT_SUPPORTED,
                    "此來源只能透過 HTTP 取得；基於安全考量不支援明文傳輸，請改用 HTTPS RSS 網址",
                    cause = e,
                )
            }
            throw e
        }

        if (response.code == 304) return FeedFetchResult.NotModified

        if (response.code !in 200..299) {
            throw httpError(response.code)
        }

        val body = response.body
        if (body == null || body.isEmpty()) {
            throw PodcastException(PodcastErrorKind.INVALID_FEED, "Feed 回應沒有內容", response.code)
        }

        val parsedFeed = try {
            parser.parse(body)
        } catch (e: FeedParseException) {
            throw PodcastException(
                PodcastErrorKind.INVALID_FEED,
                e.message,
                response.code,
                e,
            )
        }

        return FeedFetchResult.Success(
            feed = parsedFeed,
            finalUrl = response.finalUrl,
            etag = response.etag,
            lastModified = response.lastModified,
        )
    }

    private fun httpError(code: Int): PodcastException {
        val message = when (code) {
            401, 403 -> "來源拒絕存取（HTTP $code），可能需要授權"
            404, 410 -> "找不到 Feed（HTTP $code），請確認網址是否仍有效"
            429 -> "來源暫時限制請求（HTTP 429），請稍後再試"
            in 500..599 -> "來源伺服器發生錯誤（HTTP $code）"
            else -> "取得 Feed 失敗（HTTP $code）"
        }
        return PodcastException(PodcastErrorKind.HTTP_ERROR, message, code)
    }
}
