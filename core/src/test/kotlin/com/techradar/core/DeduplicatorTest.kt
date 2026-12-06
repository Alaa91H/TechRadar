package com.techradar.core

import com.techradar.core.dedupe.Candidate
import com.techradar.core.dedupe.Deduplicator
import com.techradar.core.dedupe.Titles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeduplicatorTest {

    private val dedupe = Deduplicator()
    private val now = 1_800_000_000_000L

    @Test
    fun `same story from two outlets lands in one cluster`() {
        val first = Candidate(
            id = "a",
            title = "OpenAI launches GPT-5 reasoning model",
            url = "https://openai.com/index/gpt-5",
            publishedAt = now,
            sourceId = "openai",
        )
        val firstCluster = dedupe.assignCluster(first, emptyList())

        val second = Candidate(
            id = "b",
            title = "OpenAI's GPT-5 launch brings a new reasoning model",
            url = "https://example.com/gpt5",
            publishedAt = now + 3_600_000,
            sourceId = "techcrunch",
        )
        val secondCluster = dedupe.assignCluster(
            second,
            listOf(first.copy(clusterId = firstCluster)),
        )
        assertEquals(firstCluster, secondCluster)
    }

    @Test
    fun `unrelated stories stay in separate clusters`() {
        val first = Candidate("a", "NVIDIA unveils Blackwell GPU with 288GB HBM3e", "https://x/1", now, "nvidia")
        val second = Candidate("b", "Linux 7.0 kernel drops legacy drivers", "https://x/2", now, "lwn")
        val cluster = dedupe.assignCluster(first, emptyList())
        val other = dedupe.assignCluster(second, listOf(first.copy(clusterId = cluster)))
        assertNotEquals(cluster, other)
    }

    @Test
    fun `tracking parameters do not create duplicates`() {
        val stored = Candidate("a", "Story", "https://example.com/article?utm_source=rss", now, "s")
        val incoming = Candidate("b", "Other headline", "https://www.example.com/article/?utm_campaign=x", now, "s")
        assertEquals("a", dedupe.findDuplicate(incoming, listOf(stored)))
    }

    @Test
    fun `same normalised headline is a duplicate`() {
        val stored = Candidate("a", "Windows 12 leaks ahead of launch", "https://a.com/1", now, "s")
        val incoming = Candidate("b", "Windows 12 leaks ahead of launch!", "https://b.com/2", now + 86_400_000, "s2")
        assertEquals("a", dedupe.findDuplicate(incoming, listOf(stored)))
    }

    @Test
    fun `different headlines are not duplicates`() {
        val stored = Candidate("a", "AMD announces Ryzen 10", "https://a.com/1", now, "s")
        val incoming = Candidate("b", "Intel delays Falcon Shores", "https://b.com/2", now, "s")
        assertNull(dedupe.findDuplicate(incoming, listOf(stored)))
    }

    @Test
    fun `similarity ignores stop words and publisher suffixes`() {
        val a = Titles.tokens("The Verge: Apple ships macOS 27 with new AI features")
        val b = Titles.tokens("Apple ships macOS 27 with new AI features - 9to5Mac")
        assertTrue(Titles.similarity(a, b) > 0.8)
        assertNotNull(Titles.normalized("Apple ships macOS 27 - 9to5Mac"))
    }
}
