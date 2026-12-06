package com.techradar.core.discovery

import com.techradar.core.model.Source
import com.techradar.core.model.SourceEngine
import com.techradar.core.model.SourceKind
import com.techradar.core.model.Reliability
import com.techradar.core.model.Topic
import com.techradar.core.model.TopicOrigin
import com.techradar.core.taxonomy.Brands
import org.jsoup.Jsoup
import java.net.URI

data class Headline(val sourceId: String, val title: String)

/**
 * Detects emerging terms from real coverage instead of a fixed category list:
 * a capitalised token that keeps appearing across independent sources and is not already
 * described by an existing topic becomes a proposed topic.
 */
class TopicDiscovery(
    existingTopics: List<Topic>,
    private val minDistinctSources: Int = 2,
    private val minOccurrences: Int = 3,
) {

    private val knownKeywords: Set<String> = existingTopics
        .flatMap { it.keywords + it.label + it.labelAr + it.id }
        .map { it.lowercase() }
        .toSet()

    private val noise = NOISE_WORDS

    companion object {
        /** Capitalised generic words that are not technology domains. */
        private val NOISE_WORDS: Set<String> = setOf(
            "the", "and", "for", "with", "new", "how", "why", "what", "when", "this", "that",
            "you", "your", "its", "from", "into", "after", "before", "now", "today", "week",
            "best", "top", "more", "most", "first", "last", "next", "will", "can", "could",
            "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
            "january", "february", "march", "april", "may", "june", "july", "august",
            "september", "october", "november", "december", "update", "review", "deal",
            "data", "security", "privacy", "internet", "software", "hardware", "computer",
            "phone", "mobile", "app", "apps", "web", "server", "code", "tech", "technology",
            "system", "systems", "platform", "network", "digital", "world", "global", "market",
            "business", "company", "users", "research", "report", "reports", "launch", "version",
            "beta", "model", "models", "agent", "agents", "api", "gpu", "cpu", "android",
            "windows", "linux", "cloud", "chip", "chips", "ai",
            "pro", "max", "plus", "mini", "ultra", "air", "note", "edge", "one", "two",
            "three", "four", "five", "six", "seven", "eight", "nine", "ten", "building",
            "super", "great", "big", "small", "high", "low", "open", "free", "paid", "old",
            "people", "time", "year", "years", "day", "days", "month", "week", "today",
            "build", "here", "are", "was", "were", "has", "have", "had", "not", "but",
            "all", "any", "own", "out", "off", "over", "under", "about", "just", "still",
            // Sentence-start verbs and plain grammar that used to become "trends" because
            // most feeds title-case every word.
            "introducing", "introduces", "announcing", "announces", "launching", "launches",
            "unveils", "reveals", "shipping", "ships", "built", "says", "said", "run",
            "running", "gets", "get", "makes", "make", "brings", "bring", "wants", "needs",
            "man", "men", "woman", "women", "open-source", "here", "there", "these", "those",
            "only", "also", "even", "much", "many", "some", "such", "very", "well", "back",
            "down", "way", "ways", "thing", "things", "part", "parts", "case", "cases",
            // Contraction stems the tokenizer can see before the apostrophe.
            "don", "doesn", "isn", "aren", "wasn", "weren", "won", "couldn", "wouldn",
            "shouldn", "haven", "hasn", "hadn",
            // Ordinary headline vocabulary that used to be read as a name because it was
            // capitalised in title-case feeds.
            "release", "releases", "released", "critical", "guide", "game", "games",
            "store", "play", "price", "prices", "deal", "deals", "sale", "review",
            "reviews", "update", "updates", "report", "reports", "announced", "announces",
            "version", "preview", "support", "feature", "features", "latest", "upcoming",
        )

        fun isNoiseWord(token: String): Boolean = token.trim().lowercase() in NOISE_WORDS
    }

    fun discover(headlines: List<Headline>, limit: Int = 4, now: Long = System.currentTimeMillis()): List<Topic> {
        val occurrences = mutableMapOf<String, MutableSet<String>>()
        val display = mutableMapOf<String, String>()
        // Capital letters at the start of a headline are grammar, not a name. A term only
        // counts as a name once it also appears capitalised mid-headline somewhere; without
        // this, "Introducing" and "Says" were proposed as technologies.
        val midHeadline = mutableSetOf<String>()
        // A real name keeps its capital even in sentence-case headlines; an ordinary word
        // shows up in lower case somewhere in the corpus. That is the difference between
        // "Mac" and "Releases".
        val lowerCase = mutableSetOf<String>()
        val word = Regex("""\b[a-z]{3,24}\b""")
        for (headline in headlines) {
            word.findAll(headline.title).forEach { lowerCase += it.value }
            val matches = Regex("""\b([A-Z][A-Za-z0-9.+-]{2,24})\b|\b([A-Z]{2,6})\b""")
                .findAll(headline.title)
            for (match in matches) {
                val raw = match.value.trim('.', '-', '+')
                if (raw.length < 3) continue
                // "Don't" must not become the trend "Don".
                val next = headline.title.getOrNull(match.range.last + 1)
                if (next == '\'' || next == '\u2019') continue
                val key = raw.lowercase()
                if (match.range.first > 0) midHeadline += key
                // Companies already have their own index: proposing "Google" as a new
                // technology domain would duplicate the company tracker as noise.
                if (key in noise || key in knownKeywords || key in Brands.known) continue
                if (raw.all { it.isDigit() }) continue
                occurrences.getOrPut(key) { linkedSetOf() }.add(headline.sourceId)
                display.putIfAbsent(key, raw)
            }
        }
        return occurrences.entries
            .filter { (_, sources) -> sources.size >= minDistinctSources }
            .sortedWith(
                compareByDescending<Map.Entry<String, MutableSet<String>>> { it.value.size }
                    .thenByDescending { entry -> headlines.count { it.title.contains(display.getValue(entry.key), ignoreCase = false) } },
            )
            .take(limit)
            .mapNotNull { (key, sources) ->
                if (key !in midHeadline || key in lowerCase) return@mapNotNull null
                val label = display[key] ?: return@mapNotNull null
                if (sources.size < minDistinctSources) return@mapNotNull null
                val count = headlines.count { it.title.contains(label, ignoreCase = false) }
                if (count < minOccurrences) return@mapNotNull null
                Topic(
                    id = "x-" + key.replace(Regex("[^a-z0-9]+"), "-").trim('-'),
                    label = label,
                    labelAr = label,
                    keywords = listOf(key),
                    origin = TopicOrigin.DISCOVERED,
                    firstSeenAt = now,
                )
            }
    }
}

/**
 * Finds the RSS/Atom feed advertised by an HTML page, so a newly noticed site becomes a
 * real source instead of a guessed URL.
 */
object FeedAutodiscovery {

    fun feedUrl(html: String, pageUrl: String): String? {
        val document = runCatching { Jsoup.parse(html, pageUrl) }.getOrNull() ?: return null
        val candidates = document.select("link[rel~=(?i)alternate]")
            .filter { element ->
                val type = element.attr("type").lowercase()
                type.contains("rss") || type.contains("atom") || type.contains("xml")
            }
            .mapNotNull { it.attr("href").takeIf { href -> href.isNotBlank() } }
        return candidates.firstOrNull()?.let { resolve(pageUrl, it) }
    }

    fun proposal(html: String, pageUrl: String, name: String, reliability: Reliability = Reliability.UNVERIFIED): Source? {
        val feed = feedUrl(html, pageUrl) ?: return null
        val host = runCatching { URI(feed).host }.getOrNull() ?: "source"
        return Source(
            id = "discovered-" + host.replace(Regex("[^a-zA-Z0-9]+"), "-").lowercase(),
            name = name,
            homepage = pageUrl,
            engine = SourceEngine.RSS,
            endpoint = feed,
            kind = SourceKind.NEWS,
            reliability = reliability,
            language = "en",
            notes = "اكتُشف تلقائياً — يحتاج تحققاً قبل الاعتماد",
        )
    }

    private fun resolve(base: String, href: String): String? = runCatching {
        URI(base).resolve(href).toString()
    }.getOrNull()
}
