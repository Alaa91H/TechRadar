package com.techradar.core

import com.techradar.core.feed.GitLabParser
import com.techradar.core.model.RepoMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class GitLabParserTest {

    private val now = Instant.parse("2026-12-06T12:00:00Z").toEpochMilli()

    private val body = """
        [
          {
            "id": 1,
            "description": "A fast async runtime for embedded devices, written in Rust.",
            "name": "kestrel",
            "path_with_namespace": "acme/kestrel",
            "created_at": "2026-11-20T10:00:00.000Z",
            "web_url": "https://gitlab.com/acme/kestrel",
            "forks_count": 12,
            "star_count": 340,
            "topics": ["rust", "embedded", "runtime"],
            "namespace": {"path": "acme"}
          },
          {
            "id": 2,
            "description": null,
            "name": "empty-shell",
            "path_with_namespace": "anon/empty-shell",
            "created_at": "2026-12-05T10:00:00.000Z",
            "web_url": "https://gitlab.com/anon/empty-shell",
            "forks_count": 0,
            "star_count": 0,
            "topics": []
          },
          {
            "id": 3,
            "description": "Temporary scan artifact",
            "name": "temp scan ecoscan-1-deletion_scheduled-3",
            "path_with_namespace": "someone/temp scan ecoscan-1-deletion_scheduled-3",
            "created_at": "2026-12-05T11:00:00.000Z",
            "web_url": "https://gitlab.com/someone/temp",
            "forks_count": 0,
            "star_count": 0,
            "topics": []
          },
          {
            "id": 4,
            "description": "Local dev helper; probe should reject plaintext links.",
            "name": "insecure",
            "path_with_namespace": "dev/insecure",
            "created_at": "2026-12-04T11:00:00.000Z",
            "web_url": "http://gitlab.example/dev/insecure",
            "forks_count": 1,
            "star_count": 3,
            "topics": []
          }
        ]
    """.trimIndent()

    @Test
    fun `parses real projects with repository metadata`() {
        val entries = GitLabParser.parse(body, now)
        assertEquals(1, entries.size)
        val entry = entries.single()
        assertEquals("acme/kestrel", entry.title)
        assertEquals("https://gitlab.com/acme/kestrel", entry.link)
        val meta = entry.meta as RepoMeta
        assertEquals("acme", meta.owner)
        assertEquals(340, meta.stars)
        assertEquals(12, meta.forks)
        assertEquals(listOf("rust", "embedded", "runtime"), meta.repoTopics)
        assertTrue(meta.trendingScore > 0.0)
        assertEquals(Instant.parse("2026-11-20T10:00:00Z").toEpochMilli(), entry.publishedAt)
    }

    @Test
    fun `drops empty shells, scheduled deletions and non https links`() {
        val ids = GitLabParser.parse(body, now).map { it.title }
        assertTrue("anon/empty-shell" !in ids)
        assertTrue(ids.none { it.contains("deletion_scheduled") })
        assertTrue(ids.none { it.contains("insecure") })
    }

    @Test
    fun `malformed payload yields nothing instead of crashing`() {
        assertEquals(emptyList<Any>(), GitLabParser.parse("{\"message\":\"401 Unauthorized\"}", now))
        assertEquals(emptyList<Any>(), GitLabParser.parse("", now))
    }

    @Test
    fun `summary is readable and never null`() {
        val entry = GitLabParser.parse(body, now).single()
        val summary = entry.summary.orEmpty()
        assertNotNull(entry.summary)
        assertTrue(summary.contains("★ 340"))
        assertTrue(summary.contains("GitLab"))
    }
}
