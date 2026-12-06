package com.techradar.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Where a signal came from, which drives how much we trust it. */
enum class SourceKind {
    /** Vendor / lab / project blog or newsroom. */
    OFFICIAL,
    NEWS,
    COMMUNITY,
    REPOSITORY,
    SECURITY_DB,
    RESEARCH,
    AGGREGATOR,
    DEALS,
}

/**
 * Credibility tiers. Official statements must never be presented with the same
 * weight as leaks or forum chatter, so every item carries its tier end to end.
 */
enum class Reliability(val weight: Double) {
    OFFICIAL(1.00),
    ESTABLISHED(0.82),
    COMMUNITY(0.55),
    UNVERIFIED(0.28),
}

enum class ItemKind {
    NEWS,
    RELEASE,
    REPOSITORY,
    VULNERABILITY,
    OFFER,
    PRODUCT,
    RESEARCH,
    DISCUSSION,
}

enum class SourceEngine {
    RSS,
    HACKER_NEWS,
    GITHUB_SEARCH,
    GITLAB_SEARCH,
    NVD,
    CISA_KEV,
}

enum class Severity {
    CRITICAL,
    HIGH,
    MEDIUM,
    LOW,
    NONE;

    companion object {
        fun fromCvss(score: Double?): Severity = when {
            score == null -> NONE
            score >= 9.0 -> CRITICAL
            score >= 7.0 -> HIGH
            score >= 4.0 -> MEDIUM
            score > 0.0 -> LOW
            else -> NONE
        }
    }
}

enum class TopicOrigin { SEED, DISCOVERED }

/** A trackable technology domain. Discovered topics are stored exactly like seeded ones. */
data class Topic(
    val id: String,
    val label: String,
    val labelAr: String,
    val keywords: List<String> = emptyList(),
    val parent: String? = null,
    val origin: TopicOrigin = TopicOrigin.SEED,
    val firstSeenAt: Long = 0L,
)

data class Source(
    val id: String,
    val name: String,
    val homepage: String,
    val engine: SourceEngine,
    /** Feed URL for RSS, or the query/endpoint descriptor for API engines. */
    val endpoint: String,
    val kind: SourceKind,
    val reliability: Reliability,
    val language: String,
    val topics: List<String> = emptyList(),
    val notes: String? = null,
    /** Conditional-GET validators from the last successful fetch, when the server sent any. */
    val etag: String? = null,
    val lastModified: String? = null,
)

/** A single entry as parsed from a feed, before classification and storage. */
data class RawEntry(
    val title: String,
    val link: String,
    val summary: String? = null,
    val publishedAt: Long,
    val imageUrl: String? = null,
    val language: String? = null,
    val hints: List<String> = emptyList(),
    val meta: ItemMeta? = null,
)

@Serializable
sealed interface ItemMeta

@Serializable
@SerialName("repo")
data class RepoMeta(
    val owner: String,
    val stars: Int,
    val forks: Int,
    val language: String? = null,
    val license: String? = null,
    val trendingScore: Double = 0.0,
    val repoTopics: List<String> = emptyList(),
) : ItemMeta

@Serializable
@SerialName("security")
data class SecurityMeta(
    val cveId: String? = null,
    val cvss: Double? = null,
    val severity: Severity = Severity.NONE,
    val exploited: Boolean = false,
    val affected: List<String> = emptyList(),
    val fixedVersion: String? = null,
    val vendor: String? = null,
) : ItemMeta

@Serializable
@SerialName("release")
data class ReleaseMeta(
    val version: String,
    val channel: String = "stable",
) : ItemMeta

@Serializable
@SerialName("offer")
data class OfferMeta(
    val provider: String,
    val offerKind: String,
    val endsAt: Long? = null,
    val verified: Boolean = false,
) : ItemMeta

data class Classification(
    val topics: List<String>,
    val primary: String,
    val kind: ItemKind,
    val tags: List<String>,
    val confidence: Double,
)

/** The unit the whole app works with: one classified, deduplicated, scored signal. */
data class TechItem(
    val id: String,
    val title: String,
    val summary: String?,
    val url: String,
    val imageUrl: String?,
    val sourceId: String,
    val sourceName: String,
    val sourceKind: SourceKind,
    val reliability: Reliability,
    val language: String,
    val publishedAt: Long,
    val fetchedAt: Long,
    val kind: ItemKind,
    val topics: List<String>,
    val primaryTopic: String,
    val tags: List<String>,
    val importance: Double,
    val clusterId: String,
    val corroboration: Int = 1,
    val meta: ItemMeta? = null,
)

enum class OfferState { UPCOMING, AVAILABLE, ENDING_SOON, ENDED, UNVERIFIED }

enum class OfferKind { FREE_TIER, TRIAL, CREDIT, DISCOUNT, BETA, EDUCATION, OTHER }

data class Offer(
    val id: String,
    val provider: String,
    val title: String,
    val summary: String?,
    val kind: OfferKind,
    val url: String,
    val sourceId: String,
    val originalPrice: String? = null,
    val currentPrice: String? = null,
    val startsAt: Long? = null,
    val endsAt: Long? = null,
    val terms: String? = null,
    val regions: List<String> = emptyList(),
    val verifiedAt: Long? = null,
    val firstSeenAt: Long,
    val lastSeenAt: Long,
)
