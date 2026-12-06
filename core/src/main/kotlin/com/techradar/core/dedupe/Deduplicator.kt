package com.techradar.core.dedupe

import com.techradar.core.text.Hash
import com.techradar.core.text.Text

/**
 * Deduplication and event clustering.
 *
 * Two levels are handled separately:
 *  - exact duplicates (same canonical URL, or the same normalised headline within two weeks)
 *  - the same event reported by several outlets, merged into one cluster so the reader sees
 *    one story with a corroboration count instead of eight copies.
 */
object Titles {

    private val STOPWORDS = setOf(
        "the", "a", "an", "and", "or", "but", "for", "with", "from", "into", "onto", "over",
        "after", "before", "about", "this", "that", "these", "those", "its", "it's", "is",
        "are", "was", "were", "be", "been", "being", "to", "of", "in", "on", "at", "by",
        "as", "new", "now", "how", "why", "what", "when", "who", "will", "can", "could",
        "would", "should", "has", "have", "had", "does", "do", "did", "not", "no", "your",
        "you", "we", "our", "they", "their", "his", "her", "more", "most", "than", "then",
        "up", "out", "off", "just", "says", "said", "report", "reports",
    )

    fun normalized(title: String): String {
        val cleaned = Text.stripPublisherSuffix(title)
            .lowercase()
            .replace(Regex("&[a-z]+;"), " ")
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned
    }

    fun tokens(title: String): Set<String> {
        val tokens = normalized(title)
            .split(' ')
            .filter { it.length > 2 && it !in STOPWORDS }
            .map { stem(it) }
        return LinkedHashSet(tokens)
    }

    private fun stem(word: String): String = when {
        word.length > 5 && word.endsWith("ing") -> word.dropLast(3)
        word.length > 4 && word.endsWith("es") -> word.dropLast(2)
        word.length > 4 && word.endsWith("ed") -> word.dropLast(2)
        word.length > 3 && word.endsWith("s") -> word.dropLast(1)
        else -> word
    }

    /** Jaccard similarity, with a containment boost for short headlines. */
    fun similarity(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val intersection = a.count { it in b }.toDouble()
        val union = (a.size + b.size - intersection)
        val jaccard = intersection / union
        val containment = intersection / minOf(a.size, b.size).toDouble()
        return maxOf(jaccard, containment * 0.92)
    }

    fun dayBucket(timestamp: Long): Long = timestamp / (24 * 60 * 60 * 1000L)
}

data class Candidate(
    val id: String,
    val title: String,
    val url: String,
    val publishedAt: Long,
    val sourceId: String,
    val clusterId: String? = null,
)

data class ClusterAssignment(val clusterId: String, val matched: Candidate?)

/**
 * Bounded memo for the pure text helpers below. A run compares every incoming headline
 * with a few hundred recent ones, so canonicalising URLs and normalising titles on each
 * comparison used to dominate collection time; each distinct string is now computed once.
 */
private class Memo<K : Any, V : Any>(private val maxEntries: Int, private val produce: (K) -> V) {

    private val entries = object : LinkedHashMap<K, V>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean =
            size > maxEntries
    }

    fun of(key: K): V = synchronized(entries) {
        entries[key] ?: produce(key).also { entries[key] = it }
    }
}

class Deduplicator(
    private val similarityThreshold: Double = 0.62,
    private val clusterWindowMs: Long = 36L * 60 * 60 * 1000,
    private val duplicateWindowMs: Long = 14L * 24 * 60 * 60 * 1000,
) {

    private val canonicalUrls = Memo(4_096) { url: String -> Text.canonicalUrl(url) }
    private val normalizedTitles = Memo(4_096) { title: String -> Titles.normalized(title) }
    private val titleTokens = Memo(4_096) { title: String -> Titles.tokens(title) }

    /** Returns the id of an existing item this one duplicates, if any. */
    fun findDuplicate(candidate: Candidate, recent: List<Candidate>): String? {
        val canonical = canonicalUrls.of(candidate.url)
        val candidateTitle = normalizedTitles.of(candidate.title)
        for (existing in recent) {
            if (existing.id == candidate.id) return existing.id
            if (canonicalUrls.of(existing.url) == canonical) return existing.id
            val withinWindow = kotlin.math.abs(existing.publishedAt - candidate.publishedAt) <= duplicateWindowMs
            if (withinWindow && normalizedTitles.of(existing.title) == candidateTitle) return existing.id
        }
        return null
    }

    /**
     * Returns the cluster this candidate belongs to, and the item it matched (if any).
     * Cross-source syndication of the same event lands in one cluster; unrelated stories
     * with similar wording stay separate because the time window is tight.
     */
    fun assign(candidate: Candidate, recent: List<Candidate>): ClusterAssignment {
        val tokens = titleTokens.of(candidate.title)
        var best: Candidate? = null
        var bestScore = 0.0
        for (existing in recent) {
            if (existing.id == candidate.id) continue
            if (kotlin.math.abs(existing.publishedAt - candidate.publishedAt) > clusterWindowMs) continue
            val score = Titles.similarity(tokens, titleTokens.of(existing.title))
            if (score > bestScore) {
                bestScore = score
                best = existing
            }
        }
        val match = best
        if (match != null && bestScore >= similarityThreshold) {
            val cluster = match.clusterId
                ?: "c-${Hash.fnv1a(Titles.normalized(match.title)).toULong().toString(16)}"
            return ClusterAssignment(cluster, match)
        }
        val cluster = "c-" +
            Hash.fnv1a(Titles.normalized(candidate.title) + ":" + Titles.dayBucket(candidate.publishedAt))
                .toULong().toString(16)
        return ClusterAssignment(cluster, null)
    }

    fun assignCluster(candidate: Candidate, recent: List<Candidate>): String =
        assign(candidate, recent).clusterId
}
