package com.techradar.core.classify

import com.techradar.core.model.Classification
import com.techradar.core.model.ItemKind
import com.techradar.core.model.ItemMeta
import com.techradar.core.model.OfferMeta
import com.techradar.core.model.ReleaseMeta
import com.techradar.core.model.RepoMeta
import com.techradar.core.model.SecurityMeta
import com.techradar.core.model.SourceKind
import com.techradar.core.model.Topic
import com.techradar.core.model.TopicOrigin
import com.techradar.core.taxonomy.Brands
import com.techradar.core.taxonomy.SeedTopics
import com.techradar.core.text.WordScan

/**
 * Multi-label keyword classifier over the live topic table. Topics are data, not an enum,
 * so a topic discovered at runtime is classified exactly like a seeded one. Anything that
 * matches nothing falls back to [SeedTopics.general] instead of being discarded.
 */
class Classifier(topics: List<Topic> = SeedTopics.all) {

    /** Words that are decisive only in context (a character called Agent, a text cursor). */
    private val ambiguousKeywords = setOf("agent", "cursor")

    /** Terms the discovery engine proposed; they file stories but never become a primary. */
    private val discoveredIds: Set<String> = topics
        .filter { it.origin == TopicOrigin.DISCOVERED }
        .map { it.id }
        .toSet()

    private val compiled: List<CompiledTopic> = topics
        .filter { it.keywords.isNotEmpty() }
        .map { topic ->
            CompiledTopic(
                topic = topic,
                keywords = topic.keywords.map { keyword ->
                    CompiledKeyword(keyword = keyword.lowercase(), weight = keywordWeight(keyword))
                },
            )
        }

    private val cvePattern = Regex("""CVE-\d{4}-\d{4,7}""", RegexOption.IGNORE_CASE)
    private val versionPattern = Regex("""\bv?\d{1,3}(\.\d{1,3}){1,3}(-(rc|beta|alpha|dev)\d*)?\b""", RegexOption.IGNORE_CASE)
    private val percentPattern = Regex("""\d{1,3}%""")
    private val pricePattern = Regex("""\b(price|cost|discount|off)\b""", RegexOption.IGNORE_CASE)
    private val offerPattern = Regex(
        """\b(free tier|free trial|free credits?|no cost|% off|discount|coupon|giveaway|promo|open beta|early access|waived)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val releasePattern = Regex(
        """\b(releases?|released|launch(es|ed|ing)?|ships?|now available|generally available|general availability|rolls out|v\d+\.\d+)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val researchPattern = Regex(
        """\b(paper|preprint|study|arxiv|researchers?|journal|peer-reviewed)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val productPattern = Regex(
        """\b(announc(e|es|ed|ing)|unveil(s|ed)?|introduc(e|es|ed|ing)|debuts?|teaser|leak(s|ed)?)\b""",
        RegexOption.IGNORE_CASE,
    )

    // Company recognition lives in the shared catalogue, so the tagger and the company
    // tracker can never drift apart. The lower-cased form is precomputed once because a
    // sync matches every brand against every headline.
    private val brands: List<Pair<String, String>> = Brands.all.map { it to it.lowercase() }

    private val modelTags = listOf(
        "gpt-5", "gpt-4", "gpt-4o", "o1", "o3", "o4-mini", "claude", "gemini", "llama",
        "qwen", "deepseek", "grok", "mistral", "mixtral", "phi", "gemma", "command",
        "stable diffusion", "flux", "midjourney", "sora", "whisper", "llava",
    ).map { it.lowercase() }

    fun classify(
        title: String,
        summary: String?,
        hints: List<String> = emptyList(),
        sourceKind: SourceKind? = null,
        meta: ItemMeta? = null,
    ): Classification {
        val titleText = title.lowercase()
        val bodyText = (summary ?: "").lowercase()
        val fullText = "$titleText $bodyText"

        val scores = mutableMapOf<String, Double>()
        for (topic in compiled) {
            var score = 0.0
            var distinctKeywords = 0
            for (keyword in topic.keywords) {
                val titleHits = keyword.hits(titleText)
                val bodyHits = keyword.hits(bodyText)
                if (titleHits + bodyHits > 0) distinctKeywords++
                score += titleHits * 3.0 * keyword.weight
                score += bodyHits * 1.0 * keyword.weight
            }
            if (score > 0.0) {
                // Breadth of evidence beats a single lucky phrase: a topic matched by two
                // different keywords is a better primary than one repeated keyword.
                val breadth = 1.0 + 0.08 * (distinctKeywords - 1).coerceAtLeast(0)
                scores[topic.topic.id] = score * breadth
            }
        }

        val ranked = scores.entries.sortedWith(
            compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key },
        )
        val best = ranked.firstOrNull()
        val confident = best != null && best.value >= 2.5
        // Source topics are a fallback, never a boost: a hardware site publishing an AI
        // story must classify as AI, while a repo whose headline matches nothing still
        // lands in the domain its source covers.
        val selected = when {
            confident -> ranked
                .filter { it.value >= maxOf(2.5, best.value * 0.45) }
                .take(3)
                .map { it.key }
            hints.isNotEmpty() -> hints.distinct().take(2)
            else -> listOf(SeedTopics.general.id)
        }
        val confidence = when {
            confident -> (best.value / 14.0).coerceIn(0.0, 1.0)
            hints.isNotEmpty() -> 0.25
            else -> 0.0
        }

        // A trend must open real stories, so an item is filed under every discovered term
        // it mentions even when a curated domain wins the primary slot.
        val filed = (
            selected + ranked.map { it.key }.filter { it in discoveredIds }.take(2)
            ).distinct()

        val tags = linkedSetOf<String>()
        cvePattern.findAll(title).forEach { tags += it.value.uppercase() }
        cvePattern.findAll(summary.orEmpty()).take(3).forEach { tags += it.value.uppercase() }
        versionPattern.findAll(title).take(2).forEach { tags += it.value }
        brands.forEach { (label, needle) -> if (WordScan.contains(fullText, needle)) tags += label }
        modelTags.forEach { model -> if (WordScan.contains(fullText, model)) tags += model }

        val kind = detectKind(title, summary, sourceKind, meta, fullText, selected)
        return Classification(
            topics = filed,
            primary = filed.first(),
            kind = kind,
            tags = tags.take(8).toList(),
            confidence = confidence,
        )
    }

    private fun detectKind(
        title: String,
        summary: String?,
        sourceKind: SourceKind?,
        meta: ItemMeta?,
        text: String,
        topics: List<String>,
    ): ItemKind = when {
        meta is SecurityMeta || cvePattern.containsMatchIn(title) -> ItemKind.VULNERABILITY
        meta is RepoMeta || sourceKind == SourceKind.REPOSITORY -> ItemKind.REPOSITORY
        meta is OfferMeta -> ItemKind.OFFER
        "offers" in topics && offerPattern.containsMatchIn(text) -> ItemKind.OFFER
        sourceKind == SourceKind.RESEARCH || researchPattern.containsMatchIn(text) -> ItemKind.RESEARCH
        meta is ReleaseMeta || releasePattern.containsMatchIn(title) -> ItemKind.RELEASE
        detectVersionRelease(title) -> ItemKind.RELEASE
        sourceKind == SourceKind.COMMUNITY -> ItemKind.DISCUSSION
        productPattern.containsMatchIn(title) -> ItemKind.PRODUCT
        else -> ItemKind.NEWS
    }

    private fun detectVersionRelease(title: String): Boolean {
        val version = versionPattern.find(title) ?: return false
        if (version.value.length < 3) return false
        return !percentPattern.containsMatchIn(title) && !pricePattern.containsMatchIn(title)
    }

    private fun keywordWeight(keyword: String): Double = when {
        keyword in ambiguousKeywords -> 0.6
        keyword.contains(' ') -> 1.5
        // Two-letter tokens (vr, ar, os) are ambiguous; everything else is matched on
        // word boundaries already, so short but decisive tokens (gpt, cve, 5g) keep full weight.
        keyword.length <= 2 -> 0.7
        else -> 1.0
    }

    private class CompiledKeyword(val keyword: String, val weight: Double) {

        /** Counts boundary occurrences, capped so one repeated word cannot dominate. */
        fun hits(haystack: String): Int = WordScan.hits(haystack, keyword, 2)
    }

    private class CompiledTopic(val topic: Topic, val keywords: List<CompiledKeyword>)
}
