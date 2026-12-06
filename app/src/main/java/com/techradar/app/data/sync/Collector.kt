package com.techradar.app.data.sync

import com.techradar.app.data.local.CompanyEntity
import com.techradar.app.data.local.Mappers
import com.techradar.app.data.local.OfferEntity
import com.techradar.app.data.local.SyncLogEntity
import com.techradar.app.data.local.TechRadarDatabase
import com.techradar.app.data.repo.Seeder
import com.techradar.app.data.settings.AppSettings
import com.techradar.core.classify.Classifier
import com.techradar.core.dedupe.Candidate
import com.techradar.core.dedupe.Deduplicator
import com.techradar.core.discovery.Headline
import com.techradar.core.discovery.TopicDiscovery
import com.techradar.core.model.TopicOrigin
import com.techradar.core.model.ItemKind
import com.techradar.core.model.Offer
import com.techradar.core.model.OfferKind
import com.techradar.core.model.RawEntry
import com.techradar.core.model.Reliability
import com.techradar.core.model.Source
import com.techradar.core.model.SourceKind
import com.techradar.core.model.TechItem
import com.techradar.core.model.Topic
import com.techradar.core.offer.DateHints
import com.techradar.core.rank.ImportanceScorer
import com.techradar.core.taxonomy.Brands
import com.techradar.core.text.Text
import com.techradar.core.text.WordScan
import com.techradar.core.translate.HttpFetcher
import com.techradar.core.translate.LanguageDetector
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class CollectResult(
    val fetched: Int,
    val inserted: Int,
    val duplicates: Int,
    val errors: Int,
    val sourcesOk: Int,
    val sourcesFailed: Int,
    val newTopics: Int,
    val messages: List<String>,
) {
    val hasData: Boolean get() = inserted > 0 || duplicates > 0
    val allSourcesFailed: Boolean get() = sourcesOk == 0 && sourcesFailed > 0
}

private class BuiltItem(val item: TechItem, val duplicateOf: String?)

/**
 * The heartbeat of the app: fetch every enabled source, classify and cluster what came
 * back, store the new signals, refresh offers, propose emerging topics and log the run.
 */
class Collector(
    fetcher: HttpFetcher,
    private val db: TechRadarDatabase,
    private val settingsProvider: suspend () -> AppSettings,
    private val seeder: Seeder,
    private val now: () -> Long = System::currentTimeMillis,
) {

    private val connectors = Connectors(fetcher)
    private val dedupe = Deduplicator()
    private val scorer = ImportanceScorer(now)

    /** Periodic and manual syncs use different WorkManager jobs, so they can overlap. */
    private val runLock = Mutex()

    private val _progress = MutableStateFlow(CollectProgress())

    /** Completed/total sources, so the UI can show a determinate bar instead of a spinner. */
    val progress: StateFlow<CollectProgress> = _progress.asStateFlow()

    suspend fun collect(): CollectResult {
        if (!runLock.tryLock()) {
            // A sync is already talking to the sources; do not double the traffic.
            return CollectResult(0, 0, 0, 0, 0, 0, 0, listOf("مزامنة قيد التنفيذ"))
        }
        _progress.value = CollectProgress(active = true, phase = CollectPhase.FETCHING)
        return try {
            collectLocked()
        } finally {
            runLock.unlock()
            _progress.update {
                it.copy(
                    active = false,
                    phase = CollectPhase.IDLE,
                    done = it.total.coerceAtLeast(it.done),
                )
            }
        }
    }

    private suspend fun collectLocked(): CollectResult = withContext(Dispatchers.IO) {
        seeder.seedCatalogue(now())
        val startedAt = now()
        val appSettings = settingsProvider()
        val sources = db.sources().enabledNow().map(Mappers::source)
        if (sources.isEmpty()) {
            return@withContext CollectResult(0, 0, 0, 0, 0, 0, 0, listOf("لا مصادر مفعّلة"))
        }
        _progress.value = CollectProgress(active = true, phase = CollectPhase.FETCHING, total = sources.size)

        val topics = db.topics().allNow().filter { it.enabled }.map(Mappers::topic)
        val classifier = Classifier(topics.ifEmpty { com.techradar.core.taxonomy.SeedTopics.all })

        val fetched = fetchAll(sources)
        val fetchFinishedAt = now()
        // Fetching is done; everything after this point is classification and storage.
        _progress.update { it.copy(phase = CollectPhase.SAVING) }

        val recent = db.items().recent(startedAt - CLUSTER_LOOKBACK_MS, 400).map { entity ->
            Candidate(
                id = entity.id,
                title = entity.title,
                url = entity.url,
                publishedAt = entity.publishedAt,
                sourceId = entity.sourceId,
                clusterId = entity.clusterId,
            )
        }.toMutableList()

        var inserted = 0
        var duplicates = 0
        var errors = 0
        var sourcesOk = 0
        var sourcesFailed = 0
        val discoveryHeadlines = mutableListOf<Headline>()
        // Applied once after the loop: one update per company instead of one per mention.
        val companyMentions = mutableMapOf<String, Int>()

        for ((source, result) in fetched) {
            if (!result.isSuccess) {
                sourcesFailed++
                errors++
                db.sources().recordHealth(
                    id = source.id,
                    checkedAt = now(),
                    status = "FAIL",
                    error = result.error,
                    newItems = 0,
                    latestItemAt = null,
                )
                _progress.update { it.copy(inserted = inserted, failed = sourcesFailed) }
                continue
            }
            sourcesOk++
            if (result.notModified) {
                // The feed has not changed: keep its validators, record a healthy check and
                // skip parsing entirely. This is where most of a warm sync is saved.
                db.sources().setValidators(source.id, result.etag, result.lastModified)
                db.sources().recordHealth(source.id, now(), "OK", null, 0, null)
                _progress.update { it.copy(inserted = inserted, failed = sourcesFailed) }
                continue
            }
            if (result.entries.isEmpty()) continue

            val pending = mutableListOf<TechItem>()
            for (entry in result.entries) {
                val built = buildItem(entry, source, classifier, recent) ?: continue
                if (built.duplicateOf != null) {
                    duplicates++
                    db.items().addCorroboration(built.duplicateOf)
                    continue
                }
                if (pending.any { it.id == built.item.id }) continue
                pending += built.item
                recent += Candidate(
                    id = built.item.id,
                    title = built.item.title,
                    url = built.item.url,
                    publishedAt = built.item.publishedAt,
                    sourceId = source.id,
                    clusterId = built.item.clusterId,
                )
            }
            if (pending.isEmpty()) {
                db.sources().recordHealth(source.id, now(), "OK", null, 0, null)
                continue
            }

            val insertedHere = storeSource(
                source = source,
                pending = pending,
                mentions = companyMentions,
                etag = result.etag,
                lastModified = result.lastModified,
            )
            inserted += insertedHere
            duplicates += pending.size - insertedHere
            discoveryHeadlines += result.entries.map { Headline(source.id, it.title) }
            _progress.update { it.copy(inserted = inserted, failed = sourcesFailed) }
        }

        storeCompanies(companyMentions, now())

        val newTopics = if (appSettings.autoTopics && discoveryHeadlines.isNotEmpty()) {
            proposeTopics(topics, discoveryHeadlines)
        } else {
            0
        }
        if (appSettings.autoTopics) backfillEmptyTrends()

        prune(appSettings)

        val finishedAt = now()
        val summary = buildString {
            append("$inserted جديد · $duplicates مكرر")
            if (newTopics > 0) append(" · $newTopics موضوع جديد")
            if (errors > 0) append(" · $errors أخطاء")
            append(" · ${((finishedAt - startedAt) / 1000).coerceAtLeast(1)} ث")
        }
        db.syncLog().insert(
            SyncLogEntity(
                startedAt = startedAt,
                finishedAt = finishedAt,
                fetched = fetched.sumOf { it.second.entries.size },
                inserted = inserted,
                duplicates = duplicates,
                errors = errors,
                message = summary,
            ),
        )
        CollectResult(
            fetched = fetched.sumOf { it.second.entries.size },
            inserted = inserted,
            duplicates = duplicates,
            errors = errors,
            sourcesOk = sourcesOk,
            sourcesFailed = sourcesFailed,
            newTopics = newTopics,
            messages = listOf(summary),
        )
    }

    private suspend fun fetchAll(sources: List<Source>): List<Pair<Source, ConnectorResult>> {
        // Twelve sources in flight: most share no host, and the fetcher still spaces calls
        // per host, so a 106-source catalogue finishes in roughly half the wall time.
        val semaphore = Semaphore(MAX_PARALLEL_FETCHES)
        return coroutineScope {
            sources.map { source ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val result = runCatching { connectors.fetch(source) }
                            .getOrElse { error ->
                                ConnectorResult(emptyList(), error.message ?: error::class.java.simpleName)
                            }
                        // Count the source the moment its fetch settles, not when the whole
                        // batch returns: the bar must move while the network is busy.
                        _progress.update { it.copy(done = (it.done + 1).coerceAtMost(it.total)) }
                        source to result
                    }
                }
            }.awaitAll()
        }
    }

    private fun buildItem(
        entry: RawEntry,
        source: Source,
        classifier: Classifier,
        recent: List<Candidate>,
    ): BuiltItem? {
        val link = entry.link.trim()
        if (link.isEmpty() || !link.startsWith("http")) return null
        val title = entry.title.trim()
        if (title.length < 6) return null
        val summary = entry.summary?.takeIf { it.length > 20 }
        val canonical = Text.canonicalUrl(link)
        val language = LanguageDetector.detect("$title ${summary.orEmpty()}", entry.language ?: source.language)
        val classification = classifier.classify(
            title = title,
            summary = summary,
            hints = source.topics,
            sourceKind = source.kind,
            meta = entry.meta,
        )
        val candidate = Candidate(
            id = Text.stableId(canonical),
            title = title,
            url = canonical,
            publishedAt = entry.publishedAt,
            sourceId = source.id,
        )
        val assignment = dedupe.assign(candidate, recent)
        // Same event reported by another outlet: keep one card, count the corroboration.
        val duplicateOf = dedupe.findDuplicate(candidate, recent) ?: assignment.matched?.id
        val clusterId = assignment.clusterId
        val importance = scorer.score(
            reliabilityWeight = source.reliability.weight,
            publishedAt = entry.publishedAt,
            corroboration = 1,
            kind = classification.kind,
            meta = entry.meta,
            text = "$title ${summary.orEmpty()}",
        )
        val item = TechItem(
            id = candidate.id,
            title = title,
            summary = summary,
            url = link,
            imageUrl = entry.imageUrl,
            sourceId = source.id,
            sourceName = source.name,
            sourceKind = source.kind,
            reliability = source.reliability,
            language = language,
            publishedAt = entry.publishedAt,
            fetchedAt = now(),
            kind = classification.kind,
            topics = classification.topics,
            primaryTopic = classification.primary,
            tags = classification.tags,
            importance = importance,
            clusterId = clusterId,
            corroboration = 1,
            meta = entry.meta,
        )
        return BuiltItem(item, duplicateOf)
    }

    /**
     * Writes one source's items, offers and health row in a single transaction. Room commits
     * every statement on its own otherwise, and with 106 sources the write phase used to
     * outlast the network by minutes.
     */
    private suspend fun storeSource(
        source: Source,
        pending: List<TechItem>,
        mentions: MutableMap<String, Int>,
        etag: String?,
        lastModified: String?,
    ): Int {
        var inserted = 0
        db.withTransaction {
            val rows = db.items().insertAll(pending.map(Mappers::itemEntity))
            inserted = rows.count { it != -1L }
            // A row that lost the unique-id race is old coverage, not a new mention:
            // counting it would inflate every company counter on each sync.
            val stored = pending.filterIndexed { index, _ -> rows.getOrNull(index) != -1L }
            stored.forEach { item ->
                Brands.extract(item.tags).forEach { id -> mentions[id] = (mentions[id] ?: 0) + 1 }
            }
            // Only vendors and deal desks can create an offer row. Blog posts *about*
            // free tiers are commentary, not offers, and must not clutter the offers tab.
            val offersEligible = source.kind == SourceKind.OFFICIAL || source.kind == SourceKind.DEALS
            if (offersEligible) {
                stored.filter { it.kind == ItemKind.OFFER }.forEach { item ->
                    db.offers().upsert(offerFrom(item, source))
                }
            }
            db.sources().recordHealth(
                id = source.id,
                checkedAt = now(),
                status = "OK",
                error = null,
                newItems = inserted,
                latestItemAt = pending.maxOfOrNull { it.publishedAt },
            )
            db.sources().setValidators(source.id, etag, lastModified)
        }
        return inserted
    }

    /**
     * Turns accumulated brand tags into company rows. Nothing is invented: a company exists
     * only because an item mentioned it, and mentions accumulate as coverage grows.
     */
    private suspend fun storeCompanies(counts: Map<String, Int>, at: Long) {
        if (counts.isEmpty()) return
        db.withTransaction {
            db.companies().insertMissing(
                counts.keys.map { id ->
                    CompanyEntity(
                        id = id,
                        name = Brands.label(id) ?: id,
                        mentions = 0,
                        firstSeenAt = at,
                        lastSeenAt = at,
                    )
                },
            )
            counts.forEach { (id, delta) -> db.companies().addMentions(id, delta, at) }
        }
    }

    private fun offerFrom(item: TechItem, source: Source): OfferEntity {
        val text = "${item.title} ${item.summary.orEmpty()}"
        val kind = when {
            text.contains("trial", ignoreCase = true) -> OfferKind.TRIAL
            text.contains("credit", ignoreCase = true) -> OfferKind.CREDIT
            text.contains("discount", ignoreCase = true) || text.contains("% off", ignoreCase = true) -> OfferKind.DISCOUNT
            text.contains("beta", ignoreCase = true) || text.contains("early access", ignoreCase = true) -> OfferKind.BETA
            text.contains("student", ignoreCase = true) || text.contains("education", ignoreCase = true) -> OfferKind.EDUCATION
            text.contains("free", ignoreCase = true) -> OfferKind.FREE_TIER
            else -> OfferKind.OTHER
        }
        // Only an official vendor announcement counts as verification. Aggregated or
        // community reports stay "unverified" and are labelled that way in the UI.
        val verified = source.reliability == Reliability.OFFICIAL && source.kind == SourceKind.OFFICIAL
        val offer = Offer(
            id = "offer-" + item.id,
            provider = source.name,
            title = item.title,
            summary = item.summary,
            kind = kind,
            url = item.url,
            sourceId = source.id,
            endsAt = DateHints.findDeadline(text, now()),
            verifiedAt = if (verified) now() else null,
            firstSeenAt = item.fetchedAt,
            lastSeenAt = now(),
        )
        return Mappers.offerEntity(offer)
    }

    private suspend fun proposeTopics(known: List<Topic>, headlines: List<Headline>): Int {
        val proposals = TopicDiscovery(known).discover(headlines, limit = 3, now = now())
        if (proposals.isEmpty()) return 0
        val existingIds = db.topics().allNow().map { it.id }.toSet()
        // Junk words were inserted and pruned on every run; refusing them here keeps the
        // catalogue stable and saves the writes.
        val fresh = proposals.filter { proposal ->
            proposal.id !in existingIds &&
                !TopicDiscovery.isNoiseWord(proposal.label) &&
                proposal.label.lowercase() !in Brands.known
        }
        if (fresh.isEmpty()) return 0
        db.withTransaction {
            db.topics().insertAll(fresh.map(Mappers::topicEntity))
            // A proposed term came from headlines that are already stored. Filing those
            // stories now means the trend card always opens real coverage instead of
            // waiting several runs for the classifier to catch up.
            fresh.forEach { topic -> fileRecentStories(topic) }
        }
        return fresh.size
    }

    /**
     * Trends proposed before stories were filed against them would open an empty feed. This
     * fills those once, so every row in the card leads somewhere.
     */
    private suspend fun backfillEmptyTrends() {
        val discovered = db.topics().allNow()
            .filter { it.origin == TopicOrigin.DISCOVERED.name && it.enabled }
        discovered.forEach { entity ->
            if (db.items().countForTopic(entity.id) > 0) return@forEach
            db.withTransaction { fileRecentStories(Mappers.topic(entity)) }
        }
    }

    private suspend fun fileRecentStories(topic: Topic) {
        val keyword = (topic.keywords.firstOrNull() ?: topic.label).lowercase()
        if (keyword.isBlank()) return
        val recent = db.items().recent(now() - CLUSTER_LOOKBACK_MS, BACKFILL_ITEMS)
        recent.forEach { entity ->
            val inTitle = WordScan.contains(entity.title.lowercase(), keyword)
            val inSummary = entity.summary
                ?.let { WordScan.contains(it.lowercase(), keyword) }
                ?: false
            if (inTitle || inSummary) db.items().appendTopic(entity.id, topic.id)
        }
    }

    private suspend fun prune(appSettings: AppSettings) {
        val cutoff = now() - appSettings.retentionDays.toLong() * DAY_MS
        db.items().deleteOlderThan(cutoff)
        db.offers().pruneUnverified(now() - 14 * DAY_MS)
        db.offers().deleteNonVendorOffers()
        // Earlier builds could propose brands or generic nouns as "new domains"; remove
        // them now that companies have their own index.
        val junkTopics = db.topics().allNow().filter { topic ->
            topic.origin == TopicOrigin.DISCOVERED.name &&
                (topic.label.lowercase() in Brands.known || TopicDiscovery.isNoiseWord(topic.label))
        }.map { it.id }
        if (junkTopics.isNotEmpty()) db.topics().deleteDiscovered(junkTopics)
        db.translations().pruneCache(now() - 45 * DAY_MS)
        // Article bodies are large; keep a month, which matches how far back the feed goes.
        db.articles().prune(now() - 30 * DAY_MS)
        db.syncLog().prune(now() - 14 * DAY_MS)
        db.notifications().prune(now() - 30 * DAY_MS)
    }

    private companion object {
        /** Sources fetched at the same time; the fetcher spaces calls per host. */
        const val MAX_PARALLEL_FETCHES = 12
        const val CLUSTER_LOOKBACK_MS = 7L * 24 * 60 * 60 * 1000

        /** How many recent stories are re-read when a new trend term is proposed. */
        const val BACKFILL_ITEMS = 600
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
