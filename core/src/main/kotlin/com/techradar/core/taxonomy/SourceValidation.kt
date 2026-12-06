package com.techradar.core.taxonomy

import java.net.URI

/**
 * Validation for user supplied feed URLs. The app only ever talks to verified HTTPS hosts,
 * so a custom source must clear the same bar: no plaintext HTTP, no embedded credentials,
 * no loopback or LAN addresses (a phone has no business being pointed at 192.168.x.x), and
 * an address that actually looks like a feed.
 */
object SourceValidation {

    const val MAX_LENGTH = 500

    sealed interface Verdict {
        data object Valid : Verdict
        data class Invalid(val reason: String) : Verdict
    }

    /** Returns a canonical https URL (lowercase host, no trailing slash, no fragment). */
    fun normalize(raw: String): String? {
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val port = if (uri.port != -1) ":${uri.port}" else ""
        val path = uri.rawPath.orEmpty().trimEnd('/').ifEmpty { "/" }
        val query = uri.rawQuery?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()
        return "$scheme://$host$port$path$query"
    }

    fun check(raw: String): Verdict {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return Verdict.Invalid("الرابط فارغ")
        if (trimmed.length > MAX_LENGTH) return Verdict.Invalid("الرابط طويل جداً")
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return Verdict.Invalid("الرابط غير صالح")
        val scheme = uri.scheme?.lowercase()
            ?: return Verdict.Invalid("الرابط يجب أن يبدأ بـ https://")
        if (scheme != "https") return Verdict.Invalid("الرابط يجب أن يبدأ بـ https://")
        if (uri.userInfo != null) return Verdict.Invalid("الرابط يحتوي بيانات دخول")
        val host = uri.host?.lowercase()
        if (host.isNullOrBlank() || !host.contains('.')) {
            return Verdict.Invalid("الرابط بلا مضيف صالح")
        }
        if (isPrivateHost(host)) return Verdict.Invalid("لا يُسمح بمصادر من الشبكة المحلية")
        return Verdict.Valid
    }

    /** True when the URL path/query looks like an RSS or Atom feed rather than a web page. */
    fun looksLikeFeed(url: String): Boolean {
        val lower = url.lowercase()
        val withoutScheme = lower.substringAfter("://", lower)
        val pathAndQuery = withoutScheme.substringAfter('/', "")
        val path = pathAndQuery.substringBefore('?')
        if (listOf(".xml", ".rss", ".atom", ".rdf").any { path.endsWith(it) }) return true
        if (Regex("(^|/)(feed|feeds|rss|atom)(/|$)").containsMatchIn(path)) return true
        if (withoutScheme.startsWith("feeds.") || withoutScheme.startsWith("rss.")) return true
        return lower.contains("format=rss") || lower.contains("feed=rss") || lower.contains("/rss/")
    }

    fun isPrivateHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".localhost")) return true
        if (host.endsWith(".local") || host.endsWith(".internal") || host.endsWith(".lan")) return true
        // URI keeps IPv6 literals bracketed: [::1], [fe80::1], [fd00::1].
        if (host.startsWith("[")) {
            val v6 = host.removePrefix("[").removeSuffix("]").lowercase()
            return v6 == "::1" || v6 == "::" ||
                v6.startsWith("fe80") || v6.startsWith("fc") || v6.startsWith("fd")
        }
        val parts = host.split('.')
        if (parts.size == 4) {
            val octets = parts.map { it.toIntOrNull() ?: return false }
            if (octets.any { it !in 0..255 }) return false
            val (a, b) = octets
            return a == 0 || a == 10 || a == 127 ||
                (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) ||
                a >= 224
        }
        return false
    }
}
