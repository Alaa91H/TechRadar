package com.techradar.core

import com.techradar.core.model.ItemKind
import com.techradar.core.model.Reliability
import com.techradar.core.model.TechItem
import com.techradar.core.policy.NotificationPolicy
import com.techradar.core.policy.QuietHours
import com.techradar.core.policy.RetentionPolicy
import com.techradar.core.policy.SyncPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PoliciesTest {

    private fun item(id: String, importance: Double, cluster: String = id, kind: ItemKind = ItemKind.NEWS) = TechItem(
        id = id,
        title = "Item $id",
        summary = null,
        url = "https://example.com/$id",
        imageUrl = null,
        sourceId = "s",
        sourceName = "S",
        sourceKind = com.techradar.core.model.SourceKind.NEWS,
        reliability = Reliability.ESTABLISHED,
        language = "en",
        publishedAt = 1_800_000_000_000L,
        fetchedAt = 1_800_000_000_000L,
        kind = kind,
        topics = listOf("general"),
        primaryTopic = "general",
        tags = emptyList(),
        importance = importance,
        clusterId = cluster,
    )

    @Test
    fun `overnight quiet hours wrap past midnight`() {
        assertTrue(QuietHours.isQuiet(23, 22, 7))
        assertTrue(QuietHours.isQuiet(3, 22, 7))
        assertFalse(QuietHours.isQuiet(12, 22, 7))
        assertFalse(QuietHours.isQuiet(9, 9, 9))
        assertTrue(QuietHours.isQuiet(14, 13, 17))
    }

    @Test
    fun `notification policy keeps only important unseen items`() {
        val policy = NotificationPolicy(maxPerRun = 2, minImportance = 0.6)
        val selected = policy.select(
            items = listOf(
                item("a", 0.9),
                item("b", 0.75),
                item("c", 0.4),
                item("d", 0.95, cluster = "a"),
            ),
            alreadyNotified = emptySet(),
        )
        // "d" is the same cluster as "a" but more important, so it replaces it.
        assertEquals(listOf("d", "b"), selected.map { it.id })
    }

    @Test
    fun `notification policy skips already notified clusters`() {
        val policy = NotificationPolicy(maxPerRun = 5, minImportance = 0.6)
        val selected = policy.select(
            items = listOf(item("a", 0.9, cluster = "cluster-1"), item("b", 0.8, cluster = "cluster-2")),
            alreadyNotified = setOf("cluster-1"),
        )
        assertEquals(listOf("b"), selected.map { it.id })
    }

    @Test
    fun `hourly notification budget can suppress a burst`() {
        val policy = NotificationPolicy(maxPerRun = 5, minImportance = 0.6, maxPerHour = 5)
        val selected = policy.select(listOf(item("a", 0.9)), emptySet(), recentHourlyCount = 5)
        assertTrue(selected.isEmpty())
    }

    @Test
    fun `sync interval is clamped to workmanager bounds`() {
        assertEquals(15L, SyncPolicy.clampInterval(1))
        assertEquals(1440L, SyncPolicy.clampInterval(99_999))
        assertEquals(180L, SyncPolicy.clampInterval(180))
    }

    @Test
    fun `sync runs only after the interval elapsed`() {
        val now = 1_800_000_000_000L
        assertTrue(SyncPolicy.shouldRun(null, now, 60))
        assertFalse(SyncPolicy.shouldRun(now - 10 * 60_000, now, 60))
        assertTrue(SyncPolicy.shouldRun(now - 61 * 60_000, now, 60))
    }

    @Test
    fun `retry backoff grows and is capped`() {
        assertEquals(30L, SyncPolicy.retryDelaySeconds(0))
        assertEquals(60L, SyncPolicy.retryDelaySeconds(1))
        assertEquals(240L, SyncPolicy.retryDelaySeconds(3))
        assertTrue(SyncPolicy.retryDelaySeconds(30) <= 6 * 60 * 60L)
    }

    @Test
    fun `retention keeps favourites regardless of age`() {
        val now = 1_800_000_000_000L
        val cutoff = RetentionPolicy.cutoff(now, 30)
        assertTrue(RetentionPolicy.shouldKeep(favorite = true, publishedAt = cutoff - 100, cutoff = cutoff))
        assertFalse(RetentionPolicy.shouldKeep(favorite = false, publishedAt = cutoff - 100, cutoff = cutoff))
        assertTrue(RetentionPolicy.shouldKeep(favorite = false, publishedAt = cutoff + 100, cutoff = cutoff))
    }
}
