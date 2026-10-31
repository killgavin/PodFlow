package com.podflow.app.data.remote

/** A user-supplied subscription target after classification. */
sealed interface SubscriptionInput {
    data class Rss(val url: String) : SubscriptionInput
    data class Apple(val reference: ApplePodcastUrlResolver.Reference) : SubscriptionInput
}

/**
 * Classifies the single subscription input field into an RSS URL or an Apple show URL.
 * Apple hosts are matched exactly; lookalike domains are treated as ordinary RSS hosts.
 */
object SubscriptionInputResolver {

    fun resolve(raw: String): SubscriptionInput {
        val input = raw.trim()
        if (input.isEmpty()) {
            throw PodcastException(PodcastErrorKind.INVALID_URL, "請輸入 RSS 或 Apple Podcasts 網址")
        }
        val uri = try {
            java.net.URI(input)
        } catch (_: Exception) {
            throw PodcastException(PodcastErrorKind.INVALID_URL, "網址格式不正確")
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            throw PodcastException(PodcastErrorKind.INVALID_URL, "請輸入以 https:// 開頭的網址")
        }
        val host = uri.host?.lowercase()
            ?: throw PodcastException(PodcastErrorKind.INVALID_URL, "網址缺少有效的網域")

        if (ApplePodcastUrlResolver.isAppleHost(host)) {
            val reference = ApplePodcastUrlResolver.parse(input)
                ?: throw PodcastException(
                    PodcastErrorKind.INVALID_URL,
                    "Apple Podcasts 網址需包含節目 id（例如 https://podcasts.apple.com/tw/podcast/名稱/id123456789）",
                )
            return SubscriptionInput.Apple(reference)
        }

        val safety = UrlSafety.check(input)
        if (!safety.ok) {
            throw PodcastException(safety.kind, safety.message)
        }
        return SubscriptionInput.Rss(input)
    }
}
