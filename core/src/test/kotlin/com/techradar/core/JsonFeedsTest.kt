package com.techradar.core

import com.techradar.core.feed.CisaKevParser
import com.techradar.core.feed.GitHubParser
import com.techradar.core.feed.HackerNewsParser
import com.techradar.core.feed.NvdParser
import com.techradar.core.model.RepoMeta
import com.techradar.core.model.SecurityMeta
import com.techradar.core.model.Severity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class JsonFeedsTest {

    private val now = Instant.parse("2026-12-06T00:00:00Z").toEpochMilli()

    @Test
    fun `parses a hacker news story`() {
        val body = """
            {"id": 42111, "type": "story", "by": "pg", "time": 1764970800,
             "title": "Show HN: A local LLM runtime in Rust", "url": "https://example.com/llm",
             "score": 210, "descendants": 64}
        """.trimIndent()
        val entry = HackerNewsParser.parseItem(body, now)
        assertNotNull(entry)
        assertEquals("Show HN: A local LLM runtime in Rust", entry!!.title)
        assertEquals("https://example.com/llm", entry.link)
        assertEquals(1764970800000L, entry.publishedAt)
        assertTrue(entry.summary!!.contains("210 points"))
    }

    @Test
    fun `ignores hacker news comments`() {
        val body = """{"id": 1, "type": "comment", "by": "x", "time": 1764970800, "text": "hi"}"""
        assertNull(HackerNewsParser.parseItem(body, now))
    }

    @Test
    fun `parses a github repository with popularity metadata`() {
        val body = """
            {"total_count": 1, "items": [{
              "full_name": "acme/kestrel", "html_url": "https://github.com/acme/kestrel",
              "description": "Async runtime for embedded Rust", "stargazers_count": 4200,
              "forks_count": 180, "language": "Rust", "license": {"spdx_id": "MIT"},
              "topics": ["rust", "embedded"], "created_at": "2026-11-20T00:00:00Z",
              "pushed_at": "2026-12-05T00:00:00Z"
            }]}
        """.trimIndent()
        val entries = GitHubParser.parse(body, now)
        assertEquals(1, entries.size)
        val repo = entries.first()
        val meta = repo.meta as RepoMeta
        assertEquals(4200, meta.stars)
        assertEquals("MIT", meta.license)
        assertEquals("acme", meta.owner)
        assertTrue(meta.trendingScore > 0)
        assertEquals(Instant.parse("2026-11-20T00:00:00Z").toEpochMilli(), repo.publishedAt)
    }

    @Test
    fun `parses NVD vulnerabilities with CVSS severity`() {
        val body = """
            {"vulnerabilities": [{"cve": {
              "id": "CVE-2026-1234", "published": "2026-12-01T12:00:00.000",
              "descriptions": [{"lang": "en", "value": "Remote code execution in Example Server"}],
              "metrics": {"cvssMetricV31": [{"cvssData": {"baseScore": 9.8, "baseSeverity": "CRITICAL"}}]},
              "configurations": [{"nodes": [{"cpeMatch": [{"criteria": "cpe:2.3:a:example:server:1.0:*:*:*:*:*:*:*"}]}]}]
            }}]}
        """.trimIndent()
        val entries = NvdParser.parse(body, now)
        assertEquals(1, entries.size)
        val meta = entries.first().meta as SecurityMeta
        assertEquals("CVE-2026-1234", meta.cveId)
        assertEquals(9.8, meta.cvss!!, 0.001)
        assertEquals(Severity.CRITICAL, meta.severity)
        assertTrue(meta.affected.isNotEmpty())
    }

    @Test
    fun `parses CISA KEV as exploited`() {
        val body = """
            {"vulnerabilities": [{
              "cveID": "CVE-2026-5555", "vendorProject": "Ivanti", "product": "Connect Secure",
              "vulnerabilityName": "Authentication bypass", "dateAdded": "2026-12-02",
              "shortDescription": "Allows an unauthenticated attacker to bypass auth.",
              "requiredAction": "Apply mitigations per vendor instructions."
            }]}
        """.trimIndent()
        val entries = CisaKevParser.parse(body, now)
        assertEquals(1, entries.size)
        val meta = entries.first().meta as SecurityMeta
        assertTrue(meta.exploited)
        assertEquals(Instant.parse("2026-12-02T00:00:00Z").toEpochMilli(), entries.first().publishedAt)
        assertTrue(entries.first().title.contains("Ivanti"))
    }

    @Test
    fun `malformed json does not throw`() {
        assertTrue(GitHubParser.parse("not json", now).isEmpty())
        assertTrue(NvdParser.parse("{}", now).isEmpty())
        assertNull(HackerNewsParser.parseItem("[]", now))
    }
}
