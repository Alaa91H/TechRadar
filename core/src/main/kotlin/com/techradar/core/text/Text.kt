package com.techradar.core.text

import java.net.URI

private val BLOCK_TAGS = setOf("p", "br", "div", "li", "h1", "h2", "h3", "h4", "tr", "section")
private val WHITESPACE = Regex("\\s+")
private val WORDPRESS_FOOTER = Regex("""(?is)\s*(?:the post\b.*?)?appeared first on\b.*$""")
private val READ_MORE_SUFFIX = Regex("""(?is)\s*(continue reading|read more|read the full story)\b.*$""")
private val TRACKING_PARAMS = setOf(
    "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
    "fbclid", "gclid", "ref", "ref_src", "source",
)

object Text {

    /** HTML to plain text without pulling in a parser for the common case. */
    fun stripHtml(html: String?): String {
        if (html.isNullOrBlank()) return ""
        val withBreaks = html
            .replace(Regex("(?i)<(script|style)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?i)<br\\s*/?>"), " ")
            .replace(Regex("(?i)</(p|div|li|h[1-6])>"), " ")
        val decoded = withBreaks
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace(Regex("&#(\\d+);")) { match ->
                match.groupValues[1].toIntOrNull()?.let { code ->
                    runCatching { String(Character.toChars(code)) }.getOrDefault("")
                } ?: ""
            }
        return decoded.replace(WHITESPACE, " ").trim()
    }

    fun collapse(value: String): String = value.replace(WHITESPACE, " ").trim()

    /**
     * Cleans a feed description: many publishers repeat the headline, then append
     * "The post … appeared first on …" or a read-more stub. Left in, the repeated
     * headline doubles every keyword hit and skews classification.
     */
    fun cleanSummary(rawHtml: String?, title: String): String? {
        if (rawHtml.isNullOrBlank()) return null
        var text = stripHtml(rawHtml)
        text = text.replace(WORDPRESS_FOOTER, " ").replace(READ_MORE_SUFFIX, " ")
        val head = title.trim()
        if (head.length >= 12 && text.length > head.length &&
            text.startsWith(head, ignoreCase = true)
        ) {
            text = text.substring(head.length)
        }
        val cleaned = collapse(text).trimStart('.', ':', '-', '—', ' ')
        return cleaned.ifBlank { null }
    }

    fun truncate(value: String, max: Int, ellipsis: String = "…"): String {
        val clean = collapse(value)
        if (clean.length <= max) return clean
        val cut = clean.take(max).substringBeforeLast(' ', clean.take(max))
        return cut.trimEnd(' ', ',', ';', '.') + ellipsis
    }

    /** Trims the " - Publisher" suffix that aggregators append to headlines. */
    fun stripPublisherSuffix(title: String): String {
        val marker = title.lastIndexOf(" - ")
        if (marker < 15) return title
        val suffix = title.substring(marker + 3).trim()
        val head = title.substring(0, marker).trim()
        val headWords = head.split(' ').count { it.isNotBlank() }
        val suffixWords = suffix.split(' ').count { it.isNotBlank() }
        // Require a real headline before the separator: "OpenAI - a research lab…" keeps
        // its dash, while "OpenAI launches GPT-5 - The Verge" loses the publisher.
        val looksLikePublisher = headWords >= 3 &&
            suffix.length in 2..40 &&
            suffixWords in 1..5 &&
            !suffix.endsWith(".")
        return if (looksLikePublisher) head else title
    }

    /** Drops tracking parameters so the same article resolves to one canonical URL. */
    fun canonicalUrl(raw: String): String {
        val trimmed = raw.trim()
        val parsed = runCatching { URI(trimmed).toURL() }.getOrNull() ?: return trimmed
        val kept = parsed.query
            ?.split('&')
            ?.filterNot { it.isBlank() }
            ?.filterNot { pair ->
                val key = pair.substringBefore('=')
                key.lowercase() in TRACKING_PARAMS
            }
            ?.joinToString("&")
            .orEmpty()
        val path = parsed.path.trimEnd('/').ifEmpty { "/" }
        val port = if (parsed.port > 0 && parsed.port != parsed.defaultPort) ":${parsed.port}" else ""
        return buildString {
            append(parsed.protocol).append("://")
            append(parsed.host.lowercase().removePrefix("www.")).append(port).append(path)
            if (kept.isNotEmpty()) append('?').append(kept)
        }
    }

    fun host(raw: String): String? = runCatching { URI(raw).toURL().host.lowercase().removePrefix("www.") }.getOrNull()

    fun stableId(vararg parts: String): String = Hash.sha1(parts.joinToString("\u241F"))

    fun relativeTime(publishedAt: Long, now: Long): String {
        val delta = (now - publishedAt).coerceAtLeast(0L)
        val minute = 60_000L
        val hour = 60 * minute
        val day = 24 * hour
        return when {
            delta < minute -> "الآن"
            delta < hour -> "${delta / minute} د"
            delta < day -> "${delta / hour} س"
            delta < 30 * day -> "${delta / day} ي"
            else -> "${delta / (30 * day)} شهر"
        }
    }
}

object Hash {
    fun sha1(value: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-1").digest(value.toByteArray())
        return digest.joinToString("") { byte -> "%02x".format(byte) }
    }

    fun fnv1a(value: String): Long {
        var hash = 0xcbf29ce484222325uL
        for (byte in value.toByteArray()) {
            hash = hash xor byte.toUByte().toULong()
            hash *= 0x100000001b3uL
        }
        return hash.toLong()
    }
}
