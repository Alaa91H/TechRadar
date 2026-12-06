package com.techradar.app.ui.model

import com.techradar.app.StorageStats
import com.techradar.app.data.repo.DisplayItem
import com.techradar.app.data.repo.FeedSort
import com.techradar.app.data.settings.AppSettings
import com.techradar.app.data.sync.CollectProgress
import com.techradar.core.model.RepoMeta
import com.techradar.core.read.ArticleBlock
import com.techradar.core.model.ReleaseMeta
import com.techradar.core.model.SecurityMeta
import com.techradar.core.model.TechItem
import com.techradar.core.text.Text

data class FeedItemUi(
    val id: String,
    val title: String,
    val summary: String?,
    val url: String,
    val imageUrl: String?,
    val sourceName: String,
    val sourceId: String,
    val faviconUrl: String?,
    val kind: String,
    val reliability: String,
    /** Language detected when the story was collected; used as a detection hint. */
    val language: String,
    val publishedAt: Long,
    val topics: List<String>,
    val primaryTopic: String,
    val favorite: Boolean,
    val translated: Boolean,
    val corroboration: Int,
    val importance: Double,
    val badge: String?,
)

/** A newly discovered topic, shown in the trend card the way X lists what is rising. */
data class TrendingTopicUi(
    val id: String,
    val label: String,
    val labelAr: String,
    val firstSeenAt: Long,
    val stories: Int,
) {
    fun display(arabic: Boolean): String = if (arabic) labelAr.ifBlank { label } else label
}

data class TopicUi(
    val id: String,
    val label: String,
    val labelAr: String,
    val origin: String,
    val enabled: Boolean,
) {
    fun display(arabic: Boolean): String = if (arabic) labelAr.ifBlank { label } else label
}

data class SourceUi(
    val id: String,
    val name: String,
    val endpoint: String,
    val kind: String,
    val reliability: String,
    val language: String,
    val enabled: Boolean,
    val origin: String,
    val lastStatus: String?,
    val lastError: String?,
    val itemCount: Int,
    val engine: String,
)

data class ProviderHealthUi(
    val id: String,
    val label: String,
    val available: Boolean,
    val cooldownUntil: Long?,
    val error: String?,
)

/** Extracted full text for the open story. */
data class ArticleUi(
    val text: String,
    /** Source-ordered text/image blocks; empty for articles cached before v5. */
    val blocks: List<ArticleBlock> = emptyList(),
    val imageUrl: String?,
    val wordCount: Int,
    val fetchedAt: Long,
) {
    val readingMinutes: Int get() = (wordCount / 200).coerceAtLeast(1)
}

data class SyncLogUi(
    val finishedAt: Long,
    val message: String,
    val inserted: Int,
    val duplicates: Int,
    val errors: Int,
)

data class RadarUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val feed: List<FeedItemUi> = emptyList(),
    val topics: List<TopicUi> = emptyList(),
    val trending: List<TrendingTopicUi> = emptyList(),
    val sources: List<SourceUi> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val selectedTopic: String = "",
    val searchQuery: String = "",
    val favoritesOnly: Boolean = false,
    val sort: FeedSort = FeedSort.LATEST,
    val detail: FeedItemUi? = null,
    val detailLoading: Boolean = false,
    val article: ArticleUi? = null,
    val articleLoading: Boolean = false,
    /** Full body translated into the target language, when available. */
    val articleTranslation: String? = null,
    val articleTranslationBusy: Boolean = false,
    val articleTranslationFailed: Boolean = false,
    val syncLog: SyncLogUi? = null,
    val storage: StorageStats = StorageStats(),
    val translationHealth: List<ProviderHealthUi> = emptyList(),
    val checkingProviders: Boolean = false,
    val notice: String? = null,
    val syncing: Boolean = false,
    val feedLimit: Int = 60,
    val feedHasMore: Boolean = false,
    val syncProgress: CollectProgress = CollectProgress(),
) {
    val language: String get() = settings.uiLanguage
}

fun TechItem.badgeLabel(): String? = when (val meta = meta) {
    is RepoMeta -> "★ ${meta.stars}"
    is SecurityMeta -> buildString {
        if (meta.exploited) append("مُستغلة ")
        if (meta.cvss != null) append("CVSS ${"%.1f".format(meta.cvss)}")
        else if (meta.cveId != null) append(meta.cveId)
    }.trim().ifBlank { null }
    is ReleaseMeta -> meta.version
    else -> null
}

fun DisplayItem.toUi(): FeedItemUi = FeedItemUi(
    id = item.id,
    title = item.title,
    summary = item.summary,
    url = item.url,
    imageUrl = item.imageUrl,
    sourceName = item.sourceName,
    sourceId = item.sourceId,
    faviconUrl = faviconFor(item.url),
    kind = item.kind.name,
    reliability = item.reliability.name,
    language = item.language,
    publishedAt = item.publishedAt,
    topics = item.topics,
    primaryTopic = item.primaryTopic,
    favorite = this.favorite,
    translated = translated,
    corroboration = item.corroboration,
    importance = item.importance,
    badge = item.badgeLabel(),
)

/** Aggregators serve redirects, so their favicon would be the aggregator's, not the outlet's. */
private val AGGREGATOR_HOSTS = setOf(
    "news.google.com",
    "news.ycombinator.com",
    "www.reddit.com",
)

/** Uses the outlet's own favicon; callers fall back to the initial when it fails to load. */
fun faviconFor(url: String): String? {
    val host = Text.host(url) ?: return null
    if (host in AGGREGATOR_HOSTS) return null
    return "https://$host/favicon.ico"
}

/** Truncates long summaries for compact surfaces. */
fun String.compact(max: Int = 400): String = Text.truncate(this, max)
