package com.techradar.core.rank

import com.techradar.core.model.ItemKind
import com.techradar.core.model.SecurityMeta
import com.techradar.core.model.Severity
import com.techradar.core.model.TechItem
import kotlin.math.exp

/**
 * Transparent importance score in [0, 1]. Every component is deliberate:
 * credibility, freshness, how many independent sources corroborate the story,
 * how actionable the item kind is, and how strong the wording is.
 */
class ImportanceScorer(
    private val now: () -> Long = System::currentTimeMillis,
) {

    private val salienceTerms = listOf(
        "breakthrough", "first", "critical", "zero-day", "record", "launch", "acquire",
        "acquired", "acquisition", "open source", "leak", "confirms", "exclusive",
        "vulnerability", "exploited", "shutdown", "lawsuit", "price", "free",
    )

    fun score(item: TechItem): Double = score(
        reliabilityWeight = item.reliability.weight,
        publishedAt = item.publishedAt,
        corroboration = item.corroboration,
        kind = item.kind,
        meta = item.meta,
        text = item.title + " " + item.summary.orEmpty(),
    )

    fun score(
        reliabilityWeight: Double,
        publishedAt: Long,
        corroboration: Int,
        kind: ItemKind,
        meta: com.techradar.core.model.ItemMeta?,
        text: String,
    ): Double {
        val credibility = reliabilityWeight.coerceIn(0.0, 1.0)
        val ageHours = ((now() - publishedAt).coerceAtLeast(0L)) / 3_600_000.0
        val freshness = exp(-ageHours / 48.0)
        val agreement = ((corroboration - 1).coerceAtLeast(0) / 4.0).coerceIn(0.0, 1.0)
        val kindWeight = kindSalience(kind, meta)
        val salience = salienceScore(text)

        val score = credibility * 0.30 +
            freshness * 0.20 +
            agreement * 0.15 +
            kindWeight * 0.20 +
            salience * 0.15
        return ((score * 1000).toInt() / 1000.0).coerceIn(0.0, 1.0)
    }

    private fun kindSalience(kind: ItemKind, meta: com.techradar.core.model.ItemMeta?): Double =
        when (kind) {
            ItemKind.VULNERABILITY -> when {
                meta is SecurityMeta && meta.exploited -> 1.0
                meta is SecurityMeta && meta.severity == Severity.CRITICAL -> 0.95
                meta is SecurityMeta && meta.severity == Severity.HIGH -> 0.85
                else -> 0.7
            }
            ItemKind.RELEASE -> 0.78
            ItemKind.PRODUCT -> 0.72
            ItemKind.RESEARCH -> 0.7
            ItemKind.OFFER -> 0.68
            ItemKind.REPOSITORY -> 0.62
            ItemKind.NEWS -> 0.5
            ItemKind.DISCUSSION -> 0.38
        }

    private fun salienceScore(text: String): Double {
        val lower = text.lowercase()
        val hits = salienceTerms.count { lower.contains(it) }
        return (hits / 3.0).coerceIn(0.0, 1.0)
    }
}
