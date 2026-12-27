package com.podflow.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Locale
import javax.net.ssl.SSLException

data class HttpResponse(
    val requestedUrl: String,
    val finalUrl: String,
    val code: Int,
    val body: ByteArray?,
    val contentType: String?,
    val etag: String?,
    val lastModified: String?,
    val retryAfterSeconds: Long?,
)

/**
 * OkHttp wrapper that enforces the project's network safety rules:
 * - HTTPS only (callers upgrade http:// before calling),
 * - literal URL validation on the original URL and on every redirect hop (no DNS pre-resolution),
 * - at most 5 redirects,
 * - bounded response size,
 * - localized error mapping.
 */
class SafeHttpClient(
    private val client: OkHttpClient,
    private val maxRedirects: Int = 5,
    private val userAgent: String = DEFAULT_USER_AGENT,
) : HttpTransport {

    override suspend fun get(
        url: String,
        headers: Map<String, String>,
        maxBytes: Long,
    ): HttpResponse = withContext(Dispatchers.IO) {
        execute(url.trim(), headers, maxBytes)
    }

    private suspend fun execute(url: String, headers: Map<String, String>, maxBytes: Long): HttpResponse {
        var currentUrl = url
        var hops = 0

        while (true) {
            if (!currentUrl.startsWith("https://", ignoreCase = true)) {
                throw PodcastException(
                    PodcastErrorKind.HTTP_NOT_SUPPORTED,
                    "基於安全考量只允許 HTTPS 連線",
                )
            }
            val safety = UrlSafety.check(currentUrl)
            if (!safety.ok) {
                throw PodcastException(safety.kind, safety.message)
            }

            val requestBuilder = Request.Builder()
                .url(currentUrl)
                .header("User-Agent", userAgent)
                .header("Accept", "application/rss+xml, application/xml, text/xml, application/json;q=0.9, */*;q=0.5")
            headers.forEach { (name, value) -> requestBuilder.header(name, value) }
            val request = requestBuilder.build()

            val response = try {
                client.newCall(request).execute()
            } catch (e: SocketTimeoutException) {
                throw PodcastException(PodcastErrorKind.TIMEOUT, "連線逾時，請稍後再試", cause = e)
            } catch (e: InterruptedIOException) {
                throw PodcastException(PodcastErrorKind.TIMEOUT, "連線逾時，請稍後再試", cause = e)
            } catch (e: UnknownHostException) {
                throw PodcastException(PodcastErrorKind.NETWORK, "無法解析網域，請檢查網路連線", cause = e)
            } catch (e: SSLException) {
                throw PodcastException(PodcastErrorKind.NETWORK, "TLS 連線失敗，請確認網址是否正確", cause = e)
            } catch (e: IOException) {
                throw PodcastException(PodcastErrorKind.NETWORK, "網路連線失敗，請檢查網路狀態", cause = e)
            }

            response.use { resp ->
                // 304 is not a redirect: it has no Location and means "keep existing data".
                if (resp.code == 304) {
                    return HttpResponse(
                        requestedUrl = url,
                        finalUrl = currentUrl,
                        code = 304,
                        body = null,
                        contentType = resp.body?.contentType()?.toString(),
                        etag = resp.header("ETag"),
                        lastModified = resp.header("Last-Modified"),
                        retryAfterSeconds = parseRetryAfter(resp.header("Retry-After")),
                    )
                }
                if (resp.code in 300..399) {
                    val location = resp.header("Location")
                        ?: throw PodcastException(PodcastErrorKind.HTTP_ERROR, "伺服器回傳無效的重新導向", resp.code)
                    if (hops >= maxRedirects) {
                        throw PodcastException(PodcastErrorKind.TOO_MANY_REDIRECTS, "重新導向次數過多，已停止")
                    }
                    val next = currentUrl.toHttpUrlOrNull()?.resolve(location)?.toString()
                        ?: throw PodcastException(PodcastErrorKind.INVALID_URL, "重新導向網址格式不正確", resp.code)
                    if (!next.startsWith("https://", ignoreCase = true)) {
                        throw PodcastException(PodcastErrorKind.UNSAFE_URL, "重新導向到非 HTTPS 位址，已封鎖", resp.code)
                    }
                    currentUrl = next
                    hops++
                    return@use
                }

                val body = resp.body
                val etag = resp.header("ETag")
                val lastModified = resp.header("Last-Modified")
                val retryAfter = parseRetryAfter(resp.header("Retry-After"))
                val contentType = body?.contentType()?.toString()

                if (resp.code !in 200..299) {
                    // Drain a small amount so the connection can be reused, but ignore the payload.
                    runCatching { body?.byteStream()?.let { stream -> stream.skip(8 * 1024) } }
                    return HttpResponse(
                        requestedUrl = url,
                        finalUrl = currentUrl,
                        code = resp.code,
                        body = null,
                        contentType = contentType,
                        etag = etag,
                        lastModified = lastModified,
                        retryAfterSeconds = retryAfter,
                    )
                }

                val declaredLength = body?.contentLength() ?: -1L
                if (declaredLength > maxBytes) {
                    throw PodcastException(PodcastErrorKind.TOO_LARGE, "來源內容超過大小上限", resp.code)
                }
                val bytes = body?.byteStream()?.let { readLimited(it, maxBytes) } ?: ByteArray(0)
                return HttpResponse(
                    requestedUrl = url,
                    finalUrl = currentUrl,
                    code = resp.code,
                    body = bytes,
                    contentType = contentType,
                    etag = etag,
                    lastModified = lastModified,
                    retryAfterSeconds = retryAfter,
                )
            }
        }
    }

    private fun readLimited(stream: InputStream, maxBytes: Long): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = stream.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw PodcastException(PodcastErrorKind.TOO_LARGE, "來源內容超過大小上限")
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun parseRetryAfter(value: String?): Long? {
        val raw = value?.trim().orEmpty()
        if (raw.isEmpty()) return null
        raw.toLongOrNull()?.let { return it.coerceIn(0, 60) }
        val parsed = runCatching {
            SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US).parse(raw)?.time
        }.getOrNull() ?: return null
        val seconds = (parsed - System.currentTimeMillis()) / 1000
        return seconds.coerceIn(0, 60)
    }

    companion object {
        const val DEFAULT_USER_AGENT = "PodFlow/1.0 (personal podcast player)"
    }
}
