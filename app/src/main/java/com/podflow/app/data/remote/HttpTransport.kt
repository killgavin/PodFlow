package com.podflow.app.data.remote

/**
 * Minimal HTTP transport used by feed/Apple clients.
 *
 * The interface exists so tests can supply deterministic responses without weakening the
 * production [SafeHttpClient] rules (HTTPS-only, SSRF checks, size limits).
 */
interface HttpTransport {

    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        maxBytes: Long = DEFAULT_MAX_BYTES,
    ): HttpResponse

    companion object {
        const val DEFAULT_MAX_BYTES: Long = 20L * 1024 * 1024
    }
}
