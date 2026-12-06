package com.techradar.core

import com.techradar.core.model.SourceEngine
import com.techradar.core.taxonomy.SeedSources
import com.techradar.core.taxonomy.SeedTopics
import com.techradar.core.taxonomy.SourceValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeedDataTest {

    @Test
    fun `source ids are unique`() {
        val ids = SeedSources.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `every source uses https and declares a known engine`() {
        SeedSources.all.forEach { source ->
            // GitHub search descriptors are queries, not URLs, and hold no secret.
            if (source.endpoint.contains("://")) {
                assertTrue("${source.id} endpoint must be https", source.endpoint.startsWith("https://"))
            }
            assertTrue("${source.id} homepage must be https", source.homepage.startsWith("https://"))
            assertTrue(
                "${source.id} has no topics",
                source.topics.isNotEmpty() || source.engine != SourceEngine.RSS,
            )
        }
    }

    @Test
    fun `topic ids are unique and every keyword is lowercase`() {
        val topics = SeedTopics.all + SeedTopics.general
        assertEquals(topics.size, topics.map { it.id }.toSet().size)
        topics.forEach { topic ->
            assertTrue("${topic.id} needs keywords", topic.keywords.isNotEmpty())
            topic.keywords.forEach { keyword ->
                assertEquals("${topic.id}: $keyword", keyword, keyword.lowercase())
            }
            assertTrue("${topic.id} needs an Arabic label", topic.labelAr.isNotBlank())
        }
    }

    @Test
    fun `seed catalogue covers every major domain`() {
        val topicIds = SeedTopics.all.map { it.id }.toSet()
        listOf(
            "ai-models", "ai-agents", "ai-infra", "hardware-cpu", "hardware-gpu",
            "hardware-mobile", "hardware-storage", "hardware-network", "security-vulns",
            "security-breaches", "os-linux", "os-windows", "os-android", "os-apple",
            "oss-projects", "gaming", "protocols", "cloud", "offers", "science", "products",
        ).forEach { required ->
            assertTrue("missing topic $required", required in topicIds)
        }
    }

    @Test
    fun `community and database engines are represented`() {
        val engines = SeedSources.all.map { it.engine }.toSet()
        assertTrue(SourceEngine.HACKER_NEWS in engines)
        assertTrue(SourceEngine.GITHUB_SEARCH in engines)
        assertTrue(SourceEngine.GITLAB_SEARCH in engines)
        assertTrue(SourceEngine.NVD in engines)
        assertTrue(SourceEngine.CISA_KEV in engines)
    }

    @Test
    fun `catalogue is broad enough to be a global radar`() {
        assertTrue("only ${SeedSources.all.size} sources", SeedSources.all.size >= 80)
        val kinds = SeedSources.all.map { it.kind }.toSet()
        listOf(
            com.techradar.core.model.SourceKind.OFFICIAL,
            com.techradar.core.model.SourceKind.NEWS,
            com.techradar.core.model.SourceKind.COMMUNITY,
            com.techradar.core.model.SourceKind.REPOSITORY,
            com.techradar.core.model.SourceKind.SECURITY_DB,
            com.techradar.core.model.SourceKind.RESEARCH,
        ).forEach { kind -> assertTrue("missing source kind $kind", kind in kinds) }
        val coveredTopics = SeedSources.all.flatMap { it.topics }.toSet()
        listOf(
            "ai-models", "hardware-printer", "hardware-storage", "hardware-network",
            "security-vulns", "os-linux", "oss-projects", "gaming", "cloud", "science", "offers",
        ).forEach { topic -> assertTrue("no source covers $topic", topic in coveredTopics) }
    }

    @Test
    fun `every seed endpoint clears the same validation as user sources`() {
        SeedSources.all
            .map { it.endpoint }
            .filter { it.contains("://") }
            .forEach { url ->
                val verdict = SourceValidation.check(url)
                assertTrue(
                    "$url rejected: ${(verdict as? SourceValidation.Verdict.Invalid)?.reason}",
                    verdict == SourceValidation.Verdict.Valid,
                )
            }
    }
}
