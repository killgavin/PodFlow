package com.podflow.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URI

/**
 * URL safety checks applied to every user-supplied URL and to every redirect hop.
 *
 * The checks are defence in depth for a client-side app: reject non-HTTP(S) schemes, userinfo,
 * localhost/site-local host names, loopback / link-local / private / multicast IP literals and
 * hostnames that resolve to such addresses. DNS resolution is bounded by a timeout.
 */
object UrlSafety {

    data class Result(val ok: Boolean, val kind: PodcastErrorKind = PodcastErrorKind.INVALID_URL, val message: String = "")

    private val localHostNames = setOf("localhost", "localhost.localdomain", "ip6-localhost", "ip6-loopback")

    fun check(raw: String): Result {
        val uri = try {
            URI(raw.trim())
        } catch (_: Exception) {
            return fail(PodcastErrorKind.INVALID_URL, "網址格式不正確")
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return fail(PodcastErrorKind.INVALID_URL, "只支援 http/https 網址")
        }
        if (uri.userInfo != null) {
            return fail(PodcastErrorKind.UNSAFE_URL, "網址不可包含帳號密碼資訊")
        }
        val host = uri.host?.lowercase()
        if (host.isNullOrBlank()) {
            return fail(PodcastErrorKind.INVALID_URL, "網址缺少有效的網域")
        }
        if (host in localHostNames || host.endsWith(".localhost") || host.endsWith(".local") ||
            host.endsWith(".internal") || host == "metadata.google.internal"
        ) {
            return fail(PodcastErrorKind.UNSAFE_URL, "不允許連線到本機或內部網路位址")
        }
        if (isIpLiteral(host)) {
            val address = try {
                InetAddress.getByName(stripBrackets(host))
            } catch (_: Exception) {
                return fail(PodcastErrorKind.INVALID_URL, "網址的 IP 位址無效")
            }
            if (isBlockedAddress(address)) {
                return fail(PodcastErrorKind.UNSAFE_URL, "不允許連線到本機或私有網路位址")
            }
        }
        return Result(true)
    }

    /** Basic checks plus DNS resolution of the host, rejecting hosts that map to private ranges. */
    suspend fun checkWithDns(raw: String, timeoutMs: Long = 4_000): Result = withContext(Dispatchers.IO) {
        val basic = check(raw)
        if (!basic.ok) return@withContext basic
        val host = try {
            URI(raw.trim()).host?.lowercase()
        } catch (_: Exception) {
            null
        } ?: return@withContext fail(PodcastErrorKind.INVALID_URL, "網址缺少有效的網域")

        if (isIpLiteral(host)) return@withContext basic

        val addresses = try {
            withTimeoutOrNull(timeoutMs) { InetAddress.getAllByName(stripBrackets(host)) }
        } catch (_: Exception) {
            null
        }
        if (addresses.isNullOrEmpty()) {
            return@withContext fail(PodcastErrorKind.NETWORK, "無法解析網域：$host")
        }
        if (addresses.any { isBlockedAddress(it) }) {
            return@withContext fail(PodcastErrorKind.UNSAFE_URL, "網域解析到本機或私有網路位址，已封鎖")
        }
        basic
    }

    fun isBlockedAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress
        ) {
            return true
        }
        val bytes = address.address
        if (address is Inet4Address && bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            return when {
                b0 == 0 -> true // 0.0.0.0/8
                b0 == 10 -> true // private
                b0 == 127 -> true // loopback
                b0 == 169 && b1 == 254 -> true // link-local
                b0 == 172 && b1 in 16..31 -> true // private
                b0 == 192 && b1 == 168 -> true // private
                b0 == 100 && b1 in 64..127 -> true // shared address space (CGNAT)
                b0 == 192 && b1 == 0 -> true // 192.0.0.0/24, 192.0.2.0/24 (doc/test)
                b0 == 198 && (b1 == 18 || b1 == 19) -> true // benchmarking
                b0 == 198 && b1 == 51 -> true // TEST-NET-2
                b0 == 203 && b1 == 0 -> true // TEST-NET-3
                b0 >= 224 -> true // multicast / reserved
                else -> false
            }
        }
        if (bytes.size == 16) {
            val b0 = bytes[0].toInt() and 0xFF
            // Unique local addresses fc00::/7
            if ((b0 and 0xFE) == 0xFC) return true
            // IPv4-mapped ::ffff:0:0/96
            val mapped = bytes.sliceArray(10 until 16)
            if (bytes.sliceArray(0 until 10).all { it.toInt() == 0 } &&
                bytes[10].toInt() == 0xFF && bytes[11].toInt() == 0xFF
            ) {
                val v4 = try {
                    InetAddress.getByAddress(mapped)
                } catch (_: Exception) {
                    null
                }
                return v4 != null && isBlockedAddress(v4)
            }
        }
        return false
    }

    fun isIpLiteral(host: String): Boolean {
        val cleaned = stripBrackets(host)
        if (cleaned.contains(':')) return true // IPv6
        return IPV4_REGEX.matches(cleaned)
    }

    fun stripBrackets(host: String): String =
        if (host.startsWith("[") && host.endsWith("]")) host.substring(1, host.length - 1) else host

    private fun fail(kind: PodcastErrorKind, message: String) = Result(false, kind, message)

    private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
}
