package com.techradar.core

import com.techradar.core.model.ItemKind
import com.techradar.core.model.Reliability
import com.techradar.core.model.SecurityMeta
import com.techradar.core.model.Severity
import com.techradar.core.rank.ImportanceScorer
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ImportanceScorerTest {

    private val now = Instant.parse("2026-12-06T12:00:00Z").toEpochMilli()
    private val scorer = ImportanceScorer { now }

    @Test
    fun `exploited critical CVE outranks a community post`() {
        val cve = scorer.score(
            reliabilityWeight = Reliability.OFFICIAL.weight,
            publishedAt = now - 3_600_000,
            corroboration = 3,
            kind = ItemKind.VULNERABILITY,
            meta = SecurityMeta(
                cveId = "CVE-2026-1",
                cvss = 9.8,
                severity = Severity.CRITICAL,
                exploited = true,
            ),
            text = "CVE-2026-1 actively exploited critical remote code execution",
        )
        val forum = scorer.score(
            reliabilityWeight = Reliability.COMMUNITY.weight,
            publishedAt = now - 20 * 3_600_000,
            corroboration = 1,
            kind = ItemKind.DISCUSSION,
            meta = null,
            text = "Ask HN: what editor do you use",
        )
        assertTrue("cve=$cve forum=$forum", cve > forum)
        assertTrue(cve > 0.8)
    }

    @Test
    fun `freshness decays with age`() {
        val fresh = scorer.score(0.8, now - 600_000, 1, ItemKind.NEWS, null, "news")
        val old = scorer.score(0.8, now - 14 * 24 * 3_600_000L, 1, ItemKind.NEWS, null, "news")
        assertTrue(fresh > old)
    }

    @Test
    fun `corroboration raises importance`() {
        val single = scorer.score(0.8, now, 1, ItemKind.NEWS, null, "launch")
        val many = scorer.score(0.8, now, 5, ItemKind.NEWS, null, "launch")
        assertTrue(many > single)
    }

    @Test
    fun `score stays inside zero to one`() {
        val score = scorer.score(5.0, now, 100, ItemKind.VULNERABILITY, null, "critical exploited")
        assertTrue(score in 0.0..1.0)
        val floor = scorer.score(0.0, now, 1, ItemKind.DISCUSSION, null, "")
        assertTrue(floor >= 0.0)
    }
}
