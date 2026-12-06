package com.techradar.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "items",
    indices = [
        Index("publishedAt"),
        // The smart feed orders the whole table by score before applying the page limit.
        Index("importance"),
        Index("primaryTopic"),
        Index("clusterId"),
        Index("favorite"),
        Index("kind"),
    ],
)
data class ItemEntity(
    @PrimaryKey val id: String,
    val title: String,
    val summary: String?,
    val url: String,
    val imageUrl: String?,
    val sourceId: String,
    val sourceName: String,
    val sourceKind: String,
    val reliability: String,
    val language: String,
    val publishedAt: Long,
    val fetchedAt: Long,
    val kind: String,
    val primaryTopic: String,
    /** Comma separated topic ids. */
    val topics: String,
    val tags: String,
    val importance: Double,
    val clusterId: String,
    val corroboration: Int,
    val favorite: Boolean = false,
    val metaJson: String? = null,
)

@Entity(tableName = "translations", primaryKeys = ["itemId", "language"])
data class TranslationEntity(
    val itemId: String,
    val language: String,
    val title: String,
    val summary: String?,
    val provider: String,
    val createdAt: Long,
)

@Entity(tableName = "translation_cache")
data class TranslationCacheEntity(
    @PrimaryKey val cacheKey: String,
    val text: String,
    val provider: String,
    val createdAt: Long,
)

@Entity(tableName = "sources")
data class SourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val homepage: String,
    val endpoint: String,
    val engine: String,
    val kind: String,
    val reliability: String,
    val language: String,
    val topics: String,
    val enabled: Boolean,
    /** SEED, USER or DISCOVERED. */
    val origin: String,
    val notes: String?,
    val lastCheckedAt: Long? = null,
    val lastItemAt: Long? = null,
    val lastStatus: String? = null,
    val lastError: String? = null,
    val itemCount: Int = 0,
    /** Conditional-GET validators, so an unchanged feed costs one 304 instead of a download. */
    val etag: String? = null,
    val lastModified: String? = null,
)

@Entity(tableName = "topics")
data class TopicEntity(
    @PrimaryKey val id: String,
    val label: String,
    val labelAr: String,
    val keywords: String,
    val parent: String?,
    /** SEED or DISCOVERED. */
    val origin: String,
    val enabled: Boolean,
    val firstSeenAt: Long,
    val lastSeenAt: Long,
)

@Entity(tableName = "offers", indices = [Index("endsAt"), Index("sourceId")])
data class OfferEntity(
    @PrimaryKey val id: String,
    val provider: String,
    val title: String,
    val summary: String?,
    val kind: String,
    val url: String,
    val sourceId: String,
    val originalPrice: String?,
    val currentPrice: String?,
    val startsAt: Long?,
    val endsAt: Long?,
    val terms: String?,
    val regions: String,
    val verifiedAt: Long?,
    val firstSeenAt: Long,
    val lastSeenAt: Long,
)

@Entity(tableName = "sync_log")
data class SyncLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val finishedAt: Long,
    val fetched: Int,
    val inserted: Int,
    val duplicates: Int,
    val errors: Int,
    val message: String?,
)

@Entity(tableName = "notification_log")
data class NotificationLogEntity(
    @PrimaryKey val key: String,
    val postedAt: Long,
)

/**
 * A company or lab seen in real coverage. Rows are created by the collector from the
 * classifier's brand tags, so the list of followed companies grows with the news itself
 * rather than being a fixed vendor list.
 */
@Entity(tableName = "companies", indices = [Index("mentions")])
data class CompanyEntity(
    @PrimaryKey val id: String,
    val name: String,
    /** How many stored items mention this company. */
    val mentions: Int,
    val firstSeenAt: Long,
    val lastSeenAt: Long,
)

/**
 * Extracted article body. Kept in its own table: the feed query selects `items.*`, so
 * storing prose on items would drag kilobytes of text into every list row.
 */
@Entity(tableName = "article_content", indices = [Index("fetchedAt")])
data class ArticleContentEntity(
    @PrimaryKey val itemId: String,
    val text: String,
    /** Ordered text/image blocks as JSON, so the reader rebuilds the source layout. */
    @ColumnInfo(defaultValue = "") val blocksJson: String = "",
    val imageUrl: String?,
    val wordCount: Int,
    val fetchedAt: Long,
)

/** A discovered topic plus how many stored stories are classified under it. */
data class TrendingTopicRow(
    val id: String,
    val label: String,
    val labelAr: String,
    val firstSeenAt: Long,
    val stories: Int,
)

/** Item joined with the active translation for the reader's language. */
data class ItemRow(
    @Embedded val item: ItemEntity,
    @ColumnInfo(name = "trTitle") val translatedTitle: String?,
    @ColumnInfo(name = "trSummary") val translatedSummary: String?,
    @ColumnInfo(name = "trProvider") val translatedProvider: String?,
)
