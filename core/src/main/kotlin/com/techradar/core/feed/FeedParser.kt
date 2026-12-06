package com.techradar.core.feed

import com.techradar.core.model.RawEntry
import com.techradar.core.text.Text
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** RSS 2.0 and Atom parser. Tolerant by design: real feeds break the spec constantly. */
object FeedParser {

    fun parse(xml: String, fallbackLanguage: String?, now: Long = System.currentTimeMillis()): List<RawEntry> {
        if (xml.isBlank()) return emptyList()
        val document = runCatching {
            Jsoup.parse(xml, "", Parser.xmlParser())
        }.getOrNull() ?: return emptyList()

        val nodes = document.select("item").ifEmpty { document.select("entry") }
        return nodes.mapNotNull { node -> parseEntry(node, xml, fallbackLanguage, now) }
    }

    private fun parseEntry(node: Element, rawXml: String, fallbackLanguage: String?, now: Long): RawEntry? {
        val title = Text.stripHtml(node.childText("title")).ifBlank { return null }
        val link = extractLink(node, rawXml) ?: return null
        val summaryRaw = firstNonBlank(
            node.childText("description"),
            node.childText("summary"),
            node.childText("content"),
            node.tagTextEndingWith("encoded"),
        )
        val summary = Text.cleanSummary(summaryRaw, title)?.let { Text.truncate(it, 600) }
        val published = firstNonBlank(
            node.childText("pubDate"),
            node.childText("published"),
            node.childText("updated"),
            node.tagTextEndingWith("date"),
            node.childText("lastBuildDate"),
        )
        val publishedAt = FeedDateParser.parse(published, now)
        val image = extractImage(node, summaryRaw, link)
        val documentLang = node.ownerDocument()?.selectFirst("rss")?.attr("xml:lang").orEmpty()
        val hintedLanguage = node.attr("xml:lang")
            .ifBlank { documentLang }
            .ifBlank { fallbackLanguage.orEmpty() }
            .takeIf { it.length in 2..8 }
        return RawEntry(
            title = Text.collapse(title),
            link = link,
            summary = summary,
            publishedAt = if (publishedAt > now + 86_400_000L) now else publishedAt,
            imageUrl = image,
            language = hintedLanguage,
        )
    }

    private fun extractLink(node: Element, rawXml: String): String? {
        val atomLink = node.select("link").firstOrNull { element ->
            val rel = element.attr("rel")
            rel.isEmpty() || rel == "alternate"
        }?.attr("href")?.takeIf { it.startsWith("http") }
        if (atomLink != null) return atomLink
        val plain = node.childText("link").trim()
        if (plain.startsWith("http")) return plain
        val guid = node.childText("guid").trim()
        if (guid.startsWith("http")) return guid
        // Google News wraps links inside the description on some responses.
        return Regex("""https?://[^\s"'<>]+""").find(rawXml)?.value
            ?.takeIf { plain.isBlank() }
    }

    private fun extractImage(node: Element, summaryHtml: String?, link: String): String? {
        val candidates = mutableListOf<String>()
        node.select("enclosure").forEach { candidates += it.attr("url") }
        node.select("[url]").forEach { element ->
            if (element.tagName().contains("content") || element.tagName().contains("thumbnail")) {
                candidates += element.attr("url")
            }
        }
        Regex("""<img[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(summaryHtml.orEmpty())
            ?.groupValues
            ?.getOrNull(1)
            ?.let { candidates += it }
        return candidates.firstOrNull { it.startsWith("http") && looksLikeImage(it) }
    }

    private fun looksLikeImage(url: String): Boolean {
        val path = url.substringBefore('?').lowercase()
        return path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png") ||
            path.endsWith(".webp") || path.endsWith(".gif") || path.contains("image")
    }

    private fun Element.childText(tag: String): String =
        select(tag).firstOrNull()?.text().orEmpty()

    private fun Element.tagTextEndingWith(suffix: String): String =
        allElements.firstOrNull { it.tagName().substringAfter(':').equals(suffix, ignoreCase = true) }
            ?.text()
            .orEmpty()

    private fun firstNonBlank(vararg values: String): String =
        values.firstOrNull { it.isNotBlank() }.orEmpty()
}

object FeedDateParser {

    private val rfc1123 = DateTimeFormatter.RFC_1123_DATE_TIME
    private val isoOffset = DateTimeFormatter.ISO_OFFSET_DATE_TIME
    private val isoInstant = DateTimeFormatter.ISO_INSTANT
    private val dateOnly = DateTimeFormatter.ISO_LOCAL_DATE
    private val custom = listOf(
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd HH:mm:ss",
        "dd MMM yyyy HH:mm:ss Z",
        // Feeds frequently publish the wrong weekday (or none); these patterns ignore it
        // entirely, after the weekday prefix has been cut off below.
        "dd MMM yyyy HH:mm:ss zzz",
        "d MMM yyyy HH:mm:ss zzz",
        "dd MMM yyyy HH:mm:ss Z",
        "d MMM yyyy HH:mm:ss Z",
        "dd MMM yyyy HH:mm zzz",
        "dd MMM yyyy",
    ).map { pattern -> DateTimeFormatter.ofPattern(pattern, Locale.US) }

    private val weekdayPrefix = Regex("^[A-Za-z]{3,9},\\s+")

    fun parse(raw: String?, fallback: Long): Long {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return fallback
        val withoutWeekday = value.replaceFirst(weekdayPrefix, "")
        runCatching { return ZonedDateTime.parse(value, rfc1123).toInstant().toEpochMilli() }
        runCatching { return ZonedDateTime.parse(value, isoOffset).toInstant().toEpochMilli() }
        runCatching { return Instant.parse(value).toEpochMilli() }
        runCatching { return Instant.parse(withoutWeekday).toEpochMilli() }
        for (formatter in custom) {
            runCatching { return ZonedDateTime.parse(value, formatter).toInstant().toEpochMilli() }
            runCatching { return ZonedDateTime.parse(withoutWeekday, formatter).toInstant().toEpochMilli() }
        }
        runCatching {
            return LocalDate.parse(value, dateOnly).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        runCatching {
            return LocalDate.parse(value.substringBefore('T'), dateOnly)
                .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        return fallback
    }
}
