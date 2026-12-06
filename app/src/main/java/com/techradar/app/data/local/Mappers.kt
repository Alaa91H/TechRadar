package com.techradar.app.data.local

import com.techradar.core.model.ItemKind
import com.techradar.core.model.ItemMeta
import com.techradar.core.model.Offer
import com.techradar.core.model.OfferKind
import com.techradar.core.model.Reliability
import com.techradar.core.model.Source
import com.techradar.core.model.SourceEngine
import com.techradar.core.model.SourceKind
import com.techradar.core.model.TechItem
import com.techradar.core.model.Topic
import com.techradar.core.model.TopicOrigin
import kotlinx.serialization.json.Json

/** Single place where storage rows become domain objects and back. */
object Mappers {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun splitCsv(value: String): List<String> =
        value.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    private fun joinCsv(values: List<String>): String = values.joinToString(",")

    fun itemEntity(item: TechItem): ItemEntity = ItemEntity(
        id = item.id,
        title = item.title,
        summary = item.summary,
        url = item.url,
        imageUrl = item.imageUrl,
        sourceId = item.sourceId,
        sourceName = item.sourceName,
        sourceKind = item.sourceKind.name,
        reliability = item.reliability.name,
        language = item.language,
        publishedAt = item.publishedAt,
        fetchedAt = item.fetchedAt,
        kind = item.kind.name,
        primaryTopic = item.primaryTopic,
        topics = joinCsv(item.topics),
        tags = joinCsv(item.tags),
        importance = item.importance,
        clusterId = item.clusterId,
        corroboration = item.corroboration,
        metaJson = item.meta?.let { meta -> runCatching { json.encodeToString(ItemMeta.serializer(), meta) }.getOrNull() },
    )

    fun techItem(row: ItemRow): TechItem = techItem(row.item).copy(
        title = row.translatedTitle ?: row.item.title,
        summary = row.translatedSummary ?: row.item.summary,
    )

    fun techItem(entity: ItemEntity): TechItem = TechItem(
        id = entity.id,
        title = entity.title,
        summary = entity.summary,
        url = entity.url,
        imageUrl = entity.imageUrl,
        sourceId = entity.sourceId,
        sourceName = entity.sourceName,
        sourceKind = enumOr(entity.sourceKind, SourceKind.NEWS),
        reliability = enumOr(entity.reliability, Reliability.UNVERIFIED),
        language = entity.language,
        publishedAt = entity.publishedAt,
        fetchedAt = entity.fetchedAt,
        kind = enumOr(entity.kind, ItemKind.NEWS),
        topics = splitCsv(entity.topics),
        primaryTopic = entity.primaryTopic,
        tags = splitCsv(entity.tags),
        importance = entity.importance,
        clusterId = entity.clusterId,
        corroboration = entity.corroboration,
        meta = entity.metaJson?.let { raw ->
            runCatching { json.decodeFromString(ItemMeta.serializer(), raw) }.getOrNull()
        },
    )

    fun translation(entity: ItemEntity, text: String, language: String, provider: String, now: Long) =
        TranslationEntity(
            itemId = entity.id,
            language = language,
            title = text.substringBefore("\u241E").trim().ifBlank { entity.title },
            summary = text.substringAfter("\u241E", "").trim().ifBlank { null },
            provider = provider,
            createdAt = now,
        )

    fun sourceEntity(source: Source, origin: String = "SEED"): SourceEntity = SourceEntity(
        id = source.id,
        name = source.name,
        homepage = source.homepage,
        endpoint = source.endpoint,
        engine = source.engine.name,
        kind = source.kind.name,
        reliability = source.reliability.name,
        language = source.language,
        topics = joinCsv(source.topics),
        enabled = true,
        origin = origin,
        notes = source.notes,
        etag = source.etag,
        lastModified = source.lastModified,
    )

    fun source(entity: SourceEntity): Source = Source(
        id = entity.id,
        name = entity.name,
        homepage = entity.homepage,
        engine = enumOr(entity.engine, SourceEngine.RSS),
        endpoint = entity.endpoint,
        kind = enumOr(entity.kind, SourceKind.NEWS),
        reliability = enumOr(entity.reliability, Reliability.UNVERIFIED),
        language = entity.language,
        topics = splitCsv(entity.topics),
        notes = entity.notes,
        etag = entity.etag,
        lastModified = entity.lastModified,
    )

    fun topicEntity(topic: Topic): TopicEntity = TopicEntity(
        id = topic.id,
        label = topic.label,
        labelAr = topic.labelAr,
        keywords = joinCsv(topic.keywords),
        parent = topic.parent,
        origin = topic.origin.name,
        enabled = true,
        firstSeenAt = topic.firstSeenAt,
        lastSeenAt = topic.firstSeenAt,
    )

    fun topic(entity: TopicEntity): Topic = Topic(
        id = entity.id,
        label = entity.label,
        labelAr = entity.labelAr,
        keywords = splitCsv(entity.keywords),
        parent = entity.parent,
        origin = enumOr(entity.origin, TopicOrigin.SEED),
        firstSeenAt = entity.firstSeenAt,
    )

    fun offerEntity(offer: Offer): OfferEntity = OfferEntity(
        id = offer.id,
        provider = offer.provider,
        title = offer.title,
        summary = offer.summary,
        kind = offer.kind.name,
        url = offer.url,
        sourceId = offer.sourceId,
        originalPrice = offer.originalPrice,
        currentPrice = offer.currentPrice,
        startsAt = offer.startsAt,
        endsAt = offer.endsAt,
        terms = offer.terms,
        regions = joinCsv(offer.regions),
        verifiedAt = offer.verifiedAt,
        firstSeenAt = offer.firstSeenAt,
        lastSeenAt = offer.lastSeenAt,
    )

    fun offer(entity: OfferEntity): Offer = Offer(
        id = entity.id,
        provider = entity.provider,
        title = entity.title,
        summary = entity.summary,
        kind = enumOr(entity.kind, OfferKind.OTHER),
        url = entity.url,
        sourceId = entity.sourceId,
        originalPrice = entity.originalPrice,
        currentPrice = entity.currentPrice,
        startsAt = entity.startsAt,
        endsAt = entity.endsAt,
        terms = entity.terms,
        regions = splitCsv(entity.regions),
        verifiedAt = entity.verifiedAt,
        firstSeenAt = entity.firstSeenAt,
        lastSeenAt = entity.lastSeenAt,
    )
}

private inline fun <reified T : Enum<T>> enumOr(name: String, fallback: T): T =
    runCatching { enumValueOf<T>(name) }.getOrDefault(fallback)
