package com.techradar.app

import com.techradar.app.data.local.ItemRow
import com.techradar.app.data.local.Mappers
import com.techradar.core.model.ItemKind
import com.techradar.core.model.ItemMeta
import com.techradar.core.model.ReleaseMeta
import com.techradar.core.model.Reliability
import com.techradar.core.model.RepoMeta
import com.techradar.core.model.SecurityMeta
import com.techradar.core.model.Severity
import com.techradar.core.model.SourceKind
import com.techradar.core.model.TechItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MappersTest {

    private fun sample(meta: ItemMeta?) = TechItem(
        id = "item-1",
        title = "OpenAI ships a model",
        summary = "Details",
        url = "https://example.com/1",
        imageUrl = null,
        sourceId = "openai",
        sourceName = "OpenAI",
        sourceKind = SourceKind.OFFICIAL,
        reliability = Reliability.OFFICIAL,
        language = "en",
        publishedAt = 1_800_000_000_000L,
        fetchedAt = 1_800_000_001_000L,
        kind = ItemKind.NEWS,
        topics = listOf("ai-models", "ai-reasoning"),
        primaryTopic = "ai-models",
        tags = listOf("gpt-5"),
        importance = 0.8,
        clusterId = "c-1",
        corroboration = 2,
        meta = meta,
    )

    private fun roundTrip(item: TechItem): TechItem {
        val entity = Mappers.itemEntity(item)
        return Mappers.techItem(ItemRow(entity, null, null, null))
    }

    @Test
    fun `item fields survive storage roundtrip`() {
        val item = sample(null)
        val restored = roundTrip(item)
        assertEquals(item.id, restored.id)
        assertEquals(item.topics, restored.topics)
        assertEquals(item.tags, restored.tags)
        assertEquals(item.reliability, restored.reliability)
        assertEquals(item.kind, restored.kind)
        assertEquals(item.importance, restored.importance, 0.0001)
        assertNull(restored.meta)
    }

    @Test
    fun `repository payload survives polymorphic json roundtrip`() {
        val restored = roundTrip(sample(RepoMeta("acme", 1200, 40, "Rust", "MIT", 12.5, listOf("rust"))))
        val meta = restored.meta as RepoMeta
        assertEquals("acme", meta.owner)
        assertEquals(1200, meta.stars)
        assertEquals("MIT", meta.license)
        assertEquals(listOf("rust"), meta.repoTopics)
    }

    @Test
    fun `security payload survives polymorphic json roundtrip`() {
        val restored = roundTrip(
            sample(
                SecurityMeta(
                    cveId = "CVE-2026-1",
                    cvss = 9.8,
                    severity = Severity.CRITICAL,
                    exploited = true,
                    affected = listOf("openssh"),
                ),
            ),
        )
        val meta = restored.meta as SecurityMeta
        assertEquals("CVE-2026-1", meta.cveId)
        assertEquals(9.8, meta.cvss!!, 0.001)
        assertTrue(meta.exploited)
    }

    @Test
    fun `release payload survives polymorphic json roundtrip`() {
        val restored = roundTrip(sample(ReleaseMeta("6.18", "stable")))
        assertEquals("6.18", (restored.meta as ReleaseMeta).version)
    }

    @Test
    fun `translated row replaces title and summary`() {
        val entity = Mappers.itemEntity(sample(null))
        val row = ItemRow(entity, "عنوان مترجم", "ملخص مترجم", "mymemory")
        val restored = Mappers.techItem(row)
        assertEquals("عنوان مترجم", restored.title)
        assertEquals("ملخص مترجم", restored.summary)
    }
}
