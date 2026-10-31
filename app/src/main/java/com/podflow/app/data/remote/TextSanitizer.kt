package com.podflow.app.data.remote

/**
 * Converts the HTML that podcast feeds commonly embed in descriptions into safe plain text.
 * Rendering raw HTML is avoided entirely (no WebView, no script execution).
 */
object TextSanitizer {

    private val SCRIPT_OR_STYLE = Regex("(?is)<(script|style)[^>]*>.*?</\\1\\s*>")
    private val BREAK_TAGS = Regex("(?i)<(br|/p|/div|/li|/h[1-6])\\s*/?>")
    private val TAGS = Regex("<[^>]*>")
    private val MANY_NEWLINES = Regex("\\n{3,}")
    private val ENTITY = Regex("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);")

    private val NAMED_ENTITIES = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "ndash" to "–",
        "mdash" to "—",
        "hellip" to "…",
        "lsquo" to "‘",
        "rsquo" to "’",
        "ldquo" to "“",
        "rdquo" to "”",
        "copy" to "©",
        "reg" to "®",
        "trade" to "™",
        "deg" to "°",
    )

    fun toPlainText(raw: String?, maxLength: Int = 20_000): String? {
        val input = raw?.trim().orEmpty()
        if (input.isEmpty()) return null

        var text = SCRIPT_OR_STYLE.replace(input, " ")
        text = BREAK_TAGS.replace(text, "\n")
        text = TAGS.replace(text, "")
        text = decodeEntities(text)
        text = text.replace("\r\n", "\n").replace('\u00A0', ' ')
        text = MANY_NEWLINES.replace(text, "\n\n").trim()

        if (text.length > maxLength) {
            text = text.take(maxLength).trimEnd() + "…"
        }
        return text.ifEmpty { null }
    }

    fun decodeEntities(value: String): String {
        if (!value.contains('&')) return value
        return ENTITY.replace(value) { match ->
            val token = match.groupValues[1]
            if (token.startsWith("#")) {
                val codePoint = runCatching {
                    if (token.startsWith("#x", ignoreCase = true)) {
                        token.substring(2).toInt(16)
                    } else {
                        token.substring(1).toInt(10)
                    }
                }.getOrNull()
                if (codePoint != null && codePoint in 1..0x10FFFF) {
                    String(Character.toChars(codePoint))
                } else {
                    match.value
                }
            } else {
                NAMED_ENTITIES[token.lowercase()] ?: match.value
            }
        }
    }
}
