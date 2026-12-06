package com.techradar.app.data.repo

import com.techradar.app.data.local.CompanyEntity
import com.techradar.app.data.local.Mappers
import com.techradar.app.data.local.TechRadarDatabase
import com.techradar.app.data.local.TrendingTopicRow
import com.techradar.core.model.ItemKind
import com.techradar.core.model.Offer
import com.techradar.core.model.Source
import com.techradar.core.model.TechItem
import com.techradar.core.model.Topic
import com.techradar.core.model.TopicOrigin
import com.techradar.core.discovery.FeedAutodiscovery
import com.techradar.core.taxonomy.SeedSources
import com.techradar.core.taxonomy.SeedTopics
import com.techradar.core.taxonomy.SourceValidation
import com.techradar.core.text.SearchQuery
import com.techradar.core.text.Text
import com.techradar.core.translate.HttpFetcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class FeedSort { SMART, LATEST }

/** A stored item plus whether the reader is seeing a translation of it. */
data class DisplayItem(
    val item: TechItem,
    val favorite: Boolean,
    val translated: Boolean,
    val translationProvider: String?,
)

class ItemRepository(private val db: TechRadarDatabase) {

    fun feed(
        topic: String,
        language: String,
        sort: FeedSort,
        limit: Int = 200,
        company: String = "",
        search: String = "",
        favoritesOnly: Boolean = false,
    ): Flow<List<DisplayItem>> {
        val query = SearchQuery.normalize(search)
        val terms = SearchQuery.terms(query)
        val term1 = terms.getOrElse(0) { "" }
        val term2 = terms.getOrElse(1) { "" }
        val term3 = terms.getOrElse(2) { "" }
        val term4 = terms.getOrElse(3) { "" }
        val rows = when (sort) {
            FeedSort.SMART -> db.items().feedByImportance(
                topic = topic,
                company = company,
                search = query,
                term1 = term1,
                term2 = term2,
                term3 = term3,
                term4 = term4,
                favoritesOnly = favoritesOnly,
                language = language,
                limit = limit,
            )
            FeedSort.LATEST -> db.items().feedByDate(
                topic = topic,
                company = company,
                search = query,
                term1 = term1,
                term2 = term2,
                term3 = term3,
                term4 = term4,
                favoritesOnly = favoritesOnly,
                language = language,
                limit = limit,
            )
        }
        return rows.map { list -> list.map { row -> row.toDisplay() } }
    }

    fun favorites(language: String): Flow<List<DisplayItem>> =
        db.items().favorites(language).map { list -> list.map { row -> row.toDisplay() } }

    fun byKind(kind: ItemKind, language: String, limit: Int = 40): Flow<List<DisplayItem>> =
        db.items().byKind(kind.name, language, limit).map { list -> list.map { row -> row.toDisplay() } }

    fun detail(id: String, language: String): Flow<DisplayItem?> =
        db.items().detail(id, language).map { row -> row?.toDisplay() }

    private fun com.techradar.app.data.local.ItemRow.toDisplay() = DisplayItem(
        item = Mappers.techItem(this),
        favorite = item.favorite,
        // "source" means the item was already in the reader's language.
        translated = translatedTitle != null && translatedProvider != "source",
        translationProvider = translatedProvider,
    )

    suspend fun toggleFavorite(id: String): Boolean {
        val current = db.items().rawById(id) ?: return false
        val next = !current.favorite
        db.items().setFavorite(id, next)
        return next
    }

    suspend fun counts(): Pair<Int, Int> = db.items().count() to db.items().favoriteCount()

    suspend fun prune(retentionDays: Int, now: Long = System.currentTimeMillis()): Int =
        db.items().deleteOlderThan(now - retentionDays.coerceIn(1, 365) * DAY_MS)

    suspend fun clearCache(): Int = db.items().clearUnfavorited()

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}

data class SourceEntry(
    val source: Source,
    val enabled: Boolean,
    val origin: String,
    val engine: String,
    val lastStatus: String?,
    val lastError: String?,
    val itemCount: Int,
    val lastCheckedAt: Long?,
)

class CompanyRepository(private val db: TechRadarDatabase) {

    fun all(): Flow<List<CompanyEntity>> = db.companies().all()
}

class SourceRepository(private val db: TechRadarDatabase, private val fetcher: HttpFetcher) {

    fun all(): Flow<List<SourceEntry>> = db.sources().all().map { list ->
        list.map { entity ->
            SourceEntry(
                source = Mappers.source(entity),
                enabled = entity.enabled,
                origin = entity.origin,
                engine = entity.engine,
                lastStatus = entity.lastStatus,
                lastError = entity.lastError,
                itemCount = entity.itemCount,
                lastCheckedAt = entity.lastCheckedAt,
            )
        }
    }

    fun enabled(): Flow<List<Source>> =
        db.sources().enabled().map { list -> list.map(Mappers::source) }

    suspend fun setEnabled(id: String, enabled: Boolean) = db.sources().setEnabled(id, enabled)

    /**
     * Adds a user source after validating the URL and rejecting duplicates by endpoint.
     * Returns an error message when the source cannot be added.
     */
    suspend fun addCustom(name: String, feedUrl: String, topics: List<String> = emptyList()): String? {
        val cleanName = name.trim()
        if (cleanName.length < 2) return "اسم المصدر قصير جداً"
        when (val verdict = SourceValidation.check(feedUrl)) {
            is SourceValidation.Verdict.Invalid -> return verdict.reason
            SourceValidation.Verdict.Valid -> Unit
        }
        var cleanUrl = SourceValidation.normalize(feedUrl) ?: return "الرابط غير صالح"
        if (!SourceValidation.looksLikeFeed(cleanUrl)) {
            // A site homepage is a reasonable thing to paste: ask the page for the feed
            // it advertises instead of guessing a URL.
            cleanUrl = discoverFeed(cleanUrl) ?: return "لم أجد تغذية RSS أو Atom في هذه الصفحة"
        }
        val existing = db.sources().allNow().any {
            (SourceValidation.normalize(it.endpoint) ?: it.endpoint.trimEnd('/')) == cleanUrl
        }
        if (existing) return "هذا المصدر مضاف مسبقاً"
        val host = Text.host(cleanUrl) ?: "feed"
        val id = "user-" + host.replace(Regex("[^a-z0-9]+"), "-") +
            "-" + Text.stableId(cleanUrl).take(6)
        val source = Source(
            id = id,
            name = cleanName,
            homepage = "https://$host",
            engine = com.techradar.core.model.SourceEngine.RSS,
            endpoint = cleanUrl,
            kind = com.techradar.core.model.SourceKind.NEWS,
            reliability = com.techradar.core.model.Reliability.COMMUNITY,
            language = "en",
            topics = topics,
            notes = "أضافه المستخدم",
        )
        db.sources().upsert(Mappers.sourceEntity(source, origin = "USER"))
        return null
    }

    /** Reads one page and returns the feed URL it advertises, if any. */
    private suspend fun discoverFeed(pageUrl: String): String? {
        val response = fetcher.get(
            pageUrl,
            mapOf("Accept" to "text/html,application/xhtml+xml"),
        )
        if (!response.isSuccess) return null
        val advertised = FeedAutodiscovery.feedUrl(response.body, pageUrl) ?: return null
        if (SourceValidation.check(advertised) != SourceValidation.Verdict.Valid) return null
        return SourceValidation.normalize(advertised) ?: advertised
    }

    suspend fun delete(id: String): Boolean = db.sources().delete(id) > 0
}

data class TopicEntry(val topic: Topic, val enabled: Boolean)

class TopicRepository(private val db: TechRadarDatabase) {

    fun all(): Flow<List<TopicEntry>> = db.topics().all().map { list ->
        list.map { entity -> TopicEntry(Mappers.topic(entity), entity.enabled) }
    }

    /** Discovered topics the feed can actually open, with their story counts. */
    fun trending(limit: Int): Flow<List<TrendingTopicRow>> = db.topics().trending(limit)

    suspend fun setEnabled(id: String, enabled: Boolean) = db.topics().setEnabled(id, enabled)
}

class OfferRepository(private val db: TechRadarDatabase) {

    fun all(): Flow<List<Offer>> = db.offers().all().map { list -> list.map(Mappers::offer) }

    suspend fun count(): Int = db.offers().count()
}

class Seeder(private val db: TechRadarDatabase) {

    /**
     * Idempotent catalogue sync: inserts any seed the database does not know yet, so an
     * app update that adds sources or topics reaches existing installs. Existing rows are
     * never overwritten, which keeps a user's disabled source disabled.
     */
    suspend fun seedCatalogue(now: Long = System.currentTimeMillis()) {
        val knownSources = db.sources().allNow().associateBy { it.id }
        val missingSources = SeedSources.all.filter { it.id !in knownSources }
        if (missingSources.isNotEmpty()) {
            db.sources().insertAll(missingSources.map { Mappers.sourceEntity(it) })
        }
        // Publishers move or retire feed URLs. Refreshing the app-owned row keeps the
        // catalogue working across updates without re-enabling anything the reader turned off.
        SeedSources.all.forEach { seed ->
            val current = knownSources[seed.id] ?: return@forEach
            if (current.endpoint != seed.endpoint) {
                db.sources().updateSeedEndpoint(seed.id, seed.endpoint)
            }
        }
        val knownTopics = db.topics().allNow().map { it.id }.toSet()
        val missingTopics = (SeedTopics.all + SeedTopics.general).filter { it.id !in knownTopics }
        if (missingTopics.isNotEmpty()) {
            db.topics().insertAll(missingTopics.map { topic ->
                Mappers.topicEntity(topic.copy(firstSeenAt = now))
            })
        }
    }

    suspend fun discoveredTopicCount(): Int =
        db.topics().allNow().count { it.origin == TopicOrigin.DISCOVERED.name }
}
