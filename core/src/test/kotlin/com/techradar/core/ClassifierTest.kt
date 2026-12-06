package com.techradar.core

import com.techradar.core.classify.Classifier
import com.techradar.core.model.ItemKind
import com.techradar.core.model.RepoMeta
import com.techradar.core.model.SecurityMeta
import com.techradar.core.model.Severity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassifierTest {

    private val classifier = Classifier()

    @Test
    fun `classifies an AI model launch`() {
        val result = classifier.classify(
            title = "OpenAI launches GPT-5 with a new reasoning model",
            summary = "The model improves benchmark scores and supports long context windows.",
        )
        assertEquals("ai-models", result.primary)
        assertTrue(result.topics.contains("ai-models"))
        assertEquals(ItemKind.RELEASE, result.kind)
        assertTrue(result.tags.any { it.equals("gpt-5", ignoreCase = true) })
        assertTrue(result.confidence > 0.3)
    }

    @Test
    fun `detects vulnerability kind from a CVE id`() {
        val result = classifier.classify(
            title = "CVE-2026-4417 critical remote code execution in OpenSSH",
            summary = "Attackers can gain privilege escalation without authentication.",
        )
        assertEquals(ItemKind.VULNERABILITY, result.kind)
        assertTrue(result.topics.contains("security-vulns"))
        assertTrue(result.tags.contains("CVE-2026-4417"))
    }

    @Test
    fun `detects security meta severity without a CVE in the title`() {
        val result = classifier.classify(
            title = "Patch Tuesday fixes an actively exploited flaw",
            summary = "Microsoft shipped fixes for a Windows kernel issue.",
            meta = SecurityMeta(cveId = "CVE-2026-0001", cvss = 9.8, severity = Severity.CRITICAL, exploited = true),
        )
        assertEquals(ItemKind.VULNERABILITY, result.kind)
    }

    @Test
    fun `classifies repository items`() {
        val result = classifier.classify(
            title = "acme/kestrel",
            summary = "A Rust async runtime for embedded devices",
            meta = RepoMeta(owner = "acme", stars = 1200, forks = 40, language = "Rust"),
            hints = listOf("oss-projects"),
        )
        assertEquals(ItemKind.REPOSITORY, result.kind)
        // The headline carries no confident keywords, so the source domain applies.
        assertEquals("oss-projects", result.primary)
    }

    @Test
    fun `source topic is used only when the headline matches nothing`() {
        val withHint = classifier.classify("Something happened", null, hints = listOf("hardware-cpu", "hardware-gpu"))
        assertEquals("hardware-cpu", withHint.primary)
        assertEquals(0.25, withHint.confidence, 0.001)

        val withoutHint = classifier.classify("Something happened", null)
        assertEquals("general", withoutHint.primary)
    }

    @Test
    fun `hardware source does not override a clear AI story`() {
        val result = classifier.classify(
            title = "OpenAI launches GPT-5 with a new reasoning model",
            summary = "The model improves benchmark scores and supports long context windows.",
            hints = listOf("hardware-cpu", "hardware-gpu", "hardware-pc"),
        )
        assertEquals("ai-models", result.primary)
    }

    @Test
    fun `classifies free offers`() {
        val result = classifier.classify(
            title = "Mistral offers a free tier with 1M tokens per month",
            summary = "Free credits for developers, no key required during the beta.",
        )
        assertEquals(ItemKind.OFFER, result.kind)
        assertTrue(result.topics.contains("offers"))
    }

    @Test
    fun `falls back to general for unrelated text`() {
        val result = classifier.classify("Quarterly earnings call scheduled", null)
        assertEquals("general", result.primary)
        assertEquals(ItemKind.NEWS, result.kind)
    }

    @Test
    fun `hints steer the primary topic`() {
        val result = classifier.classify("Company announces something", null, hints = listOf("hardware-gpu"))
        // …and a character called "Agent" must not turn a game story into AI agents.
        val game = classifier.classify(
            title = "Invincible VS: behind-the-scenes look at Agent Spider",
            summary = "The fighting game adds a new character ahead of its December update.",
            hints = listOf("gaming"),
        )
        assertEquals("gaming", game.primary)

        val agentStory = classifier.classify(
            title = "OpenAI launches a new AI agent for developers",
            summary = "The agent can use tools and browse the web.",
            hints = listOf("ai-models"),
        )
        assertEquals("ai-agents", agentStory.primary)
        assertEquals("hardware-gpu", result.primary)
    }

    @Test
    fun `short keywords do not match inside other words`() {
        val result = classifier.classify("The arcade cabinet restored", null)
        assertTrue(result.topics.none { it == "hardware-gpu" })
    }
}
